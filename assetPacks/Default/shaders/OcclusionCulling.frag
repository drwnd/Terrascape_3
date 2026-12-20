#version 460 core

flat in int instanceID;
layout (early_fragment_tests) in;

layout (std430, binding = 1) restrict writeonly buffer visibilityBuffer {
    int[] visible;
};

void main() {
    visible[instanceID] = 1;
}