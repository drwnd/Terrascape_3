package core.rendering_api.shaders;

import core.assets.Asset;

import core.assets.Texture;
import core.rendering_api.Debug;
import core.utils.MainThread;
import core.utils.Vector3l;

import org.joml.*;
import org.lwjgl.system.MemoryStack;

import java.awt.*;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.regex.Pattern;

import static org.lwjgl.opengl.GL46.*;

public abstract class Shader implements Asset {

    static final Path SHADER_FOLDER_PATH = Path.of("shaders");


    @MainThread
    public Shader() {
        try {
            programID = createProgram();
        } catch (Exception exception) {
            throw new RuntimeException(exception);
        }
    }

    @MainThread
    public void bind() {
        glUseProgram(programID);
        textureIndex = GL_TEXTURE0;
    }

    @MainThread
    public void setTextureUniform(String uniformName, int textureTarget, int texture) {
        if (textureIndex > GL_TEXTURE31) throw new IllegalStateException("Can't bind more than 32 textures");
        setUniform(uniformName, textureIndex - GL_TEXTURE0);
        glActiveTexture(textureIndex);
        glBindTexture(textureTarget, texture);
        textureIndex++;
    }

    @MainThread
    public void setTextureUniform(String uniformName, Texture texture) {
        if (textureIndex > GL_TEXTURE31) throw new IllegalStateException("Can't bind more than 32 textures");
        setUniform(uniformName, textureIndex - GL_TEXTURE0);
        glActiveTexture(textureIndex);
        texture.bind();
        textureIndex++;
    }

