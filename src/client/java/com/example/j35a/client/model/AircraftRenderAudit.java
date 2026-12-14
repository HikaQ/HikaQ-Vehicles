package com.example.j35a.client.model;

import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

/** Opt-in render-thread diagnostics. Timestamp results are read only when ready. */
public final class AircraftRenderAudit {
    public static boolean enabled;
    private static final Map<String,Long> counts=new LinkedHashMap<>(), nanos=new LinkedHashMap<>();
    private static final int[][] queries=new int[64][2];
    private static final boolean[] pending=new boolean[64];
    private static final String[] phases=new String[64];
    private static int cursor,modelCount;
    private static String label="render";
    private static String phase="color";
    public static String phase(){return phase;}
    private AircraftRenderAudit() { }
    public static void configure(boolean value,String name) {
        if(!Boolean.getBoolean("j35a.preview"))return;
        enabled=value;label=name.replaceAll("[^a-zA-Z0-9_-]","_");counts.clear();nanos.clear();modelCount=0;
        for(int i=0;i<queries.length;i++) {
            if(queries[i][0]!=0) {GL15.glDeleteQueries(queries[i][0]);GL15.glDeleteQueries(queries[i][1]);}
            queries[i][0]=queries[i][1]=0;pending[i]=false;
        }
    }
    public static long start() {return enabled?System.nanoTime():0;}
    public static void time(String key,long start) {if(enabled)nanos.merge(key,System.nanoTime()-start,Long::sum);}
    public static void count(String key,long value) {if(enabled)counts.merge(key,value,Long::sum);}
    public static int beginModel() {
        if(!enabled)return -1;
        phase=ShaderGlazing.isShadowPass()?"shadow":"color";
        for(int i=0;i<queries.length;i++)if(pending[i]&&GL15.glGetQueryObjecti(queries[i][1],GL15.GL_QUERY_RESULT_AVAILABLE)!=0) {
            long duration=GL33.glGetQueryObjectui64(queries[i][1],GL15.GL_QUERY_RESULT)-GL33.glGetQueryObjectui64(queries[i][0],GL15.GL_QUERY_RESULT);
            nanos.merge("gpu_model",duration,Long::sum);count("gpu_model_samples",1);
            nanos.merge("gpu_model_"+phases[i],duration,Long::sum);count("gpu_model_samples_"+phases[i],1);pending[i]=false;
        }
        int slot=cursor++%queries.length;if(pending[slot])return -1;
        if(queries[slot][0]==0){queries[slot][0]=GL15.glGenQueries();queries[slot][1]=GL15.glGenQueries();}
        phases[slot]=phase;GL33.glQueryCounter(queries[slot][0],GL33.GL_TIMESTAMP);return slot;
    }
    public static void endModel(int slot,long start) {
        if(!enabled)return;
        time("cpu_model",start);count("model_calls",1);
        time("cpu_model_"+phase,start);count("model_calls_"+phase,1);
        if(slot>=0){GL33.glQueryCounter(queries[slot][1],GL33.GL_TIMESTAMP);pending[slot]=true;}
        if(++modelCount%200!=0)return;
        try {
            Path path=Path.of("../artifacts/game/render-"+label+".json");Files.createDirectories(path.getParent());
            Files.writeString(path,new GsonBuilder().setPrettyPrinting().create().toJson(Map.of("counts",counts,"nanoseconds",nanos)));
        }catch(java.io.IOException ex){throw new IllegalStateException("Cannot write render QA",ex);}
    }
}
