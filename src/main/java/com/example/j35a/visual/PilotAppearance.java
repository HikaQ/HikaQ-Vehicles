package com.example.j35a.visual;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import java.util.Arrays;
import java.util.UUID;

/** Portable vanilla skin snapshot. Pixels are 64x64 RGBA, independent of account/network caches. */
public final class PilotAppearance {
    public static final int PIXEL_BYTES=64*64*4;
    public static final PilotAppearance EMPTY=new PilotAppearance(null,"",false,127,false,new byte[0]);
    private final UUID id;
    private final String name;
    private final boolean slim,invisible;
    private final int layers;
    private final byte[] pixels;
    private final String digest;
    private PilotAppearance(UUID id,String name,boolean slim,int layers,boolean invisible,byte[] pixels) {
        this.id=id;this.name=name;this.slim=slim;this.layers=layers&127;this.invisible=invisible;this.pixels=pixels;
        try {digest=pixels.length==0?"":java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(pixels));}
        catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    public UUID id(){return id;}
    public String name(){return name;}
    public boolean present(){return id!=null;}
    public boolean hasPixels(){return pixels.length==PIXEL_BYTES;}
    public boolean slim(){return slim;}
    public boolean invisible(){return invisible;}
    public int layers(){return layers;}
    public byte[] pixels(){return pixels.clone();}
    public String digest(){return digest;}
    /** Layers and visibility travel separately. Only the owning player's exact skin confirms an upload. */
    public boolean sameSkinAs(PilotAppearance other) {
        return hasPixels() && id.equals(other.id) && slim==other.slim && digest.equals(other.digest);
    }
    public static PilotAppearance forPlayer(Player player,PilotAppearance previous) {
        int layers=0;for(var part:PlayerModelPart.values())if(player.isModelPartShown(part))layers|=part.getMask();
        return identity(player.getUUID(),player.getGameProfile().getName(),layers,player.isInvisible(),previous);
    }
    public static PilotAppearance identity(UUID id,String name,int layers,boolean invisible,PilotAppearance previous) {
        if(id.equals(previous.id)&&name.equals(previous.name)&&layers==previous.layers&&invisible==previous.invisible)return previous;
        boolean same=id.equals(previous.id);
        return new PilotAppearance(id,name,same&&previous.slim,layers,invisible,same?previous.pixels:new byte[0]);
    }
    public PilotAppearance withSkin(boolean slim,byte[] rgba) {
        if(!present()||rgba.length!=PIXEL_BYTES)throw new IllegalArgumentException("Expected a 64x64 pilot skin");
        if(this.slim==slim&&Arrays.equals(pixels,rgba))return this;
        return new PilotAppearance(id,name,slim,layers,invisible,rgba.clone());
    }
    public CompoundTag tag() {
        var tag=new CompoundTag();if(!present())return tag;
        tag.putByte("Version",(byte)1);tag.putUUID("Id",id);tag.putString("Name",name);
        tag.putBoolean("Slim",slim);tag.putByte("Layers",(byte)layers);tag.putBoolean("Invisible",invisible);
        if(hasPixels())tag.putByteArray("Pixels",pixels.clone());return tag;
    }
    public static PilotAppearance read(CompoundTag tag) {
        if(tag.getByte("Version")!=1||!tag.hasUUID("Id"))return EMPTY;
        byte[] pixels=tag.getByteArray("Pixels");if(pixels.length!=0&&pixels.length!=PIXEL_BYTES)return EMPTY;
        String name=tag.getString("Name");if(name.length()>16)name=name.substring(0,16);
        return new PilotAppearance(tag.getUUID("Id"),name,tag.getBoolean("Slim"),tag.getByte("Layers")&127,
                tag.getBoolean("Invisible"),pixels.clone());
    }
}
