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
import net.minecraft.client.gui.screens.WinScreen;
import dev.tatutoriku.flashbackpov.mixin.WinScreenAccess;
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
    private static boolean capturing, drawingPatches;
    private static dev.tatutoriku.flashbackpov.track.HudTrack.Snapshot mixed;
    public static boolean drawingPatches() { return drawingPatches; }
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

    private static float portal, phase;
    private static boolean fire;

    public static float portal(float intensity) {
        var effects = PovRenderer.effects();
        if (effects != null) return effects.portal();
        portal = Math.clamp(intensity, 0f, 1f);
        return intensity;
    }

    public static void phase(float value) { phase = value; }
    public static void fire(boolean value) { fire = value; }

    private static Motion.Credits credits;

    static boolean isEndPoem(Minecraft mc) {
        return FlashbackPov.settings.hudCommands && FlashbackPov.settings.screens
                && mc.gui.screen() instanceof WinScreen win
                && win.getClass() == WinScreen.class && ((WinScreenAccess)win).pov$poem()
                && win.width > 0 && win.height > 0;
    }

    static Motion.Effects effects(boolean transition) {
        return new Motion.Effects(fire, portal, portal > 0 ? phase : 0, transition, credits);
    }

    static void beginWorld() {
        mixed = null;
        HudCommands.begin(null);
        credits = null;
        portal = phase = 0;
        fire = false;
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
                && (capture == null || capture.recorder != recorder || capture.needsMotion());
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

    static void sound(String name, String source, float volume, float pitch) {
        var recorder = Flashback.RECORDER;
        if (capture != null && capture.recorder == recorder && PovRecording.active(recorder)
                && !recorder.isPaused()) capture.sound(name, source, volume, pitch);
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
        var output = hudOnly ? separate(hud, graphics) : graphics;
        if (recording && FlashbackPov.settings.hudCommands)
            HudCommands.begin(output);
        return output;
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
        if (recording) beginHud(Minecraft.getInstance(), hudOnly ? hud : ((GuiRendererAccess)gui).pov$state());
        if (hudOnly) {
            drawLayer(gui, hud);
            finish(gui);
        }
        draw.run();
        finish(gui);
    }

    private static void beginHud(Minecraft mc, GuiRenderState state) {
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
        // The End sky shader changes every pixel. Record the actual post-extraction
        // scroll instead of saturating the readback queue with full-screen images.
        if (isEndPoem(mc) && mc.gui.screen() instanceof WinScreen win) {
            credits = new Motion.Credits(((WinScreenAccess)win).pov$scroll(), win.width, win.height);
        }
        capture.sampleMotion(mc, view, mainHand, offHand, sway, main.width, main.height);
        if (credits == null && capture.prepareUi()) {
            var commands = FlashbackPov.settings.hudCommands ? HudCommands.finish(state, crosshair) : null;
            if (commands != null && capture.canWriteCommands()) {
                if (commands.atlas() == null) {
                    if (capture.commands(commands)) return;
                } else {
                    // Stay within the selected image budget even for very large previews.
                    var patches = HudCommands.patches();
                    double ratio = FlashbackPov.settings.quality.scale(main.width, main.height);
                    if ((long)patches.width()*patches.height() < ratio*main.width*ratio*main.height)
                        mixed = commands;
                }
            }
            capture.begin(main.width, main.height);
            capturing = true;
        }
    }

    public static RenderTarget recordingLayer() {
        return capturing && (mixed == null || !HudCommands.patches().ready()) ? capture.activeLayer() : null;
    }

    public static void blurMenu(Runnable blur) {
        int radius = Minecraft.getInstance().options.getMenuBackgroundBlurriness();
        if (recordingLayer() == null || radius < 1) {
            blur.run();
            return;
        }
        blur.run();
        capture.beginMenu(radius);
    }

    private static void finish(GuiRenderer gui) {
        if (!capturing) return;
        try {
            var patches = HudCommands.patches();
            if (mixed != null && patches.ready()) {
                drawingPatches = true;
                drawLayer(gui, patches.extract());
                capture.samplePatches(mixed, patches);
            } else capture.sample(crosshair);
        } catch (RuntimeException e) {
            capture.failed = true;
            FlashbackPov.LOG.error("Failed to read the UI layer", e);
        } finally {
            drawingPatches = capturing = false;
            mixed = null;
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
