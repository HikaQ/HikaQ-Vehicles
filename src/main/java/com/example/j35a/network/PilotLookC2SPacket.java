package com.example.j35a.network;

import com.example.j35a.J35AMod;
import com.example.j35a.visual.PlayerPilotPose;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Tenths of a degree. Separate from flight input so moving the camera cannot affect flight physics. */
public record PilotLookC2SPacket(int entityId,int yaw,int pitch) implements CustomPacketPayload {
    public static final Type<PilotLookC2SPacket> TYPE=new Type<>(J35AMod.id("pilot_look"));
    public static final StreamCodec<FriendlyByteBuf,PilotLookC2SPacket> CODEC=StreamCodec.ofMember(PilotLookC2SPacket::write,buf->{
        if(buf.readableBytes()!=8)throw new DecoderException("Invalid pilot look size");
        var p=new PilotLookC2SPacket(buf.readInt(),buf.readShort(),buf.readShort());
        if(Math.abs(p.yaw)>PlayerPilotPose.MAX_YAW*10||p.pitch<PlayerPilotPose.MIN_PITCH*10||p.pitch>PlayerPilotPose.MAX_PITCH*10)
            throw new DecoderException("Invalid pilot look range");
        return p;
    });
    @Override public Type<PilotLookC2SPacket> type(){return TYPE;}
    public void write(FriendlyByteBuf buf){buf.writeInt(entityId);buf.writeShort(yaw);buf.writeShort(pitch);}
}
