package com.example.j35a.visual;

import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Visual mechanics driven on the server and recorded as entity metadata.
 * Travel is in model units per tick. These are filming calibrations, not flight-performance data.
 */
public final class AircraftMechanics {
    public static final float MAX_COMPRESSION=.12f, REST_COMPRESSION=.055f;
    public static final float MAX_STEER=(float)Math.toRadians(36), PHASE_PERIOD=1024;
    public record Input(double travel,double yawDegrees,double speed,double descent,
                        boolean contact,boolean gearDown,float rudder,int throttle,boolean burner) { }
    public record Pose(Vector3f turns,float steering,float compression,float nozzle) {
        public boolean strutsAtRest(float down) {
            // Float roundoff when the spring converges is below a millionth of a block.
            return down==1 && steering==0 && Math.abs(compression-REST_COMPRESSION)<1e-6f;
        }
        public boolean wheelsAtRestAngle() {
            // A stopped plane can keep an arbitrary wheel phase after taxiing.
            return turns.x%1==0 && turns.y%1==0 && turns.z%1==0;
        }
    }
    public static final class State {
        private double port,starboard,nose,portRate,starboardRate,noseRate;
        private float steering,compression,springVelocity,nozzle=.72f;
        private boolean grounded;
        public void step(Input input) {
            double distance=finite(input.travel()),yaw=Math.toRadians(finite(input.yawDegrees()));
            boolean contact=input.contact()&&input.gearDown();
            if(Math.abs(distance)>8 || Math.abs(yaw)>.5) {distance=0;yaw=0;}
            if(contact) {
                portRate=(distance+1.37*yaw)/(Math.PI*.8);
                starboardRate=(distance-1.37*yaw)/(Math.PI*.8);
                noseRate=Math.copySign(Math.hypot(distance,6.46*yaw),distance)/(Math.PI*.6);
            } else {portRate*=.88;starboardRate*=.88;noseRate*=.88;}
            port=wrap(port+portRate);starboard=wrap(starboard+starboardRate);nose=wrap(nose+noseRate);
            float target=contact?(float)(Math.abs(distance)>.015?-Math.atan(6.46*yaw/distance):-finite(input.rudder())*MAX_STEER):0;
            target=clamp(target,-MAX_STEER,MAX_STEER);
            steering+=clamp(target-steering,-.07f,.07f);
            if(contact&&!grounded)springVelocity+=(float)Math.min(.085,Math.max(0,finite(input.descent()))*.22);
            float load=contact?REST_COMPRESSION:0;
            springVelocity=(springVelocity+(load-compression)*.32f)*.56f;
            compression=clamp(compression+springVelocity,0,MAX_COMPRESSION);
            if(compression==0||compression==MAX_COMPRESSION)springVelocity=0;
            grounded=contact;
            nozzle+=clamp(nozzleTarget(input.throttle(),input.burner())-nozzle,-.045f,.045f);
        }
        public Vector3f phases(){return new Vector3f((float)port,(float)starboard,(float)nose);}
        public Vector3f controls(){return new Vector3f(steering,compression,nozzle);}
        public void restore(Vector3fc phases,Vector3fc controls) {
            port=wrap(finite(phases.x()));starboard=wrap(finite(phases.y()));nose=wrap(finite(phases.z()));
            steering=clamp(controls.x(),-MAX_STEER,MAX_STEER);compression=clamp(controls.y(),0,MAX_COMPRESSION);
            nozzle=clamp(controls.z(),0,1);portRate=starboardRate=noseRate=0;springVelocity=0;grounded=compression>0;
        }
    }
    private AircraftMechanics(){ }
    public static float nozzleTarget(int throttle,boolean burner) {
        float power=clamp(throttle/100f,0,1);
        return burner?.86f+.14f*clamp((power-.8f)/.2f,0,1):.72f-.54f*power;
    }
    public static float downGate(float down){float t=clamp((down-.92f)/.08f,0,1);return t*t*(3-2*t);}
    public static double wrap(double turns){return turns-Math.floor(turns/PHASE_PERIOD)*PHASE_PERIOD;}
    public static float phase(float from,float to,float partial) {
        double delta=to-from;delta-=Math.floor(delta/PHASE_PERIOD+.5)*PHASE_PERIOD;
        return (float)wrap(from+delta*clamp(partial,0,1));
    }
    public static Pose interpolate(Vector3fc oldPhases,Vector3fc phases,Vector3fc oldControls,Vector3fc controls,float partial) {
        float t=clamp(partial,0,1);
        return new Pose(new Vector3f(phase(oldPhases.x(),phases.x(),t),phase(oldPhases.y(),phases.y(),t),phase(oldPhases.z(),phases.z(),t)),
                oldControls.x()+(controls.x()-oldControls.x())*t,
                clamp(oldControls.y()+(controls.y()-oldControls.y())*t,0,MAX_COMPRESSION),
                clamp(oldControls.z()+(controls.z()-oldControls.z())*t,0,1));
    }
    private static double finite(double value){return Double.isFinite(value)?value:0;}
    private static float clamp(float v,float lo,float hi){return Float.isFinite(v)?Math.max(lo,Math.min(hi,v)):lo;}
}
