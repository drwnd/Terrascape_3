package game.player.interaction;

import core.assets.AssetManager;
import core.assets.identifiers.ShaderIdentifier;
import core.renderables.UiButton;
import core.rendering_api.shaders.Shader;
import core.settings.IntSetting;
import core.settings.ToggleSetting;
import core.settings.optionSettings.Option;
import core.settings.stand_alones.StandAloneIntSetting;
import core.settings.stand_alones.StandAloneOptionSetting;
import core.settings.stand_alones.StandAloneToggleSetting;
import core.utils.MathUtils;
import core.utils.Saver;
import core.utils.Vector3l;

import game.items.ItemType;
import game.language.UiMessages;
import game.server.Chunk;
import game.server.materials_data.MaterialsData;
import game.server.generation.Structure;
import game.server.material.Properties;
import core.utils.MainThread;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import static game.utils.Constants.*;
import static org.lwjgl.opengl.GL46.*;

public abstract class ShapePlaceable extends Placeable {

    protected ShapePlaceable(ItemType itemType, ShaderIdentifier identifier, byte material) {
        super(itemType);
        this.shaderIdentifier = identifier;
        this.material = material;
        this.rotation = new StandAloneOptionSetting(null);
    }

    protected ShapePlaceable(ItemType itemType, ShaderIdentifier identifier, byte material, Option defaultRotation) {
        super(itemType);
        this.shaderIdentifier = identifier;
        this.material = material;
        this.rotation = new StandAloneOptionSetting(defaultRotation);
    }

    public final ShapePlaceable copyWithMaterial(byte material) {
        ShapePlaceable placeable = copyWithMaterialUnique(material);
        placeable.invert.setValue(invert.value());
        placeable.rotation.setValue(rotation.value());
        placeable.blockSize.setValue(blockSize.value());
        placeable.rotationPitch.setValue(rotationPitch.value());
        placeable.rotationYaw.setValue(rotationYaw.value());
        placeable.rotationRoll.setValue(rotationRoll.value());
        placeable.setBitMap(bitMap);
        return placeable;
    }

    public static ShapePlaceable load(Saver<?> saver, ShapePlaceable placeable) {
        placeable.invert.setValue(saver.loadBoolean());
        placeable.blockSize.setValue(saver.loadInt());
        placeable.rotationPitch.setValue(saver.loadInt());
        placeable.rotationYaw.setValue(saver.loadInt());
        placeable.rotationRoll.setValue(saver.loadInt());
        return placeable;
    }

    @Override
    public final void saveSelf(Saver<?> saver) {
        saveUnique(saver);
        saver.saveBoolean(invert.value());
        saver.saveInt(blockSize.value());
        saver.saveInt(rotationPitch.value());
        saver.saveInt(rotationYaw.value());
        saver.saveInt(rotationRoll.value());
    }

    @MainThread
    public final List<UiButton> getSettingButtons() {
        ArrayList<UiButton> settingElements = new ArrayList<>();

        for (ShapeSetting setting : settings) settingElements.add(setting.getSettingButton());

        for (UiButton element : settingElements) element.setScaleWithGuiSize(false);
        return settingElements;
    }

    public byte getMaterial() {
        return material;
    }

    public long[] getBitMap() {
        return bitMap;
    }

    @MainThread
    public Structure getSmallStructure() {
        long[] bitMap = new long[64];
        fillBitMap(bitMap, 16, true);
        return new Structure(4, material, bitMap);
    }

    @Override
    @MainThread
    public Structure getHeldStructure() {
        return new Structure(2, material, 2, 2, 2);
    }

    @Override
    public Matrix4f getModelMatrixWhenHeld(Vector3f handPosition, long currentGameTick, float gameTickFraction) {
        return super.getModelMatrixWhenHeld(handPosition, currentGameTick, gameTickFraction)
                .translate(0, 0, -2)
                .rotate((float) Math.PI * 0.25F, 1, 0, 0)
                .rotate((float) Math.PI * 0.25F, 0, 1, 0)
                .rotate((float) Math.PI * 0.25F, 0, 0, 1);
    }

    @Override
    @MainThread
    public void rotateForwards() {
        if (rotation.value() == null) return;
        rotation.setValue(rotation.value().next());
        updateBitMap(false);
    }

    @Override
    @MainThread
    public void rotateBackwards() {
        if (rotation.value() == null) return;
        rotation.setValue(rotation.value().previous());
        updateBitMap(false);
    }

    @MainThread
    public ShapePlaceable updateBitMap(boolean force) {
        int preferredSize = getPreferredSize(), preferredSizePowOf2 = MathUtils.nextLargestPowOf2(preferredSize);
        int settingsHash = settingsHash();
        if (force || isBitMapInValid(settingsHash, preferredSize)) {
            long[] bitMap = new long[Math.max(preferredSizePowOf2 * preferredSizePowOf2 * preferredSizePowOf2 >> 6, 1)];
            fillBitMap(bitMap, preferredSizePowOf2, false);
            this.bitMap = bitMap;
            this.settingsHash = settingsHash;
            this.preferredSize = preferredSize;
        }
        return this;
    }

