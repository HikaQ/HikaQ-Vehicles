package com.example.j35a.network;

import com.example.j35a.J35AMod;
import com.example.j35a.entity.FlightController;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Discrete axes cannot carry NaN/infinity or arbitrary client-supplied transforms. */
public record FlightInputC2SPacket(int entityId, int throttleDelta, int pitch, int yaw, int roll,
                                   boolean afterburner, boolean unpark) implements CustomPacketPayload {
    public static final Type<FlightInputC2SPacket> TYPE = new Type<>(J35AMod.id("flight_input"));
    public static final StreamCodec<FriendlyByteBuf, FlightInputC2SPacket> CODEC =
            StreamCodec.ofMember(FlightInputC2SPacket::write, buf -> {
                FlightInputC2SPacket packet = read(buf);
                if (packet == null) throw new DecoderException("Invalid J-35A flight controls");
                return packet;
            });
    public static final int PAYLOAD_SIZE = Integer.BYTES + 5;

    @Override public Type<FlightInputC2SPacket> type() { return TYPE; }

    public void write(FriendlyByteBuf buf) {
        buf.writeInt(entityId);
        buf.writeByte(throttleDelta);
        buf.writeByte(pitch);
        buf.writeByte(yaw);
        buf.writeByte(roll);
        buf.writeByte((afterburner ? 1 : 0) | (unpark ? 2 : 0));
    }

    /** Returns null for malformed packets. Decode entirely before scheduling work on the server. */
    public static FlightInputC2SPacket read(FriendlyByteBuf buf) {
        if (buf.readableBytes() != PAYLOAD_SIZE) {
            return null;
        }
        int entityId = buf.readInt();
        int throttleDelta = buf.readByte();
        int pitch = buf.readByte();
        int yaw = buf.readByte();
        int roll = buf.readByte();
        int flags = buf.readUnsignedByte();
        if (!validAxis(throttleDelta) || !validAxis(pitch) || !validAxis(yaw) || !validAxis(roll)
                || (flags & ~3) != 0) {
            return null;
        }
        return new FlightInputC2SPacket(entityId, throttleDelta, pitch, yaw, roll,
                (flags & 1) != 0, (flags & 2) != 0);
    }

    public FlightController.Input input() {
        return new FlightController.Input(throttleDelta, pitch, yaw, roll, afterburner);
    }

    private static boolean validAxis(int axis) {
        return axis >= -1 && axis <= 1;
    }
}
