package com.example.j35a.compat;

import java.util.regex.Pattern;

/** Recognizes a pack's lower-left scaled viewport in its preprocessed source. */
public final class ShaderDepthViewport {
    private static final String NUMBER = "([0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)";
    private static final Pattern TRANSFORM = Pattern.compile(
            "vec2\\s+ViewProjectionDownscaling\\s*\\(\\s*vec2\\s+(\\w+)\\s*\\)\\s*\\{\\s*"
            + "return\\s+\\1\\s*\\*\\s*" + NUMBER + "f?\\s*-\\s*\\(\\s*1(?:\\.0+)?f?\\s*-\\s*"
            + NUMBER + "f?\\s*\\)\\s*;\\s*\\}");
    private ShaderDepthViewport() { }
    public static float scale(String source) {
        if (source == null) return 1;
        String code = source.replaceAll("(?s)/\\*.*?\\*/|//[^\\r\\n]*", "");
        if (!code.contains("void VertexDownscaling(")) return 1;
        var match = TRANSFORM.matcher(code);
        if (!match.find()) return 1;
        float scale = Float.parseFloat(match.group(2)), translation = Float.parseFloat(match.group(3));
        return scale >= .25f && scale <= 1 && Math.abs(scale - translation) < 1e-6f ? scale : 1;
    }
}
