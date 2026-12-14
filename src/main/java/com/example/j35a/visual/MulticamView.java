package com.example.j35a.visual;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/** One Flashback scene per angle. Fixed mounts hold from the entry cut to the exit cut. */
public enum MulticamView {
    TAIL(CameraMove.TAIL), LEFT(null), RIGHT(null), COCKPIT(null),
    GEAR(CameraMove.GEAR), LANDING(CameraMove.LANDING);

    public final CameraMove move;
    public final String label;
    public final float fov;

    MulticamView(CameraMove move) {
        this.move=move;
        label="j35a.flashback.group."+name().toLowerCase(Locale.ROOT);
        fov=move==null?70:56;
    }

    public int spacing(CameraMove.Options options) {
        return move==null?options.ticks():options.seconds();
    }

    public static List<MulticamView> group(boolean mirror,boolean touchdown) {
        return List.of(TAIL,mirror?RIGHT:LEFT,COCKPIT,touchdown?LANDING:GEAR);
    }

    /** Let the world and exposure settle on the correct camera before the export starts. */
    public static int leadIn(int start) {
        return Math.max(0,start-40);
    }

    /** Keep a partially renamed or deleted set reserved as long as any of its views remain. */
    public static String nextPrefix(List<String> names) {
        var used=new HashSet<String>();
        for(String name:names) {
            if(name==null) continue;
            int split=name.indexOf(' ');
            used.add(split<0?name:name.substring(0,split));
        }
        for(int n=1;;n++) {
            String prefix=String.format(Locale.ROOT,"J35-%02d",n);
            if(!used.contains(prefix)) return prefix;
        }
    }
}
