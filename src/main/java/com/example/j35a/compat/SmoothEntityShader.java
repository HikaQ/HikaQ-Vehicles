package com.example.j35a.compat;

import java.util.regex.Pattern;

/** Optional source adaptation; no shader-pack files or third-party shader code are shipped. */
public final class SmoothEntityShader {
    private static final Pattern NORMAL = Pattern.compile("(?m)^(\\h*)flat\\h+(in|out)\\h+vec3\\h+normal\\h*;");
    private static final Pattern TBN = Pattern.compile("(?m)^(\\h*)flat\\h+(in|out)\\h+mat3\\h+tbn\\h*;");
    private static final Pattern OPAQUE_ENTITY_ALPHA = Pattern.compile("\\bsceneColor\\.a\\s*=\\s*1\\.0\\s*;");
    private static final Pattern COMMENTS = Pattern.compile("(?s)/\\*.*?\\*/|//[^\\r\\n]*");
    private static final Pattern DERIVATIVE_NORMAL = Pattern.compile("(?m)^\\h*in\\h+vec3\\h+flatNormal\\h*;");
    private static final Pattern DERIVATIVE_TBN = Pattern.compile("(?m)^(\\h*)mat3\\h+tbnMatrix\\h*=\\h*manualTBN\\(\\h*viewPos\\.xyz\\h*,\\h*texcoord\\h*\\)\\h*;");
    private static final Pattern DERIVATIVE_OUTPUT = Pattern.compile("\\bnormalData\\s*=\\s*materialIDs\\s*==\\s*819925\\s*\\?\\s*flatNormal\\s*:\\s*normalize\\(\\s*tbnMatrix\\s*\\*\\s*normalData\\s*\\)\\s*;");
    private SmoothEntityShader() { }

    public static boolean requiresNativeGlazing(String source) {
        // This entity pipeline already forces opaque alpha, so quad transparency
        // sorting cannot help; preserving curved normals is the useful path.
        return source != null && NORMAL.matcher(source).find() && OPAQUE_ENTITY_ALPHA.matcher(source).find();
    }

    public static String patch(String program, String source, boolean fragment) {
        if (source == null || !(program.equals("gbuffers_entities") || program.startsWith("gbuffers_entities_"))) return source;
        String adapted = fragment ? patchDerivative(source) : source;
        var matcher = NORMAL.matcher(adapted);
        String qualifier = fragment ? "in" : "out";
        if (!matcher.find() || !matcher.group(2).equals(qualifier)) return adapted;
        String result = matcher.replaceAll("$1smooth $2 vec3 normal;");
        result = TBN.matcher(result).replaceAll("$1smooth $2 mat3 tbn;");
        // Interpolated normals need normalization before the material calculation.
        if (fragment) {
            result = result.replaceAll("\\bvec3\\s+normalOut\\s*=\\s*normal\\s*;", "vec3 normalOut = normalize(normal);");
            result = result.replaceAll("\\bGeoNormals\\.xyz\\s*=\\s*normal\\s*\\*", "GeoNormals.xyz = normalize(normal) *");
        }
        return result;
    }

    private static String patchDerivative(String source) {
        // Match the observed Derivative entity pipeline, not arbitrary manual
        // TBN implementations. Mask comments while retaining replacement offsets.
        if (source.contains("j35aSmoothNormal")) return source;
        String code = COMMENTS.matcher(source).replaceAll(m -> " ".repeat(m.group().length()));
        if (!DERIVATIVE_NORMAL.matcher(code).find() || !DERIVATIVE_OUTPUT.matcher(code).find()) return source;
        var call = DERIVATIVE_TBN.matcher(code);
        if (!call.find()) return source;
        int end = call.end();
        if (call.find()) return source;
        // Use the interpolated authored normal while keeping the UV tangent's
        // direction and handedness. Zero tangents are valid without normal maps.
        // Flat Minecraft faces retain their face normal; split model normals
        // keep intentional hard creases. Back faces keep the original orientation.
        String support = """

                vec3 j35aSmoothNormal = dot(flatNormal, flatNormal) > 1e-10 ? normalize(flatNormal) : tbnMatrix[2];
                if (dot(j35aSmoothNormal, tbnMatrix[2]) < 0.0) j35aSmoothNormal = -j35aSmoothNormal;
                vec3 j35aSmoothTangent = tbnMatrix[0] - j35aSmoothNormal * dot(tbnMatrix[0], j35aSmoothNormal);
                if (dot(j35aSmoothTangent, j35aSmoothTangent) > 1e-10) {
                    float j35aHandedness = dot(cross(tbnMatrix[2], tbnMatrix[0]), tbnMatrix[1]) < 0.0 ? -1.0 : 1.0;
                    tbnMatrix[0] = normalize(j35aSmoothTangent);
                    tbnMatrix[1] = cross(j35aSmoothNormal, tbnMatrix[0]) * j35aHandedness;
                }
                tbnMatrix[2] = j35aSmoothNormal;
                """;
        return source.substring(0,end) + support + source.substring(end);
    }
}
