package com.example.j35a.client.renderer;

import com.example.j35a.J35AMod;
import com.example.j35a.client.model.J35AModel;
import com.example.j35a.entity.J35AEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public final class J35ARenderer extends EntityRenderer<J35AEntity> {
    private final J35AModel model;
    public J35ARenderer(EntityRendererProvider.Context context) {
        super(context);shadowRadius=4;model=new J35AModel(new PlayerPilotRenderer(context));
    }
    @Override public void render(J35AEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        model.render(e, pose, buffers, light, partial);
        WeaponBayRenderer.renderBay(e, pose, buffers, light, partial);
        if(!com.example.j35a.client.model.ShaderGlazing.deferredTransparency())CockpitInstruments.render(e, pose, buffers, partial);
        super.render(e, yaw, partial, pose, buffers, light);
    }
    @Override public ResourceLocation getTextureLocation(J35AEntity e) { return J35AMod.id("textures/entity/skin.png"); }
}
