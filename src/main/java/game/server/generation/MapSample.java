package game.server.generation;

import static core.utils.OpenSimplex2S.noise3_ImproveXY;
import static game.server.generation.WorldGeneration.SEED;

public record MapSample(float temperature, float humidity,
                        float height, float erosion, float continental, float river, float ridge) {

    public MapSample(long totalX, long totalZ, boolean biomes, boolean height) {
        this(
                !biomes ? 0.0F : (float) temperatureMapValue(totalX & WorldGeneration.BLOCK_SIZE_MASK, totalZ & WorldGeneration.BLOCK_SIZE_MASK),
                !biomes ? 0.0F : (float) humidityMapValue(totalX & WorldGeneration.BLOCK_SIZE_MASK, totalZ & WorldGeneration.BLOCK_SIZE_MASK),

                !height ? 0.0F : (float) heightMapValue(totalX & WorldGeneration.BLOCK_SIZE_MASK, totalZ & WorldGeneration.BLOCK_SIZE_MASK),
                !height ? 0.0F : (float) erosionMapValue(totalX & WorldGeneration.BLOCK_SIZE_MASK, totalZ & WorldGeneration.BLOCK_SIZE_MASK),
                !height ? 0.0F : (float) continentalMapValue(totalX & WorldGeneration.BLOCK_SIZE_MASK, totalZ & WorldGeneration.BLOCK_SIZE_MASK),
                !height ? 0.0F : (float) riverMapValue(totalX & WorldGeneration.BLOCK_SIZE_MASK, totalZ & WorldGeneration.BLOCK_SIZE_MASK),
                !height ? 0.0F : (float) ridgeMapValue(totalX & WorldGeneration.BLOCK_SIZE_MASK, totalZ & WorldGeneration.BLOCK_SIZE_MASK)
        );
    }


    public static double heightMapValue(long totalX, long totalZ) {
        double height;
        height = noise3_ImproveXY(SEED ^ 0x08D2BCC9BD98BBF5L, totalX * HEIGHT_MAP_FREQUENCY, totalZ * HEIGHT_MAP_FREQUENCY, 0);
        height += noise3_ImproveXY(SEED ^ 0xCEC793764665EF7DL, totalX * HEIGHT_MAP_FREQUENCY * 2, totalZ * HEIGHT_MAP_FREQUENCY * 2, 0) * 0.5;
        height += noise3_ImproveXY(SEED ^ 0xBD4957D70308DEBFL, totalX * HEIGHT_MAP_FREQUENCY * 4, totalZ * HEIGHT_MAP_FREQUENCY * 4, 0) * 0.25;
        height += noise3_ImproveXY(SEED ^ 0xD68F54787A92D53CL, totalX * HEIGHT_MAP_FREQUENCY * 8, totalZ * HEIGHT_MAP_FREQUENCY * 8, 0) * 0.125;
        height += noise3_ImproveXY(SEED ^ 0x574730707031DA54L, totalX * HEIGHT_MAP_FREQUENCY * 16, totalZ * HEIGHT_MAP_FREQUENCY * 16, 0) * 0.0625;
        height += noise3_ImproveXY(SEED ^ 0xF82698C39EE31D97L, totalX * HEIGHT_MAP_FREQUENCY * 32, totalZ * HEIGHT_MAP_FREQUENCY * 32, 0) * 0.03125;
        height += noise3_ImproveXY(SEED ^ 0x6F51382316D4C57FL, totalX * HEIGHT_MAP_FREQUENCY * 64, totalZ * HEIGHT_MAP_FREQUENCY * 64, 0) * 0.015625;
        height += noise3_ImproveXY(SEED ^ 0x09D355804F5FB2F7L, totalX * HEIGHT_MAP_FREQUENCY * 128, totalZ * HEIGHT_MAP_FREQUENCY * 128, 0) * 0.0078125;
        return (height * 0.5 + 0.5) * HEIGHT_MAP_MULTIPLIER;
    }

    public static double continentalMapValue(long totalX, long totalZ) {
        double continental;
        continental = noise3_ImproveXY(SEED ^ 0xCF71B60E764BFC2CL, totalX * CONTINENTAL_FREQUENCY, totalZ * CONTINENTAL_FREQUENCY, 0);
        continental += noise3_ImproveXY(SEED ^ 0x8EF1C1F90DA10C0AL, totalX * CONTINENTAL_FREQUENCY * 6, totalZ * CONTINENTAL_FREQUENCY * 6, 0) * 0.0411;
        continental += noise3_ImproveXY(SEED ^ 0x608308CA890553E3L, totalX * CONTINENTAL_FREQUENCY * 12, totalZ * CONTINENTAL_FREQUENCY * 12, 0) * 0.0211;
        continental += noise3_ImproveXY(SEED ^ 0xE29B01A5152C8664L, totalX * CONTINENTAL_FREQUENCY * 24, totalZ * CONTINENTAL_FREQUENCY * 24, 0) * 0.0111;
        continental += noise3_ImproveXY(SEED ^ 0x27C1986D27551225L, totalX * CONTINENTAL_FREQUENCY * 48, totalZ * CONTINENTAL_FREQUENCY * 48, 0) * 0.00511;
        continental += noise3_ImproveXY(SEED ^ 0x33382D4F463883B8L, totalX * CONTINENTAL_FREQUENCY * 160, totalZ * CONTINENTAL_FREQUENCY * 160, 0) * 0.00111;
        return continental;
    }

    public static double riverMapValue(long totalX, long totalZ) {
        double riverBase = noise3_ImproveXY(SEED ^ 0x84D43603ED399321L, totalX * RIVER_FREQUENCY, totalZ * RIVER_FREQUENCY, 0);
        riverBase += noise3_ImproveXY(SEED ^ 0x344FA574A7E89DF3L, totalX * RIVER_FREQUENCY * 100, totalZ * RIVER_FREQUENCY * 100, 0) * 0.01;
        riverBase += noise3_ImproveXY(SEED ^ 0x096A85DA8C830521L, totalX * RIVER_FREQUENCY * 500, totalZ * RIVER_FREQUENCY * 500, 0) * 0.002;
        double riverBranch = noise3_ImproveXY(SEED ^ 0x2A1315A298B53255L, totalX * RIVER_FREQUENCY * 5, totalZ * RIVER_FREQUENCY * 5, 0);
        riverBranch += noise3_ImproveXY(SEED ^ 0x8A378F8A598A62FBL, totalX * RIVER_FREQUENCY * 500, totalZ * RIVER_FREQUENCY * 500, 0) * 0.002;
        return Math.min(Math.abs(riverBase), riverBranch * riverBranch + Math.abs(riverBase) * 0.25);
    }

    public static double ridgeMapValue(long totalX, long totalZ) {
        double ridge;
        ridge = 1 - Math.abs(noise3_ImproveXY(SEED ^ 0xDD4D88700A5E4D7EL, totalX * RIDGE_FREQUENCY, totalZ * RIDGE_FREQUENCY, 0));
        ridge += (1 - Math.abs(noise3_ImproveXY(SEED ^ 0x691FAA55BF0F52F7L, totalX * RIDGE_FREQUENCY * 20, totalZ * RIDGE_FREQUENCY * 20, 0))) * 0.05;
        ridge += (1 - Math.abs(noise3_ImproveXY(SEED ^ 0x7D635E3DA74EEFE7L, totalX * RIDGE_FREQUENCY * 400, totalZ * RIDGE_FREQUENCY * 400, 0))) * 0.0025;
        return ridge;
    }

    public static double erosionMapValue(long totalX, long totalZ) {
        double erosion;
        erosion = noise3_ImproveXY(SEED ^ 0xBEF86CF6C75F708DL, totalX * EROSION_FREQUENCY, totalZ * EROSION_FREQUENCY, 0) * 0.9588;
        erosion += noise3_ImproveXY(SEED ^ 0xD5398D722513F0A3L, totalX * EROSION_FREQUENCY * 100, totalZ * EROSION_FREQUENCY * 100, 0) * 0.005;
        erosion += noise3_ImproveXY(SEED ^ 0x3084497B496D8532L, totalX * EROSION_FREQUENCY * 1000, totalZ * EROSION_FREQUENCY * 1000, 0) * 0.00025;
        return erosion;
    }

    public static double temperatureMapValue(long totalX, long totalZ) {
        double temperature;
        temperature = noise3_ImproveXY(SEED ^ 0xADA1CE5C24C4A44FL, totalX * TEMPERATURE_FREQUENCY, totalZ * TEMPERATURE_FREQUENCY, 0) * 0.8888;
        temperature += noise3_ImproveXY(SEED ^ 0xEEA0CB5D51C0A447L, totalX * TEMPERATURE_FREQUENCY * 50, totalZ * TEMPERATURE_FREQUENCY * 50, 0) * 0.1111;
        temperature += noise3_ImproveXY(SEED ^ 0xF7C6F9389CEEF1A7L, totalX * 0.03125, totalZ * 0.03125, 0) * 0.02;
        return temperature;
    }

    public static double humidityMapValue(long totalX, long totalZ) {
        double humidity;
        humidity = noise3_ImproveXY(SEED ^ 0x41C8F1921D50DF82L, totalX * HUMIDITY_FREQUENCY, totalZ * HUMIDITY_FREQUENCY, 0) * 0.8888;
        humidity += noise3_ImproveXY(SEED ^ 0xB935E00850C8416EL, totalX * HUMIDITY_FREQUENCY * 50, totalZ * HUMIDITY_FREQUENCY * 50, 0) * 0.1111;
        humidity += noise3_ImproveXY(SEED ^ 0x9BCC9E0E7A1F3A5CL, totalX * 0.03125, totalZ * 0.03125, 0) * 0.02;
        return humidity;
    }

    public static double caveValue(long totalX, long totalZ) {
        double caveBase, caveBranch;
        caveBase = noise3_ImproveXY(SEED ^ 0xCF990272F55A4A84L, totalX * CAVE_FREQUENCY, totalZ * CAVE_FREQUENCY, 0);
        caveBase += noise3_ImproveXY(SEED ^ 0x0D9C55A6491F3C39L, totalX * CAVE_FREQUENCY * 16, totalZ * CAVE_FREQUENCY * 16, 0) * 0.05;
        caveBase += noise3_ImproveXY(SEED ^ 0xA81519A78C475AB7L, totalX * CAVE_FREQUENCY * 32, totalZ * CAVE_FREQUENCY * 32, 0) * 0.01;
        caveBranch = noise3_ImproveXY(SEED ^ 0xA2A1FB20CFC873A1L, totalX * CAVE_FREQUENCY * 4, totalZ * CAVE_FREQUENCY * 4, 0);
        caveBranch += noise3_ImproveXY(SEED ^ 0xF0761EADF75A1B06L, totalX * CAVE_FREQUENCY * 64, totalZ * CAVE_FREQUENCY * 64, 0) * 0.01;
        return Math.min(Math.abs(caveBase), caveBranch * caveBranch + Math.abs(caveBase) * 0.25);
    }

    public static double caveHeight(long totalX, long totalZ) {
        double caveHeight;
        caveHeight = noise3_ImproveXY(SEED ^ 0x1918CD610F782144L, totalX * CAVE_HEIGHT_FREQUENCY, totalZ * CAVE_HEIGHT_FREQUENCY, 0);
        caveHeight += noise3_ImproveXY(SEED ^ 0x488C750B4BDB7E53L, totalX * CAVE_HEIGHT_FREQUENCY * 8, totalZ * CAVE_HEIGHT_FREQUENCY * 8, 0) * 0.125;
        return caveHeight;
    }


    private static final double TEMPERATURE_FREQUENCY = 1 / 32000.0;
    private static final double HUMIDITY_FREQUENCY = TEMPERATURE_FREQUENCY;
    private static final double HEIGHT_MAP_FREQUENCY = 1 / 6400.0;
    private static final double EROSION_FREQUENCY = 1 / 32000.0;
    private static final double CONTINENTAL_FREQUENCY = 1 / 128000.0;
    private static final double RIVER_FREQUENCY = 1 / 32000.0;
    private static final double RIDGE_FREQUENCY = 1 / 16300.0;
    private static final double CAVE_FREQUENCY = 1 / 6400.0;
    private static final double CAVE_HEIGHT_FREQUENCY = 1 / 6400.0;

    private static final double HEIGHT_MAP_MULTIPLIER = 250;
}
