#version 460 core

flat in int instanceID;
layout (early_fragment_tests) in;

struct IndirectCommand {
    uint count;
    uint instanceCount;
    uint first;
    uint baseInstance;
};

layout (std430, binding = 1) restrict writeonly buffer indirectBuffer {
    IndirectCommand[] commands;
};

const int NORTH = 0;
const int TOP = 1;
const int WEST = 2;
const int SOUTH = 3;
const int BOTTOM = 4;
const int EAST = 5;
const int SIDES = 6;

uniform int opaqueStartIndex;
uniform int transparentStartIndex;
uniform int glassStartIndex;

void main() {
    commands[opaqueStartIndex + instanceID * 7 + NORTH].instanceCount = 1;
    commands[opaqueStartIndex + instanceID * 7 + TOP].instanceCount = 1;
    commands[opaqueStartIndex + instanceID * 7 + WEST].instanceCount = 1;
    commands[opaqueStartIndex + instanceID * 7 + SOUTH].instanceCount = 1;
    commands[opaqueStartIndex + instanceID * 7 + BOTTOM].instanceCount = 1;
    commands[opaqueStartIndex + instanceID * 7 + EAST].instanceCount = 1;
    commands[opaqueStartIndex + instanceID * 7 + SIDES].instanceCount = 1;

    commands[transparentStartIndex + instanceID].instanceCount = 1;
    commands[glassStartIndex + instanceID].instanceCount = 1;
}