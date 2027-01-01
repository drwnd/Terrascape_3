package core.rendering_api;

import core.assets.AssetManager;
import core.renderables.Renderable;
import core.settings.CoreFloatSettings;
import core.settings.CoreIntSettings;
import core.settings.CoreToggleSettings;
import core.settings.Settings;
import core.sound.Sound;
import core.utils.MainThread;

import org.joml.Vector2f;
import org.joml.Vector2i;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.GLDebugMessageCallback;
import org.lwjgl.stb.STBImageWrite;
import org.lwjgl.system.MemoryUtil;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;

import static org.lwjgl.opengl.GL46.*;
import static org.lwjgl.glfw.GLFW.*;

public final class Window {

    private Window() {
    }

    @MainThread
    public static void init(String title) {
        Sound.init();
        Window.maximized = true;

        GLFWErrorCallback.createPrint(System.err).set();

        if (glfwPlatformSupported(GLFW_PLATFORM_X11)) glfwInitHint(GLFW_PLATFORM, GLFW_PLATFORM_X11);
        if (!glfwInit()) throw new IllegalStateException("Unable to initialize GLFW");

        createWindow(title);
        capabilities = GL.createCapabilities();

        if (CoreToggleSettings.ENABLE_OPENGL_DEBUG_CONTEXT.value()) {
            glDebugMessageCallback(Window::debugMessageCallback, 0);
            glDebugMessageControl(GL_DONT_CARE, GL_DONT_CARE, GL_DONT_CARE, (IntBuffer) null, true);
        }

        glClearColor(0, 0, 0, 1);
        glClipControl(GL_LOWER_LEFT, GL_ZERO_TO_ONE);
        glClearDepth(0.0F);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_GREATER);
        glEnable(GL_CULL_FACE);
        glEnable(GL_DEBUG_OUTPUT_SYNCHRONOUS);
        glCullFace(GL_BACK);
    }

    @MainThread
    public static void renderLoop() {
        while (!glfwWindowShouldClose(window)) {
            if (renderablesStack.isEmpty()) throw new IllegalStateException("You must push a Renderable to render things.");
            try {
                long start = System.nanoTime();
                if (vSync != (CoreIntSettings.TARGET_FPS.value() == CoreIntSettings.TARGET_FPS.min())) setSwapInterval();

                glViewport(0, 0, width, height);
                glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT | GL_STENCIL_BUFFER_BIT);
                Renderable renderable = renderablesStack.getLast();
                renderable.render(new Vector2f(0.0F, 0.0F), new Vector2f(1.0F, 1.0F));

                frameTime = (long) (frameTime * 0.975 + (System.nanoTime() - start) * 0.025);

                glfwSwapBuffers(window);
                glfwPollEvents();
                AssetManager.deletePending();
                waitForCustomFramerate(start);
            } catch (Exception exception) {
                handleException(exception);
            }
        }
    }

    @MainThread
    public static void toggleFullScreen() {
        maximized = !maximized;
        long monitor = glfwGetPrimaryMonitor();
        GLFWVidMode vidMode = glfwGetVideoMode(monitor);
        if (vidMode == null) throw new RuntimeException("Could not get video mode");

        if (maximized) glfwSetWindowMonitor(window, monitor, 0, 0, vidMode.width(), vidMode.height(), GLFW_DONT_CARE);
        else {
            glfwRestoreWindow(window);
            glfwSetWindowMonitor(window, MemoryUtil.NULL, width / 4, height / 4, width / 2, height / 2, GLFW_DONT_CARE);
        }
    }

    @MainThread
    public static Path takeScreenShot() {
        File screenshotFolder = Path.of("Screenshots").toFile();
        if (!screenshotFolder.exists() && !screenshotFolder.mkdir()) return null;

        String name = new Date().toString().replace(':', '_') + ".png";
        Path filepath = Path.of("Screenshots", name);

        Debug.clearErrors();
        ByteBuffer screenshot = ByteBuffer.allocateDirect(width * height * 3);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
        glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
        glReadnPixels(0, 0, width, height, GL_RGB, GL_UNSIGNED_BYTE, screenshot);

        if (Debug.getError() != GL_NO_ERROR) return null;
        STBImageWrite.stbi_flip_vertically_on_write(true);
        boolean success = STBImageWrite.stbi_write_png(filepath.toString(), width, height, 3, screenshot, 3 * width);
        return success ? filepath : null;
    }

    @MainThread
    public static void cleanUp() {
        Settings.writeToFile();
        AssetManager.cleanUp();
        glfwDestroyWindow(window);
        Sound.cleanUp();
    }

    public static Vector2f toPixelCoordinate(Vector2f position, boolean scalesWithGuiSize) {
        float guiSize = scalesWithGuiSize ? CoreFloatSettings.GUI_SIZE.value() : 1.0F;
        return position.mul(guiSize).add((1 - guiSize) * 0.5F, (1 - guiSize) * 0.5F).mul(Window.getWidth(), Window.getHeight());
    }

    public static Vector2f toPixelSize(Vector2f size, boolean scalesWithGuiSize) {
        float guiSize = scalesWithGuiSize ? CoreFloatSettings.GUI_SIZE.value() : 1.0F;
        return size.mul(Window.getWidth(), Window.getHeight()).mul(guiSize);
    }

    public static int getWidth() {
        return width;
    }

    public static int getHeight() {
        return height;
    }

    public static float getAspectRatio() {
        return (float) width / height;
    }

    public static long getWindow() {
        return window;
    }

    public static long getCPUFrameTime() {
        return frameTime;
    }

    @MainThread
    public static void pushRenderable(Renderable element) {
        renderablesStack.add(element);
        element.setOnTop();
        glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
    }

    @MainThread
    public static void popRenderable() {
        renderablesStack.removeLast().delete();
        if (renderablesStack.isEmpty()) glfwSetWindowShouldClose(window, true);
        else renderablesStack.getLast().setOnTop();
    }

    public static Renderable topRenderable() {
        return renderablesStack.getLast();
    }

    public static Input getInput() {
        return input;
    }

    @MainThread
    public static void setInput(Input input) {
        Window.input.unset();
        Window.input = input;
        input.setInputMode();
        close(glfwSetCursorPosCallback(window, (long window, double xPos, double yPos) -> {
            try {
                standardInput.cursorPosCallback(window, xPos, yPos);
                input.cursorPosCallback(window, xPos, yPos);
            } catch (Exception exception) {
                handleException(exception);
            }
        }));
        close(glfwSetMouseButtonCallback(window, (long window, int button, int action, int mods) -> {
            try {
                standardInput.mouseButtonCallback(window, button, action, mods);
                input.mouseButtonCallback(window, button, action, mods);
            } catch (Exception exception) {
                handleException(exception);
            }
        }));
        close(glfwSetScrollCallback(window, (long window, double xScroll, double yScroll) -> {
            try {
                standardInput.scrollCallback(window, xScroll, yScroll);
                input.scrollCallback(window, xScroll, yScroll);
            } catch (Exception exception) {
                handleException(exception);
            }
        }));
        close(glfwSetKeyCallback(window, (long window, int key, int scancode, int action, int mods) -> {
            try {
                standardInput.keyCallback(window, key, scancode, action, mods);
                input.keyCallback(window, key, scancode, action, mods);
            } catch (Exception exception) {
                handleException(exception);
            }
        }));
        close(glfwSetCharCallback(window, (long window, int codePoint) -> {
            try {
                standardInput.charCallback(window, codePoint);
                input.charCallback(window, codePoint);
            } catch (Exception exception) {
                handleException(exception);
            }
        }));
    }

    public static boolean isMaximized() {
        return maximized;
    }

    public static void setCrashCallback(CrashCallback crashCallback) {
        Window.crashCallback = crashCallback;
    }

    public static GLCapabilities getCapabilities() {
        return capabilities;
    }

    @MainThread
    private static void createWindow(String title) {
        glfwDefaultWindowHints();
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        glfwWindowHint(GLFW_RESIZABLE, GLFW_TRUE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 6);
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
        glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
        if (CoreToggleSettings.ENABLE_OPENGL_DEBUG_CONTEXT.value()) glfwWindowHint(GLFW_OPENGL_DEBUG_CONTEXT, GLFW_TRUE);

        GLFWVidMode vidMode = glfwGetVideoMode(glfwGetPrimaryMonitor());
        if (vidMode == null) throw new RuntimeException("Could not get video mode");

        if (maximized) {
            window = glfwCreateWindow(vidMode.width(), vidMode.height(), title, glfwGetPrimaryMonitor(), MemoryUtil.NULL);
            width = vidMode.width();
            height = vidMode.height();
        } else {
            width = vidMode.width() / 2;
            height = vidMode.height() / 2;
            window = glfwCreateWindow(width, height, title, MemoryUtil.NULL, MemoryUtil.NULL);
            glfwSetWindowPos(window, (vidMode.width() - width) / 2, (vidMode.height() - height) / 2);
        }

        if (window == MemoryUtil.NULL) throw new RuntimeException("Failed to create GLFW window");

        close(glfwSetFramebufferSizeCallback(window, (long _, int width, int height) -> {
            try {
                Window.width = width;
                Window.height = height;
                Vector2i size = new Vector2i(width, height);
                for (Renderable renderable : renderablesStack) renderable.resize(size, 1.0F, 1.0F);
            } catch (Exception exception) {
                handleException(exception);
            }
        }));

        glfwMakeContextCurrent(window);
        glfwShowWindow(window);
        setSwapInterval();
    }

    @MainThread
    private static void handleException(Exception exception) {
        CrashAction action = crashCallback.notify(exception);
        switch (action) {
            case PRINT -> Debug.err(exception);
            case CLOSE -> glfwSetWindowShouldClose(window, true);
            case THROW -> throw new RuntimeException(exception);
            case PRINT_AND_CLOSE -> {
                Debug.err(exception);
                glfwSetWindowShouldClose(window, true);
            }
        }
    }

    @MainThread
    private static void setSwapInterval() {
        vSync = CoreIntSettings.TARGET_FPS.value() == CoreIntSettings.TARGET_FPS.min();
        boolean adaptiveVSyncSupported = glfwExtensionSupported("WGL_EXT_swap_control_tear") || glfwExtensionSupported("GLX_EXT_swap_control_tear");
        int vSyncSwapInterval = adaptiveVSyncSupported ? -1 : 1;
        glfwSwapInterval(vSync ? vSyncSwapInterval : 0);
    }

    @MainThread
    private static void waitForCustomFramerate(long frameStart) {
        int targetPFS = CoreIntSettings.TARGET_FPS.value();
        if (vSync || targetPFS == CoreIntSettings.TARGET_FPS.min() || targetPFS == CoreIntSettings.TARGET_FPS.max()) return;

        long targetFrameTime = 1_000_000_000L / targetPFS;
        long currentFrameTime = System.nanoTime() - frameStart;
        if (currentFrameTime > targetFrameTime) return;

        long toWaitMillis = (targetFrameTime - currentFrameTime) / 1_000_000;
        int toWaitNanos = (int) ((targetFrameTime - currentFrameTime) % 1_000_000) / 2;
        try {
            Thread.sleep(toWaitMillis, toWaitNanos);
        } catch (InterruptedException _) {

        }
        long targetFrameEndTime = frameStart + targetFrameTime;
        while (System.nanoTime() < targetFrameEndTime) ;
    }

    private static void close(AutoCloseable autoCloseable) {
        if (autoCloseable != null) {
            try {
                autoCloseable.close();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }

    private static void debugMessageCallback(int source, int type, int id, int severity, int length, long messageAddress, long userParam) {
        boolean isHighSeverity = severity == GL_DEBUG_SEVERITY_HIGH || type == GL_DEBUG_TYPE_UNDEFINED_BEHAVIOR;
        boolean isLowSeverity = !isHighSeverity && severity == GL_DEBUG_SEVERITY_NOTIFICATION || severity == GL_DEBUG_SEVERITY_LOW || severity == GL_DEBUG_SEVERITY_MEDIUM;
        if (isLowSeverity && knownDebugCallbacks.contains(id)) return;
        knownDebugCallbacks.add(id);
        String formattedMessage = Debug.debugMessageToString(source, type, id, severity, GLDebugMessageCallback.getMessage(length, messageAddress));
        if (isHighSeverity) Debug.err(new Exception(formattedMessage));
        else if (isLowSeverity) Debug.log(new Exception(formattedMessage));
    }

    private static final ArrayList<Renderable> renderablesStack = new ArrayList<>();
    private static final StandardWindowInput standardInput = new StandardWindowInput();
    private static final HashSet<Integer> knownDebugCallbacks = new HashSet<>();

    private static int width, height;
    private static long window;
    private static boolean maximized, vSync = true;
    private static long frameTime = 0L;

    private static Input input = standardInput;
    private static CrashCallback crashCallback = _ -> CrashAction.PRINT_AND_CLOSE;
    private static GLCapabilities capabilities;
}
