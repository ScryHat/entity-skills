package com.scryhat.entityskills;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class EntitySkillsClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(WarningPacket.TYPE,
                (packet, context) -> packet.apply(context.player().level()));
    }
}
