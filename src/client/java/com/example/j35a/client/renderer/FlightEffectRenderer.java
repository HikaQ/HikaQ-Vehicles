package com.example.j35a.client.renderer;

import com.example.j35a.client.FlightEntities;
import com.example.j35a.J35AMod;
import com.example.j35a.client.AircraftEffects;
import com.example.j35a.client.model.AircraftRenderTypes;
import com.example.j35a.client.model.HeatHazeRenderer;
import com.example.j35a.client.model.J35AModel;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.entity.MissileEntity;
import com.example.j35a.entity.FlightController;
import com.example.j35a.visual.EffectWeather;
import com.example.j35a.visual.LampFinish;
import com.example.j35a.visual.WingtipVortex;
import com.example.j35a.visual.WingCondensation;
import com.example.j35a.visual.TouchdownSmoke;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.lwjgl.opengl.GL30;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import com.example.j35a.client.model.ShaderGlazing;
import org.joml.Quaternionf;
import org.joml.Matrix4f;

/** Camera-safe, depth-tested local exhaust and independent world-space vapor trails. */
public final class FlightEffectRenderer {
    private static final int MACH_CELLS = 9;
    private static final ResourceLocation WHITE = J35AMod.id("textures/entity/effect_white.png");
    static final ResourceLocation SOFT = J35AMod.id("textures/entity/effect_soft.png");
    static final ResourceLocation RIBBON = J35AMod.id("textures/entity/effect_ribbon.png");
    static final ResourceLocation SMOKE = J35AMod.id("textures/entity/touchdown.png");
    private static final MultiBufferSource.BufferSource EFFECT_BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(256 * 1024));
    private static Matrix4f worldPose, worldProjection, worldModelView;
    private static Vec3 worldCamera;
    private static net.minecraft.client.renderer.culling.Frustum trailFrustum;
    private static float worldPartial;
    private static RenderTarget worldDepth;
    private static final java.util.ArrayList<J35AEntity> visiblePlanes=new java.util.ArrayList<>();
    private static final java.util.ArrayList<J35AEntity> emitters=new java.util.ArrayList<>();
    private static final java.util.ArrayList<MissilePlumeRenderer.Flame> flames=new java.util.ArrayList<>();
    private static boolean frameReady,depthCaptured;
    private FlightEffectRenderer() { }

    private static EffectWeather weather(net.minecraft.world.level.Level level,float partial) {
        return EffectWeather.of(level.getRainLevel(partial),level.getThunderLevel(partial),
                com.example.j35a.visual.LampFinish.night(level.getSunAngle(partial)));
    }

    /** Opt-in QA: sample the actual visual inputs, without changing simulation state. */
    public static void appendAudit(com.google.gson.JsonObject sample,J35AEntity plane,float partial) {
        RainRenderer.audit(sample,plane,partial);
        HeatHazeRenderer.audit(sample,plane,partial);
        var state=AircraftEffects.state(plane);
        sample.addProperty("fxTime",AircraftEffects.time(plane,partial));
        sample.addProperty("fxBurner",state==null?0:Mth.lerp(partial,state.oldBurner,state.burner));
        sample.addProperty("fxHeat",state==null?0:Mth.lerp(partial,state.oldHeat,state.heat));
        sample.addProperty("fxVapor",state==null?0:Mth.lerp(partial,state.oldVapor,state.vapor));
        sample.addProperty("fxCloud",state==null?0:Mth.lerp(partial,state.oldCloud,state.cloud));
        sample.addProperty("fxTrailCount",state==null?0:state.trail.size());
        var hit = state == null ? null : state.touchdown;
        double now = AircraftEffects.trailTime(partial);
        sample.addProperty("fxTouchdownAge", hit != null && hit.active(now) ? now - hit.tick() : -1);
        if (hit != null && hit.active(now)) {
            long cells = 1;
            for (int side = -1; side <= 1; side += 2) for (int i = 0; i < TouchdownSmoke.PUFFS; i++) {
                var puff = TouchdownSmoke.puff(hit, now, vortexIdentity(state), side, i,
                        AircraftEffects.preset() == AircraftEffects.Preset.FILMING);
                cells = 31 * cells + (puff == null ? 0 : puff.hashCode());
            }
            sample.addProperty("fxTouchdownHash", Long.toUnsignedString(cells, 16));
            sample.addProperty("fxTouchdownZ", hit.z());
        }
        long hash=0xcbf29ce484222325L;
        if(state!=null)for(var point:state.trail) {
            for(double value:new double[]{point.left().x,point.left().y,point.left().z,point.right().x,point.right().y,point.right().z,
                    point.tick(),point.strength(),point.strip()})hash=(hash^Double.doubleToLongBits(value))*0x100000001b3L;
        }
        sample.addProperty("fxTrailHash",Long.toUnsignedString(hash,16));
        // The full geometry audit is deliberately excluded from frame-cost measurements.
        if(!Boolean.getBoolean("j35a.vortexAudit"))return;
        long vortexHash=0xcbf29ce484222325L;
        if(state!=null) {
            var points=visibleTrail(state,AircraftEffects.trailTime(partial),partial);
            long identity=vortexIdentity(state);
            for(int i=0;i<points.length;i++) {
                var frame=trailFrame(points,i);var point=points[i];
                for(int side=0;side<2;side++)for(int strand=0;strand<WingtipVortex.STRANDS;strand++) {
                    var section=WingtipVortex.section(AircraftEffects.trailTime(partial)-point.tick(),point.tick(),identity,
                            side,strand,point.strength(),AircraftEffects.preset()==AircraftEffects.Preset.FILMING);
                    var p=vortexPosition(point,frame,section,side);
                    for(double value:new double[]{p.x,p.y,p.z,section.width(),section.alpha()})
                        vortexHash=(vortexHash^Double.doubleToLongBits(value))*0x100000001b3L;
                }
            }
        }
        sample.addProperty("fxVortexHash",Long.toUnsignedString(vortexHash,16));
        long wingHash=0xcbf29ce484222325L;
        if(state!=null) {
            double cloud=Mth.lerp(partial,state.oldCloud,state.cloud),time=AircraftEffects.time(plane,partial);
            long identity=vortexIdentity(state);
            for(int layer=0;layer<2;layer++)for(int i=0;i<=WingCondensation.SPAN;i++)for(int j=0;j<=WingCondensation.CHORD;j++) {
                var p=WingCondensation.sheet((double)i/WingCondensation.SPAN,(double)j/WingCondensation.CHORD,layer,cloud,time,identity);
                for(double value:new double[]{p.x(),p.y(),p.z(),p.alpha()})wingHash=(wingHash^Double.doubleToLongBits(value))*0x100000001b3L;
            }
            for(int strand=0;strand<2;strand++)for(int i=0;i<=WingCondensation.ROOT_STEPS;i++) {
                var p=WingCondensation.root((double)i/WingCondensation.ROOT_STEPS,strand,cloud,time,identity);
                for(double value:new double[]{p.x(),p.y(),p.z(),p.width(),p.alpha()})wingHash=(wingHash^Double.doubleToLongBits(value))*0x100000001b3L;
            }
        }
        sample.addProperty("fxWingCondensationHash",Long.toUnsignedString(wingHash,16));
    }

    private static void render(J35AEntity plane, PoseStack pose, MultiBufferSource buffers, int light, float partial) {
        var state = AircraftEffects.state(plane);
        if (state == null || AircraftEffects.preset() == AircraftEffects.Preset.OFF) return;
        float burner = Mth.lerp(partial, state.oldBurner, state.burner);
        float heat = Mth.lerp(partial, state.oldHeat, state.heat);
        float cloud = Mth.lerp(partial, state.oldCloud, state.cloud);
        if(heat<=.005f && burner<=.005f && cloud<=.015f) return;
        var air=weather(plane.level(),partial);
        double time = AircraftEffects.time(plane,partial);
        pose.pushPose(); pose.translate(0, plane.modelLift(partial), 0); pose.mulPose(plane.getAttitude(partial));
        Vec3 camera = FlightController.transform(new Quaternionf(plane.getAttitude(partial)).conjugate(),
                Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(plane.getModelOrigin(partial)));
        if (burner > .005f || heat > .005f) {
            float opening=plane.mechanicalPose(partial).nozzle();
            double length = (4.6 + 2.6 * burner) * Math.sqrt(burner);
            int steps = MACH_CELLS * (plane.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 120 * 120 ? 12 : 6);
            for (int side : new int[]{-1, 1}) {
                Vec3 exit = J35AModel.effectAnchor(side > 0 ? "exhaust_port" : "exhaust_starboard", new Vec3(side * .746, 0, -7.41));
                if (heat > .005f) renderHotNozzle(pose.last(), buffers, exit, camera, heat*air.glow(), burner, opening);
                if (burner <= .005f) continue;
                // Soft camera-facing sections have no visible cylindrical shell. The broad
                // plume and contracted bright cells blend additively without hiding the sky.
                Vec3 view = camera.subtract(exit.add(0, 0, -length * .5)).normalize();
                Vec3 across = new Vec3(0, 0, -1).cross(view).normalize();
                if (across.lengthSqr() < .01) across = new Vec3(1, 0, 0);
                var out = buffers.getBuffer(AircraftRenderTypes.flightEffect(RIBBON, true));
                drawPlume(out,pose.last(),exit,across,steps,length,burner,time,side,air.fire());
                var glow = buffers.getBuffer(AircraftRenderTypes.flightEffect(SOFT, true));
                // One nozzle glow, followed by nine peaks matching the ribbon cells.
                for (int cell = 0; cell <= MACH_CELLS; cell++) {
                    double t = cell == 0 ? .004 : (cell - .50) / MACH_CELLS;
                    Vec3 centre = exit.add(0, 0, -t * length), toward = camera.subtract(centre).normalize();
                    Vec3 vertical = across.cross(toward).normalize();
                    double radius = (.43 - .28 * t);
                    float alpha = (float) (air.fire() * burner * (cell == 0 ? .80 : .24 * exhaustFade(t, burner) * Math.abs(view.z)));
                    Vec3 h = across.scale(radius), v = vertical.scale(radius);
                    quad(glow, pose.last(), centre.subtract(h).subtract(v), centre.add(h).subtract(v),
                            centre.add(h).add(v), centre.subtract(h).add(v), 1, .64f, .40f, alpha, LightTexture.FULL_BRIGHT);
                }
            }
        }
        if (cloud > .015f) {
            renderWingCondensation(pose.last(),buffers,camera,Math.min(1,cloud*air.vapour()),time,vortexIdentity(state),light);
        }
        pose.popPose();
    }
    // The far mesh samples every other row of the same nine cells. Adjacent
    // quads share endpoints, and all three layers share one pulse per row.
    private static final int PLUME_ROWS=MACH_CELLS*12;
    private static final double[] CELL=new double[PLUME_ROWS+1], FADE=new double[PLUME_ROWS+1];
    private static final double[] COS=new double[41],SIN=new double[41];
    static {
        for(int i=0;i<=PLUME_ROWS;i++) {
            double t=(double)i/PLUME_ROWS;
            CELL[i]=Math.abs(Math.sin(Math.PI*t*MACH_CELLS));
            FADE[i]=Math.pow(Math.max(0,1-t),1.8);
        }
        for(int i=0;i<=40;i++) {
            double angle=i*Math.PI/20;
            COS[i]=Math.cos(angle); SIN[i]=Math.sin(angle);
        }
    }
    // Render-thread scratch, fully overwritten for each side and every camera.
    private static final double[] BRIGHTNESS=new double[PLUME_ROWS+1];
    private static void drawPlume(VertexConsumer out,PoseStack.Pose pose,Vec3 exit,Vec3 across,
                                  int steps,double length,float power,double time,int side,float gain) {
        int stride=PLUME_ROWS/steps;
        for(int i=0;i<=PLUME_ROWS;i+=stride) {
            double t=(double)i/PLUME_ROWS;
            double pulse=.97+.03*Math.sin(time*.8+t*43+side);
            double reach=com.example.j35a.visual.FlightEffectEnvelope.smooth((power-.65*t)/.35);
            BRIGHTNESS[i]=gain*power*(FADE[i]*reach*Math.min(1,t*25+.50))*pulse;
        }
        for(int layer=0;layer<3;layer++) {
            float red=layer==0?.45f:1f, green=layer==0?.32f:.48f;
            for(int i=0;i<=PLUME_ROWS;i+=stride) {
                double t=(double)i/PLUME_ROWS,cell=CELL[i];
                double radius=(.43-.30*t)*(layer==0?1.25:(layer==1?.70:.32)*(.18+.82*cell));
                float alpha=(float)(BRIGHTNESS[i]*(layer==0?.10:(layer==1?.24:.40)*cell*cell));
                float blue=(float)(layer==0?.96-.62*t:.35-.24*t);
                // Each end closes the preceding quad (+,-), then opens the
                // next one (-,+). Keep the same winding and UVs as before.
                float x0=(float)(exit.x-across.x*radius),x1=(float)(exit.x+across.x*radius);
                float y0=(float)(exit.y-across.y*radius),y1=(float)(exit.y+across.y*radius);
                float z=(float)(exit.z-t*length); // across is perpendicular to local Z
                if(i>0) {
                    flameVertex(out,pose,x1,y1,z,1,red,green,blue,alpha);
                    flameVertex(out,pose,x0,y0,z,0,red,green,blue,alpha);
                }
                if(i<PLUME_ROWS) {
                    flameVertex(out,pose,x0,y0,z,0,red,green,blue,alpha);
                    flameVertex(out,pose,x1,y1,z,1,red,green,blue,alpha);
                }
            }
        }
    }
    private static void flameVertex(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,
                                    float u,float red,float green,float blue,float alpha) {
        out.addVertex(pose,x,y,z).setColor(red,green,blue,Math.max(0,Math.min(1,alpha)))
                .setUv(u,.5f).setLight(LightTexture.FULL_BRIGHT);
    }
    private static double exhaustFade(double t, float power) {
        // On release the remote cells dissolve first; starting AB reverses this progression.
        double reach = com.example.j35a.visual.FlightEffectEnvelope.smooth((power - .65 * t) / .35);
        return Math.pow(Math.max(0, 1 - t), 1.8) * reach;
    }
    /** Recessed AB heat appears before the long plume and cools after the plume has faded. */
    private static void renderHotNozzle(PoseStack.Pose pose, MultiBufferSource buffers, Vec3 exit, Vec3 camera,
                                      float heat, float burner, float opening) {
        double scale = .82 + .24 * Mth.clamp(opening, 0, 1);
        Vec3 view = camera.subtract(exit).normalize();
        // The luminous surface is inside the nozzle, fixed to the aircraft rather than facing the camera.
        if (view.z < 0) {
            var hot = buffers.getBuffer(AircraftRenderTypes.flightEffect(WHITE, true));
            double[] radii = {.07, .22, .35, .42};
            for (int ring = 0; ring < 3; ring++) for (int i = 0; i < 40; i++) {
                int a=i, b=i+1;
                hotNozzleVertex(hot, pose, exit, radii[ring], a, scale, heat, burner);
                hotNozzleVertex(hot, pose, exit, radii[ring + 1], a, scale, heat, burner);
                hotNozzleVertex(hot, pose, exit, radii[ring + 1], b, scale, heat, burner);
                hotNozzleVertex(hot, pose, exit, radii[ring], b, scale, heat, burner);
            }
            for (int i = 0; i < 40; i++) {
                int a=i, b=i+1;
                quad(hot, pose, nozzlePoint(exit, .43 * scale, a, .06), nozzlePoint(exit, .43 * scale, b, .06),
                        nozzlePoint(exit, .42 * scale, b, .28), nozzlePoint(exit, .42 * scale, a, .28),
                        1, .09f + .10f * burner, .015f, heat * .43f, LightTexture.FULL_BRIGHT);
            }
            glow(buffers.getBuffer(AircraftRenderTypes.flightEffect(SOFT, true)), pose,
                    exit.add(0, 0, .12), camera, .34 * scale, 1, .22f, .035f,
                    heat * .22f * (float) Math.min(1, -view.z * 2));
        }
    }
    private static Vec3 nozzlePoint(Vec3 exit, double radius, int angle, double depth) {
        return exit.add(radius * COS[angle], radius * SIN[angle], depth);
    }
    private static void hotNozzleVertex(VertexConsumer out, PoseStack.Pose pose, Vec3 exit, double radius,
                                        int angle, double scale, float heat, float burner) {
        double inward = 1 - (radius - .07) / .35;
        vertex(out, pose, nozzlePoint(exit, radius * scale, angle, .28 + .08 * inward * inward),
                .5f, .5f, 1, (float) (.06 + .28 * inward + .18 * burner), .025f,
                (float) (heat * (.71 + .24 * inward)), LightTexture.FULL_BRIGHT);
    }
    private static void renderWingCondensation(PoseStack.Pose pose, MultiBufferSource buffers, Vec3 camera,
                                               double cloud, double time, long identity, int light) {
        double amount=cloud*(AircraftEffects.preset()==AircraftEffects.Preset.FILMING?1:.70);
        double detail=WingCondensation.detail(camera.length());
        if(detail>.005) {
            int nx=camera.lengthSqr()<90*90?WingCondensation.SPAN:8;
            int nz=camera.lengthSqr()<90*90?WingCondensation.CHORD:6;
            var out=buffers.getBuffer(AircraftRenderTypes.flightEffect(WHITE,false));
            var points=new WingCondensation.Point[(nx+1)*(nz+1)];
            for(int layer=0;layer<2;layer++) {
                for(int i=0;i<=nx;i++)for(int j=0;j<=nz;j++)
                    points[i*(nz+1)+j]=WingCondensation.sheet((double)i/nx,(double)j/nz,layer,amount*detail,time,identity);
                for(int side:new int[]{-1,1})for(int i=0;i<nx;i++)for(int j=0;j<nz;j++) {
                    sheetVertex(out,pose,points[i*(nz+1)+j],side,light);
                    sheetVertex(out,pose,points[(i+1)*(nz+1)+j],side,light);
                    sheetVertex(out,pose,points[(i+1)*(nz+1)+j+1],side,light);
                    sheetVertex(out,pose,points[i*(nz+1)+j+1],side,light);
                }
            }
        }
        var out=buffers.getBuffer(AircraftRenderTypes.flightEffect(RIBBON,false));
        int steps=camera.lengthSqr()<100*100?WingCondensation.ROOT_STEPS:20;
        for(int strand=1;strand>=0;strand--) {
            if(strand==1&&detail<=.005)continue;
            var points=new WingCondensation.Wisp[steps+1];
            for(int i=0;i<=steps;i++)points[i]=WingCondensation.root((double)i/steps,strand,amount*(strand==0?1:detail),time,identity);
            for(int side:new int[]{-1,1}) {
                Vec3 previous=null,previousAcross=null;
                for(int i=0;i<=steps;i++) {
                    var p=points[i];Vec3 centre=new Vec3(side*p.x(),p.y(),p.z());
                    var before=points[Math.max(0,i-1)];var after=points[Math.min(steps,i+1)];
                    Vec3 tangent=new Vec3(side*(after.x()-before.x()),after.y()-before.y(),after.z()-before.z());
                    Vec3 across=tangent.cross(camera.subtract(centre)).normalize();
                    if(across.lengthSqr()<.01)across=new Vec3(1,0,0);
                    if(previousAcross!=null&&across.dot(previousAcross)<0)across=across.scale(-1);
                    across=across.scale(p.width());
                    if(previous!=null) {
                        rootVertex(out,pose,previous.subtract(previousAcross),0,points[i-1].alpha(),light);
                        rootVertex(out,pose,previous.add(previousAcross),1,points[i-1].alpha(),light);
                        rootVertex(out,pose,centre.add(across),1,p.alpha(),light);
                        rootVertex(out,pose,centre.subtract(across),0,p.alpha(),light);
                    }
                    previous=centre;previousAcross=across;
                }
            }
        }
    }
    private static void sheetVertex(VertexConsumer out,PoseStack.Pose pose,WingCondensation.Point p,int side,int light) {
        vertex(out,pose,new Vec3(side*p.x(),p.y(),p.z()),.5f,.5f,.96f,.98f,1,(float)p.alpha(),light);
    }
    private static void rootVertex(VertexConsumer out,PoseStack.Pose pose,Vec3 p,float u,double alpha,int light) {
        vertex(out,pose,p,u,.5f,.96f,.98f,1,(float)alpha,light);
    }
    public static void captureDepth(WorldRenderContext context) {
        AircraftEffects.prepareReplayFrame();
        depthCaptured = false;
        // Recompute for this exact camera, including every Flashback seek.
        RainRenderer.clear();
        boolean overlays=collectOverlays(context);
        frameReady = collectEffects(context) || overlays;
        if (!frameReady) return;
        // Standard vanilla keeps its world depth until the hand pass. Reuse it
        // in place. Composite targets and replay export keep the snapshot path.
        if (!ShaderGlazing.isShaderPackActive() && !Minecraft.useShaderTransparency()
                && !Double.isFinite(com.example.j35a.client.compat.FlashbackGearOverride.frameTick())) return;
        var main = Minecraft.getInstance().getMainRenderTarget();
        int draw = GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        if (worldDepth == null || worldDepth.width != main.width || worldDepth.height != main.height) {
            if (worldDepth != null) worldDepth.destroyBuffers();
            worldDepth = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        }
        // Iris may leave a depth-less composite framebuffer bound here. Its
        // world G-buffers share the main target's depth attachment, so read that
        // attachment explicitly rather than whichever color pass was last used.
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, worldDepth.frameBufferId);
        float scale = com.example.j35a.client.model.FlightEffectShader.worldDepthScale();
        GL30.glBlitFramebuffer(0, 0, Math.round(main.width * scale), Math.round(main.height * scale), 0, 0, main.width, main.height,
                GL30.GL_DEPTH_BUFFER_BIT, GL30.GL_NEAREST);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
        depthCaptured = true;
    }
    public static void captureWorldFrame(WorldRenderContext context) {
        worldPose = null;
        trailFrustum=null;
        if (!frameReady || context.matrixStack() == null) {visiblePlanes.clear();emitters.clear();flames.clear();RainRenderer.clear();return;}
        worldPose = new Matrix4f(context.matrixStack().last().pose());
        worldProjection = new Matrix4f(context.projectionMatrix());
        worldModelView = new Matrix4f(RenderSystem.getModelViewMatrix());
        worldCamera = context.camera().getPosition();
        trailFrustum=context.frustum();
        worldPartial = context.tickCounter().getGameTimeDeltaPartialTick(false);
    }
    private static boolean collectEffects(WorldRenderContext context) {
        emitters.clear();
        if (AircraftEffects.preset()==AircraftEffects.Preset.OFF) return false;
        var frustum=context.frustum();
        var camera=context.camera().getPosition();
        float partial=context.tickCounter().getGameTimeDeltaPartialTick(false);
        double now = AircraftEffects.trailTime(partial);
        boolean trails=MissileTrailRenderer.visible(now,camera,frustum);
        for (var state:AircraftEffects.states()) {
            // A previous curve can still be in shot when the emitter is behind us.
            trails |= !state.trail.isEmpty();
            trails |= state.touchdown != null && state.touchdown.active(now) && smokeInView(state.touchdown, frustum);
            var plane=state.aircraft;
            if (plane==null || plane.isRemoved() || plane.distanceToSqr(camera)>384*384) continue;
            boolean cloud=Math.max(state.oldCloud,state.cloud)>.015f;
            boolean fire=Math.max(state.oldBurner,state.burner)>.005f || Math.max(state.oldHeat,state.heat)>.005f;
            boolean haze=Math.max(state.oldHaze,state.haze)>.012f && plane.distanceToSqr(camera)<84*84;
            if (!cloud && !fire && !haze) continue;
            // Test the full swept volume of both plumes, never the aircraft box.
            // Include both anchors, the recessed glow and soft billboard radii.
            if (!cloud && frustum!=null) {
                Vec3 a=plane.modelToWorld(PLUME_START,partial);
                Vec3 b=plane.modelToWorld(PLUME_END,partial);
                if (!frustum.isVisible(new AABB(a,b).inflate(2.25))) continue;
            }
            emitters.add(plane);
        }
        return trails || !emitters.isEmpty() || RainRenderer.visible();
    }
    private static final Vec3 PLUME_START=new Vec3(0,0,-7), PLUME_END=new Vec3(0,0,-15);
    /** The lights and the panes live inside the aircraft's padded bounds.
     * Never cull trails this way: they can remain in view after the plane has left. */
    private static boolean collectOverlays(WorldRenderContext context) {
        visiblePlanes.clear();
        flames.clear();
        var aircraft=FlightEntities.in(context.world());
        if (aircraft.isEmpty()) return false;
        var camera=context.camera().getPosition();
        var frustum=context.frustum();
        float partial=context.tickCounter().getGameTimeDeltaPartialTick(false);
        boolean glazing=com.example.j35a.client.model.ShaderGlazing.deferredTransparency();
        boolean raining=AircraftEffects.preset()!=AircraftEffects.Preset.OFF && context.world().getRainLevel(partial)>.01f;
        for(var entity:aircraft) {
            if (entity.isRemoved()) continue;
            if (entity instanceof MissileEntity shot && flames.size()<48 && AircraftEffects.preset()!=AircraftEffects.Preset.OFF) {
                var flame=MissilePlumeRenderer.sample(shot,partial,camera,frustum);
                if (flame!=null) flames.add(flame);
                continue;
            }
            if(!(entity instanceof J35AEntity plane))continue;
            double d2=plane.distanceToSqr(camera);
            // A recording can begin with the aircraft already parked, before
            // the first movement sample. Its canopy is still out in the rain.
            if(raining && d2<84*84 && (frustum==null || frustum.isVisible(
                    plane.getBoundingBoxForCulling().move(plane.getPosition(partial).subtract(plane.position())).inflate(4))))
                RainRenderer.collect(plane,partial,camera,AircraftEffects.trailTime(partial));
            if(d2>192*192 || (!glazing && (d2>160*160 || !plane.lights(partial).navigation())))continue;
            // Move the same conservative bounds as the entity renderer to the
            // interpolated location. No previous-camera result survives a seek.
            var offset=plane.getPosition(partial).subtract(plane.position());
            if(frustum!=null && !frustum.isVisible(plane.getBoundingBoxForCulling().move(offset)))continue;
            visiblePlanes.add(plane);
        }
        return !visiblePlanes.isEmpty() || !flames.isEmpty();
    }
    public static void renderAfterWorld() {
        if (worldPose == null) return;
        var pose = new PoseStack(); pose.mulPose(worldPose); worldPose = null;
        Vec3 camera = worldCamera; float partial = worldPartial;
        // Iris has now composited the scene. Use the main target's existing world
        // depth, before Minecraft clears it for the hand. Packs cannot force our
        // alpha to opaque or redirect these quads into an abandoned G-buffer.
        var target = Minecraft.getInstance().getMainRenderTarget();
        if (depthCaptured) target.copyDepthFrom(worldDepth);
        target.bindWrite(false);
        Matrix4f previousProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var previousSorting = RenderSystem.getVertexSorting();
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix(); modelView.set(worldModelView); RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(worldProjection, VertexSorting.DISTANCE_TO_ORIGIN);
        // Refract the background before adding any flame, lamps or glass.
        for (var aircraft : emitters) {
            HeatHazeRenderer.draw(aircraft,partial,camera,pose.last().pose(),worldModelView,
                    worldProjection,target,EFFECT_BUFFERS);
        }
        for (var aircraft : emitters) {
            Vec3 origin = aircraft.getPosition(partial).subtract(camera);
            pose.pushPose(); pose.translate(origin.x, origin.y, origin.z);
            render(aircraft, pose, EFFECT_BUFFERS,
                    net.minecraft.client.renderer.LevelRenderer.getLightColor(aircraft.level(), aircraft.blockPosition()), partial);
            pose.popPose();
        }
        renderTrails(pose, camera, partial, EFFECT_BUFFERS);
        MissileTrailRenderer.draw(pose.last(),camera,AircraftEffects.trailTime(partial),trailFrustum,EFFECT_BUFFERS);
        for (var flame:flames) MissilePlumeRenderer.draw(flame,pose.last(),EFFECT_BUFFERS);
        flames.clear();
        renderTouchdowns(pose.last(), camera, partial, EFFECT_BUFFERS);
        RainRenderer.spray(pose.last(),camera,EFFECT_BUFFERS);
        trailFrustum=null;
        for(var plane:visiblePlanes) {
            if(plane.isRemoved()||plane.distanceToSqr(camera)>160*160)continue;
            renderLights(plane,pose,camera,partial,EFFECT_BUFFERS);
        }
        EFFECT_BUFFERS.endBatch();
        if(com.example.j35a.client.model.ShaderGlazing.deferredTransparency()) {
            for(var plane:visiblePlanes) {
                if(plane.isRemoved())continue;
                Vec3 at=plane.getPosition(partial).subtract(camera);
                pose.pushPose();pose.translate(at.x,at.y,at.z);
                CockpitInstruments.render(plane,pose,EFFECT_BUFFERS,partial);EFFECT_BUFFERS.endBatch();
                J35AModel.renderGlazing(plane,pose,EFFECT_BUFFERS,net.minecraft.client.renderer.LevelRenderer.getLightColor(plane.level(),plane.blockPosition()),partial);
                pose.popPose();
            }
            EFFECT_BUFFERS.endBatch();
        }
        RainRenderer.glazing(pose,camera,partial,EFFECT_BUFFERS);
        visiblePlanes.clear();emitters.clear();RainRenderer.clear();
        modelView.popMatrix(); RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(previousProjection, previousSorting);
    }
    // Unlike aircraft-local effects, a puff can stay in a runway shot after the aircraft exits.
    private static boolean smokeInView(TouchdownSmoke.Burst hit, net.minecraft.client.renderer.culling.Frustum frustum) {
        return frustum == null || frustum.isVisible(new AABB(hit.x()-12, hit.y()-4, hit.z()-12,
                hit.x()+12, hit.y()+6, hit.z()+12));
    }
    private static void renderTouchdowns(PoseStack.Pose pose, Vec3 camera, float partial, MultiBufferSource buffers) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        double now = AircraftEffects.trailTime(partial);
        boolean filming = AircraftEffects.preset() == AircraftEffects.Preset.FILMING;
        for (var state : AircraftEffects.states()) {
            var hit = state.touchdown;
            if (hit == null || !hit.active(now) || !smokeInView(hit, trailFrustum)) continue;
            int light = net.minecraft.client.renderer.LevelRenderer.getLightColor(level,
                    net.minecraft.core.BlockPos.containing(hit.x(), hit.y()+.3, hit.z()));
            float visibility = 1;
            if (level.getRainLevel(partial)>.01f && RainRenderer.exposed(level,new Vec3(hit.x(),hit.y()+.25,hit.z())))
                visibility -= (float)com.example.j35a.visual.FlightEffectEnvelope.smooth(level.getRainLevel(partial));
            if (visibility < .003f) continue;
            long id = vortexIdentity(state);
            var out = buffers.getBuffer(AircraftRenderTypes.flightEffect(SMOKE, false));
            for (int side = -1; side <= 1; side += 2) for (int i = 0; i < TouchdownSmoke.PUFFS; i++) {
                var puff = TouchdownSmoke.puff(hit, now, id, side, i, filming);
                if (puff == null) continue;
                Vec3 p = new Vec3(puff.x(), puff.y(), puff.z()).subtract(camera);
                mist(out,pose,p,puff.y()-hit.y(),puff.width(),puff.height(),puff.angle(),
                        (float)puff.shade(),(float)puff.alpha()*visibility,light);
            }
        }
    }
    static void mist(VertexConsumer out, PoseStack.Pose pose, Vec3 p, double rise, double width,
                     double height, double angle, float luma, float alpha, int light) {
        if (p.lengthSqr() < .01) return;
        Vec3 view = p.normalize();
        Vec3 right = new Vec3(-view.z, 0, view.x).normalize();
        if (right.lengthSqr() < .01) right = new Vec3(1, 0, 0);
        Vec3 up = right.cross(view);
        double c = Math.cos(angle), s = Math.sin(angle);
        // Keep the centre line above the runway, then compress the lower
        // half of the mask to end at zero opacity before it meets the floor.
        // A single full billboard would be sliced off by the depth buffer.
        Vec3 h = right.scale(c*width).add(up.scale(Mth.clamp(s*width, -.55*rise, .55*rise)));
        Vec3 v = up.scale(c).subtract(right.scale(s)).scale(height);
        Vec3 a = p.subtract(h), b = p.add(h);
        Vec3 bottomA = a.subtract(v.scale(Math.min(1, (rise-h.y-.005)/Math.max(1e-6,v.y))));
        Vec3 bottomB = b.subtract(v.scale(Math.min(1, (rise+h.y-.005)/Math.max(1e-6,v.y))));
        smokeHalf(out, pose, bottomA, bottomB, b, a, 0, luma, alpha, light);
        smokeHalf(out, pose, a, b, b.add(v), a.add(v), .5f, luma, alpha, light);
    }
    private static void smokeHalf(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                                  float v, float luma, float alpha, int light) {
        float r=.97f*luma, g=.985f*luma;
        vertex(out,pose,a,0,v,r,g,luma,alpha,light);
        vertex(out,pose,b,1,v,r,g,luma,alpha,light);
        vertex(out,pose,c,1,v+.5f,r,g,luma,alpha,light);
        vertex(out,pose,d,0,v+.5f,r,g,luma,alpha,light);
    }
    private static void renderLights(J35AEntity plane,PoseStack pose,Vec3 camera,float partial,MultiBufferSource buffers) {
        var lamps=plane.lights(partial);if(!lamps.navigation())return;
        var localCamera=FlightController.transform(new Quaternionf(plane.getAttitude(partial)).conjugate(),
                camera.subtract(plane.getModelOrigin(partial)));
        float night=LampFinish.night(plane.level().getSunAngle(partial));
        float visible=LampFinish.visibility(localCamera.length());
        if(visible<=0)return;
        Vec3 origin=plane.getPosition(partial).subtract(camera);
        pose.pushPose();pose.translate(origin.x,origin.y,origin.z);
        pose.translate(0,plane.modelLift(partial),0);pose.mulPose(plane.getAttitude(partial));
        var out=buffers.getBuffer(AircraftRenderTypes.flightEffect(SOFT,true));
        if(lamps.landing())for(int side:new int[]{-1,1}) {
            var p=com.example.j35a.visual.LandingGearPose.leg(true,side,plane.gearProgress(partial))
                    .transformPosition(new org.joml.Vector3f(side*.1f,-1.22f,5.215f));
            Vec3 centre=new Vec3(p.x,p.y,p.z),toward=localCamera.subtract(centre).normalize();
            float facing=LampFinish.headOn(toward.z)*visible;
            double distance=Math.min(50,localCamera.distanceTo(centre));
            glow(out,pose.last(),centre,localCamera,.086+.003*distance,
                    1,.945f,.82f,(.13f+.34f*night)*facing);
            glow(out,pose.last(),centre,localCamera,.24+.009*distance,
                    1,.879f,.70f,.165f*night*facing);
        }
        for(int side:new int[]{-1,1}) {
            // The authored anchor is just above the dome. Centre the glare
            // inside its silhouette, then bias along the viewing ray only.
            Vec3 centre=J35AModel.effectAnchor(side>0?"nav_port":"nav_starboard",
                    new Vec3(side*5.94,.082,-3.43)).add(0,-.018,0);
            Vec3 toward=localCamera.subtract(centre).normalize();
            float facing=LampFinish.aboveWing(toward.y)*visible;
            double distance=Math.min(50,localCamera.distanceTo(centre));
            centre=centre.add(toward.scale(.023));
            float red=side>0?1:.06f,green=side>0?.055f:1,blue=side>0?.043f:.34f;
            float reach=(float)Math.min(1,distance/14);
            glow(out,pose.last(),centre,localCamera,.060+.0045*distance,
                    red,green,blue,(.085f+(.38f+.30f*reach)*night)*facing);
            glow(out,pose.last(),centre,localCamera,.168+.006*distance,
                    red,green,blue,(.145f+.06f*reach)*night*facing);
        }
        pose.popPose();
        if(lamps.landing())PavementLight.draw(plane,pose.last(),camera,partial,night,buffers);
    }
    /** Soft glare in the depth-tested effect pass. */
    private static void glow(VertexConsumer out,PoseStack.Pose pose,Vec3 centre,Vec3 camera,double radius,
                             float r,float g,float b,float alpha) {
        if(alpha<.005f)return;
        Vec3 view=camera.subtract(centre).normalize(),h=view.cross(new Vec3(0,1,0)).normalize();
        if(h.lengthSqr()<.01)h=new Vec3(1,0,0);
        Vec3 v=h.cross(view).normalize().scale(radius);h=h.scale(radius);
        quad(out,pose,centre.subtract(h).subtract(v),centre.add(h).subtract(v),centre.add(h).add(v),centre.subtract(h).add(v),
                r,g,b,alpha,LightTexture.FULL_BRIGHT);
    }
    // Test short pieces of the historical path, not just the aircraft. Adjacent
    // ranges overlap at the shared endpoint, so even an edge crossing the
    // frustum with both tips outside survives. Build tangents from the full path.
    private static boolean inView(AircraftEffects.TrailPoint[] points,int first,int last) {
        if (trailFrustum==null) return true;
        Vec3 p=points[first].left();
        double x0=p.x,x1=p.x,y0=p.y,y1=p.y,z0=p.z,z1=p.z;
        for(int i=first;i<=last;i++) {
            var l=points[i].left();var r=points[i].right();
            x0=Math.min(x0,Math.min(l.x,r.x));x1=Math.max(x1,Math.max(l.x,r.x));
            y0=Math.min(y0,Math.min(l.y,r.y));y1=Math.max(y1,Math.max(l.y,r.y));
            z0=Math.min(z0,Math.min(l.z,r.z));z1=Math.max(z1,Math.max(l.z,r.z));
        }
        return trailFrustum.isVisible(new AABB(x0,y0,z0,x1,y1,z1).inflate(WingtipVortex.BOUNDS_PADDING));
    }
    private static void renderTrails(PoseStack pose, Vec3 camera, float partial, MultiBufferSource buffers) {
        double now = AircraftEffects.trailTime(partial);
        var world=Minecraft.getInstance().level;
        if(world==null)return;
        float gain=weather(world,partial).trail();
        boolean filming=AircraftEffects.preset()==AircraftEffects.Preset.FILMING;
        for (var state : AircraftEffects.states()) {
            if (state.trail.isEmpty()) continue;
            var points=visibleTrail(state,now,partial);
            if(points.length<2)continue;
            var out = buffers.getBuffer(AircraftRenderTypes.flightEffect(RIBBON, false));
            long identity=vortexIdentity(state);
            int light=state.aircraft==null?LightTexture.FULL_BRIGHT:
                    net.minecraft.client.renderer.LevelRenderer.getLightColor(state.aircraft.level(),state.aircraft.blockPosition());
            var frames=new WingtipVortex.Frame[points.length];
            boolean visible=false;
            for(int first=0;first<points.length-1;first+=16) {
                int last=Math.min(first+16,points.length-1);
                if (!inView(points,first,last)) continue;
                visible=true;
                for(int i=first;i<=last;i++)if(frames[i]==null)frames[i]=trailFrame(points,i);
            }
            if (!visible) continue;
            // Only the span offset changes sign across the aircraft. Reuse the
            // expensive time-dependent terms, but not distance or camera facing.
            var sections=new WingtipVortex.Section[WingtipVortex.STRANDS*points.length];
            for(int side=0;side<2;side++)for(int strand=0;strand<WingtipVortex.STRANDS;strand++) {
                Vec3 previous=null,previousAcross=null;float previousAlpha=0;int strip=0;
                for(int i=0;i<points.length;i++) {
                    if(frames[i]==null){previous=null;continue;}
                    var point=points[i];double distance=(side==0?point.left():point.right()).distanceTo(camera);
                    double detail=WingtipVortex.detail(strand,distance);
                    if(distance>384||detail<.001){previous=null;continue;}
                    int index=strand*points.length+i;
                    var section=sections[index];
                    if(section==null)sections[index]=section=WingtipVortex.section(now-point.tick(),point.tick(),identity,0,strand,point.strength(),filming);
                    float alpha=(float)(section.alpha()*detail*gain);
                    Vec3 p=vortexPosition(point,frames[i],section,side,side==0?section.span():-section.span()).subtract(camera);
                    Vec3 across=ribbonAcross(frames[i],p).scale(section.width());
                    if(previous!=null&&strip==point.strip()&&Math.max(alpha,previousAlpha)>.001&&p.distanceToSqr(previous)>1e-8) {
                        Vec3 endAcross=previousAcross.dot(across)<0?across.scale(-1):across;
                        vertex(out,pose.last(),previous.subtract(previousAcross),0,.5f,1,1,1,previousAlpha,light);
                        vertex(out,pose.last(),previous.add(previousAcross),1,.5f,1,1,1,previousAlpha,light);
                        vertex(out,pose.last(),p.add(endAcross),1,.5f,1,1,1,alpha,light);
                        vertex(out,pose.last(),p.subtract(endAcross),0,.5f,1,1,1,alpha,light);
                    }
                    previous=p;previousAcross=across;previousAlpha=alpha;strip=point.strip();
                }
            }
        }
    }
    private static long vortexIdentity(AircraftEffects.State state) {
        return state.aircraft==null?0:state.aircraft.getUUID().getMostSignificantBits()^state.aircraft.getUUID().getLeastSignificantBits();
    }
    private static AircraftEffects.TrailPoint[] visibleTrail(AircraftEffects.State state,double now,float partial) {
        var points=new java.util.ArrayList<AircraftEffects.TrailPoint>(state.trail.size()+1);
        for(var point:state.trail)if(point.tick()<=now)points.add(point);
        if(!state.replay&&state.emitting&&state.aircraft!=null&&!state.aircraft.isRemoved()&&!points.isEmpty()) {
            var previous=points.getLast();var plane=state.aircraft;
            Vec3 l=plane.modelToWorld(J35AModel.effectAnchor("wingtip_port",new Vec3(6.02,.025,-3.60)),partial);
            Vec3 r=plane.modelToWorld(J35AModel.effectAnchor("wingtip_starboard",new Vec3(-6.02,.025,-3.60)),partial);
            if(previous.strip()==state.strip&&now>previous.tick()&&l.distanceToSqr(previous.left())<16&&r.distanceToSqr(previous.right())<16)
                points.add(new AircraftEffects.TrailPoint(l,r,now,Mth.lerp(partial,state.oldVapor,state.vapor),state.strip));
        }
        return points.toArray(AircraftEffects.TrailPoint[]::new);
    }
    private static WingtipVortex.Frame trailFrame(AircraftEffects.TrailPoint[] points,int i) {
        var point=points[i];var before=i>0&&points[i-1].strip()==point.strip()?points[i-1]:point;
        var after=i+1<points.length&&points[i+1].strip()==point.strip()?points[i+1]:point;
        Vec3 span=point.left().subtract(point.right());
        Vec3 forward=after.left().subtract(before.left()).add(after.right().subtract(before.right()));
        return WingtipVortex.frame(span.x,span.y,span.z,forward.x,forward.y,forward.z);
    }
    private static Vec3 vortexPosition(AircraftEffects.TrailPoint point,WingtipVortex.Frame frame,WingtipVortex.Section section,int side) {
        return vortexPosition(point,frame,section,side,section.span());
    }
    private static Vec3 vortexPosition(AircraftEffects.TrailPoint point,WingtipVortex.Frame frame,WingtipVortex.Section section,int side,double span) {
        return (side==0?point.left():point.right()).add(frame.sx()*span+frame.ux()*section.up(),
                frame.sy()*span+frame.uy()*section.up(),frame.sz()*span+frame.uz()*section.up());
    }
    private static Vec3 ribbonAcross(WingtipVortex.Frame frame,Vec3 relative) {
        Vec3 across=new Vec3(frame.tx(),frame.ty(),frame.tz()).cross(relative.scale(-1)).normalize();
        return across.lengthSqr()<.01?new Vec3(frame.sx(),frame.sy(),frame.sz()):across;
    }
    static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 p, float u, float v,
                               float r, float g, float b, float alpha, int light) {
        out.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(r, g, b, Math.max(0, Math.min(1, alpha)))
                .setUv(u, v).setLight(light);
    }
    static void quad(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             float r, float g, float blue, float alpha, int light) {
        vertex(out, pose, a, 0, 0, r, g, blue, alpha, light); vertex(out, pose, b, 1, 0, r, g, blue, alpha, light);
        vertex(out, pose, c, 1, 1, r, g, blue, alpha, light); vertex(out, pose, d, 0, 1, r, g, blue, alpha, light);
    }
}
