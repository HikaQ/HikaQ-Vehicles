package com.example.j35a.visual;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeSet;
import java.util.UUID;
import static com.example.j35a.visual.RecordedVisualTrack.*;

/** Per-actor edit points in absolute Flashback ticks. No playback or render state. */
public final class ReplayCameraEvents {
    public enum Kind {
        // Anchor on a native sample. Leave 11 of 20 intervals after retraction
        // starts so the default shot includes the edited two-second animation.
        LIFTOFF(CameraMove.TAIL,5), RETRACT(CameraMove.GEAR,9), TOUCHDOWN(CameraMove.LANDING,10);
        public final CameraMove move;
        private final int leadKeys;
        Kind(CameraMove move,int leadKeys){this.move=move;this.leadKeys=leadKeys;}
    }
    public record Event(Kind kind,int tick,int first,int last) {
        /** Keep the event inside the shot, shifting at a clip boundary if necessary. */
        public Shot shot(CameraMove.Options options) {
            int length=options.ticks();
            if (last-first<length) return null;
            int start=Math.clamp(tick-options.seconds()*kind.leadKeys,first,last-length);
            return new Shot(start,start+length);
        }
    }
    public record Shot(int start,int end) {
        public boolean includes(int tick){return tick>=start && tick<=end;}
        /** Endpoints belong to the shot. Only the explicitly selected key can change. */
        public Integer conflict(NavigableMap<Integer,?> keys,int selected) {
            Integer next=keys.ceilingKey(start);
            if(next!=null && next==selected) next=keys.higherKey(next);
            return next!=null && next<=end ? next : null;
        }
    }
    private final EnumMap<Kind,List<Event>> events=new EnumMap<>(Kind.class);
    public List<Event> of(Kind kind){return events.get(kind);}
    public int nearest(Kind kind,int tick) {
        var list=of(kind);
        if (list.isEmpty()) return -1;
        int low=0,high=list.size()-1;
        while(low<high) {
            int mid=(low+high)>>>1;
            if(list.get(mid).tick<tick) low=mid+1; else high=mid;
        }
        return low>0 && tick-list.get(low-1).tick<=list.get(low).tick-tick ? low-1 : low;
    }

    public ReplayCameraEvents(RecordedVisualTrack track,RecordedGearTrack gear,int duration,
                              UUID replay,UUID actor,List<ReplayGearAnimation> corrections) {
        for(Kind kind:Kind.values()) events.put(kind,new ArrayList<>());
        // Only visit state changes, not every frame of a long replay.
        for(int t:track.groundChanges()) {
            if(t<1 || t>duration || track.cutAt(t)) continue;
            int ground=ground(track,t);
            if(ground<0 || ground(track,t-1)!=1-ground) continue;
            boolean lift=ground==0;
            int from=t-(lift?3:6),to=t+(lift?5:2);
            if(from<0 || to>duration) continue;
            boolean stable=true;
            for(int i=from;i<=to;i++) {
                if(ground(track,i)!=(i<t?1-ground:ground) || i>from && !continuous(track,i-1,i)) {
                    stable=false;break;
                }
            }
            if(!stable) continue;
            double[] a=track.at(POSITION,lift?t-1:from), b=track.at(POSITION,lift?to:t);
            // Reject a parked actor, a one-tick bounce and ground flag noise on a flat taxiway.
            if(Math.hypot(b[0]-a[0],b[2]-a[2])<.6 || (b[1]-a[1])*(lift?1:-1)<.04) continue;
            add(track,lift?Kind.LIFTOFF:Kind.TOUCHDOWN,t,duration);
        }

        var edits=corrections.stream().filter(e->e.replay().equals(replay) && e.aircraft().equals(actor)).toList();
        var candidates=new TreeSet<Integer>();
        if(gear!=null) for(int t:gear.changes()) if(t>0 && gear.at(t-1,Float.NaN)>=.9999f) candidates.add(t-1);
        for(var edit:edits) candidates.add((int)Math.floor(edit.startTick()));
        for(int t:candidates) {
            if(t>duration-3 || ground(track,t)!=0) continue;
            boolean closing=true;
            float previous=0;
            for(int i=t;i<=t+3;i++) {
                float value=gear==null?Float.NaN:gear.at(i,Float.NaN);
                for(var edit:edits) value=edit.progress(replay,actor,i,value);
                if(!Float.isFinite(value) || ground(track,i)!=0 || (i==t ? value<.9999f :
                        value>=previous || previous-value>.25f || !continuous(track,i-1,i))) {
                    closing=false;break;
                }
                previous=value;
            }
            if(closing) add(track,Kind.RETRACT,t,duration);
        }
        events.replaceAll((kind,list)->List.copyOf(list));
    }
    private static int ground(RecordedVisualTrack track,int tick) {
        double[] g=track.at(GROUND,tick);
        return g==null ? -1 : g[0]==0 ? 0 : 1;
    }
    private static boolean continuous(RecordedVisualTrack track,int a,int b) {
        if(track.cutAt(b))return false;
        double[] p=track.at(POSITION,a),q=track.at(POSITION,b);
        if(p==null||q==null)return false;
        double x=p[0]-q[0],y=p[1]-q[1],z=p[2]-q[2];
        return x*x+y*y+z*z<=25;
    }
    private void add(RecordedVisualTrack track,Kind kind,int tick,int duration) {
        // The editor caps moves at 20 seconds. Never bridge removal or teleport cuts.
        int first=tick,last=tick;
        while(first>0 && tick-first<400 && continuous(track,first-1,first)) first--;
        while(last<duration && last-tick<400 && continuous(track,last,last+1)) last++;
        events.get(kind).add(new Event(kind,tick,first,last));
    }
}
