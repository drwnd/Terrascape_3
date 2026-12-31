package game.utils;

import game.server.material.Materials;
import game.server.material.Properties;

public final class Constants {

    public static final float Z_NEAR = 0.1F;
    public static final float Z_FAR = Float.POSITIVE_INFINITY;
    public static final int PERSPECTIVE_OFFSET_LENGTH = 64;

    public static final int CHUNK_SIZE_BITS = 6;
    public static final int CHUNK_SIZE = 1 << CHUNK_SIZE_BITS;
    public static final int CHUNK_SIZE_PADDED = CHUNK_SIZE + 1;
    public static final int CHUNK_SIZE_MASK = CHUNK_SIZE - 1;
    public static final long MAX_CHUNKS_MASK = -1L >>> CHUNK_SIZE_BITS;

    public static final int MAX_STRUCTURE_SIZE = 512;

    public static final int MAX_VERTEX_POSITION_BITS = 10;
    public static final int MAX_VERTEX_POSITION_MASK = (1 << MAX_VERTEX_POSITION_BITS) - 1;

    // Make into settings later
    public static final int MAX_STRUCTURE_LOD = 4;
    public static final int MAX_STRUCTURE_FEATURE_LOD = 1;

    public static final int SHADOW_MAP_SIZE = 2048;
    public static final int SHADOW_RANGE = 1024;
    public static final int SHADOW_LOD = 1;

    // Indices for the sides of blocks
    /**
     * Positive Z.
     */
    public static final int NORTH = 0;
    /**
     * Positive Y.
     */
    public static final int TOP = 1;
    /**
     * Positive X.
     */
    public static final int WEST = 2;
    /**
     * Negative Z.
     */
    public static final int SOUTH = 3;
    /**
     * Negative Y.
     */
    public static final int BOTTOM = 4;
    /**
     * Negative X.
     */
    public static final int EAST = 5;

    public static final int SIDES_INDEX = 6;
    public static final int TRANSPARENT_INDEX = 7;
    public static final int GLASS_INDEX = 8;

    public static final int X_COMPONENT = 0;
    public static final int Y_COMPONENT = 1;
    public static final int Z_COMPONENT = 2;

    // Block Properties. Used in performance critical situations, so they are pulled out of their wrapper classes
    public static final int NO_COLLISION = Properties.NO_COLLISION.getValue();
    public static final int TRANSPARENT = Properties.TRANSPARENT.getValue();
    public static final int OCCLUDES_SELF_ONLY = Properties.OCCLUDES_SELF_ONLY.getValue();
    public static final int STRUCTURE_REPLACEABLE = Properties.STRUCTURE_REPLACEABLE.getValue();

    public static final int RENDERING_TYPE_MASK = 0xC0000000;
    public static final int OPAQUE_RENDERING = 0x00000000;
    public static final int TRANSPARENT_RENDERING = 0x40000000;
    public static final int GLASS_RENDERING = 0x80000000;

    // Commonly used materials for convenience
    public static final byte AIR = Materials.AIR.id();
    public static final byte OUT_OF_WORLD = Materials.OUT_OF_WORLD.id();
    public static final byte WATER = Materials.WATER.id();
    public static final byte LAVA = Materials.LAVA.id();
    public static final byte GRASS = Materials.GRASS.id();
    public static final byte DIRT = Materials.DIRT.id();
    public static final byte STONE = Materials.STONE.id();
    public static final byte MUD = Materials.MUD.id();
    public static final byte ANDESITE = Materials.ANDESITE.id();
    public static final byte SNOW = Materials.SNOW.id();
    public static final byte SAND = Materials.SAND.id();
    public static final byte SANDSTONE = Materials.SANDSTONE.id();
    public static final byte SLATE = Materials.SLATE.id();
    public static final byte GRAVEL = Materials.GRAVEL.id();
    public static final byte COURSE_DIRT = Materials.COURSE_DIRT.id();
    public static final byte CLAY = Materials.CLAY.id();
    public static final byte MOSS = Materials.MOSS.id();
    public static final byte ICE = Materials.ICE.id();
    public static final byte HEAVY_ICE = Materials.HEAVY_ICE.id();
    public static final byte PODZOL = Materials.PODZOL.id();
    public static final byte RED_SAND = Materials.RED_SAND.id();
    public static final byte RED_SANDSTONE = Materials.RED_SANDSTONE.id();
    public static final byte TERRACOTTA = Materials.TERRACOTTA.id();
    public static final byte RED_TERRACOTTA = Materials.RED_TERRACOTTA.id();
    public static final byte YELLOW_TERRACOTTA = Materials.YELLOW_TERRACOTTA.id();
    public static final byte BLACKSTONE = Materials.BLACKSTONE.id();
    public static final byte RED_GLASS = Materials.RED_GLASS.id();
    public static final byte BLACK_GLASS = Materials.BLACK_GLASS.id();

    public static final int AMOUNT_OF_MATERIALS = Materials.values().length;

    // Just pretend it doesn't exist
    public static final float[] SKY_BOX_VERTICES;
    public static final int[] SKY_BOX_INDICES;
    public static final float[] SKY_BOX_TEXTURE_COORDINATES;

    private Constants() {
    }

    // No like actually, this doesn't exist! Trust me. please...
    static {
        // NOOOOOOOOOOOOOOOOOOOOOOOOOOOOOOOOO
        // I WARNED YOU!!!
        // WHY DIDN'T YOU LISTEN!??!!?
        // Ok it's actually not THAT bad... (anymore)

        SKY_BOX_VERTICES = new float[]{-1, -1, -1, -1, -1, 1, -1, 1, -1, -1, 1, 1, 1, -1, -1, 1, -1, 1, 1, 1, -1, 1, 1, 1, -1, -1, -1, -1, -1, 1, 1, -1, -1, 1, -1, 1, -1, 1, -1, -1, 1, 1, 1, 1, -1, 1, 1, 1, -1, -1, -1, -1, 1, -1, 1, -1, -1, 1, 1, -1, -1, -1, 1, -1, 1, 1, 1, -1, 1, 1, 1, 1};
        SKY_BOX_INDICES = new int[]{0, 2, 1, 3, 1, 2, 4, 5, 6, 7, 6, 5, 8, 9, 10, 11, 10, 9, 12, 14, 13, 15, 13, 14, 16, 18, 17, 19, 17, 18, 20, 21, 22, 23, 22, 21};
        SKY_BOX_TEXTURE_COORDINATES = new float[]{1, 0.6666667F, 0.75F, 0.6666667F, 1, 0.33333334F, 0.75F, 0.33333334F, 0.25F, 0.6666667F, 0.5F, 0.6666667F, 0.25F, 0.33333334F, 0.5F, 0.33333334F, 0.25F, 1, 0.5F, 1, 0.25F, 0.6666667F, 0.5F, 0.6666667F, 0.25F, 0, 0.5F, 0, 0.25F, 0.33333334F, 0.5F, 0.33333334F, 0, 0.6666667F, 0, 0.33333334F, 0.25F, 0.6666667F, 0.25F, 0.33333334F, 0.75F, 0.6666667F, 0.75F, 0.33333334F, 0.5F, 0.6666667F, 0.5F, 0.33333334F};
    }
}
