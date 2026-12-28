package com.scryhat.entityskills;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public final class EntitySkillsFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        EntitySkills.initialize();
        PayloadTypeRegistry.clientboundPlay().register(WarningPacket.TYPE, WarningPacket.CODEC);
        EntityTrackingEvents.START_TRACKING.register((entity, player) -> {
            if (entity instanceof CastState state && state.entitySkills$warning().active(entity.level().getGameTime())) {
                ServerPlayNetworking.send(player, new WarningPacket(entity.getId(), state.entitySkills$warning()));
            }
        });
    }
}
