package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.moulberry.flashback.Flashback;
import com.moulberry.flashback.record.Recorder;
import dev.tatutoriku.flashbackpov.track.Motion;
import dev.tatutoriku.flashbackpov.track.Track;
import dev.tatutoriku.flashbackpov.track.HudTrack;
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
    private static Track.Crosshair crosshair;
    /** True while vanilla HUD and menu draws are redirected into the capture layer. */
    public static boolean capturing;

    // Values vanilla used for the current world frame, sampled once the HUD begins.
    private static Motion.View view;
    private static float fov;
    private static Motion.Hand mainHand, offHand;

    private PovCapture() {}

    private static Motion.Outline outline = Motion.Outline.NONE;

    public static void recordOutline(net.minecraft.core.BlockPos pos) {
        if (view != null) outline = new Motion.Outline(true, pos.asLong());
    }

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

    static Motion.Effects effects(boolean transition) {
        return new Motion.Effects(fire, portal, portal > 0 ? phase : 0, transition);
    }

    static void beginWorld() {
        pending = null;
        HudCommands.begin(null);
        portal = phase = 0;
        fire = false;
        outline = Motion.Outline.NONE;
        crosshair = null;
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
        Camera camera = mc.gameRenderer.getMainCamera();
        if (camera.entity() != mc.player || !mc.options.getCameraType().isFirstPerson()) return;
        var p = camera.position();
        view = Motion.View.capture(p.x, p.y, p.z, camera.yRot(), camera.xRot(), fov, transform);
    }

    static void recordHand(AbstractClientPlayer player, boolean main, float swing, float equip) {
        if (!PovRecording.active(Flashback.RECORDER)) return;
        var mc = Minecraft.getInstance();
        if (player != mc.player || !mc.options.getCameraType().isFirstPerson()
                || mc.gameRenderer.getMainCamera().entity() != player) return;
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

    /** Before vanilla draws the HUD. Paused and unpaused menus take the same path. */
    private static HudTrack.Snapshot pending;
    public static void prepareCommands() {
        if (capturing && capture.useCommands())
            pending = HudCommands.finish(UiBlit.renderer().pov$state(), crosshair);
    }

    static void beginHud(Minecraft mc, net.minecraft.client.gui.GuiGraphics graphics) {
        var recorder = Flashback.RECORDER;
        if (capture != null && capture.recorder != recorder) close();
        boolean pausedMenu = PovRecording.pausedScreen(mc, recorder);
        if (!PovRecording.active(recorder) || !recorder.readyToWrite() || recorder.isPaused()
                || mc.player == null || (mc.isPaused() && !pausedMenu)
                || mc.getOverlay() != null || mc.screen instanceof LevelLoadingScreen)
            return;

        var main = mc.getMainRenderTarget();
        if (main.width <= 0 || main.height <= 0) return;
        if (capture == null) capture = new Capture(recorder, main.width, main.height);
        capture.sampleMotion(mc, view, mainHand, offHand, outline, main.width, main.height);
        boolean stableMenu = mc.screen != null && FlashbackPov.settings.screens
                && (pausedMenu || mc.options.getMenuBackgroundBlurriness() > 0);
        if (capture.prepareUi(stableMenu)) {
            capture.begin(main.width, main.height);
            capturing = true;
            if (capture.useCommands()) HudCommands.begin(graphics);
        }
    }

    public static RenderTarget target(RenderTarget main) {
        return capturing ? capture.activeLayer() : main;
    }

    // The vignette multiplies the world colour and must be submitted before capturing transparent UI.
    public static void worldPass(Runnable draw) {
        if (!capturing) { draw.run(); return; }
        capturing = false;
        try {
            HudCommands.world(draw);
            UiBlit.flush();
        } finally {
            capturing = true;
        }
    }

    public static void crosshair(int x, int y, int w, int h, Runnable draw) {
        if (!capturing) {
            draw.run();
            return;
        }
        var window = Minecraft.getInstance().getWindow();
        float scale = (float)window.getGuiScale();
        crosshair = Track.Crosshair.at(x, y, w, h, window.getWidth() / scale, window.getHeight() / scale);
        HudCommands.flush(UiBlit.renderer().pov$state());
        UiBlit.flush();
        worldPass(draw);
    }

    public static void blurMenu(Runnable blur) {
        int radius = Minecraft.getInstance().options.getMenuBackgroundBlurriness();
        if (!capturing || radius < 1) {
            blur.run();
            return;
        }
        UiBlit.composite(capture.activeLayer(), Minecraft.getInstance().getMainRenderTarget());
        blur.run();
        capture.beginMenu(radius);
    }

    public static void afterHud() {
        if (capturing && !FlashbackPov.settings.screens) {
            prepareCommands();
            UiBlit.flush();
            finish();
        }
    }

    public static void finish() {
        if (!capturing) return;
        capturing = false;
        Minecraft mc = Minecraft.getInstance();
        var snapshot = pending;
        pending = null;
        boolean shown = false;
        try {
            if (snapshot != null && snapshot.atlas() == null && capture.commands(snapshot)) return;
            var patches = HudCommands.patches();
            var main = mc.getMainRenderTarget();
            double ratio = FlashbackPov.settings.quality.scale(main.width, main.height);
            if (snapshot != null && snapshot.atlas() != null && patches.ready()
                    && (long)patches.width()*patches.height() < ratio*main.width*ratio*main.height) {
                UiBlit.composite(capture.activeLayer(), mc.getMainRenderTarget());
                shown = true;
                capture.begin(mc.getMainRenderTarget().width, mc.getMainRenderTarget().height);
                var state = UiBlit.renderer().pov$state();
                patches.extract().forEachElement(state::submitGuiElement,
                        net.minecraft.client.gui.render.state.GuiRenderState.TraverseRange.ALL);
                capturing = true;
                try { UiBlit.flush(); } finally { capturing = false; }
                capture.samplePatches(snapshot, patches);
            } else capture.sample(crosshair);
        } catch (RuntimeException e) {
            capture.failed = true;
            FlashbackPov.LOG.error("Failed to read the UI layer", e);
        } finally {
            // With blur, the live HUD was already composited before the menu opened.
            if (!shown) UiBlit.composite(capture.activeLayer(), mc.getMainRenderTarget());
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
