# ScryHat Entity Skills

`scryhat_entity_skills` extends Spell Engine on Minecraft 26.2 (Java 25).
It lets a server integration release a spell from an ordinary living entity,
share one melee sweep between players and mobs, and show a timed ground warning.
It does not give mobs AI, add spells to players, or manage resources or cooldowns.

Install the matching jar on server and clients, with Spell Engine 1.10.9,
Spell Power 1.6.2 and their dependencies (including Cloth Config and Player
Animation Library). Use Fabric Loader 0.20.1 with Fabric API or NeoForge
26.2.0.95. Wizards is only required if you use its spells. The adapter uses
Engine internals; retest before changing Engine versions.

## Calling the server API

Use `com.scryhat.entityskills.EntitySkills` on the logical server thread.
Resolve IDs from normal `data/<namespace>/spell/<path>.json` resources.
The caller selects targets, controls movement and facing, schedules release,
and checks player authorization, costs, interruption and recovery. Never expose
`cast` as an unchecked client request.

```java
var id = Identifier.parse("wizards:fireball");
// At release, after aiming the caster at the intended target:
boolean delivered = EntitySkills.cast(caster, id, target, 5.0, 12f);
```

`cast(LivingEntity, Identifier, LivingEntity, double power, float range)` uses
the registry spell without editing it. Zero selects native power or range.
Positive power supplies the base value without innate crit rolls; impacts,
vulnerability and mitigation still apply. Range is in blocks, capped at 128.
An optional final `Predicate<LivingEntity>` narrows targets, for example to
members of a particular encounter. It does not filter subsequent projectile
collisions. A true result means Engine accepted delivery, not that a shot hit.

`duration(caster, id)` returns cast ticks or -1 for unsupported spells;
`range` gives native reach and `angle` returns AREA degrees (zero for non-AREA).
Supported spells are active, standard, non-channelled, with no delivery delay:

* AIM / PROJECTILE requires a live, visible, in-range attackable target. The
  projectile uses Engine's launch direction, often the caster's yaw and pitch.
* AREA / DIRECT uses Engine's current caster-centered selection and sight checks.
  The supplied single target is ignored. Hold facing level and fixed throughout
  the warning. A mob's current player target can be hostile for that release
  without changing global player relations. Allies are excluded. Use a predicate
  to exclude neutral bystanders. A valid empty area still counts as released.
* NONE / CUSTOM uses `scryhat_entity_skills:sweep` as described below.

## Timed warning

For [a cone](common/src/gametest/resources/data/scryhat_entity_skills_test/spell/cone.json)
set `target.area.angle_degrees` to the full arc. Omit it or use 360 for
[a disk](common/src/gametest/resources/data/scryhat_entity_skills_test/spell/disk.json).
Use no target cap, secondary area or caster inclusion, and the default horizontal
multiplier. Use default distance falloff when overriding range.

```java
int ticks = EntitySkills.duration(caster, id);
boolean started = EntitySkills.warn(caster, id, ticks, 0f);
// On the caller's impact tick, if still valid:
EntitySkills.cast(caster, id, target, 0, 0f, encounter::allows);
// On interruption instead: cancel the caller's timer and call EntitySkills.clear(caster).
```

`warn` sends start tick, duration, scaled radius, arc and yaw to tracking
clients, including late trackers. The marker follows the caster, fills outward,
and clips to visible terrain. It is a ground projection, not an exact 3D hitbox.
Release, interruption, death or expiry removes it. `warn` alone never fires.

## Shared sweep

See the [complete example](common/src/gametest/resources/data/scryhat_entity_skills_test/spell/sweep.json).
One attack with `duration: 10`, `delay: 0.5`, `hitbox.arc: 160` and
`damage_bonus: 0.3` strikes at tick 5 for 130% damage. `windup` and `recovery`
return the two tick intervals. Duration must be positive, delay 0 through 1,
arc in (0, 360], and additional strikes zero. Use `range_mechanic: "MELEE"`
with `range: 0` for Engine's player interaction range rather than fixed reach.

The generic handler does not impose player-specific costs. For a gated ability,
use your own CUSTOM handler ID and return the result of
`EntitySkills.sweep(caster, spellId, commit, allowedTarget)` from that handler.
An overload accepts a `double reach` before `commit`. The `BooleanSupplier`
commits once after validation and snapshotting; false prevents scheduling.
The `Predicate<LivingEntity>` can veto a hit at impact. Do not also run a
native MELEE attack. The sweep snapshots main-hand weapon, attack damage, yaw
and reach; it checks live positions, allies, PvP and line of sight at impact.
`clear(caster)` cancels a pending strike but does not refund caller-owned costs.

## Build and test

From a clean checkout with JDK 25 (and JDK 21 available for NeoForge tools):

```sh
./gradlew :fabric:build :neoforge:build
./gradlew :fabric:runGametest :neoforge:runGametest
./gradlew :fabric:runClientTest  # requires a graphical session
```

Use `gradlew.bat` on Windows. The loader jars are in `fabric/build/libs/`
and `neoforge/build/libs/`. Consumers can check out a pinned revision separately,
run `:fabric:jar :neoforge:jar`, and use the matching jar on the compile and
development runtime classpaths without bundling it. No sibling checkout is
needed. Wizards 3.1.3.003 and its dependencies are test-only; the client test
uses just the fixture spells. All test worlds live under loader build directories.

## Releases

Every push and pull request runs the read-only Fabric and NeoForge builds and
both server GameTest suites. Only a push to `main` that passes those checks
can invoke the shared ScryHat publication workflow.

Entity Skills is unreleased. Merge the shared catalog configuration first.
Only add or update a root `release.json` for an intentional release. It must
contain exactly `version`, `channel` and a plain-text `changelog`. Use
`x.y.z-beta.N` for channel `beta` or `x.y.z` for channel `stable`.

In the same change, set the `subprojects` version in `build.gradle` to match
`release.json` exactly. The pipeline does not inject a version: both built
JAR descriptors must match. A snapshot without a manifest stays unpublished.
Pull requests and review branches never publish, even with a manifest.
