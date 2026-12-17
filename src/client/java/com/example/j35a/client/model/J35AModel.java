package com.example.j35a.client.model;

import com.example.j35a.J35AMod;
import com.example.j35a.client.compat.FlashbackGearOverride;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.client.renderer.WeaponBayRenderer;
import com.example.j35a.visual.CanopyFinish;
import com.example.j35a.visual.GlazingMesh;
import com.example.j35a.visual.DistantGlazing;
import com.example.j35a.visual.AircraftMechanics;
import org.joml.Matrix4f;
import com.example.j35a.visual.LampFinish;
import com.example.j35a.visual.LandingGearPose;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Small OBJ reader for our triangulated source asset, preserving per-corner smooth normals and materials. */
public final class J35AModel {
    private final com.example.j35a.client.renderer.PlayerPilotRenderer playerRenderer;
    public J35AModel(com.example.j35a.client.renderer.PlayerPilotRenderer playerRenderer) { this.playerRenderer=playerRenderer; }
    private record Vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz) { }
    private record Key(String group, String material) { }
    private record Part(Key key, ResourceLocation texture, float[] vertices, float[] tangents,
                        com.example.j35a.visual.NozzlePoseCache nozzle, GlazingMesh glazing, GlazingMesh distant, int[] paneColors) { }
    private enum Assembly { CONTROLS, STRUTS, WHEELS }
    private record PoseLists(List<Part> moving,List<Part> centered) {
        PoseLists replace(Map<Part,Part> replacements) {
            return new PoseLists(applyBatches(moving,replacements),applyBatches(centered,replacements));
        }
    }
    private record DrawLists(PoseLists animated,PoseLists settled,PoseLists parked,List<Part> glazing) {
        List<Part> select(boolean centered,boolean struts,boolean wheels) {
            PoseLists lists=!struts?animated:wheels?parked:settled;
            return centered?lists.centered:lists.moving;
        }
    }
    private static volatile DrawLists parts;
    private static Map<String, float[]> bayHinges = Map.of();
    private static Map<String, float[]> controlHinges = Map.of();
    private static Map<String, net.minecraft.world.phys.Vec3> effectAnchors = Map.of();
    public static net.minecraft.world.phys.Vec3 effectAnchor(String name, net.minecraft.world.phys.Vec3 fallback) {
        return effectAnchors.getOrDefault(name, fallback);
    }
    public static void registerReload() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            public ResourceLocation getFabricId() { return J35AMod.id("airframe"); }
            public void onResourceManagerReload(ResourceManager manager) { parts = null; AircraftBulkVertices.reset(); AircraftGpuMeshes.reset(); }
        });
    }
    private static DrawLists load(ResourceManager resources) {
        List<float[]> positions = new ArrayList<>(), uvs = new ArrayList<>(), normals = new ArrayList<>();
        Map<Key, List<Vertex>> groups = new LinkedHashMap<>();
        String group = "airframe", material = "skin";
        try (var reader = new BufferedReader(new InputStreamReader(resources.getResourceOrThrow(
                J35AMod.id("models/entity/j35a_airframe.obj")).open(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] word = line.trim().split("\\s+");
                switch (word[0]) {
                    case "v" -> positions.add(new float[]{Float.parseFloat(word[1]), Float.parseFloat(word[2]), Float.parseFloat(word[3])});
                    case "vt" -> uvs.add(new float[]{Float.parseFloat(word[1]), 1 - Float.parseFloat(word[2])});
                    case "vn" -> normals.add(new float[]{Float.parseFloat(word[1]), Float.parseFloat(word[2]), Float.parseFloat(word[3])});
                    case "g" -> group = word[1];
                    case "usemtl" -> material = word[1];
                    case "f" -> {
                        List<Vertex> target = groups.computeIfAbsent(new Key(group, material), k -> new ArrayList<>());
                        if (word.length != 4) throw new IllegalArgumentException("Export must be triangulated");
                        for (int i : new int[]{1, 2, 3}) {
                            String[] index = word[i].split("/");
                            float[] v = positions.get(Integer.parseInt(index[0]) - 1);
                            float[] uv = uvs.get(Integer.parseInt(index[1]) - 1);
                            float[] n = normals.get(Integer.parseInt(index[2]) - 1);
                            target.add(new Vertex(v[0], v[1], v[2], uv[0], uv[1], n[0], n[1], n[2]));
                        }
                    }
                }
            }
            List<Part> result = new ArrayList<>();
            Map<String, float[]> hinges = new HashMap<>();
            Map<String, float[]> controls = new HashMap<>();
            Map<String, net.minecraft.world.phys.Vec3> anchors = new HashMap<>();
            float[] nozzleShape=new float[3];
            try (var metadata = new InputStreamReader(resources.getResourceOrThrow(
                    J35AMod.id("models/entity/j35a_airframe.json")).open(), StandardCharsets.UTF_8)) {
                var data = JsonParser.parseReader(metadata).getAsJsonObject();
                if(data.has("nozzle_morph")) {
                    var shape=data.getAsJsonObject("nozzle_morph");nozzleShape[0]=shape.get("center_x").getAsFloat();
                    nozzleShape[1]=shape.get("root_z").getAsFloat();nozzleShape[2]=shape.get("tip_z").getAsFloat();
                }
                if (data.has("effect_anchors")) data.getAsJsonObject("effect_anchors").entrySet().forEach(entry -> {
                    var v = entry.getValue().getAsJsonArray();
                    if (v.size() != 3) throw new IllegalArgumentException("Invalid effect anchor");
                    double x=v.get(0).getAsDouble(), y=v.get(1).getAsDouble(), z=v.get(2).getAsDouble();
                    if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z))
                        throw new IllegalArgumentException("Non-finite effect anchor");
                    anchors.put(entry.getKey(), new net.minecraft.world.phys.Vec3(x,y,z));
                });
                if (data.has("bay_hinges")) data.getAsJsonObject("bay_hinges").entrySet().forEach(entry -> {
                    var values = entry.getValue().getAsJsonArray();
                    if (values.size() != 7) throw new IllegalArgumentException("Invalid wheel-well hinge");
                    float[] hinge = new float[7];
                    for (int i = 0; i < 7; i++) hinge[i] = values.get(i).getAsFloat();
                    hinges.put(entry.getKey(), hinge);
                });
                if (data.has("control_hinges")) data.getAsJsonObject("control_hinges").entrySet().forEach(entry -> {
                    var values = entry.getValue().getAsJsonArray();
                    if (values.size() != 7) throw new IllegalArgumentException("Invalid control-surface hinge");
                    float[] hinge = new float[7];
                    for (int i = 0; i < 7; i++) {
                        hinge[i] = values.get(i).getAsFloat();
                        if (!Float.isFinite(hinge[i])) throw new IllegalArgumentException("Non-finite control hinge");
                    }
                    float axisLength = hinge[3]*hinge[3] + hinge[4]*hinge[4] + hinge[5]*hinge[5];
                    if (Math.abs(axisLength - 1) > .001f) throw new IllegalArgumentException("Control hinge axis must be normalized");
                    controls.put(entry.getKey(), hinge);
                });
            }
            bayHinges = Map.copyOf(hinges);
            controlHinges = Map.copyOf(controls);
            effectAnchors = Map.copyOf(anchors);
            groups.forEach((key, vertices) -> {
                float[] data=new float[vertices.size()*8];int i=0;
                for (Vertex v:vertices) { data[i++]=v.x;data[i++]=v.y;data[i++]=v.z;data[i++]=v.u;data[i++]=v.v;data[i++]=v.nx;data[i++]=v.ny;data[i++]=v.nz; }
                float[] tangents=com.example.j35a.visual.MeshTangents.build(data);
                var nozzle=key.group.startsWith("engine_nozzle_")?new com.example.j35a.visual.NozzlePoseCache(data,tangents,
                        (key.group.endsWith("starboard")?-1:1)*nozzleShape[0],nozzleShape[1],nozzleShape[2]):null;
                var glazing=key.material.contains("glass")?new GlazingMesh(data):null;
                boolean pane=key.material.equals("glass")&&CanopyFinish.movesWithLid(key.group);
                // White is a neutral multiplier. Only these panes get their tint
                // from the view; the HUD and other windows keep their own maps.
                String texture=pane?"effect_white":key.material;
                result.add(new Part(key,J35AMod.id("textures/entity/"+texture+".png"),data,tangents,nozzle,
                        glazing,pane?DistantGlazing.build(glazing):glazing,pane?new int[glazing.vertices.length/8]:null));
            });
            // Opaque parts first; the canopy must blend over the already rendered cockpit.
            result.sort(Comparator.comparingInt(p -> p.key.material.equals("glass") ? 2 : p.key.material.startsWith("fire") ? 1 : 0));
            var textures = Minecraft.getInstance().getTextureManager();
            for (Part part : result) {
                if (!(textures.getTexture(part.texture) instanceof AircraftTexture))
                    textures.register(part.texture, new AircraftTexture(part.texture));
            }
            for(String extra:List.of("landing_light_off","red_off","green_off","bay_equipment")) {
                var texture=J35AMod.id("textures/entity/"+extra+".png");
                if(!(textures.getTexture(texture) instanceof AircraftTexture))textures.register(texture,new AircraftTexture(texture));
            }
            System.out.println("J35A model loaded: " + result.size() + " material batches, " + positions.size() / 3 + " triangles");
            var full=List.copyOf(result);
            var animated=new PoseLists(full,applyBatches(full,batches(full,Assembly.CONTROLS)));
            var settled=animated.replace(batches(full,Assembly.STRUTS));
            var parked=settled.replace(batches(full,Assembly.WHEELS));
            return new DrawLists(animated,settled,parked,full.stream().filter(p->p.glazing!=null).toList());
        } catch (Exception ex) { throw new IllegalStateException("Cannot read original J-35A airframe", ex); }
    }
    /**
     * Build each repeated opaque material once in model space at its rest pose.
     * Colour and shadow passes share the same buffers. A moving assembly reverts
     * independently to its original animated parts, including during replay seeks.
     */
    private static Map<Part,Part> batches(List<Part> full,Assembly assembly) {
        var groups=new LinkedHashMap<String,List<Part>>();
        for(Part part:full) {
            String group=part.key.group,mat=part.key.material;
            if(part.glazing!=null || part.nozzle!=null || mat.endsWith("light") || mat.equals("display")
                    || mat.equals("hud") || mat.equals("red") || mat.equals("green") || mat.startsWith("fire"))continue;
            boolean member=switch(assembly) {
                case CONTROLS -> controlHinges.containsKey(group);
                case STRUTS -> bayHinges.containsKey(group) || (group.startsWith("gear_") && !group.startsWith("gear_wheel_"));
                case WHEELS -> group.startsWith("gear_wheel_");
            };
            if(member)groups.computeIfAbsent(mat,k->new ArrayList<>()).add(part);
        }
        var replacements=new IdentityHashMap<Part,Part>();
        var position=new Vector3f();var normal=new Vector3f();
        for(var same:groups.values()) {
            if(same.size()<2)continue;
            float[] vertices=new float[same.stream().mapToInt(p->p.vertices.length).sum()];
            int end=0;
            for(Part p:same) {
                System.arraycopy(p.vertices,0,vertices,end,p.vertices.length);
                if(assembly!=Assembly.CONTROLS) {
                    String group=p.key.group;
                    Matrix4f matrix;
                    if(bayHinges.containsKey(group)) {
                        float[] h=bayHinges.get(group);
                        matrix=new Matrix4f().translation(h[0],h[1],h[2])
                                .rotate(new Quaternionf().rotationAxis(h[6]*LandingGearPose.doorOpen(1),h[3],h[4],h[5]))
                                .translate(-h[0],-h[1],-h[2]);
                    } else matrix=LandingGearPose.part(group,1,0,AircraftMechanics.REST_COMPRESSION,0);
                    for(int i=end;i<end+p.vertices.length;i+=8) {
                        matrix.transformPosition(position.set(vertices[i],vertices[i+1],vertices[i+2]));
                        matrix.transformDirection(normal.set(vertices[i+5],vertices[i+6],vertices[i+7]));
                        vertices[i]=position.x;vertices[i+1]=position.y;vertices[i+2]=position.z;
                        vertices[i+5]=normal.x;vertices[i+6]=normal.y;vertices[i+7]=normal.z;
                    }
                }
                end+=p.vertices.length;
                replacements.put(p,null);
            }
            Part first=same.getFirst();
            replacements.put(first,new Part(new Key("rest_"+assembly.name(),first.key.material),
                    first.texture,vertices,com.example.j35a.visual.MeshTangents.build(vertices),null,null,null,null));
        }
        return replacements;
    }
    private static List<Part> applyBatches(List<Part> full,Map<Part,Part> replacements) {
        var result=new ArrayList<Part>();
        for(Part part:full) {
            Part next=replacements.getOrDefault(part,part);
            if(next!=null)result.add(next);
        }
        return List.copyOf(result);
    }

    private static boolean smallPanes(Vector3f local) {
        var projection=com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix();
        return DistantGlazing.use(local,projection.m11(),projection.m23(),
                Minecraft.getInstance().getMainRenderTarget().height);
    }

    // Flashback moves a spectator, so the passenger check alone leaves the camera
    // inside the avatar's head. Resolve this per aircraft and per pass, even on a seek.
    private static float finish(String material) {
        return switch(material) {
            case "skin","skin_side","skin_plain","skin_belly","fin","fin_inner","fin_reverse",
                 "gear_paint","bay_nose_skin","bay_main_skin" -> .34f;
            case "radome" -> .19f;
            case "petal","exhaust" -> .78f;
            case "metal","wheel_metal" -> .93f;
            default -> 0;
        };
    }

    private static boolean pilotView(J35AEntity plane, Vector3f localEye) {
        if (Double.isFinite(FlashbackGearOverride.frameTick())) {
            return J35AEntity.PILOT_EYE.distanceToSqr(localEye.x, localEye.y, localEye.z) <= .20 * .20;
        }
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        return camera.getEntity() != null && camera.getEntity().getVehicle() == plane && !camera.isDetached();
    }
    public void render(J35AEntity plane, PoseStack pose, MultiBufferSource buffers, int light, float partial) {
        if (parts == null) parts = load(Minecraft.getInstance().getResourceManager());
        long audit=AircraftRenderAudit.start();int query=AircraftRenderAudit.beginModel();
        pose.pushPose(); pose.translate(0, plane.modelLift(partial), 0); pose.mulPose(plane.getAttitude(partial));
        var mechanical=plane.mechanicalPose(partial);
        // Only omit sealed internal hardware after the doors have fully closed.
        // Every intermediate opening retains the original complete linkage.
        boolean sealedGear=plane.gearProgress(partial)==0
                && !(Boolean.getBoolean("j35a.preview")&&Boolean.getBoolean("j35a.renderEnclosedGear"));
        var lamps=plane.lights(partial);
        var cameraDelta=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(plane.getModelOrigin(partial));
        var cameraLocal=new Quaternionf(plane.getAttitude(partial)).conjugate().transform(new Vector3f(
                (float)cameraDelta.x,(float)cameraDelta.y,(float)cameraDelta.z));
        boolean pilotCamera=pilotView(plane,cameraLocal);
        float seated=com.example.j35a.visual.CabinSequence.at(plane.cabinPhase(),partial).seated();
        var playerPilot=com.example.j35a.client.renderer.PlayerPilotRenderer.appearance(plane);
        var cockpit=new com.example.j35a.visual.CockpitPose(plane.cockpitAxes(partial),plane.cockpitPower(partial),
                playerPilot==null && plane.hasVisualPilot());
        float night=LampFinish.night(plane.level().getSunAngle(partial));
        // The sky light already follows sunset. A fixed fill floor avoids rounding
        // a second time-of-day ramp to discrete block-light levels on the skin.
        int pilotLight=LightTexture.pack(Math.max(LightTexture.block(light),pilotCamera?4:8),
                LightTexture.sky(light));
        boolean playerDrawn=false;
        // Stable for the duration of this draw, including an Iris shadow pass.
        boolean iris=ShaderGlazing.isShaderPackActive(), deferred=ShaderGlazing.deferredTransparency();
        AircraftGpuMeshes.beginScope();
        try {
        boolean distant=smallPanes(cameraLocal);
        boolean batchable=!pilotCamera && cameraLocal.lengthSquared()>=26*26
                && !(buffers instanceof net.minecraft.client.renderer.OutlineBufferSource)
                && (!iris || ShaderGlazing.indexedVerticesSafe);
        boolean centered=batchable && plane.rudderSurface(partial)==0 && plane.aileronSurface(partial)==0
                && plane.elevatorSurface(partial)==0;
        boolean struts=batchable && mechanical.strutsAtRest(plane.gearProgress(partial));
        boolean wheels=struts && mechanical.wheelsAtRestAngle();
        if(centered)AircraftRenderAudit.count("centered_batches",1);
        if(struts)AircraftRenderAudit.count("strut_batches",1);
        if(wheels)AircraftRenderAudit.count("wheel_batches",1);
        for (Part part : parts.select(centered,struts,wheels)) {
            String group = part.key.group, mat = part.key.material;
            if(!playerDrawn&&mat.equals("glass")) {
                AircraftGpuMeshes.boundary();
                if(playerPilot!=null && (!pilotCamera||seated>=1))playerRenderer.render(playerPilot,cockpit,plane.pilotLook(partial),pilotCamera,pose,buffers,pilotLight,seated,com.example.j35a.client.AircraftEffects.time(plane,partial));
                playerDrawn=true;
            }
            if(deferred&&mat.contains("glass"))continue;
            // Legacy crossed sheets remain in the source asset; dynamic exhaust replaces them.
            if (group.startsWith("afterburner")) continue;
            // Only the outer paint is exposed with the weapons bay shut.
            if (mat.equals("bay_door") && plane.bayAngle(partial) <= 0) continue;
            if (sealedGear&&(group.startsWith("gear_")||group.equals("wheelwell"))) continue;
            // Bay liners have an underside opening; an upper/cockpit camera
            // cannot see into that opening. Do not expose their internal side walls.
            if (group.equals("wheelwell") && cameraLocal.y>.59f) continue;
            if (pilotCamera && (group.equals("pilot") || CanopyFinish.movesWithLid(group) && mat.equals("glass"))) continue;
            if (group.startsWith("pilot") && (playerPilot!=null||!plane.hasVisualPilot())) continue;
            // Solid vanilla hands enclose the shaft ends. The original sculpted
            // grips and switches poke out through the sleeves at some poses.
            // Keep the moving shafts and retain complete controls when unoccupied.
            if (seated>.94f && playerPilot!=null && !playerPilot.invisible()
                    && (group.equals("cockpit_throttle") || group.equals("cockpit_stick"))
                    && (mat.equals("dark") || mat.equals("edge"))) continue;
            if (group.equals("harness_worn") && (seated<.98f||playerPilot==null||playerPilot.invisible())) continue;
            if (group.equals("harness_stowed") && seated>=.98f && plane.hasVisualPilot()) continue;
            pose.pushPose(); animate(group, plane, pose, partial,mechanical);
            var cockpitTransform=cockpit.transform(group);
            if(cockpitTransform!=null)pose.mulPose(cockpitTransform);
            com.example.j35a.visual.NozzlePoseCache.Pose nozzle=null;
            if(part.nozzle!=null) {
                long start=AircraftRenderAudit.start(),old=part.nozzle.updates();
                nozzle=part.nozzle.at(mechanical.nozzle());
                AircraftRenderAudit.time("nozzle_deform",start);AircraftRenderAudit.count("nozzle_updates",part.nozzle.updates()-old);
            }
            float[] vertices=nozzle==null?part.vertices:nozzle.vertices;
            float[] tangents=nozzle==null?part.tangents:nozzle.tangents;
            long revision=nozzle==null?-1:nozzle.revision;
            boolean lampOff = mat.equals("landing_light")&&!lamps.landing()
                    || (mat.equals("red")||mat.equals("green"))&&!lamps.navigation();
            var texture=lampOff?J35AMod.id("textures/entity/"+mat+"_off.png"):part.texture;
            // The physical screen surround is matte. CockpitInstruments lights its pixels separately.
            boolean emissive = !lampOff&&(mat.startsWith("fire") || mat.endsWith("light") || mat.equals("hud") || mat.equals("red") || mat.equals("green"));
            RenderType type = mat.equals("display") ? RenderType.entityCutoutNoCull(texture)
                    : emissive ? RenderType.entityTranslucentEmissive(texture)
                    : mat.equals("glass") ? AircraftRenderTypes.glass(texture)
                    : mat.endsWith("glass") ? RenderType.entityTranslucent(texture)
                    : group.equals("wheelwell")?AircraftRenderTypes.interior(texture):AircraftRenderTypes.opaque(texture);
            var entry = pose.last(); int packedLight = emissive ? LightTexture.FULL_BRIGHT : light;
            // Curved opaque skin uses native triangles to retain Iris normals.
            // Transparent glass/HUD layers keep vanilla's quad depth sorting.
            boolean quads = type.mode() == com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS;
            if (!quads && !mat.contains("glass") && !emissive
                    && !(buffers instanceof net.minecraft.client.renderer.OutlineBufferSource)
                    && AircraftGpuMeshes.draw(type,entry,vertices,tangents,packedLight,revision,finish(mat),iris)) {
                pose.popPose();continue;
            }
            AircraftGpuMeshes.boundary();
            VertexConsumer out = buffers.getBuffer(type);
            if(AircraftRenderAudit.enabled)AircraftRenderAudit.count("cpu_vertices_"+mat,vertices.length/8);
            if(quads&&part.glazing!=null) {
                long glassStart=AircraftRenderAudit.start();
                submitGlass(part,plane,out,entry,cameraLocal,packedLight,partial,false,distant);
                AircraftRenderAudit.time("glass_native_submit",glassStart);
                pose.popPose();continue;
            }
            if (!quads && AircraftBulkVertices.draw(out,entry,vertices,tangents,packedLight)) {
                pose.popPose();continue;
            }
            int tint = emissive && (mat.equals("red") || mat.equals("green")) && ShaderGlazing.isShaderPackActive()
                    ? LampFinish.navTint(mat.equals("red"), night)
                    : 0xffffffff;
            for (int i = 0; i < vertices.length; i += 24) {
                for (int corner = 0; corner < (quads ? 4 : 3); corner++) {
                    int v=i+Math.min(corner,2)*8;float[] data=vertices;
                    out.addVertex(entry,data[v],data[v+1],data[v+2]).setColor(tint)
                            .setUv(data[v+3],data[v+4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight)
                            .setNormal(entry,data[v+5],data[v+6],data[v+7]);
                }
            }
            pose.popPose();
        }
        AircraftGpuMeshes.boundary();
        if(!playerDrawn&&playerPilot!=null && (!pilotCamera||seated>=1))playerRenderer.render(playerPilot,cockpit,plane.pilotLook(partial),pilotCamera,pose,buffers,pilotLight,seated,com.example.j35a.client.AircraftEffects.time(plane,partial));
        } finally { AircraftGpuMeshes.endScope(); }
        pose.popPose();
        AircraftRenderAudit.endModel(query,audit);
    }
    private static void submitGlass(Part part,J35AEntity plane,VertexConsumer out,PoseStack.Pose entry,
                                    Vector3f local,int light,float partial,boolean deferred,boolean distant) {
        var mesh=distant?part.distant:part.glazing;
        if(mesh!=part.glazing)AircraftRenderAudit.count("small_panes",1);
        if(part.paneColors!=null) {
            CanopyFinish.shade(mesh,part.paneColors,local,plane.getAttitude(partial),plane.canopyProgress(partial),
                    plane.level().getSunAngle(partial),plane.level().getRainLevel(partial));
        }
        if(AircraftBulkVertices.glazing(out,entry,mesh,deferred?local:null,light,part.paneColors))return;
        // Vanilla, outlines and unknown vertex writers use the same corner
        // colours and the same quad ordering as the Sodium upload.
        float[] v=mesh.vertices;
        for(int index:mesh.quads) {
            int n=index*8;
            int color=part.paneColors!=null?part.paneColors[index]:deferred
                    ?0xffffff|(GlazingMesh.alpha(v,n,local.x,local.y,local.z)<<24):0xffffffff;
            var vertex=out.addVertex(entry,v[n],v[n+1],v[n+2]).setColor(color).setUv(v[n+3],v[n+4]);
            if(deferred) vertex.setLight(light);
            else vertex.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry,v[n+5],v[n+6],v[n+7]);
        }
    }
    /** Alpha-preserving compatibility pass for packs whose entity shader forces alpha to one. */
    public static void renderGlazing(J35AEntity plane,PoseStack pose,MultiBufferSource buffers,int light,float partial) {
        if(parts==null)return;
        long glassStart=AircraftRenderAudit.start();
        var camera=Minecraft.getInstance().gameRenderer.getMainCamera();
        var delta=camera.getPosition().subtract(plane.getModelOrigin(partial));
        var local=new Quaternionf(plane.getAttitude(partial)).conjugate().transform(new Vector3f((float)delta.x,(float)delta.y,(float)delta.z));
        boolean pilotCamera=pilotView(plane,local);
        pose.pushPose();pose.translate(0,plane.modelLift(partial),0);pose.mulPose(plane.getAttitude(partial));
        boolean distant=smallPanes(local);
        var mechanics=plane.mechanicalPose(partial);
        for(var part:parts.glazing) {
            if(pilotCamera&&CanopyFinish.movesWithLid(part.key.group))continue;
            pose.pushPose();animate(part.key.group,plane,pose,partial,mechanics);
            var out=buffers.getBuffer(AircraftRenderTypes.flightEffect(part.texture,false));
            submitGlass(part,plane,out,pose.last(),local,light,partial,true,distant);
            pose.popPose();
        }
        pose.popPose();
        AircraftRenderAudit.time("glass_deferred_submit",glassStart);
        AircraftRenderAudit.count("glass_deferred_calls",1);
    }
    /** Only the two actual panes receive water. Use their original UVs and hinge
     * transform even in pilot view, where the tinted glazing itself is hidden. */
    public static void renderRain(J35AEntity plane, PoseStack pose, MultiBufferSource.BufferSource buffers,
                                  float partial, float seconds, float wet, float speed, float seed) {
        var shader=FlightEffectShader.rain();
        if(parts==null || shader==null)return;
        var delta=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(plane.getModelOrigin(partial));
        var attitude=plane.getAttitude(partial);
        var local=attitude.transformInverse(new Vector3f((float)delta.x,(float)delta.y,(float)delta.z));
        boolean pilot=pilotView(plane,local);
        float night=com.example.j35a.visual.LampFinish.night(plane.level().getSunAngle(partial));
        shader.safeGetUniform("RainParams").set(seconds,wet,speed,seed);
        shader.safeGetUniform("ViewParams").set(pilot ? 1f : 0f,1f-.67f*night);
        pose.pushPose();
        pose.translate(0,plane.modelLift(partial),0);
        pose.mulPose(attitude);
        var mechanics=plane.mechanicalPose(partial);
        var out=buffers.getBuffer(AircraftRenderTypes.RAIN);
        for(var part:parts.glazing) {
            if(part.paneColors==null)continue;
            pose.pushPose();
            animate(part.key.group,plane,pose,partial,mechanics);
            var matrix=pose.last().pose();
            float[] v=part.vertices;
            for(int i=0;i<v.length;i+=8)
                out.addVertex(matrix,v[i],v[i+1],v[i+2]).setUv(v[i+3],v[i+4]);
            pose.popPose();
        }
        pose.popPose();
        // Wind, seed and viewpoint belong to this aircraft alone.
        buffers.endBatch(AircraftRenderTypes.RAIN);
    }

    private static void animate(String name, J35AEntity e, PoseStack p, float partial,com.example.j35a.visual.AircraftMechanics.Pose mechanical) {
        int s = name.endsWith("starboard") ? -1 : 1;
        if (name.startsWith("weapon_")) {
            WeaponBayRenderer.rotateDoor(p, s, e.bayAngle(partial));
        } else if (bayHinges.containsKey(name)) {
            float[] h = bayHinges.get(name);
            p.translate(h[0], h[1], h[2]);
            p.mulPose(new Quaternionf().rotationAxis(h[6] * LandingGearPose.doorOpen(e.gearProgress(partial)), h[3], h[4], h[5]));
            p.translate(-h[0], -h[1], -h[2]);
        }
        else if (name.startsWith("gear_")) {
            float turns=name.contains("nose")?mechanical.turns().z:name.contains("starboard")?mechanical.turns().y:mechanical.turns().x;
            p.mulPose(LandingGearPose.part(name,e.gearProgress(partial),mechanical.steering(),mechanical.compression(),turns));
        }
        else if (controlHinges.containsKey(name)) {
            float[] h = controlHinges.get(name);
            float input = name.startsWith("rudder_") ? e.rudderSurface(partial)
                    : name.startsWith("aileron_") ? e.aileronSurface(partial) : e.elevatorSurface(partial);
            p.translate(h[0], h[1], h[2]);
            p.mulPose(new Quaternionf().rotationAxis(input * h[6], h[3], h[4], h[5]));
            p.translate(-h[0], -h[1], -h[2]);
        }
        else if (name.startsWith("aileron_")) pivot(p, s * 4.4f, 0, -2.35f, -e.aileronSurface(partial) * s * .24f, 0, 0);
        else if (name.startsWith("tailplane_")) pivot(p, s * 1.8f, .18f, -5.6f, -e.elevatorSurface(partial) * .26f, 0, 0);
        else if (name.startsWith("rudder_")) {
            p.translate(s * 1.8f, 1.4f, -6.52f);
            p.mulPose(new Quaternionf().rotationAxis(e.rudderSurface(partial) * .22f, s * .3714f, .9285f, 0));
            p.translate(-s * 1.8f, -1.4f, 6.52f);
        }
        else if (CanopyFinish.movesWithLid(name)) {
            float angle=CanopyFinish.angle(e.canopyProgress(partial));
            if (angle!=0) pivot(p, 0, CanopyFinish.HINGE_Y, CanopyFinish.HINGE_Z,angle,0,0);
        }
    }
    private static void pivot(PoseStack p, float x, float y, float z, float rx, float ry, float rz) {
        p.translate(x, y, z); p.mulPose(new Quaternionf().rotationXYZ(rx, ry, rz)); p.translate(-x, -y, -z);
    }
}
