package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.moulberry.flashback.Flashback;
import com.moulberry.flashback.record.Recorder;
import dev.tatutoriku.flashbackpov.track.Motion;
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
 * Live recording side. Owns the {@link Capture} of Flashback's current recorder and redirects the HUD
 * and menus into its transparent layer on frames that take a UI sample. Render thread only.
 */
public final class PovCapture {
    private static Capture capture;
    /** True while vanilla HUD and menu draws are redirected into the capture layer. */
    private static boolean capturing;
    private static float replayBlur;
    private static boolean recording, hudOnly, hasVignette;
    private static final GuiRenderState vignette = new GuiRenderState();
    private static final GuiRenderState hud = new GuiRenderState();

    // Values vanilla used for the current world frame, sampled once the HUD begins.
    private static Motion.View view;
    private static float fov;
    private static Motion.Hand mainHand, offHand;

    private PovCapture() {}

    static void beginWorld() {
        replayBlur = 0;
        recording = hudOnly = hasVignette = false;
        view = null;
        mainHand = offHand = null;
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
        capture.sampleMotion(mc, view, mainHand, offHand, main.width, main.height);
        boolean stableMenu = mc.gui.screen() != null && FlashbackPov.settings.screens
                && (pausedMenu || mc.options.getMenuBackgroundBlurriness() > 0);
        if (capture.prepareUi(stableMenu)) {
            capture.begin(main.width, main.height);
            capturing = true;
        }
    }

    public static RenderTarget target(RenderTarget main) {
        return capturing ? capture.activeLayer() : main;
    }

    public static void blurMenu(Runnable blur) {
        int radius = Minecraft.getInstance().options.getMenuBackgroundBlurriness();
        if (!capturing || radius < 1) {
            blur.run();
            return;
        }
        UiBlit.composite(capture.activeLayer(), Minecraft.getInstance().gameRenderer.mainRenderTarget());
        blur.run();
        capture.beginMenu(radius);
    }

    private static void finish() {
        if (!capturing) return;
        capturing = false;
        Minecraft mc = Minecraft.getInstance();
        try {
            capture.sample();
        } catch (RuntimeException e) {
            capture.failed = true;
            FlashbackPov.LOG.error("Failed to read the UI layer", e);
        } finally {
            // With blur, the live HUD was already composited before the menu opened.
            UiBlit.composite(capture.activeLayer(), mc.gameRenderer.mainRenderTarget());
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
