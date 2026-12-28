package com.scryhat.entityskills.mixin;

import com.scryhat.entityskills.CastState;
import com.scryhat.entityskills.Warning;
import com.scryhat.entityskills.WarningPacket;
import java.util.Map;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class LivingState implements CastState {
    @Shadow @Final private Map<EquipmentSlot, ItemStack> lastEquipmentItems;
    @Unique private Object entitySkills$token;
    @Unique private Warning entitySkills$marker = Warning.NONE;

    @Override public ItemStack entitySkills$previousHand() {
        return lastEquipmentItems.getOrDefault(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }

    @Override public Object entitySkills$pending() { return entitySkills$token; }
    @Override public void entitySkills$pending(Object token) { entitySkills$token = token; }

    @Override public Warning entitySkills$warning() {
        return entitySkills$marker;
    }

    @Override public void entitySkills$warn(Warning warning) {
        if (warning.equals(entitySkills$marker)) return;
        entitySkills$marker = warning;
        var entity = (LivingEntity)(Object)this;
        if (entity.level() instanceof ServerLevel level) {
            level.getChunkSource().sendToTrackingPlayersAndSelf(entity,
                    new ClientboundCustomPayloadPacket(new WarningPacket(entity.getId(), warning)));
        }
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void entitySkills$expire(CallbackInfo ci) {
        if (entitySkills$marker == Warning.NONE) return;
        var entity = (LivingEntity)(Object)this;
        if (!entity.isAlive() || !entitySkills$marker.active(entity.level().getGameTime())) {
            entitySkills$warn(Warning.NONE);
        }
    }
}
