# Skill Target Selector

A zero-dependency, thread-safe 2D target filtering component for the libGDX skill
system. It provides `SINGLE`, `AREA`, `SECTOR`, and `CHAIN` filters behind one
`TargetSelector` entry point.

The component is engine-agnostic. Existing game entities do not need to implement a
new interface: pass a `TargetView<T>` adapter that reads id, position, and alive state.
Entities implementing `SkillTarget` can use `selectSkillTargets(...)` directly.

## Boundary Rules

All geometric boundaries are inclusive. The selector uses squared distances on the hot
path and only applies a tiny floating-point rounding tolerance (`1e-12` relative to the
scale; `1e-12` radians for sector angles).

| Shape | Selection rule | Result order |
| --- | --- | --- |
| `SINGLE` | Nearest alive, finite, in-bounds target whose distance is `<= range` | One target; equal distance breaks by ascending stable id |
| `AREA` | Every valid target whose distance from the origin is `<= range` | Insertion order when under the result cap; nearest-first when the cap truncates |
| `SECTOR` | Every valid target inside `range` and within `sectorAngleDegrees / 2` of the direction | Same bounded ordering as `AREA`; `360` degrees is treated as a full circle |
| `CHAIN` | Resolve the seed, include it when requested, then repeatedly choose the nearest unvisited valid target within `range` of the current chain node | Chain traversal order; visited ids prevent repeats |

The stable `(distanceSquared, id)` tie break makes selection independent of candidate
iteration order and prevents a farther target from winning because of list order or a
reversed comparator.

## Direct Skill-System Call

```java
TargetSelector selector = TargetSelector.DEFAULT;

SelectionQuery query = SelectionQuery.builder(TargetShape.SECTOR)
        .origin(caster.getX(), caster.getY())
        .direction(facingX, facingY)
        .range(12f)
        .sectorAngle(90.0)
        .maxTargets(32)
        .worldBounds(WorldBounds.of(-512f, -512f, 512f, 512f))
        .build();

SelectionResult<Combatant> result = selector.select(query, combatants, new TargetView<Combatant>() {
    @Override
    public long id(Combatant target) {
        return target.entityId;
    }

    @Override
    public float x(Combatant target) {
        return target.x;
    }

    @Override
    public float y(Combatant target) {
        return target.y;
    }

    @Override
    public boolean alive(Combatant target) {
        return !target.destroyed;
    }
});

if (!result.isAccepted()) {
    metrics.recordRejection(result.code(), result.rejectionCounts());
    return;
}

for (Combatant target : result.targets()) {
    skill.applyDamage(caster, target);
}
```

Convenience factories cover the common casts:

```java
SelectionQuery single = SelectionQuery.single(x, y, range);
SelectionQuery area = SelectionQuery.area(x, y, range, maxTargets);
SelectionQuery sector = SelectionQuery.sector(x, y, dirX, dirY, range, 90.0);
SelectionQuery chain = SelectionQuery.chain(seedId, hopRange, maxHops);
```

## Robustness and Hard Bounds

- `null` candidates, unreadable entity proxies, destroyed targets, `NaN`/infinite
  positions, and coordinates outside an optional `WorldBounds` are skipped and counted.
- Diagnostics are exposed through `SelectionResult.code()`, `rejectionCounts()`, and
  bounded `rejectionSamples()`.
- Null query/candidate/view arguments and invalid query geometry return a
  `SelectionResult.Status.REJECTED` result instead of throwing from `select(...)`.
- `SelectionLimits` caps candidate scans, retained results, chain hops, and rejection
  samples. Constructor values are clamped to absolute ceilings, so configuration cannot
  request an unbounded temporary buffer.
- The selector and its limits/query/result values are immutable or effectively immutable.
  There is no shared per-cast scratch state; 100 concurrent casts can share one
  `TargetSelector` instance.
- If the game world mutates the candidate collection from another thread, pass a
  thread-safe snapshot/list or synchronize collection publication. The selector itself
  is race-free for concurrent read-only calls.

## Validation

Run the focused JUnit suite with the repository wrapper:

```bash
./gradlew :gdx:test --tests "com.badlogic.gdx.skills.targeting.TargetSelectorTest"
```

The suite covers exact boundary inclusion/exclusion for all four shapes, nearest/tie
behavior, chain continuation and deduplication, invalid/destroyed/out-of-bounds targets,
100 concurrent casts, a 100,000-candidate crowd, and hard capacity rejection.

A standalone comparison against a conventional direct `sqrt`/`atan2` baseline is in
`TargetSelectorBenchmark`. Compile the package and benchmark with `javac`, then run the
`com.badlogic.gdx.skills.targeting.TargetSelectorBenchmark` main class on an idle machine
for stable timing.
