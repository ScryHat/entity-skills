package com.scryhat.entityskills;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Implemented on the caster itself; no global entity references or cross-world timers. */
public interface CastState {
    static CastState of(LivingEntity caster) {
        return (CastState) caster;
    }

    ItemStack entitySkills$previousHand();
    Object entitySkills$pending();
    void entitySkills$pending(Object token);
    Warning entitySkills$warning();
    void entitySkills$warn(Warning warning);
}
