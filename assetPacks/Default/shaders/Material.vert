#version 460 core
#define FACE_PAD 0.001

out vec3 texturePosition;
out vec3 voxelPosition;
out vec2 trianglePos;
flat out vec3 normal;
flat out int textureData;

struct Vertex {
    int positionData;
    int textureData;
};

layout (std430, binding = 0) restrict readonly buffer vertexBuffer {
    Vertex[] vertices;
};
layout (std430, binding = 1) restrict readonly buffer positionBuffer {
    ivec4[] positions;
};

uniform mat4 projectionViewMatrix;
uniform int lodSize;
uniform ivec3 iCameraPosition;
uniform int positionStartIndex;

const vec3[6] NORMALS = vec3[6](vec3(0, 0, 1), vec3(0, 1, 0), vec3(1, 0, 0), vec3(0, 0, -1), vec3(0, -1, 0), vec3(-1, 0, 0));
const vec2[3] FACE_POSITIONS = vec2[3](vec2(0, 0), vec2(0, 2), vec2(2, 0));
const vec2[3] FACE_PADDINGS = vec2[3](vec2(-FACE_PAD, -FACE_PAD), vec2(-FACE_PAD, 3 * FACE_PAD), vec2(3 * FACE_PAD, -FACE_PAD));
const int NORTH = 0;
const int TOP = 1;
const int WEST = 2;
const int SOUTH = 3;
const int BOTTOM = 4;
const int EAST = 5;
const int MAX_VERTEX_POSITION_BITS = 10;
const int MAX_VERTEX_POSITION_MASK = (1 << MAX_VERTEX_POSITION_BITS) - 1;

vec3 getFacePositions(int side, int currentVertexId, int faceSize1, int faceSize2) {
    vec3 currentVertexOffset = vec3(FACE_POSITIONS[currentVertexId].xy, 1);
    vec3 currentVertexPadding = vec3(FACE_PADDINGS[currentVertexId].xy, 0);

    switch (side) {
        case NORTH: return currentVertexOffset.yxz * vec3(faceSize2, faceSize1, 1) + currentVertexPadding.yxz;
        case TOP: return currentVertexOffset.xzy * vec3(faceSize1, 1, faceSize2) + currentVertexPadding.xzy;
        case WEST: return currentVertexOffset.zyx * vec3(1, faceSize1, faceSize2) + currentVertexPadding.zyx;
        case SOUTH: return currentVertexOffset.xyz * vec3(faceSize2, faceSize1, 0) + currentVertexPadding.xyz;
        case BOTTOM: return currentVertexOffset.yzx * vec3(faceSize1, 0, faceSize2) + currentVertexPadding.yzx;
        case EAST: return currentVertexOffset.zxy * vec3(0, faceSize1, faceSize2) + currentVertexPadding.zxy;
    }

    return vec3(0, 0, 0);
}

void main() {
    Vertex currentVertex = vertices[gl_VertexID / 3];
    ivec3 position = positionStartIndex == -1 ? ivec3(0) : positions[positionStartIndex + gl_DrawID].xyz;
    int currentVertexId = gl_VertexID % 3;

    int x = currentVertex.positionData >> MAX_VERTEX_POSITION_BITS * 2 & MAX_VERTEX_POSITION_MASK;
    int y = currentVertex.positionData >> MAX_VERTEX_POSITION_BITS & MAX_VERTEX_POSITION_MASK;
    int z = currentVertex.positionData & MAX_VERTEX_POSITION_MASK;
    int side = currentVertex.textureData >> 8 & 7;

    int faceSize1 = (currentVertex.textureData >> 17 & 63) + 1;
    int faceSize2 = (currentVertex.textureData >> 11 & 63) + 1;
    vec3 inChunkPosition = getFacePositions(side, currentVertexId, faceSize1, faceSize2) * lodSize;
    texturePosition = (position.xyz + ivec3(x, y, z)) * lodSize - iCameraPosition + inChunkPosition;
    voxelPosition = texturePosition;

    gl_Position = projectionViewMatrix * vec4(texturePosition, 1.0);

    textureData = currentVertex.textureData;
    normal = NORMALS[side];
    trianglePos = FACE_POSITIONS[currentVertexId];
}