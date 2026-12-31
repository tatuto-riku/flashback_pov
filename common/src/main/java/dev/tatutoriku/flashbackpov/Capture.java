package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.moulberry.flashback.record.Recorder;
import dev.tatutoriku.flashbackpov.mixin.RecorderAccess;
import dev.tatutoriku.flashbackpov.mixin.SaverAccess;
import dev.tatutoriku.flashbackpov.mixin.TimerAccess;
import dev.tatutoriku.flashbackpov.track.Track;
import dev.tatutoriku.flashbackpov.track.HudTrack;
import dev.tatutoriku.flashbackpov.track.ScreenSizes;
import dev.tatutoriku.flashbackpov.track.LocalSounds;
import dev.tatutoriku.flashbackpov.track.Motion;
import dev.tatutoriku.flashbackpov.track.CursorShape;
import dev.tatutoriku.flashbackpov.track.RecordingRanges;
import com.sun.jna.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

final class Capture {
    final Recorder recorder;
    final TextureTarget layer;
    private final Track.Writer writer;
    private final Readback readback = new Readback(this);
    private final Path folder;
    private final Map<Long, Integer> shapes = new HashMap<>();
    private final List<Motion.Frame> samples = new ArrayList<>();
    private boolean nativeCursor = Platform.isWindows();
    private volatile boolean motionFailed;
    private TextureTarget reduced, menu;
    private boolean drawingMenu;
    private float blur;
    private ScreenSizes.Size screen;
    private ResourceKey<Level> dimension;
    private boolean inCredits;
    // A pause can restore an earlier partial tick. Never enqueue the same timestamp twice.
    private double lastUi = -1, lastMotion = -1;
    private double time, nextUi = -1;
    private final Motion.Sampler sampler = new Motion.Sampler();
    private boolean inSegment;
    private double previousEnd = -1;
    volatile boolean failed;

    Capture(Recorder recorder, int w, int h) {
        this.recorder = recorder;
        var saver = ((RecorderAccess) recorder).pov$saver();
        folder = ((SaverAccess) saver).pov$folder();
        writer = new Track.Writer(folder);
        layer = new TextureTarget("POV UI", w, h, GpuFormat.RGBA8_UNORM, null);
    }

    // Vector4f() defaults to opaque black. The world must show through undrawn pixels.
    private static final org.joml.Vector4fc TRANSPARENT = new org.joml.Vector4f(0.0f);

    private static void clear(RenderTarget target) {
        RenderSystem.getDevice().createCommandEncoder().clearColorTexture(target.getColorTexture(), TRANSPARENT);
    }

    void begin(int w, int h) {
        drawingMenu = false;
        blur = 0;
        if (layer.width != w || layer.height != h) layer.resize(w, h);
        clear(layer);
    }

    // Keep the HUD intact for the replay while the game blurs a copy on the main target.
    TextureTarget activeLayer() { return drawingMenu ? menu : layer; }

    /** The game just blurred the world behind a menu by {@code radius} framebuffer pixels. */
    void beginMenu(int radius) {
        blur = Math.min(Track.MAX_BLUR, (float)radius / layer.height);
        if (menu == null) {
            menu = new TextureTarget("POV UI", layer.width, layer.height, GpuFormat.RGBA8_UNORM, null);
        } else if (menu.width != layer.width || menu.height != layer.height) {
            menu.resize(layer.width, layer.height);
        }
        clear(menu);
        drawingMenu = true;
    }

    void mergeMenu() {
        if (!drawingMenu) return;
        UiBlit.composite(menu, layer);
    }

    private int shapeId(Minecraft mc) {
        if (!nativeCursor) return 0;
        try {
            boolean overGame = mc.isWindowActive() && mc.getWindow().isFocused();
            long handle = WindowsCursor.current(overGame);
            Integer known = shapes.get(handle);
            if (known != null) return known;
            if (shapes.size() >= 32) return 0;
            CursorShape shape = WindowsCursor.read(handle);
            if (shape == null) return 0;
            int id = shapes.size() + 1;
            shapes.put(handle, id);
            recorder.submitCustomTask(ignored -> {
                try { shape.save(folder, id); }
                catch (IOException | RuntimeException e) { FlashbackPov.LOG.warn("Could not save cursor", e); }
            });
            return id;
        } catch (LinkageError | RuntimeException e) {
            nativeCursor = false;
            FlashbackPov.LOG.warn("System cursor unavailable", e);
            return 0;
        }
    }

