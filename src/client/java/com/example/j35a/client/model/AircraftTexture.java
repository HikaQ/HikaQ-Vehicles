package com.example.j35a.client.model;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import java.io.IOException;

/** Keep the authored fine paint readable when entity render states reset texture filtering. */
final class AircraftTexture extends SimpleTexture {
    private boolean mipmapsReady;

    AircraftTexture(ResourceLocation location) { super(location); }

    @Override public void load(ResourceManager resources) throws IOException {
        mipmapsReady = false;
        super.load(resources);
        if (RenderSystem.isOnRenderThreadOrInit()) generateMipmaps();
        else RenderSystem.recordRenderCall(this::generateMipmaps);
    }

    private void generateMipmaps() {
        bind();
        int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        if (width <= 0 || height <= 0) return;
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL,
                31 - Integer.numberOfLeadingZeros(Math.max(width, height)));
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        mipmapsReady = true;
        setFilter(true, true);
    }

    @Override public void setFilter(boolean blur, boolean mipmap) {
        super.setFilter(true, mipmapsReady);
    }
}
