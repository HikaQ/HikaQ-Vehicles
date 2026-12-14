import com.example.j35a.compat.SmoothEntityShader;
import com.example.j35a.compat.ShaderDepthViewport;

public final class ShaderCompatibilityChecks {
    public static void main(String[] args) {
        String vertex = "#version 430\nflat out vec3 normal;\nflat out int material;\nflat out mat3 tbn;\n";
        String fragment = "#version 430\nflat in vec3 normal;\nvoid main(){vec3 normalOut = normal; GeoNormals.xyz = normal * 0.5 + 0.5;}\n";
        String v = SmoothEntityShader.patch("gbuffers_entities", vertex, false);
        String f = SmoothEntityShader.patch("gbuffers_entities", fragment, true);
        check(v.contains("smooth out vec3 normal;"));
        check(v.contains("flat out int material;"));
        check(v.contains("smooth out mat3 tbn;"));
        check(f.contains("smooth in vec3 normal;") && f.contains("normalize(normal)"));
        check(f.contains("GeoNormals.xyz = normalize(normal) *"));
        check(SmoothEntityShader.patch("gbuffers_entities", v, false).equals(v));
        check(SmoothEntityShader.patch("gbuffers_terrain", vertex, false).equals(vertex));
        check(SmoothEntityShader.patch("shadow", vertex, false).equals(vertex));
        check(SmoothEntityShader.patch("gbuffers_entities", "// flat out vec3 normal;\n", false).equals("// flat out vec3 normal;\n"));
        check(SmoothEntityShader.patch("gbuffers_entities", fragment, false).equals(fragment));
        check(SmoothEntityShader.patch("gbuffers_entities", null, false) == null);
        check(SmoothEntityShader.requiresNativeGlazing(fragment + "sceneColor.a = 1.0;"));
        check(!SmoothEntityShader.requiresNativeGlazing(fragment));
        check(!SmoothEntityShader.requiresNativeGlazing("in vec3 normal;\nsceneColor.a = 1.0;"));
        check(!SmoothEntityShader.requiresNativeGlazing(null));
        String derivative = "in vec3 flatNormal;\nvoid main(){\nmat3 tbnMatrix = manualTBN(viewPos.xyz, texcoord);\n"
                + "normalData = materialIDs == 819925 ? flatNormal : normalize(tbnMatrix * normalData);\n}";
        String d = SmoothEntityShader.patch("gbuffers_entities", derivative, true);
        check(d.contains("tbnMatrix[2] = j35aSmoothNormal;"));
        check(d.contains("j35aHandedness") && d.contains("dot(j35aSmoothTangent, j35aSmoothTangent) > 1e-10"));
        check(SmoothEntityShader.patch("gbuffers_entities", d, true).equals(d));
        check(SmoothEntityShader.patch("gbuffers_entities", derivative, false).equals(derivative));
        check(SmoothEntityShader.patch("gbuffers_terrain", derivative, true).equals(derivative));
        String unknown=derivative.replace("819925", "12");
        check(SmoothEntityShader.patch("gbuffers_entities", unknown, true).equals(unknown));
        String commented="/*"+derivative+"*/";
        check(SmoothEntityShader.patch("gbuffers_entities", commented, true).equals(commented));
        String ambiguous=derivative.replace("mat3 tbnMatrix", "mat3 tbnMatrix = manualTBN(viewPos.xyz, texcoord);\nmat3 tbnMatrix");
        check(SmoothEntityShader.patch("gbuffers_entities", ambiguous, true).equals(ambiguous));
        check(SmoothEntityShader.patch("gbuffers_entities_glowing", derivative, true).contains("j35aSmoothNormal"));
        String viewport = "vec2 ViewProjectionDownscaling(vec2 p) { return p * 0.75f - (1 - 0.75f); }\nvoid VertexDownscaling(inout vec4 v) {}";
        check(ShaderDepthViewport.scale(viewport) == .75f);
        check(ShaderDepthViewport.scale(viewport.replace("0.75f", ".5")) == .5f);
        check(ShaderDepthViewport.scale(viewport.replace("0.75f", "1.0")) == 1);
        check(ShaderDepthViewport.scale(viewport.replace("0.75f", "0.1")) == 1);
        check(ShaderDepthViewport.scale(viewport.replace("(1 - 0.75f)", "(1 - 0.5f)")) == 1);
        check(ShaderDepthViewport.scale("/*" + viewport + "*/") == 1);
        check(ShaderDepthViewport.scale(null) == 1);
        check(ShaderDepthViewport.scale(vertex) == 1);
        System.out.println("Shader compatibility: 32 checks passed");
    }
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
}
