package com.example.j35a.client.renderer;

import com.example.j35a.client.CabinScreen;
import com.example.j35a.visual.CabinSequence;
import com.example.j35a.entity.FlightController;
import com.example.j35a.entity.J35AEntity;
import com.example.j35a.visual.CockpitDisplay;
import com.example.j35a.visual.CockpitLighting;
import com.example.j35a.visual.CockpitSunlight;
import com.example.j35a.visual.CockpitPose;
import com.example.j35a.visual.HorizonWindow;
import com.example.j35a.visual.LampFinish;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Original panoramic flight display, driven by game state rather than real aircraft avionics. */
public final class CockpitInstruments {
    private static final int HUD_EDGE=0xff0b2227;
    private static final int SEGMENTS=64;
    private static final float[] COS=new float[SEGMENTS],SIN=new float[SEGMENTS];
    static {
        for(int i=0;i<SEGMENTS;i++) {
            COS[i]=(float)Math.cos(i*2*Math.PI/SEGMENTS);
            SIN[i]=(float)Math.sin(i*2*Math.PI/SEGMENTS);
        }
    }
    public static void render(J35AEntity e, PoseStack pose, MultiBufferSource buffers, float partial) {
        var attitude=e.getAttitude(partial);
        var camera=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        var delta=camera.subtract(e.getModelOrigin(partial));
        if(delta.lengthSqr()>24*24)return;
        var local=new org.joml.Quaternionf(attitude).conjugate().transform(new Vector3f((float)delta.x,(float)delta.y,(float)delta.z));
        // The sealed lower fuselage hides the whole dashboard below the cockpit floor.
        if(local.y<-.2f || (local.z>5.23f && local.distanceSquared(0,.65f,5.25f)>=64))return;
        var cabin=CabinSequence.at(e.cabinPhase(),partial);
        float gain=CabinScreen.gain()*cabin.light();
        float sunAngle=e.level().getSunAngle(partial);
        float night=LampFinish.night(sunAngle);
        pose.pushPose(); pose.translate(0,e.modelLift(partial),0); pose.mulPose(attitude);
        float sky=e.level().getBrightness(net.minecraft.world.level.LightLayer.SKY,e.blockPosition())/15f;
        var sun=CockpitSunlight.at(attitude,sunAngle,e.level().getRainLevel(partial),sky);
        CockpitBacklight.draw(pose.last(),buffers,local,night,sun,e,partial,gain,cabin.seated()>.98f);
        if(local.z>5.23f || gain<=.001f) { pose.popPose(); return; }
        CockpitLighting lit=CockpitLighting.at(night).scale(gain);
        if(cabin.boot()<1) {
            MAIN.begin(pose);
            MAIN.background(pose,buffers,local,sun,night,lit);
            rect(pose,buffers,96,76,288,78,lit.track(),0);
            rect(pose,buffers,96,76,96+192*cabin.boot(),78,lit.mint(),.1f);
            centered(pose,buffers,"J-35A",192,39,1.8f,lit.text());
            centered(pose,buffers,"DISPLAY CHECK",192,60,1,lit.secondary());
            pose.popPose();
            pose.popPose();
            return;
        }
        var readings=e.flightReadout(partial);
        String speed=CockpitDisplay.digits(Math.max(0,Math.round(readings.x)),3);
        String altitude=CockpitDisplay.clearance(readings.y);
        float yaw=FlightController.yaw(attitude);
        String heading=CockpitDisplay.heading(yaw);
        float pitch=-FlightController.pitch(attitude), bank=(float)FlightController.bank(attitude);
        String pitchText=CockpitDisplay.signed(pitch,2);
        float horizon=CockpitDisplay.horizonFraction(pitch);
        int power=e.getThrottle();
        float gear=e.gearProgress(partial);
        boolean boost=e.isAfterburner(), parked=e.isParked();
        int gearColor=gear>.999f || gear<.001f ? lit.mint() : lit.amber();
        int powerColor=boost ? lit.amber() : lit.mint();
        String mode=parked?"HOLD":boost?"A/B":"ACTIVE";
        int modeColor=parked||boost?lit.amber():lit.mint();

        // Keep all solid geometry together, then all glyphs. The little displays
        // use the same origins and inclination as the glass in the mesh generator.
        MAIN.begin(pose);
        MAIN.background(pose,buffers,local,sun,night,lit);
        float modeWidth=Math.min(72,Minecraft.getInstance().font.width(mode)*1.32f);
        rect(pose,buffers,364-modeWidth,7,369-modeWidth,11,modeColor,0);
        line(pose,buffers,10,17,374,17,1.2f,lit.grid());
        line(pose,buffers,10,63,106,63,1.1f,lit.grid());
        line(pose,buffers,278,87,374,87,1.1f,lit.grid());
        InstrumentDigits.draw(pose,buffers,speed,10,35,96,22,lit.cyan());
        InstrumentDigits.draw(pose,buffers,altitude,10,82,96,22,lit.cyan());
        wideHorizon(pose,buffers,horizon,bank,lit);
        // Both bars use the game's single throttle channel.
        for(int y=38;y<=69;y+=31) {
            for(int i=0;i<10;i++) {
                float x=278+i*9.75f;
                rect(pose,buffers,x,y,x+8.25f,y+6,lit.track(),0);
                float amount=Math.clamp(power-i*10,0,10)*.825f;
                if(amount>0) rect(pose,buffers,x,y,x+amount,y+6,powerColor,.2f);
            }
        }
        pose.popPose();

        if(CabinScreen.heading()) {
            HEADING.begin(pose);
            HEADING.background(pose,buffers,local,sun,night,lit);
            int nearest=Math.round(yaw/5);
            for(int i=nearest-9;i<=nearest+9;i++) {
                float x=61+(5*i-yaw)*1.3f;
                if(x<5 || x>117 || Math.abs(x-61)<3)continue;
                rect(pose,buffers,x-.8f,i%2==0?21:23,x+.8f,26,lit.secondary(),0);
            }
            rect(pose,buffers,59.5f,19.5f,62.5f,26,lit.mint(),.2f);
            InstrumentDigits.draw(pose,buffers,heading,63,3,43,15,lit.mint());
            rect(pose,buffers,108,3,115,9.5f,lit.mint(),0);
            rect(pose,buffers,110,5,113,7.5f,lit.header(),.2f);
            pose.popPose();
        }

        STANDBY.begin(pose);
        STANDBY.background(pose,buffers,local,sun,night,lit);
        standbyHorizon(pose,buffers,horizon,bank,lit);
        pose.popPose();

        if(CabinScreen.heading()) {
            HEADING.begin(pose);
            label(pose,buffers,"HDG",6,6,45,1.55f,false,lit.secondary());
            pose.popPose();
        }
        STANDBY.begin(pose);
        centered(pose,buffers,"PIT",13.5f,27,1,lit.secondary());
        centered(pose,buffers,pitchText,13.5f,41,1,lit.text());
        centered(pose,buffers,"BNK",106.5f,27,1,lit.secondary());
        centered(pose,buffers,CockpitDisplay.signed(bank,2),106.5f,41,1,lit.text());
        pose.popPose();

        MAIN.begin(pose);
        label(pose,buffers,"J-35A",10,5,94,1.32f,false,lit.mint());
        centered(pose,buffers,"FLIGHT",192,5,1.32f,lit.text());
        label(pose,buffers,mode,374,5,72,1.32f,true,modeColor);
        label(pose,buffers,"SPEED",10,23,54,1.34f,false,lit.secondary());
        label(pose,buffers,"KM/H",106,23,39,1.26f,true,lit.secondary());
        label(pose,buffers,"ALT",10,69,54,1.34f,false,lit.secondary());
        label(pose,buffers,"M",106,69,39,1.26f,true,lit.secondary());
        label(pose,buffers,"V/S",141,108,28,1.34f,false,lit.mint());
        String climb=CockpitDisplay.signed(readings.z,2);
        int climbWidth=Minecraft.getInstance().font.width(climb);
        centered(pose,buffers,climb,192,107,Math.min(1.55f,43f/Math.max(1,climbWidth)),lit.mint());
        label(pose,buffers,"M/S",243,108,28,1.34f,true,lit.secondary());
        String powerText=power+"%";
        for(int y=24;y<=55;y+=31) {
            label(pose,buffers,y==24?"ENG 1":"ENG 2",278,y,48,1.34f,false,lit.secondary());
            label(pose,buffers,powerText,374,y,44,1.34f,true,lit.text());
        }
        label(pose,buffers,"GEAR",278,95,36,1.34f,false,lit.secondary());
        label(pose,buffers,gear>.999f?"DOWN":gear<.001f?"UP":"TRANSIT",374,94,56,1.52f,true,gearColor);
        pose.popPose();

        // The HUD combiner has its own drop to retain clearance below the windshield.
        pose.pushPose(); pose.translate(0,-.35,0); pose.scale(.78f,1,1);
        pose.translate(.24,1.402,5.516); pose.mulPose(Axis.YP.rotationDegrees(180)); pose.mulPose(Axis.XP.rotationDegrees(-33.69f)); pose.scale(.0023f,-.0023f,.0023f);
        int hud=lit.hud();
        hudMark(pose,buffers,74,58,94,58,1.6f,hud);
        hudMark(pose,buffers,114,58,134,58,1.6f,hud);
        hudMark(pose,buffers,104,53,104,63,1.6f,hud);
        for(int i=-2;i<=2;i++) {
            float x=104+i*21;
            hudMark(pose,buffers,x,21,x,i==0?27:25,1.6f,hud);
        }
        InstrumentDigits.hud(pose,buffers,speed,32,26,hud,HUD_EDGE);
        InstrumentDigits.hud(pose,buffers,altitude,176,26,hud,HUD_EDGE);
        InstrumentDigits.hud(pose,buffers,heading,104,1,hud,HUD_EDGE);
        InstrumentDigits.hud(pose,buffers,pitchText,104,75,hud,HUD_EDGE);
        pose.popPose(); pose.popPose();
    }

