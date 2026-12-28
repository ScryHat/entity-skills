package com.scryhat.entityskills;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@Mod(EntitySkills.MOD_ID)
public final class EntitySkillsNeoForge {
    public EntitySkillsNeoForge(IEventBus bus) {
        EntitySkills.initialize();
        bus.addListener(EntitySkillsNeoForge::register);
        NeoForge.EVENT_BUS.addListener(EntitySkillsNeoForge::track);
    }

    private static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(WarningPacket.TYPE, WarningPacket.CODEC,
                (packet, context) -> packet.apply(context.player().level()));
    }

    private static void track(PlayerEvent.StartTracking event) {
        var entity = event.getTarget();
        if (entity instanceof CastState state && event.getEntity() instanceof ServerPlayer player
                && state.entitySkills$warning().active(entity.level().getGameTime())) {
            PacketDistributor.sendToPlayer(player, new WarningPacket(entity.getId(), state.entitySkills$warning()));
        }
    }
}
