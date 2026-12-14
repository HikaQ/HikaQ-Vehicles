package com.example.j35a.client;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.network.PilotSkinC2SPacket;
import com.example.j35a.visual.PilotAppearance;
import com.example.j35a.client.renderer.PlayerPilotRenderer;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;
import java.util.Map;

/** Records the already-loaded vanilla skin; replay rendering never fetches the account's current skin. */
public final class PilotSkins {
    private static final Map<String,ResourceLocation> CACHE=new LinkedHashMap<>(32,.75f,true);
    private static final java.util.List<ResourceLocation> RETIRED=new java.util.ArrayList<>();
    private static J35AEntity mounted;
    private static ResourceLocation capturedTexture;
    private static PilotAppearance desired=PilotAppearance.EMPTY;
    private static int pollIn,retryIn;
    private PilotSkins(){ }
    private static void resetUpload(J35AEntity plane) {
        mounted=plane;capturedTexture=null;desired=PilotAppearance.EMPTY;pollIn=retryIn=0;
    }
    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            var plane=mc.player!=null && !mc.player.isSpectator() && mc.player.getVehicle() instanceof J35AEntity p
                    && p.getFirstPassenger()==mc.player ? p : null;
            if(plane!=mounted)resetUpload(plane);
            if(plane==null || !ClientPlayNetworking.canSend(PilotSkinC2SPacket.TYPE))return;
            if(retryIn>0)retryIn--;
            if(--pollIn>0)return;
            pollIn=10;
            var skin=PlayerPilotRenderer.skin(mc.player);
            boolean slim=skin.model()==PlayerSkin.Model.SLIM;
            if(!skin.texture().equals(capturedTexture) || slim!=desired.slim() || !mc.player.getUUID().equals(desired.id())) {
                byte[] pixels=capture(skin.texture());
                if(pixels==null)return;
                desired=PilotAppearance.forPlayer(mc.player,PilotAppearance.EMPTY).withSkin(slim,pixels);
                capturedTexture=skin.texture();retryIn=0;
            }
            // Entity data is our acknowledgement. A throttled change must not be mistaken
            // for success just because the previous bitmap still exists on the plane.
            if(retryIn>0 || desired.sameSkinAs(plane.pilotAppearance()))return;
            ClientPlayNetworking.send(new PilotSkinC2SPacket(plane.getId(),desired.slim(),desired.pixels()));
            retryIn=20;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->{clear();resetUpload(null);});
    }
    private static byte[] capture(ResourceLocation location) {
        int active=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int bound=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            Minecraft.getInstance().getTextureManager().getTexture(location).bind();
            if(GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_WIDTH)!=64
                    ||GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_HEIGHT)!=64)return null;
            try(var image=new NativeImage(64,64,false)) {
                image.downloadTexture(0,false);
                var bytes=ByteBuffer.allocate(PilotAppearance.PIXEL_BYTES).order(ByteOrder.LITTLE_ENDIAN);
                bytes.asIntBuffer().put(image.getPixelsRGBA());return bytes.array();
            }
        } finally {RenderSystem.bindTexture(bound);RenderSystem.activeTexture(active);}
    }
    public static PlayerSkin recorded(PilotAppearance appearance) {
        if(!appearance.hasPixels())return null;
        var location=CACHE.get(appearance.digest());
        if(location==null) {
            // Bounded per connection. No account lookup, disk cache, URL or image decoder is needed.
            if(CACHE.size()>=128) {
                var oldest=CACHE.entrySet().iterator();RETIRED.add(oldest.next().getValue());oldest.remove();
            }
            var pixels=ByteBuffer.wrap(appearance.pixels()).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
            var image=new NativeImage(64,64,false);
            for(int y=0;y<64;y++)for(int x=0;x<64;x++)image.setPixelRGBA(x,y,pixels.get());
            var texture=new DynamicTexture(image);texture.setFilter(false,false);
            location=Minecraft.getInstance().getTextureManager().register("j35a_pilot_"+appearance.digest(),texture);
            CACHE.put(appearance.digest(),location);
        }
        return new PlayerSkin(location,null,null,null,appearance.slim()?PlayerSkin.Model.SLIM:PlayerSkin.Model.WIDE,false);
    }
    public static void clear() {
        var textures=Minecraft.getInstance().getTextureManager();CACHE.values().forEach(textures::release);CACHE.clear();
        RETIRED.forEach(textures::release);RETIRED.clear();
    }
    /** Release only after the previous frame's queued buffers have finished using these textures. */
    public static void beginFrame() {
        var textures=Minecraft.getInstance().getTextureManager();RETIRED.forEach(textures::release);RETIRED.clear();
    }
}
