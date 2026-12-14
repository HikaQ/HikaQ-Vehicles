package com.example.j35a.visual;

/** Bounded exact pose reuse across aircraft and render passes, without changing animation precision. */
public final class NozzlePoseCache {
    public static final int CAPACITY=8;
    public static final class Pose {
        public final float[] vertices,tangents;
        public long revision;
        private int key=Integer.MIN_VALUE;
        private long used;
        private Pose(float[] source,float[] basis){vertices=source.clone();tangents=basis.clone();}
    }
    private final float[] source,basis;
    private final float center,root,tip;
    private final Pose[] entries=new Pose[CAPACITY];
    private long clock,updates;
    public NozzlePoseCache(float[] source,float[] basis,float center,float root,float tip) {
        this.source=source;this.basis=basis;this.center=center;this.root=root;this.tip=tip;
    }
    public long updates(){return updates;}
    public Pose at(float opening) {
        int key=Math.round(opening*10000);
        Pose oldest=null;
        for(Pose entry:entries) {
            if(entry!=null&&entry.key==key){entry.used=++clock;return entry;}
            if(entry!=null&&(oldest==null||entry.used<oldest.used))oldest=entry;
        }
        for(int i=0;i<entries.length;i++)if(entries[i]==null) {
            oldest=new Pose(source,basis);entries[i]=oldest;break;
        }
        NozzleDeformation.apply(source,basis,oldest.vertices,oldest.tangents,center,root,tip,key/10000f);
        oldest.key=key;oldest.used=++clock;oldest.revision++;updates++;
        return oldest;
    }
}
