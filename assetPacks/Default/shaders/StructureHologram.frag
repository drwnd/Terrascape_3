#version 460 core
#define HEAD_UNDER_WATER_BIT 1
#define DO_SHADOW_MAPPING_BIT 2
#define DO_GLASS_SHADOWS_BIT 4

flat in int textureData;
flat in vec3 normal;
in vec2 trianglePos;
in vec3 texturePosition;
in vec3 voxelPosition;

out vec4 fragColor;

uniform sampler2DArray textures;
uniform int maxTextureSize;
uniform int material;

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

    if (material != 0) {
        int textureMaterial = textureData & 0xFF;
        int side = textureData >> 8 & 7;
        vec3 textureCoord = vec3(getUVOffset(side), textureMaterial);
        fragColor = texture(textures, textureCoord) * vec4(0.5, 0.8, 1.2, 1);
    } else {
        vec3 pos = floor(texturePosition + normal * 0.5);
        float sum = pos.x + pos.y + pos.z;
        fragColor = vec4(sin(sum * 6.283185307 * 0.125), 0, 0, 0.25);
    }

    if (fragColor.a == 0) discard;
}