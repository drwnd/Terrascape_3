#version 460 core

flat in int textureData;
in vec3 texturePosition;
in vec2 trianglePos;
layout (early_fragment_tests) in;

out vec4 fragColor;

uniform sampler2DArray textures;

uniform int maxTextureSize;

vec2 getUVOffset(int side) {
    float invTextureSize = 1.0 / maxTextureSize;
    vec3 textureCoordinate = texturePosition * invTextureSize;

    switch (side) {
        case 0: return vec2(textureCoordinate.x, 1 - textureCoordinate.y);
        case 1: return textureCoordinate.xz;
        case 2: return (1 - textureCoordinate.zy);
        case 3: return (1 - textureCoordinate.xy);
        case 4: return textureCoordinate.xz;
        case 5: return vec2(textureCoordinate.z, 1 - textureCoordinate.y);
    }

    return textureCoordinate.zx;
}

void main() {
    if (trianglePos.x > 1 || trianglePos.y > 1) discard;
    int side = textureData >> 8 & 7;
    int material = textureData & 0xFF;

    vec4 color = texture(textures, vec3(getUVOffset(side), textureData & 0xFF));
    if (color.a < 0.5) discard;

    fragColor = color;
}
