# Cooldown Arbitrator

零依赖、Java 8 兼容的技能冷却仲裁组件。它把一次施法涉及的 **技能冷却、共享组冷却、公共/GCD 冷却** 建模为互相独立的槽位，并在同一个玩家分段锁内完成“全部检查 + 原子提交”。

它解决的核心问题是：旧实现用同一个 deadline 字段或互相覆盖的 Map 表示不同冷却维度，导致先触发的 GCD/共享组冷却覆盖技能冷却，或连按两个技能时第二个请求被静默吞掉。新组件对每个请求返回稳定的 `ArbitrationResult`，拒绝原因、阻塞键和剩余时间均可观测。

## 快速接入

```java
CooldownArbitrator arbitrator = CooldownArbitrator.builder()
        .maxEntries(100_000)      // 全局冷却/去重条目硬上限
        .lockStripes(256)          // 按 playerId 哈希分段锁
        .reductionStacking(ReductionStacking.ADDITIVE_PERCENT)
        .observer(event -> metrics.record(event))
        .build();

long nowNanos = System.nanoTime();
CastRequest request = CastRequest.builder(playerId, nowNanos)
        .primarySkillId("fireball")
        .skill("fireball", TimeUnit.SECONDS.toNanos(8),
                CooldownReduction.percent(10),
                CooldownReduction.percent(20))
        .sharedGroup("fire-school", TimeUnit.SECONDS.toNanos(5))
        .globalCooldown(TimeUnit.MILLISECONDS.toNanos(100))
        .requestId(inputEventId)     // 可选：网络/输入重复请求幂等
        .dedupeTtlNanos(TimeUnit.MINUTES.toNanos(5))
        .build();

ArbitrationResult result = arbitrator.arbitrate(request);
if (result.isAllowed()) {
    skillSystem.cast(skillId);
} else {
    showCooldownFeedback(result.getCode(), result.getBlockingKey(),
            result.getRemainingNanos());
}
```

单技能热路径也可以直接调用：

```java
ArbitrationResult result = arbitrator.arbitrateSingleSkill(
        playerId, skillId, System.nanoTime(), TimeUnit.SECONDS.toNanos(6));
```

时钟由技能系统传入单调时钟纳秒值，组件本身不读取系统时间，因此测试和服务器逻辑时钟都可以确定性驱动。

## 四种判定场景

| 场景 | 建模方式 | 一致性保证 |
| --- | --- | --- |
| 单技能 | `SKILL:<skillId>` 槽位 | 到期边界为 `now >= deadline`，同一算法判定 |
| 多技能共享冷却 | 多个技能引用同一个 `SHARED_GROUP:<groupId>` | 任一请求原子检查技能槽和共享组槽；命中共享组时所有组成技能均被拒绝 |
| 公共/GCD 冷却 | `GLOBAL:GLOBAL` 独立槽位 | GCD 与技能 CD 分别记录 deadline，不会互相覆盖 |
| 冷却缩减叠加 | 每个 claim 携带 `CooldownReduction...` | 默认百分比加法并钳制到 100%；可切换乘法因子；超大值、负数、`NaN`、无穷均归一化 |
| 冷却重置 | `resetSkill` / `resetSharedGroup` / `resetGlobalCooldown` / `resetPlayer` | 只删除目标槽位或该玩家全部分段条目，计数同步回收 |

多个槽位同时未就绪时，组件选择剩余时间最长的阻塞槽；剩余时间相同时按 `GLOBAL > SHARED_GROUP > SKILL` 和键名字典序确定，因此同一输入在任何调用顺序下得到相同主拒绝码。

## 健壮性与可观测性

- 负数冷却、负 TTL、超过配置上限的时长会被钳制为合法值，并增加 `sanitizedInputs` 计数。
- `Double.NaN`、无穷大、超过 100% 的缩减不会产生负冷却或 long 溢出；时间加法使用饱和算术。
- `null` 请求、空玩家、空技能/组 ID、空 claim、同一请求内重复槽位均返回 `RejectionCode.INVALID_REQUEST`，不向调用方抛异常。
- 内部 deadline 带轻量校验和；发现被反射或持久化篡改的不一致条目时删除、计数并在同一次请求中重建。
- 并发重复请求由同一玩家分段锁串行化；相同 `requestId` 在 TTL 内返回 `DUPLICATE_REQUEST`。没有 requestId 时，正冷却内的重复施法也只会有一个请求提交成功。
- 每次结果包含 `code`、`blockingKey`、`blockingScope`、`remainingNanos`、`sanitizedInputs`、`repairedEntries`。
- `CooldownObserver` 接收拒绝、非法请求、容量超限、重复请求、输入清洗和状态修复事件；`CooldownMetrics` 提供线程安全聚合计数。

