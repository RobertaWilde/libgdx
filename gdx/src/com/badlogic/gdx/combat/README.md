# Combat stat settlement

This package makes rune, equipment and buff contributions deterministic and bounded before damage is calculated.
It targets the failure mode where a float or raw `int` accumulator exceeded the stat cap, wrapped negative and
produced negative damage or an accidental one-shot.

## Model

Each unit owns one `StatBlock`, the `stat -> modifier list -> priority -> cached result` table. A modifier is
immutable and identifies its source (`RUNE`, `EQUIPMENT`, `BUFF`, ...), its arithmetic group (`FLAT` or `PERCENT`)
and an optional absolute expiry tick.

Settlement is grouped and order independent:

```text
raw   = base + sum(flat modifiers)
value = clamp(raw * (1 + sum(percent modifiers) / 100), stat.min, stat.max)
```

All flat modifiers are added first and all percentage modifiers are added together before a single application.
Adding the same rune/equipment/buff set in any order therefore produces the same cached value and the same
`StatSettlement` diagnostic chain. The cap is applied to the final value, so a large percentage cannot escape it.

For percentage-valued stats such as `DAMAGE_DEALT_PERCENT`, use `ModifierType.FLAT` to add percentage points
(`+25` means `+25%`). `ModifierType.PERCENT` multiplies the current percentage stat and is rarely needed.

## Damage

`DamageSettlement` takes one immutable `StatSnapshot` from each side and applies:

```text
base       = max(0, attack - defense)
offense    = base * (1 + damageDealtPercent / 100)
mitigation = offense * (1 + damageTakenPercent / 100)
final      = clamp(mitigation, 0, min(singleHitCap, healthCap, currentHealth))
```

The result can never be negative. A configured single-hit cap, a fraction of target maximum health and the
target's current health all act as hard upper bounds. `DamageRules.builder().allowLethal(false)` additionally
leaves at least one fixed-point unit of health.

## Validation and limits

`StatRules` and `DamageRules` are immutable and reject out-of-range values with a `StatConfigException` carrying
a stable code:

- non-finite or out-of-range base values;
- a max below the min;
- a percentage modifier above the configured per-modifier cap;
- a negative or overflowing duration/tick;
- a conflicting duplicate modifier id;
- exceeding the per-stat or per-unit modifier capacity;
- a damage cap or health fraction outside its legal range.

An identical duplicate modifier is idempotent. A conflicting duplicate is rejected instead of letting the last
network packet win.

## Long fights and concurrency

Stat arithmetic uses six-decimal fixed point and an absolute `appliedAtTick + durationTicks` expiry. Recalculation
always starts from the base and the live modifier set, so repeated ticks never accumulate rounding error. The test
suite drives 60 Hz ticks for two hours and compares every stat and damage result with a freshly built block.

Mutations are serialized per block. Readers use a published immutable `StatSnapshot` and take no lock. A damage
settlement snapshots both sides first, so a concurrent buff refresh cannot mix old and new values in one result.
Different units share only immutable rules and therefore settle concurrently without contention.

## Example

```java
StatAggregator combat = new StatAggregator();
StatBlock player = combat.newBlock(playerId);
player.setBase(StatType.ATTACK, 500);
player.setBase(StatType.MAX_HEALTH, 2_000);

player.addModifier(StatModifier.flat(1, StatType.ATTACK, ModifierSource.EQUIPMENT, 100));
player.addModifier(StatModifier.percent(2, StatType.ATTACK, ModifierSource.RUNE, 25));
player.addModifier(StatModifier.timed(3, StatType.ATTACK, ModifierSource.BUFF, ModifierType.FLAT, 50,
    currentTick, 5_000));

DamageResult hit = combat.settle(player, target, targetCurrentHealth);
if (!hit.isRejected()) target.applyDamage(hit.getFinalDamage());
```

The hot path is `DamageSettlement.resolve(snapshot, snapshot, health, rules)`; `StatBlock.getSettlement` is the
slower diagnostic path that materializes every intermediate step.

## Verification

```bash
./gradlew :gdx:test --tests 'com.badlogic.gdx.combat.*'
```

The suite covers all permutations of a mixed rune/equipment/buff stack, the reported overflow stack,
invalid limits and duplicate ids, absolute-tick expiry, snapshot consistency, concurrent settlement/mutation, two
hours of 60 Hz ticks, and both the damage hot path and the full diagnostic path against the 0.2 ms gate.
