#version 150
in vec3 Position;
in vec2 UV0;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec2 uv;
void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    // The original surface can have written depth in the earlier glass pass.
    gl_Position.z -= 0.000004 * gl_Position.w;
    uv = UV0;
}