    @MainThread
    public void setUniform(String uniformName, Matrix4f value) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            glUniformMatrix4fv(getUniform(uniformName), false, value.get(stack.mallocFloat(16)));
        }
    }

    @MainThread
    public void setUniform(String uniformName, Matrix4f[] values) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer buffer = stack.mallocFloat(16 * values.length);
            for (int index = 0; index < values.length; index++) values[index].get(index * 16, buffer);
            glUniformMatrix4fv(getUniform(uniformName), false, buffer);
        }
    }

    @MainThread
    public void setUniform(String uniformName, Matrix3f value) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            glUniformMatrix3fv(getUniform(uniformName), false, value.get(stack.mallocFloat(9)));
        }
    }

    @MainThread
    public void setUniform(String uniformName, int[] data) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer buffer = stack.mallocInt(data.length).put(data).flip();
            glUniform1iv(getUniform(uniformName), buffer);
        }
    }

    @MainThread
    public void setUniform(String uniformName, float[] data) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer buffer = stack.mallocFloat(data.length).put(data).flip();
            glUniform1fv(getUniform(uniformName), buffer);
        }
    }

    @MainThread
    public void setUniform(String uniformName, Color color) {
        glUniform3f(getUniform(uniformName), color.getRed() * 0.003921569F, color.getGreen() * 0.003921569F, color.getBlue() * 0.003921569F);
    }

    @MainThread
    public void setUniform(String uniformName, boolean value) {
        glUniform1i(getUniform(uniformName), value ? 1 : 0);
    }


    @MainThread
    public void setUniform(String uniformName, int value) {
        glUniform1i(getUniform(uniformName), value);
    }

    @MainThread
    public void setUniform(String uniformName, int x, int y) {
        glUniform2i(getUniform(uniformName), x, y);
    }

    @MainThread
    public void setUniform(String uniformName, int x, int y, int z) {
        glUniform3i(getUniform(uniformName), x, y, z);
    }

    @MainThread
    public void setUniform(String uniformName, int x, int y, int z, int w) {
        glUniform4i(getUniform(uniformName), x, y, z, w);
    }

    @MainThread
    public void setUniform(String uniformName, Vector2i value) {
        glUniform2i(getUniform(uniformName), value.x, value.y);
    }

    @MainThread
    public void setUniform(String uniformName, Vector3i value) {
        glUniform3i(getUniform(uniformName), value.x, value.y, value.z);
    }

    @MainThread
    public void setUniform(String uniformName, Vector4i value) {
        glUniform4i(getUniform(uniformName), value.x, value.y, value.z, value.w);
    }

    @MainThread
    public void setUniform(String uniformName, long value) {
        glUniform1i(getUniform(uniformName), (int) value);
    }

    @MainThread
    public void setUniform(String uniformName, long x, long y) {
        glUniform2i(getUniform(uniformName), (int) x, (int) y);
    }

    @MainThread
    public void setUniform(String uniformName, long x, long y, long z) {
        glUniform3i(getUniform(uniformName), (int) x, (int) y, (int) z);
    }

    @MainThread
    public void setUniform(String uniformName, Vector3l value) {
        glUniform3i(getUniform(uniformName), (int) value.x, (int) value.y, (int) value.z);
    }


    @MainThread
    public void setUniform(String uniformName, float value) {
        glUniform1f(getUniform(uniformName), value);
    }

    @MainThread
    public void setUniform(String uniformName, float x, float y) {
        glUniform2f(getUniform(uniformName), x, y);
    }

    @MainThread
    public void setUniform(String uniformName, float x, float y, float z) {
        glUniform3f(getUniform(uniformName), x, y, z);
    }

    @MainThread
    public void setUniform(String uniformName, float x, float y, float z, float w) {
        glUniform4f(getUniform(uniformName), x, y, z, w);
    }

    @MainThread
    public void setUniform(String uniformName, Vector2f value) {
        glUniform2f(getUniform(uniformName), value.x, value.y);
    }

    @MainThread
    public void setUniform(String uniformName, Vector3f value) {
        glUniform3f(getUniform(uniformName), value.x, value.y, value.z);
    }

    @MainThread
    public void setUniform(String uniformName, Vector4f value) {
        glUniform4f(getUniform(uniformName), value.x, value.y, value.z, value.w);
    }


    @Override
    @MainThread
    public void delete() {
        uniforms.clear();
        if (programID != 0) glDeleteProgram(programID);
    }

    public int getNextAvailableTextureIndex() {
        return textureIndex;
    }


    @MainThread
    static int createProgram() throws Exception {
        int programID = glCreateProgram();
        if (programID == 0) throw new Exception("Could not create Shader");
        return programID;
    }

    @MainThread
    static int createShader(String shaderCode, int shaderType, int programID) throws Exception {
        int shaderID = glCreateShader(shaderType);
        if (shaderID == 0) throw new Exception("Error creating shader. Type: " + shaderType);

        glShaderSource(shaderID, shaderCode);
        glCompileShader(shaderID);

        if (glGetShaderi(shaderID, GL_COMPILE_STATUS) == 0) {
            Exception exception = new Exception("Error compiling shader code: Type: " + shaderType + "Info: " + glGetShaderInfoLog(shaderID, 1024));
            glDeleteShader(shaderID);
            throw exception;
        }

        glAttachShader(programID, shaderID);
        glDeleteShader(shaderID);

        return shaderID;
    }

    @MainThread
    void createUniforms(String shaderCode, String shaderName) {
        String[] lines = shaderCode.split("\n");

        for (String line : lines) {
            String stripped = strip(line);
            if (!stripped.startsWith("uniform")) continue;

            String uniformName = stripped.split(" ")[2];
            createUniform(uniformName, shaderName);
        }
    }

    @MainThread
    private void createUniform(String uniformName, String shaderName) {
        int uniformLocation = glGetUniformLocation(programID, uniformName);
        if (uniformLocation == -1) Debug.err("Could not find uniform %s in shader %s%n", uniformName, shaderName);
        uniforms.put(uniformName, uniformLocation);
        Debug.log("-Created uniform %s with binding %s%n", uniformName, uniformLocation);
    }

    @MainThread
    private int getUniform(String uniformName) {
        Integer location = uniforms.get(uniformName);
        return location == null ? -1 : location;
    }

    private static String strip(String line) {
        line = line.strip();                                                           // Remove accidental white space
        line = REMOVE_SEMICOLON.matcher(line).replaceAll("");               // Remove trailing semicolon
        line = REMOVE_ARRAY_DECLARATION.matcher(line).replaceAll("");       // Remove Array declarations (C-Style ones would cause problems)
        line = REMOVE_UNNECESSARY_WHITESPACE.matcher(line).replaceAll(" "); // Remove unnecessary white space
        return line;
    }

    private static final Pattern REMOVE_SEMICOLON = Pattern.compile(";");
    private static final Pattern REMOVE_ARRAY_DECLARATION = Pattern.compile("\\[.*]");
    private static final Pattern REMOVE_UNNECESSARY_WHITESPACE = Pattern.compile(" +");

    protected final int programID;
    private final HashMap<String, Integer> uniforms = new HashMap<>();
    private int textureIndex;
}