    public ShapePlaceable setBitMapToFull() {
        int size = getPreferredSizePowOf2();
        long[] bitMap = new long[Math.max(1, size * size * size >> 6)];
        Arrays.fill(bitMap, -1L);
        setBitMap(bitMap);
        return this;
    }

    @MainThread
    public void delete() {
        AssetManager.delete(shaderIdentifier);
        glDeleteBuffers(buffer);
        bufferSize = -1;
    }

    public boolean isBitMapInvalid() {
        return isBitMapInValid(settingsHash(), getPreferredSize());
    }


    @Override
    public PlacingState getPlacingState(VoxelTarget currentTarget, boolean isLocked, boolean isRepeat) {
        return getDefaultPlacingState(currentTarget, isLocked, isRepeat);
    }

    @Override
    public Structure getStructure() {
        int preferredSize = getPreferredSizePowOf2();
        int preferredSizeBits = Integer.numberOfTrailingZeros(preferredSize);

        int lengthX = getLengthX(), lengthY = getLengthY(), lengthZ = getLengthZ();
        return new Structure(lengthX, lengthY, lengthZ, 0, 0, 0, preferredSizeBits, material, bitMap);
    }

    @Override
    public boolean intersectsAABB(Vector3l position, Vector3l min, Vector3l max) {
        if (Properties.hasProperties(material, NO_COLLISION)) return false;
        int preferredSize = getPreferredSize();

        int minX = Math.max(0, (int) (min.x - position.x)), maxX = Math.min((int) (max.x - position.x), preferredSize);
        int minY = Math.max(0, (int) (min.y - position.y)), maxY = Math.min((int) (max.y - position.y), preferredSize);
        int minZ = Math.max(0, (int) (min.z - position.z)), maxZ = Math.min((int) (max.z - position.z), preferredSize);

        for (int x = minX; x < maxX; x++)
            for (int y = minY; y < maxY; y++)
                for (int z = minZ; z < maxZ; z++) {
                    int bitMapIndex = MaterialsData.getUncompressedIndex(x, y, z);
                    if ((bitMap[bitMapIndex >> 6] & 1L << bitMapIndex) != 0) return true;
                }

        return false;
    }

    @Override
    public void place(Vector3l position, int lod) {
        throw new UnsupportedOperationException("Delegated to RepeatPlaceable");
    }

    @Override
    public void offsetPosition(Vector3l position, int targetedSide) {
        throw new UnsupportedOperationException("Delegated to RepeatPlaceable");
    }

    @Override
    public ArrayList<Chunk> getAffectedChunks() {
        throw new UnsupportedOperationException("Delegated to RepeatPlaceable");
    }

    @Override
    public void spawnParticles(Vector3l position) {
        throw new UnsupportedOperationException("Delegated to RepeatPlaceable");
    }

    @Override
    public final int getLengthX() {
        return getMax(X_COMPONENT);
    }

    @Override
    public final int getLengthY() {
        return getMax(Y_COMPONENT);
    }

    @Override
    public final int getLengthZ() {
        return getMax(Z_COMPONENT);
    }

    private int getMax(int component) {
        int lengthX = unrotatedLengthX(), lengthY = unrotatedLengthY(), lengthZ = unrotatedLengthZ();
        if (lengthX == 0 || lengthY == 0 || lengthZ == 0) return 0;
        Matrix4f rotationMatrix = getRotationMatrix(lengthX, lengthY, lengthZ);
        Vector4f max = new Vector4f(0), min = new Vector4f(0), current = new Vector4f();

        for (int x = 0; x <= lengthX; x += lengthX)
            for (int y = 0; y <= lengthY; y += lengthY)
                for (int z = 0; z <= lengthZ; z += lengthZ) {
                    current.set(x, y, z, 1).mul(rotationMatrix);
                    max.max(current);
                    min.min(current);
                }

        return (int) Math.ceil(max.get(component) - min.get(component));
    }

    public void playSounds(Vector3l position) {
        throw new UnsupportedOperationException("Delegated to RepeatPlaceable");
    }


    protected Option rotation() {
        return rotation.value();
    }

    protected abstract void saveUnique(Saver<?> saver);

    protected abstract ShapePlaceable copyWithMaterialUnique(byte material);

    protected abstract ShapeSetting[] getSettings();

    public abstract int unrotatedLengthX();

    public abstract int unrotatedLengthY();

    public abstract int unrotatedLengthZ();

    public ShapeSetting[] getAllSettings() {
        return settings;
    }