    // A narrow edge around the reference and tick marks keeps the sky visible.
    private static void hudMark(PoseStack p,MultiBufferSource b,float x1,float y1,float x2,float y2,float width,int color) {
        float dx=x1==x2?width*.5f:0,dy=y1==y2?width*.5f:0;
        rect(p,b,x1-dx-.72f,y1-dy-.72f,x2+dx+.72f,y2+dy+.72f,HUD_EDGE,.1f);
        rect(p,b,x1-dx,y1-dy,x2+dx,y2+dy,color,.4f);
    }

    private static final Panel MAIN=new Panel(new Vector3f(0,.6365f,5.255f),0,384,124,.00202f,.00254f);
    private static final Panel HEADING=new Panel(CockpitPose.point("heading_display"),0,122,28,.0016f,.00165f);
    private static final Panel STANDBY=new Panel(CockpitPose.point("standby_display"),
            CockpitPose.scalar("standby_tilt_degrees"),120,78,.00144f,.00144f);

    private record Panel(Vector3fc glass,float tilt,int width,int height,float sx,float sy) {
        void begin(PoseStack p) {
            p.pushPose();
            p.translate(glass.x(),glass.y(),glass.z());
            p.mulPose(Axis.YP.rotationDegrees(180));
            if(tilt!=0) p.mulPose(Axis.XP.rotationDegrees(-tilt));
            p.scale(sx,-sy,.001f);
            p.translate(-.5f*width,-.5f*height,2);
        }

