package com.example.j35a.client;

import com.example.j35a.client.renderer.PlayerPilotRenderer;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import java.nio.file.Files;
import java.nio.file.Path;

/** One-shot export of the actual baked player vertices. Only the opt-in isolated QA harness calls this. */
public final class PilotPreviewAudit implements VertexConsumer {
    public static String request;
    private final JsonObject geometry=new JsonObject();
    private JsonArray vertices;
    public static void capture(PlayerModel<AbstractClientPlayer> model,java.util.UUID player,PlayerSkin skin,boolean firstPerson,
                               org.joml.Vector3f look,org.joml.Vector3f leftGrip,org.joml.Vector3f rightGrip) {
        if(request==null)return;
        String name=request;request=null;
        var output=new PilotPreviewAudit();var pose=new PoseStack();
        pose.translate(0,PlayerPilotRenderer.NECK_Y,PlayerPilotRenderer.SEAT_Z);
        pose.scale(PlayerPilotRenderer.SCALE,-PlayerPilotRenderer.SCALE,-PlayerPilotRenderer.SCALE);
        String[] names={"head","hat","body","jacket","leftArm","rightArm","leftSleeve","rightSleeve","leftLeg","rightLeg","leftPants","rightPants"};
        ModelPart[] parts={model.head,model.hat,model.body,model.jacket,model.leftArm,model.rightArm,model.leftSleeve,model.rightSleeve,model.leftLeg,model.rightLeg,model.leftPants,model.rightPants};
        for(int i=0;i<parts.length;i++) {output.vertices=new JsonArray();parts[i].render(pose,output,0,0);output.geometry.add(names[i],output.vertices);}
        var report=new JsonObject();report.add("geometry",output.geometry);report.addProperty("skin",skin.texture().toString());
        report.addProperty("skinModel",skin.model().toString());report.addProperty("player",player.toString());
        report.addProperty("firstPerson",firstPerson);
        report.add("look",vector(look));report.add("leftGrip",vector(leftGrip));report.add("rightGrip",vector(rightGrip));
        boolean slim=skin.model()==PlayerSkin.Model.SLIM;
        for(boolean left:new boolean[]{true,false}) {
            var arm=left?model.leftArm:model.rightArm;pose.pushPose();arm.translateAndRotate(pose);
            var palm=com.example.j35a.visual.PlayerPilotPose.palm(left,slim).div(16);pose.last().pose().transformPosition(palm);
            report.add(left?"leftPalm":"rightPalm",vector(palm));pose.popPose();
        }
        try {Files.writeString(Path.of("../artifacts/game/player-"+name+".json"),report.toString());}
        catch(Exception error){throw new IllegalStateException("Pilot QA export failed",error);}
    }
    private static JsonArray vector(org.joml.Vector3f p){var a=new JsonArray();a.add(p.x);a.add(p.y);a.add(p.z);return a;}
    @Override public VertexConsumer addVertex(float x,float y,float z) {var v=new JsonArray();v.add(x);v.add(y);v.add(z);vertices.add(v);return this;}
    @Override public VertexConsumer setColor(int r,int g,int b,int a) {return this;}
    @Override public VertexConsumer setUv(float u,float v) {return this;}
    @Override public VertexConsumer setUv1(int u,int v) {return this;}
    @Override public VertexConsumer setUv2(int u,int v) {return this;}
    @Override public VertexConsumer setNormal(float x,float y,float z) {return this;}
}
