#version 150

#moj_import <light.glsl>
#moj_import <fog.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

uniform mat4 AircraftPose;
uniform mat3 AircraftNormal;
uniform float AircraftFinish;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;

out float vertexDistance;
out vec4 vertexColor;
out vec4 lightMapColor;
out vec4 overlayColor;
out vec2 texCoord0;

void main() {
    vec3 posedPosition = (AircraftPose * vec4(Position, 1.0)).xyz;
    vec3 posedNormal = normalize(AircraftNormal * Normal);
    gl_Position = ProjMat * ModelViewMat * vec4(posedPosition, 1.0);

    vertexDistance = fog_distance(posedPosition, FogShape);
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, posedNormal, Color);
    // Camera-relative coordinates. Keep glints under the world light map and fog.
    if (AircraftFinish > 0.0) {
        vec3 v = -posedPosition * inversesqrt(max(dot(posedPosition, posedPosition), 0.00001));
        float rim = 1.0 - abs(clamp(dot(v, posedNormal), -1.0, 1.0));
        vec3 reflection = reflect(-v, posedNormal);
        float key = max(0.0, dot(reflection, Light0_Direction));
        float fill = max(0.0, dot(reflection, Light1_Direction));
        float gloss = pow(key, 6.0 + 12.0 * AircraftFinish) + 0.38 * pow(fill, 6.0);
        float sky = smoothstep(-0.15, 0.78, reflection.y);
        vertexColor.rgb += vec3(0.88, 0.94, 1.0) * AircraftFinish
            * (0.065 * rim * rim + 0.055 * sky + 0.17 * gloss);
    }
    lightMapColor = texelFetch(Sampler2, UV2 / 16, 0);
    overlayColor = texelFetch(Sampler1, UV1, 0);
    texCoord0 = UV0;
}
