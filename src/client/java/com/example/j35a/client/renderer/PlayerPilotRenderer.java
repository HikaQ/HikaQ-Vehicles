package com.example.j35a.client.renderer;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.visual.CockpitPose;
import com.example.j35a.visual.PlayerPilotPose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.joml.Vector3f;
import static com.example.j35a.visual.CabinSequence.smooth;

/** Vanilla skin geometry in aircraft coordinates, independent of the world's upright player renderer. */
public final class PlayerPilotRenderer {
    public record Avatar(PlayerSkin skin,java.util.UUID id,int layers,boolean invisible,boolean recorded) { }
    public static final float SCALE=PlayerPilotPose.SCALE,NECK_Y=PlayerPilotPose.NECK_Y,SEAT_Z=PlayerPilotPose.SEAT_Z;
    private final ModelPart wideRoot,slimRoot;
    private final PlayerModel<AbstractClientPlayer> wide,slim;
    // Opt-in QA only: exercise both built-in skin layouts without changing the account's skin.
    public static String previewSkin="";
    public static boolean previewLayers=true;
    public static boolean previewLegacy;

    public PlayerPilotRenderer(EntityRendererProvider.Context context) {
        wideRoot=context.bakeLayer(ModelLayers.PLAYER);slimRoot=context.bakeLayer(ModelLayers.PLAYER_SLIM);
        wide=new PlayerModel<>(wideRoot,false);slim=new PlayerModel<>(slimRoot,true);
    }
    public static AbstractClientPlayer passenger(J35AEntity plane) {
        if(Boolean.getBoolean("j35a.preview")&&previewLegacy)return null;
        for(var entity:plane.getPassengers())if(entity instanceof AbstractClientPlayer player)return player;
        return null;
    }
    public static Avatar appearance(J35AEntity plane) {
        var player=passenger(plane);var recorded=plane.pilotAppearance();
        // During a live handoff passenger and metadata updates may land in different frames.
        // A replay can omit the passenger entirely and still owns its recorded appearance.
        if(recorded.present() && plane.hasVisualPilot() && (player==null || player.getUUID().equals(recorded.id())
                || Double.isFinite(com.example.j35a.client.compat.FlashbackGearOverride.frameTick()))) {
            var skin=com.example.j35a.client.PilotSkins.recorded(recorded);
            if(skin==null)skin=player!=null&&player.getUUID().equals(recorded.id())?skin(player):net.minecraft.client.resources.DefaultPlayerSkin.get(recorded.id());
            return new Avatar(skin,recorded.id(),recorded.layers(),recorded.invisible(),recorded.hasPixels());
        }
        if(player==null)return null;
        int layers=0;for(var part:PlayerModelPart.values())if(player.isModelPartShown(part))layers|=part.getMask();
        return new Avatar(skin(player),player.getUUID(),layers,player.isInvisible(),false);
    }
    public static PlayerSkin skin(AbstractClientPlayer player) {
        var actual=player.getSkin();
        if(Boolean.getBoolean("j35a.preview")&&!previewSkin.isEmpty()) {
            boolean narrow=previewSkin.equals("slim");
            var texture=ResourceLocation.withDefaultNamespace("textures/entity/player/"+(narrow?"slim/alex":"wide/steve")+".png");
            return new PlayerSkin(texture,null,null,null,narrow?PlayerSkin.Model.SLIM:PlayerSkin.Model.WIDE,false);
        }
        return actual;
    }
    /** Called inside the aircraft pose, before its glazing. No dummy entity or extra game tick. */
    public void render(Avatar player,CockpitPose controls,Vector3f look,boolean firstPerson,
                       PoseStack pose,MultiBufferSource buffers,int light,float seated,double clock) {
        if(player.invisible())return;
        PlayerSkin skin=player.skin();boolean narrow=skin.model()==PlayerSkin.Model.SLIM;
        ModelPart root=narrow?slimRoot:wideRoot;PlayerModel<AbstractClientPlayer> model=narrow?slim:wide;
        root.getAllParts().forEach(ModelPart::resetPose);
        model.setAllVisible(true);
        // Raise the hip pivots within the pelvis so the thighs rest on, rather than cut through, the cushion.
        model.leftLeg.y=model.rightLeg.y=10;
        model.leftLeg.xRot=model.rightLeg.xRot=-1.30f;
        model.leftLeg.yRot=-.10f;model.rightLeg.yRot=.10f;
        model.leftLeg.zRot=-.03f;model.rightLeg.zRot=.03f;
        var leftGrip=controls.transform("cockpit_throttle").transformPosition(CockpitPose.point("throttle_grip"));
        var rightGrip=controls.transform("cockpit_stick").transformPosition(CockpitPose.point("stick_grip"));
        apply(model.leftArm,PlayerPilotPose.arm(true,narrow,model.leftArm.x,model.leftArm.y,leftGrip));
        apply(model.rightArm,PlayerPilotPose.arm(false,narrow,model.rightArm.x,model.rightArm.y,rightGrip));
        apply(model.head,PlayerPilotPose.head(look));
        // Absolute motion: no accumulated pose and no offset to the two seated hand anchors.
        float settle=smooth((seated-.67f)/.33f);
        if(seated<1) {
            float step=(float)Math.sin(Math.PI*seated);
            float stride=(float)Math.sin(4*Math.PI*seated)*step;
            for(int side=-1;side<=1;side+=2) {
                var leg=side>0?model.leftLeg:model.rightLeg;
                var arm=side>0?model.leftArm:model.rightArm;
                leg.y=12-2*settle;
                leg.xRot=leg.xRot*settle+(.42f*side*stride-.66f*step)*(1-settle);
                leg.yRot*=settle;
                arm.xRot=arm.xRot*settle+(-1.05f*step-.36f*side*stride)*(1-settle);
                arm.yRot*=settle; arm.zRot=arm.zRot*settle+.14f*side*step;
                arm.z*=settle;
            }
            model.head.xRot+=.22f*step;
            model.body.xRot+=.08f*step;
        } else if(!firstPerson) {
            float breath=(float)Math.sin(clock*.077);
            model.body.y-=.071f*breath;
            model.head.y-=.071f*breath;
            model.head.zRot+=.012f*(float)Math.sin(clock*.041);
        }
        model.hat.copyFrom(model.head);model.jacket.copyFrom(model.body);
        model.leftSleeve.copyFrom(model.leftArm);model.rightSleeve.copyFrom(model.rightArm);
        model.leftPants.copyFrom(model.leftLeg);model.rightPants.copyFrom(model.rightLeg);
        model.head.visible=!firstPerson;model.hat.visible=!firstPerson&&visible(player,PlayerModelPart.HAT);
        model.jacket.visible=visible(player,PlayerModelPart.JACKET);
        model.leftSleeve.visible=visible(player,PlayerModelPart.LEFT_SLEEVE);
        model.rightSleeve.visible=visible(player,PlayerModelPart.RIGHT_SLEEVE);
        model.leftPants.visible=visible(player,PlayerModelPart.LEFT_PANTS_LEG);
        model.rightPants.visible=visible(player,PlayerModelPart.RIGHT_PANTS_LEG);
        if(Boolean.getBoolean("j35a.preview"))com.example.j35a.client.PilotPreviewAudit.capture(model,player.id(),skin,firstPerson,look,leftGrip,rightGrip);
        pose.pushPose();
        // Ground, step up, cross the sill, then sit. Exit traverses the identical path backwards.
        float walk=smooth(seated/.41f), lift=smooth((seated-.13f)/.48f), cross=smooth((seated-.38f)/.4f);
        float scale=.94f-.30f*smooth((seated-.2f)/.52f);
        float offset=3.2f-1.94f*walk-1.26f*cross;
        float height=-.64f+2.29f*lift+(NECK_Y-1.65f)*settle;
        pose.translate(offset,height,SEAT_Z);
        if(seated<1) pose.mulPose(com.mojang.math.Axis.YP.rotation(-1.30f*(1-cross)));
        pose.scale(scale,-scale,-scale);
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(skin.texture()));
        model.head.render(pose,out,light,OverlayTexture.NO_OVERLAY);model.hat.render(pose,out,light,OverlayTexture.NO_OVERLAY);
        model.body.render(pose,out,light,OverlayTexture.NO_OVERLAY);model.jacket.render(pose,out,light,OverlayTexture.NO_OVERLAY);
        model.leftArm.render(pose,out,light,OverlayTexture.NO_OVERLAY);model.rightArm.render(pose,out,light,OverlayTexture.NO_OVERLAY);
        model.leftSleeve.render(pose,out,light,OverlayTexture.NO_OVERLAY);model.rightSleeve.render(pose,out,light,OverlayTexture.NO_OVERLAY);
        model.leftLeg.render(pose,out,light,OverlayTexture.NO_OVERLAY);model.rightLeg.render(pose,out,light,OverlayTexture.NO_OVERLAY);
        model.leftPants.render(pose,out,light,OverlayTexture.NO_OVERLAY);model.rightPants.render(pose,out,light,OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
    private static boolean visible(Avatar player,PlayerModelPart part) {
        return (!Boolean.getBoolean("j35a.preview")||previewLayers)&&(player.layers()&part.getMask())!=0;
    }
    private static void apply(ModelPart part,PlayerPilotPose.Part pose) {
        part.setPos(pose.position().x,pose.position().y,pose.position().z);
        var angles=pose.modelAngles();part.setRotation(angles.x,angles.y,angles.z);
    }
}
