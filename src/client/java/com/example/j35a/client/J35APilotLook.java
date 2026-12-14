package com.example.j35a.client;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.network.PilotLookC2SPacket;
import com.example.j35a.visual.PlayerPilotPose;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** Only the driver supplies cockpit look. Orbit/Flashback cameras never steer a recorded pilot's head. */
public final class J35APilotLook {
    private static J35AEntity mounted;
    private static int lastYaw,lastPitch,heartbeat;
    private static float yaw,pitch;
    public static org.joml.Vector3f previewLook;
    private J35APilotLook(){ }
    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            J35AEntity plane=mc.player!=null&&mc.player.getVehicle() instanceof J35AEntity p?p:null;
            if(plane!=mounted){mounted=plane;yaw=pitch=0;heartbeat=10;}
            if(plane==null||plane.getFirstPassenger()!=mc.player||mc.player.isSpectator()||!ClientPlayNetworking.canSend(PilotLookC2SPacket.TYPE))return;
            if(J35AChaseCamera.mode==0&&mc.options.getCameraType().isFirstPerson()&&mc.screen==null) {
                J35AChaseCamera.updateLook(1);yaw=J35AChaseCamera.lookYaw;pitch=J35AChaseCamera.lookPitch;
            }
            if(Boolean.getBoolean("j35a.preview")&&previewLook!=null){yaw=previewLook.x;pitch=previewLook.y;}
            var look=PlayerPilotPose.limitLook(yaw,pitch);int y=Math.round(look.x*10),p=Math.round(look.y*10);
            if(y!=lastYaw||p!=lastPitch||++heartbeat>=10) {
                ClientPlayNetworking.send(new PilotLookC2SPacket(plane.getId(),y,p));lastYaw=y;lastPitch=p;heartbeat=0;
            }
        });
    }
    public static void center(){yaw=pitch=0;heartbeat=10;}
}