    private int soundCount;

    void sound(String name, String source, float volume, float pitch) {
        if (soundCount >= 65536) return;
        var event = new LocalSounds.Event(now(Minecraft.getInstance()),
                name, source, volume, pitch);
        if (!event.valid()) return;
        soundCount++;
        recorder.submitCustomTask(ignored -> {
            try { LocalSounds.append(folder, event); }
            catch (IOException e) { FlashbackPov.LOG.warn("Could not save local sound", e); }
        });
    }

    private double now(Minecraft mc) {
        int tick = ((RecorderAccess)recorder).pov$tick();
        var timer = mc.getDeltaTracker();
        float partial = timer instanceof TimerAccess clock
                ? clock.pov$uiPartialTick() : timer.getGameTimeDeltaPartialTick(true);
        // Vanilla can restore an older residual on the frame that closes a paused menu.
        return Math.max(time, tick + Math.clamp(partial, 0, 0.999999));
    }

    private void mark(double boundary, boolean start) {
        ((RecorderAccess)recorder).pov$saver().submit(ignored -> {
            if (start) writer.beginRange();
            try { RecordingRanges.mark(folder, boundary); }
            catch (IOException | RuntimeException e) {
                FlashbackPov.LOG.error("Could not save POV recording boundary", e);
            }
        });
    }

    void stopSegment() {
        if (!inSegment) return;
        endTick(true); // Drain GPU reads and motion samples before writing the stop marker.
        previousEnd = Math.max(Math.nextUp(time), now(Minecraft.getInstance()));
        mark(previousEnd, false);
        inSegment = false;
        nextUi = -1;
        sampler.reset();
    }

    private boolean changedDimension(Minecraft mc) {
        return dimension != null && mc.level != null && dimension != mc.level.dimension();
    }

    boolean needsMotion() {
        return !motionFailed;
    }

    void sampleMotion(Minecraft mc, Motion.View view, Motion.Hand mainHand, Motion.Hand offHand, Motion.Sway sway,
                      int width, int height) {
        var effects = PovCapture.effects(changedDimension(mc));
        boolean transition = effects.dimensionStart();
        if (inCredits != (effects.credits() != null)) {
            inCredits = effects.credits() != null;
            nextUi = -1;
            sampler.reset();
        }
        if (mc.level != null) dimension = mc.level.dimension();
        time = Math.max(previousEnd, now(mc));
        if (transition) {
            // Flashback loads the destination at an integer replay tick. Match its first
            // frame even at low capture rates, without moving an existing sample backwards.
            double boundary = Math.floor(time);
            if (boundary > Math.max(lastUi, lastMotion) && boundary >= previousEnd) time = boundary;
            nextUi = -1;
            sampler.reset();
        }
        if (!inSegment) {
            mark(previousEnd < 0 && time <= 2 ? 0 : time, true);
            inSegment = true;
        }
        if (screen==null || screen.width()!=width || screen.height()!=height) {
            var size=new ScreenSizes.Size(width,height);
            screen=size;
            double tick=time;
            recorder.submitCustomTask(ignored -> {
                try { ScreenSizes.append(folder,tick,size); }
                catch (IOException e) { FlashbackPov.LOG.warn("Cannot save screen dimensions",e); }
            });
        }
        if (motionFailed || time <= lastMotion) return;
        lastMotion = time;
        Motion.Pointer pointer = null;
        if (FlashbackPov.settings.cursor && FlashbackPov.settings.screens && mc.gui.screen() != null && !mc.mouseHandler.isMouseGrabbed()) {
            var window = mc.getWindow();
            var pos = Track.Cursor.at(mc.mouseHandler.getScaledXPos(window), mc.mouseHandler.getScaledYPos(window),
                    window.getGuiScaledWidth(), window.getGuiScaledHeight());
            if (pos != null) pointer = new Motion.Pointer(pos, shapeId(mc), window.getScreenWidth(), window.getScreenHeight());
        }
        var block = mc.gameRenderer.gameRenderState().levelRenderState.blockOutlineRenderState;
        var outline = block == null ? Motion.Outline.NONE : new Motion.Outline(true, block.pos().asLong());
        sampler.accept(new Motion.Frame(time, view, pointer, mainHand, offHand, sway, outline, effects),
                FlashbackPov.settings.motionFps, samples);
    }