        // Bake the reflected tint into the panel fill in the same batch as its
        // graphics. This keeps text clear even when Iris reorders transparency.
        void background(PoseStack p,MultiBufferSource buffers,Vector3fc eye,CockpitSunlight sun,float night,
                        CockpitLighting lit) {
            float sin=(float)Math.sin(Math.toRadians(tilt)),cos=(float)Math.cos(Math.toRadians(tilt));
            float dy=eye.y()-glass.y(), dz=eye.z()-glass.z();
            float d=sin*dy-cos*dz, d2=eye.distanceSquared(glass);
            float amount=CockpitLighting.nearGlass(d2,d);
            if(amount<.002f) {
                rect(p,buffers,0,0,width,height,lit.background(),-.6f);
                return;
            }
            float inv=1f/(float)Math.sqrt(d2);
            float vx=(eye.x()-glass.x())*inv, vy=(cos*dy+sin*dz)*inv;
            var out=buffers.getBuffer(RenderType.debugQuads());
            Matrix4f m=p.last().pose();
            int cols=this==MAIN?14:8, rows=this==MAIN?4:2;
            for(int j=0;j<rows;j++) {
                float t=(float)j/rows,b=(float)(j+1)/rows;
                int lt=lit.panelFill(-1,2*t-1,vx,vy,night,amount,sun);
                int lb=lit.panelFill(-1,2*b-1,vx,vy,night,amount,sun);
                for(int i=1;i<=cols;i++) {
                    float u=(float)i/cols;
                    int rt=lit.panelFill(2*u-1,2*t-1,vx,vy,night,amount,sun);
                    int rb=lit.panelFill(2*u-1,2*b-1,vx,vy,night,amount,sun);
                    film(out,m,(float)(i-1)*width/cols,t*height,u*width,b*height,-.6f,
                            lt,rt,rb,lb);
                    lt=rt;lb=rb;
                }
            }
            // Hairline bevel catches the light. Keep it clear of the header text.
            int tint=0x98cdef;
            int bright=lit.underGlass(tint|(Math.round(amount*(100-60*night))<<24));
            int half=lit.underGlass(tint|(Math.round(amount*(54-34*night))<<24));
            int dim=lit.underGlass(tint|(Math.round(amount*(18-12*night))<<24));
            film(out,m,0,0,width,.7f,-.5f,bright,half,half,bright);
            film(out,m,0,.7f,.56f,height,-.5f,half,half,dim,dim);
            film(out,m,width-.56f,.7f,width,height,-.5f,half,half,dim,dim);
            film(out,m,0,height-.55f,width,height,-.5f,dim,half,half,dim);
        }
        private static void film(VertexConsumer out,Matrix4f m,float x0,float y0,float x1,float y1,float z,
                                 int tl,int tr,int br,int bl) {
            out.addVertex(m,x0,y0,z).setColor(tl);
            out.addVertex(m,x1,y0,z).setColor(tr);
            out.addVertex(m,x1,y1,z).setColor(br);
            out.addVertex(m,x0,y1,z).setColor(bl);
        }
    }

