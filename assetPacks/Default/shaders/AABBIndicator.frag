#version 460 core

out vec4 fragColor;
in vec3 totalPosition;
in vec3 normal;

void main() {
    vec3 pos = floor(totalPosition + normal * 0.5);
    float sum = pos.x + pos.y + pos.z;
    fragColor = vec4(sin(sum * 6.283185307 * 0.125), 0, 0, 0.25);
}