    void endTick(boolean close) {
        if (!RenderSystem.isOnRenderThread() || !recorder.readyToWrite()) return;
        if (!samples.isEmpty()) {
            var batch = List.copyOf(samples);
            samples.clear();
            recorder.submitCustomTask(ignored -> {
                try { Motion.append(folder, batch); }
                catch (IOException | RuntimeException e) {
                    motionFailed = true;
                    FlashbackPov.LOG.error("POV motion capture stopped", e);
                }
            });
        }
        if (!failed && (close || recorder.isPaused())) {
            try { readback.drain(true); }
            catch (RuntimeException e) {
                failed = true;
                FlashbackPov.LOG.warn("Could not flush pending UI samples", e);
            }
        }
    }

    // The timer is millisecond-quantized. Don't miss a 60 Hz frame on a 16/17 ms cadence.
    private static boolean due(double time, double next) {
        return time + 0.04 >= next;
    }

    // Keep fractional slack across frames. After a stall skip missed deadlines instead of bursting.
    private static double deadline(double time, double next, double step) {
        return next < 0 || time - next >= step ? time + step : next + step;
    }

    boolean prepareUi() {
        if (failed || time <= lastUi || !due(time, nextUi)) return false;
        try { readback.drain(false); }
        catch (RuntimeException e) {
            failed=true;
            FlashbackPov.LOG.warn("Could not drain POV buffer",e);
            return false;
        }
        return !readback.full();
    }

    private HudTrack.Snapshot lastCommands;
    private int commandSegment = -1;
    private volatile boolean commandsFailed;

    private void writeCommands(HudTrack.Snapshot snapshot) {
        double tick = time;
        int segment = (int)tick / Track.SEGMENT;
        if (Objects.equals(snapshot, lastCommands) && (snapshot == null || segment == commandSegment)) return;
        var previous = segment == commandSegment ? lastCommands : null;
        commandSegment = segment;
        lastCommands = snapshot;
        recorder.submitCustomTask(ignored -> {
            try { HudTrack.append(folder, tick, snapshot, previous); }
            catch (IOException | RuntimeException e) {
                commandsFailed = true;
                FlashbackPov.LOG.warn("Cannot write HUD commands, switching to images", e);
            }
        });
    }

    boolean canWriteCommands() { return !commandsFailed; }

    void samplePatches(HudTrack.Snapshot snapshot, HudPatches patches) {
        readback.issue(time, layer, 0, null, patches.width(), patches.height());
        commands(snapshot);
    }

    boolean commands(HudTrack.Snapshot snapshot) {
        if (commandsFailed) return false;
        writeCommands(snapshot);
        lastUi = time;
        nextUi = deadline(time, nextUi, 20.0 / FlashbackPov.settings.uiFps);
        return true;
    }

    void sample(Track.Crosshair crosshair) {
        mergeMenu();
        lastUi = time;
        nextUi = deadline(time, nextUi, 20.0 / FlashbackPov.settings.uiFps);

        RenderTarget source = layer;
        int w = source.width, h = source.height;
        double ratio = FlashbackPov.settings.quality.scale(w,h);
        if (ratio < 1) {
            w = Math.max(1, (int)Math.round(w * ratio));
            h = Math.max(1, (int)Math.round(h * ratio));
            if ((long)w*h>Track.MAX_PIXELS) w=Track.MAX_PIXELS/h;
            if (reduced == null) reduced = new TextureTarget("POV UI", w, h, GpuFormat.RGBA8_UNORM, null);
            else if (reduced.width != w || reduced.height != h) reduced.resize(w, h);
            UiBlit.downscale(source, reduced);
            source = reduced;
        }
        readback.issue(time, source, blur, crosshair);
        writeCommands(null);
    }

    void submit(double time, int width, int height, byte[] pixels, float blur, Track.Crosshair crosshair, Runnable recycle) {
        // Flashback drains this queue before exporting or discarding a recording.
        recorder.submitCustomTask(ignored -> {
            try {
                if (!failed) writer.append(time, width, height, pixels, null, blur, crosshair);
            } catch (IOException | RuntimeException e) {
                failed = true;
                FlashbackPov.LOG.error("Stopping POV capture for this recording", e);
            } finally {
                recycle.run();
            }
        });
    }

    void close() {
        readback.close();
        layer.destroyBuffers();
        if (menu != null) menu.destroyBuffers();
        if (reduced != null) reduced.destroyBuffers();
    }
}