观察者回调在锁外执行；若观察者本身可能被多个线程访问，实现应使用线程安全集合或队列。

## 内存上限与并发

- 所有冷却槽和 requestId 去重记录共享全局 `maxEntries` 硬上限，默认 `65_536`，可在 Builder 中调整。
- 新键插入前通过 `AtomicLong` 预留容量；达到上限时返回 `CAPACITY_EXCEEDED`，不会插入部分多槽请求。
- 过期条目可由游戏 tick 调用 `purgeExpired(nowNanos)` 回收；该方法对分段锁使用 `tryLock`，不会长时间阻塞施法。
- 存储按 `Math.floorMod(playerId.hashCode(), lockStripes)` 分段；同一玩家的所有槽位始终落在同一把锁和同一个 `HashMap` 中，因此多槽判定与提交是原子的。
- 100 个玩家的压力测试使用 100 个并发线程、38,400 次同技能重复请求、3,200 次跨技能共享组竞争和 3,200 次 requestId 竞争，断言每个玩家每波恰好放行一次。

## 验证

```bash
cd cooldown-arbitrator
./scripts/verify.sh
```

脚本使用 `javac --release 8` 编译，依次运行：

- `CooldownArbitratorTest`：单技能、共享组、GCD、两种 CDR 叠加、极端输入、篡改修复、容量上限、重置、重复 requestId、观察者事件。
- `CooldownConcurrencyStressTest`：100 玩家并发与重复放行检查。
- `CooldownConcurrencyBenchmark`：100 玩家对照全局同步 `HashMap` 旧门，输出墙钟/CPU 每调用成本，并在 CPU 比率超过 1.05 时失败。

完整脚本运行中，功能测试全部通过；并发压力测试里 `38,400` 次重复请求放行 `2,400` 次（100 玩家 × 24 波），竞争技能与 requestId 场景均为每玩家恰好放行 1 次。100 玩家对照基准取 5 轮中位数，CPU 比率多次运行约为 `0.45–0.61`；共享主机上单个 trial 可能因并行编译出现离群，脚本按中位数执行 `1.05` 阈值判定。并发压力已连续 5 轮通过。

## 集成建议

1. 技能定义表提供稳定的 `skillId`、共享组 ID、基础冷却和 CDR 来源。
2. 输入层把一次按键/网络施法转换为不可变 `CastRequest`；不要把客户端传来的剩余毫秒作为权威状态。
3. 只有 `ArbitrationResult.isAllowed()` 为 true 时才执行技能效果和消耗。
4. UI 根据 `code` 与 `remainingNanos` 显示具体冷却；若产品要求“连按不丢输入”，可在技能系统外层维护一个短输入缓冲，在对应 GCD 结束后重放最近意图。仲裁组件负责确定性裁决，不内置无限队列。
5. 服务器定时调用 `purgeExpired`，并根据最大在线玩家数、每玩家技能/组数量设置 `maxEntries`。

## 文件

- `src/main/java/com/feedback/cooldown/CooldownArbitrator.java`：仲裁器、Builder、分段锁、容量和维护 API。
- `src/main/java/com/feedback/cooldown/CastRequest.java`、`CooldownClaim.java`：请求与多槽定义。
- `src/main/java/com/feedback/cooldown/ArbitrationResult.java`、`RejectionCode.java`：判定结果与稳定错误码。
- `src/main/java/com/feedback/cooldown/CooldownReduction.java`、`ReductionStacking.java`：CDR 叠加策略。
- `src/main/java/com/feedback/cooldown/CooldownMetrics.java`、`CooldownEvent.java`、`CooldownObserver.java`：观测与审计。
- `src/test/java/com/feedback/cooldown/`：功能、并发压力和性能验证。
