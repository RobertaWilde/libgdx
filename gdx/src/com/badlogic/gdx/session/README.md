# Dungeon Session Recovery

副本进度恢复组件。它把一次副本运行建模为不可变快照：

- `playerId`、`dungeonId`、`runId`：重连后仍可确认是同一局。
- `revision`：每次进度变化单调递增。
- 有序的 `DungeonStepProgress`：每一步的 id、完成时间和该步状态字段。
- `context`：跨步骤共享的副本状态。
- 校验和：用于区分完整快照和损坏/部分写入。

## 三种中断

每次 `completeCurrentStep` / `putContext` 都会在返回前写入两个交替槽位之一并 `flush`，所以三种路径共用同一份最新快照：

- 断线：重连后调用 `recover(InterruptionCause.NETWORK_DISCONNECT)`。
- 切后台：在 `ApplicationListener.pause()` 中调用 `checkpoint(InterruptionCause.APP_BACKGROUNDED)`；即使不调用，已完成的步骤也已经落盘。
- 进程被杀：新进程创建同样的 `DungeonSessionRecovery`，调用 `recover(InterruptionCause.PROCESS_KILLED)`，无需内存中的旧对象。

双槽写入保证一次写坏或进程在写入途中退出时，另一个槽仍保留上一份可验证快照。写入成功才替换当前内存快照，因此不会被“先改内存、后存盘”的时序清空进度。

## 使用

```java
DungeonDefinition definition = new DungeonDefinition("entrance", "hall", "boss");
CheckpointStore store = new FileCheckpointStore(Gdx.files.external("runs/player-1"));
DungeonSessionRecovery run = new DungeonSessionRecovery("crypt", definition, store);

run.start("player-1", "crypt");
run.completeCurrentStep(state("hp", "10", "loot", "rusty-key"));
run.putContext("difficulty", "hard");

// 重连或新进程：
RecoveryResult result = run.recover(
    "player-1", "crypt", InterruptionCause.NETWORK_DISCONNECT);
if (!result.isRecovered()) {
    log.error(result.getStatus() + " at " + result.getMissingPath()
        + ", step " + result.getMissingStepIndex()
        + " (" + result.getMissingStepId() + "): " + result.getDiagnostic());
}
```

恢复后要逐项对照中断前快照时，传入基线：

```java
RecoveryResult result = run.recover(InterruptionCause.PROCESS_KILLED, preInterruptionSnapshot);
if (!result.isRecovered()) {
    ProgressDifference diff = preInterruptionSnapshot.findDifference(result.getProgress());
    // diff.getPath() 给出第一个不一致字段；若在步骤内，同时给出 missingStepIndex/Id。
}
```

## 失败定位

`RecoveryResult` 在失败时提供：

- `getStatus()`：`NO_CHECKPOINT`、`CHECKSUM_MISMATCH`、`CORRUPT_CHECKPOINT`、`INCOMPLETE_STEP_SEQUENCE`、`PROGRESS_MISMATCH`、`PROGRESS_AHEAD_OF_CHECKPOINT`、`IDENTITY_MISMATCH` 等。
- `getMissingPath()`：例如 `$.steps[1].state`.
- `getMissingStepIndex()` / `getMissingStepId()`：直接指出缺失或顺序不一致的那一步。
- `getExpectedValue()` / `getActualValue()`：字段级差异。
- `getWarnings()`：被忽略的损坏槽位和存储读取告警。

如果写盘失败，`completeCurrentStep` 抛出 `CheckpointWriteException`，包含 `revision`、`stepIndex`、`stepId`，当前内存快照不会前进。

## 存储契约

`CheckpointStore.write` 必须对读者原子地暴露完整值，`flush` 返回后必须已经持久化。`InMemoryCheckpointStore` 用于测试和本地模拟；`FileCheckpointStore` 对每个槽位先写临时文件再原子替换，推荐用于需要承受进程被杀的场景；`PreferencesCheckpointStore` 则适合同步且原子的 `Preferences` 后端。不要使用异步刷盘的 `Preferences` 实现来承担进程被杀后的强一致恢复。
