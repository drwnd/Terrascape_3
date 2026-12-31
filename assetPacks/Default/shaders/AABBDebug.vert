#version 460 core

out vec3 totalPosition;
out vec3 normal;

struct AABB {
    int x, y, z;
    int packedSize;
};

layout (std430, binding = 0) restrict readonly buffer AABBsBuffer {
    AABB[] aabbs;
};

uniform mat4 projectionViewMatrix;
uniform ivec3 iCameraPosition;
uniform int targetLod;
uniform int padding;
uniform int startIndex;

const vec3[6] NORMALS = vec3[6](vec3(0, 0, 1), vec3(0, 1, 0), vec3(1, 0, 0), vec3(0, 0, -1), vec3(0, -1, 0), vec3(-1, 0, 0));
const ivec2[6] FACE_POSITIONS = ivec2[6](ivec2(0, 0), ivec2(0, 1), ivec2(1, 0), ivec2(1, 1), ivec2(1, 0), ivec2(0, 1));
const int NORTH = 0;
const int TOP = 1;
const int WEST = 2;
const int SOUTH = 3;
const int BOTTOM = 4;
const int EAST = 5;

ivec3 getFacePositions(int side, int currentVertexId, ivec3 minPosition, ivec3 maxPosition) {
    ivec3 currentVertexOffset = ivec3(FACE_POSITIONS[currentVertexId].xy, 0);

    switch (side) {
        case NORTH: return (1 - currentVertexOffset.yxz) * maxPosition + currentVertexOffset.yxz * minPosition;
        case TOP: return (1 - currentVertexOffset.xzy) * maxPosition + currentVertexOffset.xzy * minPosition;
        case WEST: return (1 - currentVertexOffset.zyx) * maxPosition + currentVertexOffset.zyx * minPosition;
        case SOUTH: return currentVertexOffset.xyz * maxPosition + (1 - currentVertexOffset.xyz) * minPosition;
        case BOTTOM: return currentVertexOffset.yzx * maxPosition + (1 - currentVertexOffset.yzx) * minPosition;
        case EAST: return currentVertexOffset.zxy * maxPosition + (1 - currentVertexOffset.zxy) * minPosition;
    }

    return ivec3(0, 0, 0);
}

void main() {
    int instanceID = gl_VertexID / 36;

    AABB currentAABB = aabbs[startIndex + instanceID];
    int side = gl_VertexID / 6 % 6;
    int currentVertexId = gl_VertexID % 6;

    int lod = currentAABB.packedSize >> 21;

    if (lod != targetLod) {
        gl_Position = vec4(0, 0, 0, 0);
        totalPosition = vec3(0, 0, 0);
        return;
    }

    int lengthX = currentAABB.packedSize >> 14 & 0x7F;
    int lengthY = currentAABB.packedSize >> 7 & 0x7F;
    int lengthZ = currentAABB.packedSize & 0x7F;
    int lodPadding = padding << lod;

    ivec3 minPosition = ivec3(currentAABB.x, currentAABB.y, currentAABB.z);
    ivec3 maxPosition = minPosition + ivec3(lengthX << lod, lengthY << lod, lengthZ << lod);

    ivec3 iTotalPosition = getFacePositions(side, currentVertexId, minPosition - lodPadding, maxPosition + lodPadding) - iCameraPosition;
    gl_Position = projectionViewMatrix * vec4(iTotalPosition, 1.0);
    totalPosition = vec3(iTotalPosition);
    normal = NORMALS[side];
}