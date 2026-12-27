package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.moulberry.flashback.Flashback;
import com.moulberry.flashback.record.Recorder;
import dev.tatutoriku.flashbackpov.track.Motion;
import dev.tatutoriku.flashbackpov.track.Track;
import dev.tatutoriku.flashbackpov.mixin.GuiRendererAccess;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import org.joml.Matrix4fc;

/**
 * Live recording side. Owns the {@link Capture} of Flashback's current recorder and mirrors the HUD
 * and menus into its transparent layer on frames that take a UI sample. Render thread only.
 */
public final class PovCapture {
    private static Capture capture;
    private static Track.Crosshair crosshair;
    /** True while vanilla HUD and menu draws are mirrored into the capture layer. */
    private static boolean capturing;
    private static float replayBlur;
    private static boolean recording, hudOnly, hasVignette;
    private static final GuiRenderState vignette = new GuiRenderState();
    private static final GuiRenderState hud = new GuiRenderState();

    // Values vanilla used for the current world frame, sampled once the HUD begins.
    private static Motion.View view;
    private static float fov;
    private static Motion.Hand mainHand, offHand;
    private static Motion.Sway sway;

    private PovCapture() {}

    static void beginWorld() {
        crosshair = null;
        replayBlur = 0;
        recording = hudOnly = hasVignette = false;
        view = null;
        mainHand = offHand = null;
        sway = null;
    }

    static void recordFov(double value) { fov = (float)value; }

    public static boolean wantsCamera() {
        var recorder = Flashback.RECORDER;
        return FlashbackPov.settings.camera && PovRecording.active(recorder)
                && (capture == null || capture.recorder != recorder || capture.needsMotion(Minecraft.getInstance()));
    }

    public static void recordView(Matrix4fc transform) {
        var mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.mainCamera();
        if (camera.entity() != mc.player || !mc.options.getCameraType().isFirstPerson()) return;
        var p = camera.position();
        view = Motion.View.capture(p.x, p.y, p.z, camera.yRot(), camera.xRot(), fov, transform);
    }

    static void recordSway(float pitch, float yaw) {
        if (view != null) sway = Motion.Sway.of(pitch, yaw);
    }

    static void recordHand(AbstractClientPlayer player, boolean main, float swing, float equip) {
        if (!PovRecording.active(Flashback.RECORDER)) return;
        var mc = Minecraft.getInstance();
        if (player != mc.player || !mc.options.getCameraType().isFirstPerson()
                || mc.gameRenderer.mainCamera().entity() != player) return;
        if (main) mainHand = Motion.Hand.of(swing, equip);
        else offHand = Motion.Hand.of(swing, equip);
    }

    public static void endTick(Recorder recorder, boolean close) {
        if (capture != null && capture.recorder == recorder) capture.endTick(close);
    }

    static void stopSegment(Recorder recorder) {
        if (capture != null && capture.recorder == recorder) capture.stopSegment();
    }

    public static void release(Recorder recorder) {
        if (capture != null && capture.recorder == recorder) close();
    }

    // Extraction precedes world rendering. Keep the vignette on the world, and isolate the
    // HUD from menus when the user disabled screen recording.
    public static GuiGraphicsExtractor hud(GuiGraphicsExtractor graphics) {
        var mc = Minecraft.getInstance();
        var recorder = Flashback.RECORDER;
        recording = PovRecording.active(recorder) && recorder.readyToWrite() && !recorder.isPaused()
                && mc.player != null && (!mc.isPaused() || PovRecording.pausedScreen(mc, recorder))
                && mc.gui.overlay() == null && !(mc.gui.screen() instanceof LevelLoadingScreen);
        hudOnly = recording && !FlashbackPov.settings.screens;
        return hudOnly ? separate(hud, graphics) : graphics;
    }

    private static final GuiRenderState reticle = new GuiRenderState();

    public static GuiGraphicsExtractor crosshair(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
        if (!recording) return graphics;
        var window = Minecraft.getInstance().getWindow();
        float scale = (float)window.getGuiScale();
        crosshair = Track.Crosshair.at(x, y, w, h, window.getWidth() / scale, window.getHeight() / scale);
        return separate(reticle, graphics);
    }

    public static GuiGraphicsExtractor vignette(GuiGraphicsExtractor graphics) {
        hasVignette = recording;
        return recording ? separate(vignette, graphics) : graphics;
    }

    private static GuiGraphicsExtractor separate(GuiRenderState state, GuiGraphicsExtractor graphics) {
        state.reset();
        return new GuiGraphicsExtractor(Minecraft.getInstance(), state, graphics.mouseX(), graphics.mouseY());
    }

    private static void drawLayer(GuiRenderer gui, GuiRenderState state) {
        var access = (GuiRendererAccess)gui;
        var previous = access.pov$state();
        access.pov$state(state);
        try {
            gui.render();
        } finally {
            access.pov$state(previous);
        }
    }

    static void scheduleBlur(float radius) { replayBlur = radius; }

    public static void draw(GuiRenderer gui, Runnable draw) {
        if (replayBlur > 0) UiBlit.blurWorld(replayBlur);
        if (hasVignette) drawLayer(gui, vignette);
        if (crosshair != null) drawLayer(gui, reticle);
        if (recording) beginHud(Minecraft.getInstance());
        if (hudOnly) {
            drawLayer(gui, hud);
            finish();
        }
        draw.run();
        finish();
    }

    private static void beginHud(Minecraft mc) {
        var recorder = Flashback.RECORDER;
        if (capture != null && capture.recorder != recorder) close();
        boolean pausedMenu = PovRecording.pausedScreen(mc, recorder);
        if (!PovRecording.active(recorder) || !recorder.readyToWrite() || recorder.isPaused()
                || mc.player == null || (mc.isPaused() && !pausedMenu)
                || mc.gui.overlay() != null || mc.gui.screen() instanceof LevelLoadingScreen)
            return;

        var main = mc.gameRenderer.mainRenderTarget();
        if (main.width <= 0 || main.height <= 0) return;
        if (capture == null) capture = new Capture(recorder, main.width, main.height);
        capture.sampleMotion(mc, view, mainHand, offHand, sway, main.width, main.height);
        if (capture.prepareUi()) {
            capture.begin(main.width, main.height);
            capturing = true;
        }
    }

    public static RenderTarget recordingLayer() {
        return capturing ? capture.activeLayer() : null;
    }

    public static void blurMenu(Runnable blur) {
        int radius = Minecraft.getInstance().options.getMenuBackgroundBlurriness();
        if (!capturing || radius < 1) {
            blur.run();
            return;
        }
        blur.run();
        capture.beginMenu(radius);
    }

    private static void finish() {
        if (!capturing) return;
        capturing = false;
        try {
            capture.sample(crosshair);
        } catch (RuntimeException e) {
            capture.failed = true;
            FlashbackPov.LOG.error("Failed to read the UI layer", e);
        }
    }

    /** Flashback can keep one recorder across server transfers. Preserve its writer and cursor IDs. */
    static void disconnect() {
        if (capture != null && capture.recorder == Flashback.RECORDER) capture.stopSegment();
        else close();
    }

    static void close() {
        capturing = false;
        if (capture != null) capture.close();
        capture = null;
        beginWorld();
    }
}
