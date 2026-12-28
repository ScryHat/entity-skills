package com.scryhat.entityskills;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.event.SpellHandlers;
import net.spell_engine.api.spell.registry.SpellRegistry;
import net.spell_engine.fx.ReleaseFx;
import net.spell_engine.internals.SpellExecution;
import net.spell_engine.internals.SpellParameters;
import net.spell_engine.internals.delivery.SpellDelivery;
import net.spell_engine.internals.target.EntityRelations;
import net.spell_engine.internals.target.SpellIntents;
import net.spell_engine.internals.target.SpellTarget;
import net.spell_power.api.SpellPower;

/** Server-thread entry points. The caller owns authorization, timing and costs. */
public final class EntitySkills {
    public static final String MOD_ID = "scryhat_entity_skills";
    public static final Identifier SWEEP = Identifier.fromNamespaceAndPath(MOD_ID, "sweep");
    private record Release(LivingEntity caster, Holder<Spell> entry, double power, float range,
                           Predicate<LivingEntity> allowed) {}
    private static final ScopedValue<Release> RELEASE = ScopedValue.newInstance();

    private EntitySkills() {}

    static void initialize() {
        SpellHandlers.registerCustomDelivery(SWEEP, (level, entry, caster, targets, context, location) -> {
            var release = RELEASE.isBound() ? RELEASE.get() : null;
            if (release != null && release.caster == caster && release.entry == entry) {
                return Sweep.start(caster, entry, release.power, release.range, () -> true, release.allowed);
            }
            return Sweep.start(caster, entry, 0, 0, () -> true, target -> true);
        });
        // Engine normally treats players as friendly for AREA. Never change that policy for
        // player casts, other mobs, or bystanders outside this synchronous release.
        EntityRelations.registerTeamMatcher(MOD_ID, (caster, target) ->
                RELEASE.isBound() && RELEASE.get().caster == caster && caster instanceof Mob mob
                        && target instanceof Player player && mob.getTarget() == player && Sweep.enemy(mob, player)
                        ? new EntityRelations.TeamRelation(false, false) : null);
    }