    private static void centered(PoseStack p,MultiBufferSource b,String value,float x,float y,float scale,int color) {
        large(p,b,value,x-Minecraft.getInstance().font.width(value)*scale*.5f,y,scale,color);
    }

    private static void label(PoseStack p,MultiBufferSource b,String value,float anchor,float y,
                              float width,float scale,boolean right,int color) {
        int measured=Minecraft.getInstance().font.width(value);
        float fit=Math.min(scale,width/Math.max(1,measured));
        large(p,b,value,right?anchor-measured*fit:anchor,y,fit,color);
    }

    private static void wideHorizon(PoseStack p,MultiBufferSource b,float fraction,float bank,CockpitLighting lit) {
        p.pushPose();
        p.translate(192,62,0);
        p.scale(1.26f,1,1);
        HorizonWindow.draw(fraction,bank,
                (px,py,x0,y0,x1,y1,sky)->quad(p,b,px,py,x0,y0,x1,y1,x1,y1,sky?lit.sky():lit.earth(),-.2f),
                (x0,y0,x1,y1)->line(p,b,x0,y0,x1,y1,1.1f,lit.text()));
        p.pushPose();
        p.mulPose(Axis.ZP.rotationDegrees(-bank));
        // Four long-spaced marks leave the fixed centre reference clear.
        for(int i=-5;i<=5;i++) {
            float y=HorizonWindow.HALF_HEIGHT*(fraction+i*.34f);
            if(i==0 || Math.abs(y)>34)continue;
            float w=i%2==0?20:12;
            line(p,b,-w,y,w,y,1,lit.text());
        }
        p.popPose();
        // The reference stays fixed while the coloured field rolls behind it.
        p.translate(0,0,.3f);
        // Distinct depths prevent the rim and fill fighting for the same pixels.
        for(int s=-1;s<=1;s+=2) {
            float left=s<0?-34:10;
            rect(p,b,left,-3,left+24,3,HUD_EDGE,.4f);
            rect(p,b,left,-2,left+24,2,lit.mint(),.7f);
        }
        rect(p,b,-3,-3,3,3,HUD_EDGE,.4f);
        rect(p,b,-1.8f,-1.8f,1.8f,1.8f,lit.mint(),.7f);
        p.popPose();
    }