    protected void loadSettings() {
        ShapeSetting[] baseSettings = getSettings();
        int defaultSettingsCount = rotation.value() == null ? 5 : 6;
        settings = new ShapeSetting[baseSettings.length + defaultSettingsCount];
        System.arraycopy(baseSettings, 0, settings, defaultSettingsCount, baseSettings.length);

        settings[0] = new ShapeSetting(invert, UiMessages.INVERT_PLACEABLE, "invert");
        settings[1] = new ShapeSetting(blockSize, UiMessages.BLOCK_SIZE_OPTION, "blockSize");
        settings[2] = new ShapeSetting(rotationPitch, UiMessages.ROTATION_PITCH, null);
        settings[3] = new ShapeSetting(rotationYaw, UiMessages.ROTATION_YAW, null);
        settings[4] = new ShapeSetting(rotationRoll, UiMessages.ROTATION_ROLL, null);

        if (rotation.value() != null)
            settings[defaultSettingsCount - 1] = new ShapeSetting(rotation, UiMessages.SHAPE_ROTATION, "rotation");
    }

    protected void setShaderIdentifier(ShaderIdentifier shaderIdentifier) {
        AssetManager.delete(this.shaderIdentifier);
        this.shaderIdentifier = shaderIdentifier;
    }

    protected boolean isBitMapInValid(int settingsHash, int preferredSize) {
        return bitMap == null || settingsHash != this.settingsHash || this.preferredSize != preferredSize;
    }

    protected int settingsHash() {
        return Objects.hash((Object[]) settings);
    }

    protected void setBitMap(long[] bitMap) {
        this.bitMap = bitMap;
        settingsHash = settingsHash();
        preferredSize = getPreferredSize();
    }

    @MainThread
    protected void fillBitMap(long[] bitMap, int size, boolean forceSize) {
        int lengthX = forceSize ? size : Math.min(unrotatedLengthX(), size);
        int lengthY = forceSize ? size : Math.min(unrotatedLengthY(), size);
        int lengthZ = forceSize ? size : Math.min(unrotatedLengthZ(), size);
        if (lengthX <= 0 || lengthY <= 0 || lengthZ <= 0) {
            Arrays.fill(bitMap, 0L);
            return;
        }
        int numGroups = Math.max(1, size >> 4);
        int buffer = genBuffer(bitMap.length << 3);

        Matrix4f rotationMatrix = getRotationMatrix(lengthX, lengthY, lengthZ);
        Vector4f min = new Vector4f(0), current = new Vector4f();

        for (int x = 0; x <= lengthX; x += lengthX)
            for (int y = 0; y <= lengthY; y += lengthY)
                for (int z = 0; z <= lengthZ; z += lengthZ)
                    min.min(current.set(x, y, z, 1).mul(rotationMatrix));
        rotationMatrix.invert().translate(min.x, min.y, min.z);

        Shader shader = AssetManager.get(shaderIdentifier);
        shader.bind();
        for (ShapeSetting setting : settings) setting.setUniform(shader);
        shader.setUniform("size",
                forceSize ? size : unrotatedLengthX(),
                forceSize ? size : unrotatedLengthY(),
                forceSize ? size : unrotatedLengthZ());
        shader.setUniform("rotationMatrix", rotationMatrix);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, buffer);
        glDispatchCompute(numGroups, numGroups, numGroups);

        glGetBufferSubData(GL_SHADER_STORAGE_BUFFER, 0, bitMap);
    }

    private Matrix4f getRotationMatrix(int unrotatedLengthX, int unrotatedLengthY, int unrotatedLengthZ) {
        return new Matrix4f()
                .translate(unrotatedLengthX >> 1, unrotatedLengthY >> 1, unrotatedLengthZ >> 1)
                .rotate((float) Math.toRadians(rotationYaw.value()), 0, 1, 0)
                .rotate((float) Math.toRadians(rotationRoll.value()), 0, 0, 1)
                .rotate((float) Math.toRadians(rotationPitch.value()), 1, 0, 0)
                .translate(-unrotatedLengthX >> 1, -unrotatedLengthY >> 1, -unrotatedLengthZ >> 1);
    }

    @MainThread
    private int genBuffer(int size) {
        if (size == bufferSize) return buffer;
        glDeleteBuffers(buffer);
        buffer = glGenBuffers();
        bufferSize = size;
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, buffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, size, GL_STREAM_READ);
        return buffer;
    }


    private int buffer, bufferSize = -1;
    protected int settingsHash, preferredSize;
    protected long[] bitMap;
    private final byte material;
    protected ShapeSetting[] settings;

    final IntSetting rotationPitch = new StandAloneIntSetting(0, 360, 0);
    final IntSetting rotationYaw = new StandAloneIntSetting(0, 360, 0);
    final IntSetting rotationRoll = new StandAloneIntSetting(0, 360, 0);
    final IntSetting blockSize = new StandAloneIntSetting(1, 32, 1);
    final ToggleSetting invert = new StandAloneToggleSetting(false);
    private final StandAloneOptionSetting rotation;
    private ShaderIdentifier shaderIdentifier;
}
