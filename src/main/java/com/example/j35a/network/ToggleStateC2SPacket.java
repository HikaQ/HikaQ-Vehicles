package com.example.j35a.network;

import com.example.j35a.J35AMod;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ToggleStateC2SPacket(int entityId, int action) implements CustomPacketPayload {
    public static final Type<ToggleStateC2SPacket> TYPE = new Type<>(J35AMod.id("toggle_state"));
    public static final StreamCodec<FriendlyByteBuf, ToggleStateC2SPacket> CODEC =
            StreamCodec.ofMember(ToggleStateC2SPacket::write, ToggleStateC2SPacket::read);

    private static ToggleStateC2SPacket read(FriendlyByteBuf buf) {
        if (buf.readableBytes() != Integer.BYTES + Byte.BYTES) {
            throw new DecoderException("Invalid J-35A toggle packet length");
        }
        return new ToggleStateC2SPacket(buf.readInt(), buf.readUnsignedByte());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeInt(entityId);
        buf.writeByte(action);
    }

    @Override public Type<ToggleStateC2SPacket> type() { return TYPE; }
}