    private static void ladder(PoseStack p,MultiBufferSource b,float r,float fraction,CockpitLighting lit) {
        for(int i=-8;i<=8;i++) {
            float y=r*(fraction+i/5f);
            if(i==0 || Math.abs(y)>r*.88f)continue;
            float w=r*(i%2==0?.31f:.16f);
            line(p,b,-w,y,w,y,.75f,lit.text());
        }
    }

    // Slice a unit circle into chords. Only the chord crossing the moving
    // horizon needs splitting. No per-vertex lists or temporary clipping arrays.
    private static void standbyHorizon(PoseStack p,MultiBufferSource b,float fraction,float bank,CockpitLighting lit) {
        final float r=28;
        p.pushPose();
        p.translate(60,39,0);
        p.pushPose();
        p.mulPose(Axis.ZP.rotationDegrees(-bank));
        float shift=r*fraction, reach=r*(float)Math.sqrt(1-fraction*fraction);
        for(int i=0;i<SEGMENTS/2;i++) {
            float y0=-r*COS[i],y1=-r*COS[i+1],w0=r*SIN[i],w1=r*SIN[i+1];
            if(y0<shift && y1>shift) {
                quad(p,b,-w0,y0,w0,y0,reach,shift,-reach,shift,lit.sky(),-.2f);
                quad(p,b,-reach,shift,reach,shift,w1,y1,-w1,y1,lit.earth(),-.2f);
            } else {
                quad(p,b,-w0,y0,w0,y0,w1,y1,-w1,y1,y1<=shift?lit.sky():lit.earth(),-.2f);
            }
        }
        line(p,b,-reach,shift,reach,shift,.9f,lit.text());
        ladder(p,b,r,fraction,lit);
        p.popPose();
        for(int i=0;i<SEGMENTS;i++) {
            int j=(i+1)%SEGMENTS;
            line(p,b,r*COS[i],r*SIN[i],r*COS[j],r*SIN[j],.8f,lit.secondary());
            if(i%4==0) {
                float end=r+(i%16==0?6:4);
                line(p,b,(r+2)*COS[i],(r+2)*SIN[i],end*COS[i],end*SIN[i],
                        i%16==0?1.4f:1,i%16==0?lit.cyan():lit.secondary());
            }
        }
        p.translate(0,0,.3f);
        float wing=r*.54f;
        line(p,b,-wing,0,-5,0,1.9f,lit.amber());
        line(p,b,5,0,wing,0,1.9f,lit.amber());
        line(p,b,-5,0,0,3.5f,1.9f,lit.amber());
        line(p,b,0,3.5f,5,0,1.9f,lit.amber());
        p.popPose();
    }
    private static void rect(PoseStack p,MultiBufferSource b,float x1,float y1,float x2,float y2,int c,float z) {
        quad(p,b,x1,y1,x2,y1,x2,y2,x1,y2,c,z);
    }
    private static void line(PoseStack p,MultiBufferSource b,float x1,float y1,float x2,float y2,float width,int c) {
        float len=(float)Math.hypot(x2-x1,y2-y1); if(len<.001f)return;
        float dx=-(y2-y1)/len*width/2,dy=(x2-x1)/len*width/2;
        quad(p,b,x1+dx,y1+dy,x2+dx,y2+dy,x2-dx,y2-dy,x1-dx,y1-dy,c,.4f);
    }
    private static void quad(PoseStack p,MultiBufferSource b,float ax,float ay,float bx,float by,
                             float cx,float cy,float dx,float dy,int c,float z) {
        var out=b.getBuffer(RenderType.debugQuads());var matrix=p.last().pose();
        out.addVertex(matrix,ax,ay,z).setColor(c);
        out.addVertex(matrix,bx,by,z).setColor(c);
        out.addVertex(matrix,cx,cy,z).setColor(c);
        out.addVertex(matrix,dx,dy,z).setColor(c);
    }
    private static void large(PoseStack p,MultiBufferSource b,String value,float x,float y,float scale,int color) {
        p.pushPose(); p.translate(x,y,0); p.scale(scale,scale,1); text(p,b,value,0,0,color); p.popPose();
    }
    private static void text(PoseStack p,MultiBufferSource b,String value,float x,float y,int color) {
        Minecraft.getInstance().font.drawInBatch(value,x,y,color,false,p.last().pose(),b,Font.DisplayMode.NORMAL,0,LightTexture.FULL_BRIGHT);
    }
}
