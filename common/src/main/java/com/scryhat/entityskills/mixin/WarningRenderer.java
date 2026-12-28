package com.scryhat.entityskills.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.scryhat.entityskills.CastState;
import com.scryhat.entityskills.client.GroundWarning;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
abstract class WarningRenderer {
    @Inject(method = "getBoundingBoxForCulling", at = @At("RETURN"), cancellable = true)
    private void entitySkills$bounds(Entity entity, CallbackInfoReturnable<AABB> result) {
        if (!(entity instanceof CastState state)) return;
        var warning = state.entitySkills$warning();
        if (warning.active(entity.level().getGameTime())) {
            result.setReturnValue(result.getReturnValue().inflate(warning.radius(), 1.5, warning.radius()));
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void entitySkills$extract(Entity entity, EntityRenderState state, float partial, CallbackInfo ci) {
        var mesh = entity instanceof LivingEntity living
                ? GroundWarning.extract(living, CastState.of(living).entitySkills$warning(), partial)
                : GroundWarning.EMPTY;
        ((GroundWarning.State)state).entitySkills$mesh(mesh);
    }

    @Inject(method = "submit", at = @At("TAIL"))
    private void entitySkills$submit(EntityRenderState state, PoseStack poses, SubmitNodeCollector collector,
                                     CameraRenderState camera, CallbackInfo ci) {
        ((GroundWarning.State)state).entitySkills$mesh().submit(poses, collector);
    }
}
