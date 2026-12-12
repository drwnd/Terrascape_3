#version 460 core

in vec2 textureCoordinates;

out vec4 fragColor;

uniform sampler2D textAtlas;
uniform vec3 color;
uniform float backgroundOpacity;
uniform float backgroundBrightness;

void main() {
    fragColor = texture(textAtlas, textureCoordinates);
    if (fragColor.a != 1.0 && backgroundOpacity == 0) discard;
    if (fragColor.a != 1.0) fragColor = vec4(backgroundBrightness, backgroundBrightness, backgroundBrightness, backgroundOpacity);
    if (fragColor.a == 1.0) fragColor *= vec4(color, 1.0);
}