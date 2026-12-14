package com.example.j35a.client.model;

import java.lang.reflect.Method;

/** Optional Iris state; the standalone mod has no link-time dependency on Iris. */
public final class ShaderGlazing {
    public static volatile boolean nativeNormalsRequired;
    public static volatile boolean indexedVerticesSafe=true;
    private static final java.util.Map<String,Boolean> VERTEX_ID_PROGRAMS=new java.util.concurrent.ConcurrentHashMap<>();
    public static void inspectVertexIds(String program,String source) {
        if(!program.startsWith("gbuffers_entities")&&!program.startsWith("shadow"))return;
        VERTEX_ID_PROGRAMS.put(program,source.contains("gl_VertexID"));
        indexedVerticesSafe=VERTEX_ID_PROGRAMS.values().stream().noneMatch(Boolean::booleanValue);
    }
    private static final Object API;
    private static final Method SHADERS_ACTIVE, SHADOW_PASS;
    static {
        Object api = null; Method active = null,shadow=null;
        try {
            Class<?> type = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            api = type.getMethod("getInstance").invoke(null);
            active = type.getMethod("isShaderPackInUse");
        } catch (ReflectiveOperationException | LinkageError ignored) { }
        try { shadow=Class.forName("net.irisshaders.iris.shadows.ShadowRenderingState").getMethod("areShadowsCurrentlyBeingRendered"); }
        catch (ReflectiveOperationException | LinkageError ignored) { }
        API = api; SHADERS_ACTIVE = active;SHADOW_PASS=shadow;
    }
    private ShaderGlazing() { }
    public static boolean isShadowPass() {
        if(SHADOW_PASS==null)return false;
        try {return Boolean.TRUE.equals(SHADOW_PASS.invoke(null));}
        catch(ReflectiveOperationException ignored){return false;}
    }
    public static boolean useNativeNormals() {
        return nativeNormalsRequired && isShaderPackActive();
    }
    public static boolean deferredTransparency() {return useNativeNormals();}
    public static boolean isShaderPackActive() {
        if (SHADERS_ACTIVE == null) return false;
        try { return Boolean.TRUE.equals(SHADERS_ACTIVE.invoke(API)); }
        catch (ReflectiveOperationException ignored) { return false; }
    }
}