    private static Holder<Spell> lookup(LivingEntity caster, Identifier id) {
        if (!(caster.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) return null;
        return SpellRegistry.from(level).get(id).orElse(null);
    }

    private static boolean supported(Holder<Spell> entry) {
        if (entry == null) return false;
        var s = entry.value();
        if (s.type != Spell.Type.ACTIVE || s.active == null || s.active.cast == null
                || s.active.cast.type != Spell.Active.Cast.Type.STANDARD || SpellParameters.isChanneled(s)
                || s.deliver == null || s.deliver.delay != 0 || s.target == null || s.school == null) return false;
        return switch (s.target.type) {
            case AIM -> s.target.aim != null && s.deliver.type == Spell.Delivery.Type.PROJECTILE
                    && s.deliver.projectile != null && s.deliver.projectile.projectile != null;
            case AREA -> s.deliver.type == Spell.Delivery.Type.DIRECT && s.target.area != null
                    && s.target.cap == 0 && s.area_impact == null && !s.target.area.include_caster
                    && s.target.area.angle_degrees >= 0 && s.target.area.angle_degrees <= 360
                    && s.target.area.horizontal_range_multiplier == 1;
            case NONE -> s.deliver.custom != null && SWEEP.toString().equals(s.deliver.custom.handler)
                    && Sweep.attack(entry) != null;
            default -> false;
        };
    }

    public static int duration(LivingEntity caster, Identifier id) {
        var entry = lookup(caster, id);
        return supported(entry) ? SpellParameters.getCastTimeDetails(caster, entry.value()).length() : -1;
    }

    public static float range(LivingEntity caster, Identifier id) {
        var entry = lookup(caster, id);
        return supported(entry) ? SpellParameters.getRange(caster, entry) : 0;
    }

    public static float angle(LivingEntity caster, Identifier id) {
        var entry = lookup(caster, id);
        if (!supported(entry) || entry.value().target.type != Spell.Target.Type.AREA) return 0;
        float degrees = entry.value().target.area.angle_degrees;
        return degrees == 0 ? 360 : degrees;
    }

    public static int windup(LivingEntity caster, Identifier id) {
        var attack = Sweep.attack(lookup(caster, id));
        return attack == null ? 0 : Math.round(attack.duration * attack.delay);
    }

    public static int recovery(LivingEntity caster, Identifier id) {
        var attack = Sweep.attack(lookup(caster, id));
        return attack == null ? 0 : attack.duration - Math.round(attack.duration * attack.delay);
    }

    public static boolean warn(LivingEntity caster, Identifier id, int ticks, float range) {
        float arc = angle(caster, id);
        if (arc == 0 || ticks <= 0 || !caster.isAlive() || caster.isRemoved() || caster.isSpectator()) return false;
        float radius = (range == 0 ? range(caster, id) : range) * caster.getScale();
        if (!(radius > 0 && radius <= 128)) return false;
        CastState.of(caster).entitySkills$warn(new Warning(caster.level().getGameTime(), ticks,
                radius, arc, caster.getYRot()));
        return true;
    }

    /** Interrupt a pending strike and remove the warning, including on tracking clients. */
    public static void clear(LivingEntity caster) {
        if (!(caster.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) return;
        var state = CastState.of(caster);
        state.entitySkills$warn(Warning.NONE);
        state.entitySkills$pending(null);
    }

    public static boolean cast(LivingEntity caster, Identifier id, LivingEntity target, double power, float range) {
        return cast(caster, id, target, power, range, victim -> true);
    }

    /** Release one cast now. Zero requests the caster's native power or the spell's native range. */
    public static boolean cast(LivingEntity caster, Identifier id, LivingEntity target, double power, float range,
                               Predicate<LivingEntity> allowedTarget) {
        var entry = lookup(caster, id);
        if (caster.level() instanceof ServerLevel level && level.getServer().isSameThread()) {
            CastState.of(caster).entitySkills$warn(Warning.NONE);
        }
        if (!supported(entry) || !caster.isAlive() || caster.isRemoved() || caster.isSpectator()
                || !(power >= 0 && power <= Float.MAX_VALUE)) return false;
        float reach = range == 0 ? SpellParameters.getRange(caster, entry) : range;
        if (!(reach > 0 && reach <= 128)) return false;
        var release = new Release(caster, entry, power, reach, allowedTarget);
        return ScopedValue.where(RELEASE, release).call(() -> deliver(release, target));
    }

    private static boolean deliver(Release release, LivingEntity target) {
        var caster = release.caster;
        var entry = release.entry;
        var spell = entry.value();
        var reach = release.range;
        SpellTarget.SearchResult targets;
        if (spell.target.type == Spell.Target.Type.NONE) {
            targets = SpellTarget.SearchResult.empty();
        } else if (spell.target.type == Spell.Target.Type.AIM) {
            if (target == null || target.level() != caster.level() || !Sweep.enemy(caster, target)
                    || !release.allowed.test(target) || !caster.hasLineOfSight(target)
                    || target.distanceToSqr(caster) > reach * reach) return false;
            targets = SpellTarget.SearchResult.of(target);
        } else {
            // Engine's squared falloff is calculated from the original spell range.
            if (spell.target.area.distance_dropoff != Spell.Target.Area.DropoffCurve.NONE
                    && reach != SpellParameters.getRange(caster, entry)) return false;
            var found = SpellTarget.findTargets(caster, entry, SpellTarget.SearchResult.empty(), true, reach);
            targets = SpellTarget.SearchResult.of(found.entities().stream()
                    .filter(e -> e instanceof LivingEntity victim && Sweep.enemy(caster, victim)
                            && release.allowed.test(victim)).toList());
        }
        var result = release.power == 0 ? SpellPower.getSpellPower(spell.school, caster)
                : new SpellPower.Result(spell.school, release.power, 0, 1);
        var context = new SpellExecution.ImpactContext().power(result).target(SpellIntents.focusMode(spell));
        if (spell.target.type == Spell.Target.Type.AIM && reach != spell.range) {
            var modifier = new Spell.Modifier();
            modifier.range_add = reach - spell.range;
            context = context.chargeModifier(modifier);
        }
        // AREA reports success only through the callback, including a valid cast with no targets.
        boolean[] delivered = {false};
        SpellDelivery.resolveAndDeliver(caster.level(), caster, entry, targets, context,
                completion -> delivered[0] = completion.success());
        if (delivered[0]) ReleaseFx.send(caster.level(), caster, entry, 1);
        return delivered[0];
    }

    public static boolean sweep(LivingEntity caster, Identifier id, BooleanSupplier commit,
                                Predicate<LivingEntity> allowedTarget) {
        return sweep(caster, id, 0, commit, allowedTarget);
    }

    public static boolean sweep(LivingEntity caster, Identifier id, double reach, BooleanSupplier commit,
                                Predicate<LivingEntity> allowedTarget) {
        return Sweep.start(caster, lookup(caster, id), 0, reach, commit, allowedTarget);
    }
}
