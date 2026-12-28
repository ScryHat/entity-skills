package com.scryhat.entityskills;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;

public record WarningPacket(int entityId, Warning warning) implements CustomPacketPayload {
    public static final Type<WarningPacket> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(EntitySkills.MOD_ID, "warning"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WarningPacket> CODEC = StreamCodec.ofMember(
            WarningPacket::write, buf -> new WarningPacket(buf.readVarInt(), new Warning(buf.readLong(),
                    buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat())));

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeLong(warning.start());
        buf.writeVarInt(warning.ticks());
        buf.writeFloat(warning.radius());
        buf.writeFloat(warning.arc());
        buf.writeFloat(warning.yaw());
    }

    public void apply(Level level) {
        if (level.isClientSide() && level.getEntity(entityId) instanceof CastState state) {
            state.entitySkills$warn(warning.ticks() == 0 ? Warning.NONE : warning);
        }
    }

    @Override public Type<WarningPacket> type() { return TYPE; }
}
