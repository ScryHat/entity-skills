package com.scryhat.entityskills.mixin;

import com.scryhat.entityskills.client.GroundWarning;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EntityRenderState.class)
abstract class RenderState implements GroundWarning.State {
    @Unique private GroundWarning entitySkills$mesh = GroundWarning.EMPTY;
    @Override public GroundWarning entitySkills$mesh() { return entitySkills$mesh; }
    @Override public void entitySkills$mesh(GroundWarning mesh) { entitySkills$mesh = mesh; }
}
