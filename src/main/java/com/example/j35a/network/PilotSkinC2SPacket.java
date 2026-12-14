package com.example.j35a.network;

import com.example.j35a.J35AMod;
import com.example.j35a.visual.PilotAppearance;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Sent only on boarding or a skin change, never per rendered frame. */
public record PilotSkinC2SPacket(int entityId,boolean slim,byte[] pixels) implements CustomPacketPayload {
    public static final Type<PilotSkinC2SPacket> TYPE=new Type<>(J35AMod.id("pilot_skin"));
    public static final StreamCodec<FriendlyByteBuf,PilotSkinC2SPacket> CODEC=StreamCodec.ofMember(PilotSkinC2SPacket::write,b->{
        if(b.readableBytes()!=PilotAppearance.PIXEL_BYTES+5)throw new DecoderException("Invalid pilot skin size");
        int id=b.readInt();boolean slim=b.readBoolean();byte[] pixels=new byte[PilotAppearance.PIXEL_BYTES];b.readBytes(pixels);
        return new PilotSkinC2SPacket(id,slim,pixels);
    });
    public PilotSkinC2SPacket {if(pixels.length!=PilotAppearance.PIXEL_BYTES)throw new IllegalArgumentException("Invalid pilot skin size");pixels=pixels.clone();}
    @Override public byte[] pixels(){return pixels.clone();}
    @Override public Type<PilotSkinC2SPacket> type(){return TYPE;}
    public void write(FriendlyByteBuf b){b.writeInt(entityId);b.writeBoolean(slim);b.writeBytes(pixels);}
}
