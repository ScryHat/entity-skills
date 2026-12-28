package com.scryhat.entityskills;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.internals.SpellParameters;
import net.spell_engine.internals.target.EntityRelations;
import net.spell_engine.internals.target.SpellTarget;
import net.spell_engine.utils.WorldScheduler;

record Sweep(ServerLevel level, LivingEntity caster, ItemStack weapon, Vec3 forward, double reach,
             double edge, float base, float multiplier, Predicate<LivingEntity> allowed) {
    static Spell.Delivery.Melee.Attack attack(Holder<Spell> entry) {
        if (entry == null || entry.value().deliver == null) return null;
        var delivery = entry.value().deliver;
        if (delivery.type != Spell.Delivery.Type.CUSTOM || delivery.melee == null
                || delivery.melee.attacks == null || delivery.melee.attacks.size() != 1) return null;
        var attack = delivery.melee.attacks.getFirst();
        if (attack == null || attack.hitbox == null || attack.additional_strikes != 0
                || !(attack.hitbox.arc > 0 && attack.hitbox.arc <= 360)
                || !(attack.delay >= 0 && attack.delay <= 1) || attack.duration <= 0
                || !Float.isFinite(attack.damage_bonus) || attack.damage_bonus <= -1) return null;
        return attack;
    }

    static boolean start(LivingEntity caster, Holder<Spell> entry, double power, double reach,
                         BooleanSupplier commit, Predicate<LivingEntity> allowed) {
        var attack = attack(entry);
        if (attack == null || !(caster.level() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || caster.isRemoved() || !caster.isAlive() || caster.isSpectator() || caster.isUsingItem()
                || !entry.value().deliver.melee.allow_airborne && !caster.onGround()) return false;
        var state = CastState.of(caster);
        if (state.entitySkills$pending() != null) return false;
        var weapon = caster.getMainHandItem().copy();
        double range = reach == 0 ? SpellParameters.getRange(caster, entry) : reach;
        float damage = power == 0 ? weaponDamage(caster, weapon) : (float) power;
        if (!(range > 0 && range <= 128 && damage > 0 && Float.isFinite(damage))) return false;
        var strike = new Sweep(level, caster, weapon, Vec3.directionFromRotation(0, caster.getYRot()),
                range, Math.cos(Math.toRadians(attack.hitbox.arc / 2.0)), damage, 1 + attack.damage_bonus, allowed);
        state.entitySkills$pending(strike);
        boolean committed = false;
        try {
            committed = commit.getAsBoolean();
        } finally {
            if (!committed && state.entitySkills$pending() == strike) state.entitySkills$pending(null);
        }
        if (!committed || state.entitySkills$pending() != strike) return false;
        int delay = Math.round(attack.duration * attack.delay);
        if (delay == 0) strike.impact();
        else ((WorldScheduler)level).schedule(delay, strike::impact);
        return true;
    }

    // The equipped stack can change before vanilla refreshes the attribute map that tick.
    private static float weaponDamage(LivingEntity caster, ItemStack weapon) {
        var current = caster.getAttribute(Attributes.ATTACK_DAMAGE);
        if (current == null) return 0;
        var snapshot = new AttributeInstance(Attributes.ATTACK_DAMAGE, ignored -> {});
        snapshot.replaceFrom(current);
        CastState.of(caster).entitySkills$previousHand().forEachModifier(EquipmentSlot.MAINHAND, (key, modifier) -> {
            if (key.equals(Attributes.ATTACK_DAMAGE)) snapshot.removeModifier(modifier.id());
        });
        weapon.forEachModifier(EquipmentSlot.MAINHAND, (key, modifier) -> {
            if (key.equals(Attributes.ATTACK_DAMAGE)) snapshot.addOrUpdateTransientModifier(modifier);
        });
        return (float)snapshot.getValue();
    }

    static boolean enemy(LivingEntity caster, LivingEntity target) {
        return caster != target && target.isAlive() && !target.isRemoved() && !target.isSpectator()
                && target.isAttackable() && caster.canAttack(target) && !caster.isAlliedTo(target)
                && (!(caster instanceof ServerPlayer p && target instanceof Player other) || p.canHarmPlayer(other));
    }

    private void impact() {
        var state = CastState.of(caster);
        if (state.entitySkills$pending() != this) return;
        state.entitySkills$pending(null);
        if (caster.level() != level || !caster.isAlive() || caster.isRemoved() || caster.isSpectator()) return;
        var source = new DamageSource(weapon.getDamageSource(caster).typeHolder(), caster) {
            @Override public ItemStack getWeaponItem() { return weapon; }
        };
        var origin = new Vec3(caster.getX(), caster.getY(0.6), caster.getZ());
        var box = caster.getBoundingBox().inflate(reach, 0.25, reach);
        for (var victim : level.getEntitiesOfClass(LivingEntity.class, box)) {
            var bounds = victim.getBoundingBox();
            var delta = victim.position().subtract(origin);
            if (!enemy(caster, victim) || bounds.distanceToSqr(origin) > reach * reach
                    || delta.horizontalDistanceSqr() < 1e-8 || forward.dot(delta) < edge * delta.horizontalDistance()
                    || !hostile(victim)
                    || !allowed.test(victim) || !caster.hasLineOfSight(victim)) continue;
            var end = new Vec3(victim.getX(), Math.clamp(origin.y, bounds.minY, bounds.maxY), victim.getZ());
            if (level.clip(new ClipContext(origin, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
                    .getType() != HitResult.Type.MISS) continue;
            float amount = EnchantmentHelper.modifyDamage(level, weapon, victim, source, base)
                    + weapon.getItem().getAttackDamageBonus(victim, base, source);
            victim.hurtServer(level, source, amount * multiplier);
        }
    }

    private boolean hostile(LivingEntity victim) {
        return caster instanceof Mob mob && victim instanceof Player && mob.getTarget() == victim
                || EntityRelations.actionAllowed(SpellTarget.FocusMode.AREA, SpellTarget.Intent.HARMFUL, caster, victim);
    }
}
