package dev.tatutoriku.flashbackpov;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.moulberry.flashback.playback.ReplayServer;
import dev.tatutoriku.flashbackpov.mixin.ServerAccess;
import dev.tatutoriku.flashbackpov.track.Track;
import dev.tatutoriku.flashbackpov.track.ScreenSizes;
import dev.tatutoriku.flashbackpov.track.LocalSounds;
import dev.tatutoriku.flashbackpov.track.HudTrack;
import dev.tatutoriku.flashbackpov.track.Motion;
import dev.tatutoriku.flashbackpov.track.CursorShape;
import dev.tatutoriku.flashbackpov.track.RecordingRanges;
import com.sun.jna.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.WinScreen;
import dev.tatutoriku.flashbackpov.mixin.WinScreenAccess;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.io.IOException;
import java.nio.ByteBuffer;
import net.minecraft.resources.Identifier;
import java.nio.file.Path;
import java.util.UUID;

final class Playback {
    final ReplayServer server;
    private Track.Reader reader;
    private HudTrack.Reader commands;
    private ScreenSizes screens;
    private LocalSounds sounds;
    private final HudCommands hud = new HudCommands();
    private Path root;
    private Motion.Reader motion;
    private final java.util.List<PovExtension.Source> clips = new java.util.ArrayList<>();
    private RecordingRanges ranges;
    private Motion.Frame frame;
    private double time;
    private boolean active, motionFailed;
    private TextureTarget texture, cursorTexture;
    private int cursorId = -1;
    private CursorShape shape;
    private long uploaded = -1;
    private long opacityRevision = -1;
    private boolean opaque;
    private UiRect.Edges edges;
    private int width, height;
    private ByteBuffer transfer;
    private LegacyCrosshair legacyCrosshair;
    private static final Identifier RETICLE = Identifier.withDefaultNamespace("hud/crosshair");
    private boolean failed;

    final UUID owner;
    /** @param local the replay's own recorder; otherwise an extension supplies the clips */
    Playback(ReplayServer server, UUID owner, boolean local) {
        this.server = server;
        this.owner = owner;
        var base = ((ServerAccess)server).pov$archive().getPath("/");
        try {
            if (!local) {
                if (PovExtension.instance==null) { ranges=RecordingRanges.NONE; return; }
                clips.addAll(PovExtension.instance.sources(base,owner));
                if (clips.isEmpty()) { ranges=RecordingRanges.NONE; return; }
                base=clips.getFirst().root();
            }
            open(base);
        }
        catch (IOException | RuntimeException e) {
            ranges = RecordingRanges.NONE;
            FlashbackPov.LOG.warn("Invalid POV intervals, using Flashback playback", e);
        }
    }

    private void open(Path path) throws IOException {
        var intervals = RecordingRanges.load(path);
        if (reader!=null) close();
        root = path;
        ranges = intervals;
        reader = new Track.Reader(root);
        commands = new HudTrack.Reader(root);
        screens = null;
        sounds = null;
        try { screens = ScreenSizes.load(root); }
        catch (IOException e) { FlashbackPov.LOG.warn("Invalid recorded screen dimensions", e); }
        try { sounds = LocalSounds.load(root); }
        catch (IOException e) { FlashbackPov.LOG.warn("Invalid local sound track", e); }
        motion = new Motion.Reader(root);
        uploaded = opacityRevision = cursorId = -1;
        width = height = 0;
        failed = motionFailed = false;
    }

    boolean matchesSound(String name) {
        return active && sounds != null && sounds.matches(name, time);
    }

    boolean inGap() { return !clips.isEmpty() && time < 0; }

    Motion.View prepare(double time) {
        if (!clips.isEmpty()) {
            double hostTime=time;
            time=-1;
            for (var clip:clips) {
                double local=clip.time().applyAsDouble(hostTime);
                if (local<0) continue;
                try {
                    if (!clip.root().equals(root)) open(clip.root());
                    time=local;
                } catch (IOException e) { FlashbackPov.LOG.warn("Invalid POV clip",e); }
                break;
            }
        }
        time=ranges.playbackTime(time);
        this.time = time;
        frame = null;
        double end = ranges.endAt(time);
        active = end >= 0;
        if (!active) {
            if (sounds != null) sounds.reset();
            return null;
        }
        if (sounds != null) sounds.advance(time, com.moulberry.flashback.Flashback.EXPORT_JOB != null,
                server.replayPaused, ClientSounds::play);
        if (!motionFailed) {
            try { frame = motion.at(time, FlashbackPov.settings.interpolateLook, end); }
            catch (IOException | RuntimeException e) {
                motionFailed = true;
                FlashbackPov.LOG.warn("Invalid POV motion, using Flashback camera", e);
            }
        }
        return FlashbackPov.settings.camera && frame != null ? frame.view() : null;
    }

    Motion.Effects effects() {
        return active && frame != null ? frame.effects() : null;
    }

    Motion.Outline outline() {
        return active && frame != null ? frame.outline() : null;
    }

    Motion.Sway sway() {
        return active && frame != null ? frame.sway() : null;
    }

    Motion.Hand hand(boolean main) {
        if (!active || frame == null) return null;
        return main ? frame.mainHand() : frame.offHand();
    }

    private WinScreen creditsScreen;

    // This screen is never installed in Minecraft. It receives no input, ticks,
    // music or respawn callback. Every draw, including a seek, is time-addressed.
    private void drawCredits(Minecraft mc, GuiGraphicsExtractor graphics, Motion.Credits credits) {
        if (creditsScreen == null || creditsScreen.width != credits.width() || creditsScreen.height != credits.height()) {
            creditsScreen = new WinScreen(true, () -> {});
            creditsScreen.init(credits.width(), credits.height());
            ((WinScreenAccess)creditsScreen).pov$speed(0);
        }
        ((WinScreenAccess)creditsScreen).pov$scroll(credits.scroll());
        var window = mc.getWindow();
        var rect = UiRect.fit(credits.width(), credits.height(), (float)window.getWidth() / window.getGuiScale(),
                (float)window.getHeight() / window.getGuiScale());
        if (rect.x() >= .5f || rect.y() >= .5f) {
            graphics.fill(0, 0, window.getGuiScaledWidth(), window.getGuiScaledHeight(), 0xff000000);
        }
        var pose = graphics.pose();
        pose.pushMatrix();
        try {
            pose.translate(rect.x(), rect.y());
            pose.scale(rect.width() / credits.width(), rect.height() / credits.height());
            graphics.nextStratum();
            creditsScreen.extractBackground(graphics);
            graphics.nextStratum();
            creditsScreen.extractRenderState(graphics);
        } finally {
            pose.popMatrix();
        }
        if (FlashbackPov.settings.cursor && frame.pointer() != null) drawPointer(graphics, frame.pointer(), rect);
    }

    boolean draw(Minecraft mc, GuiGraphicsExtractor graphics) {
        if (!active || failed || reader==null || mc.gui.hud.isHidden()) return false;
        try {
            var fx = effects();
            if (fx != null && fx.credits() != null) {
                drawCredits(mc, graphics, fx.credits());
                return true;
            }
            if (commands != null) {
                try {
                    var snapshot = commands.at(time);
                    if (snapshot != null) {
                        var atlas = snapshot.atlas();
                        // Missing or incomplete atlas data must never replace the rest of the HUD.
                        com.mojang.blaze3d.pipeline.RenderTarget patches = null;
                        if (atlas != null && reader.seek(time) && reader.hasData()
                                && reader.width() % atlas.width() == 0
                                && (long)reader.width()*atlas.height() == (long)reader.height()*atlas.width()) {
                            if (uploaded != reader.revision()) upload();
                            patches = texture;
                        }
                        var win = mc.getWindow();
                        var size = screens == null ? null : screens.at(time);
                        var area = UiRect.fit(size == null ? snapshot.width() : size.width(),
                                size == null ? snapshot.height() : size.height(),
                                (float)win.getWidth() / win.getGuiScale(), (float)win.getHeight() / win.getGuiScale());
                        if (snapshot.crosshair() != null) drawCrosshair(graphics, area, snapshot.crosshair());
                        hud.draw(snapshot, graphics, size == null ? area : area.commands(
                                size.width(), size.height(), snapshot.width(), snapshot.height()), patches);
                        if (FlashbackPov.settings.cursor && frame != null && frame.pointer() != null) {
                            graphics.nextStratum();
                            drawPointer(graphics, frame.pointer(), area);
                        }
                        return true;
                    }
                } catch (IOException | RuntimeException ex) {
                    commands = null;
                    FlashbackPov.LOG.warn("Ignoring invalid HUD commands", ex);
                }
            }
            if (!reader.seek(time) || !reader.hasData()) return false;
            if (uploaded != reader.revision()) upload();
            var window = mc.getWindow();
            var recorded = screens == null ? null : screens.at(time);
            UiRect rect = UiRect.fit(recorded == null ? width : recorded.width(),
                    recorded == null ? height : recorded.height(), (float)window.getWidth() / window.getGuiScale(),
                    (float)window.getHeight() / window.getGuiScale());
            // Menus record only the UI. The replay's own world shows through, blurred as it was live.
            if (reader.blur() > 0) PovCapture.scheduleBlur(reader.blur());
            // 0.6.5 to 0.6.7 stored paused menus as whole game images. Do not expose a
            // moving replay in the margins of such a frozen, fitted screen.
            if (rect.x() > 0 || rect.y() > 0) {
                if (opacityRevision != reader.revision()) {
                    opaque = UiRect.opaque(reader.pixels());
                    edges = opaque ? null : UiRect.edges(reader.pixels(), width);
                    opacityRevision = reader.revision();
                }
                if (opaque) {
                    graphics.fill(0, 0, window.getGuiScaledWidth(), window.getGuiScaledHeight(), 0xff000000);
                }
            }
            var crosshair = reader.crosshair();
            if (legacyCrosshair != null) crosshair = legacyCrosshair.bounds(width, height);
            if (crosshair != null) drawCrosshair(graphics, rect, crosshair);
            UiBlit.blitLayer(texture, rect, edges);
            if (FlashbackPov.settings.cursor) {
                var pointer = frame == null ? null : frame.pointer();
                var legacy = reader.cursor(time);
                if (pointer == null && legacy != null) pointer = new Motion.Pointer(legacy, 0, reader.width(), reader.height());
                if (pointer != null) drawPointer(graphics, pointer, rect);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            failed = true;
            FlashbackPov.LOG.warn("Invalid POV track, falling back to the Flashback HUD", e);
            close();
            return false;
        }
    }

    private static void drawCrosshair(GuiGraphicsExtractor graphics, UiRect r, Track.Crosshair crosshair) {
        var pose = graphics.pose();
        pose.pushMatrix();
        try {
            pose.translate(r.mapX(crosshair.x()), r.mapY(crosshair.y()));
            pose.scale(r.width()*crosshair.width()/15, r.height()*crosshair.height()/15);
            graphics.blitSprite(net.minecraft.client.gui.GuiPipeline.CROSSHAIR, RETICLE, 0, 0, 15, 15);
        } finally {
            pose.popMatrix();
        }
    }

    private void upload() {
        if (width != reader.width() || height != reader.height()) {
            width = reader.width();
            height = reader.height();
            if (texture == null) texture = new TextureTarget("Recorded HUD", width, height, GpuFormat.RGBA8_UNORM, null);
            else texture.resize(width, height);
        }
        byte[] pixels = reader.pixels();
        int first = reader.firstRow(), end = reader.endRow();
        var next = reader.legacyCrosshair() ? LegacyCrosshair.find(pixels, width, height) : null;
        if (!java.util.Objects.equals(next, legacyCrosshair)) {
            if (legacyCrosshair != null && legacyCrosshair.end() <= height) {
                first = Math.min(first, legacyCrosshair.bottom());
                end = Math.max(end, legacyCrosshair.end());
            }
            if (next != null) {
                first = Math.min(first, next.bottom());
                end = Math.max(end, next.end());
            }
            legacyCrosshair = next;
        }
        int rows = end - first;
        if (rows <= 0) return;
        if (transfer == null || transfer.capacity() < pixels.length) transfer = ByteBuffer.allocateDirect(pixels.length);
        transfer.clear().put(pixels, first * width * 4, rows * width * 4).flip();
        if (legacyCrosshair != null) legacyCrosshair.erase(transfer, width, first, end);
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getColorTexture(),
                transfer, 0, 0, 0, first, width, rows);
        uploaded = reader.revision();
    }

    private void drawPointer(GuiGraphicsExtractor graphics, Motion.Pointer pointer, UiRect rect) {
        if (pointer.shape() != cursorId) {
            cursorId = pointer.shape();
            shape = null;
            try {
                if (cursorId > 0) shape = CursorShape.load(root, cursorId);
                if (shape == null && Platform.isWindows()) shape = WindowsCursor.read(WindowsCursor.current(false));
            } catch (IOException | LinkageError | RuntimeException e) {
                FlashbackPov.LOG.warn("Cursor shape unavailable", e);
            }
            if (shape != null) {
                if (cursorTexture == null) cursorTexture = new TextureTarget("POV cursor", shape.width(), shape.height(), GpuFormat.RGBA8_UNORM, null);
                else cursorTexture.resize(shape.width(), shape.height());
                ByteBuffer upload = ByteBuffer.allocateDirect(shape.rgba().length).put(shape.rgba()).flip();
                RenderSystem.getDevice().createCommandEncoder().writeToTexture(cursorTexture.getColorTexture(),
                        upload, 0, 0, 0, 0, shape.width(), shape.height());
            }
        }
        if (shape == null) {
            drawCursor(graphics, pointer.position(), rect);
            return;
        }
        float scale = Math.min(rect.width() / pointer.width(), rect.height() / pointer.height());
        UiBlit.blit(cursorTexture, rect.mapX(pointer.position().x()) - shape.hotX()*scale,
                rect.mapY(pointer.position().y()) - shape.hotY()*scale, shape.width()*scale, shape.height()*scale, true);
    }

    private static final String[] ARROW = {
            "#", "##", "#.#", "#..#", "#...#", "#....#", "#.....#", "#......#",
            "#.......#", "#....####", "#..#.#", "#.# #.#", "##  #.#", "     ##"
    };

    private static void drawCursor(GuiGraphicsExtractor graphics, Track.Cursor cursor, UiRect rect) {
        var pose = graphics.pose();
        pose.pushMatrix();
        float unit = rect.height() / 360;
        pose.translate(rect.mapX(cursor.x()), rect.mapY(cursor.y()));
        pose.scale(unit, unit);
        for (int y = 0; y < ARROW.length; y++) {
            for (int x = 0; x < ARROW[y].length(); x++) {
                char pixel = ARROW[y].charAt(x);
                if (pixel != ' ') graphics.fill(x, y, x + 1, y + 1, pixel == '#' ? 0xFF151515 : 0xFFFFFFFF);
            }
        }
        pose.popMatrix();
    }

    void close() {
        creditsScreen = null;
        if (cursorTexture != null) cursorTexture.destroyBuffers();
        if (texture != null) texture.destroyBuffers();
        texture = cursorTexture = null;
        transfer = null;
        try { if (reader!=null) reader.close(); }
        catch (IOException e) { FlashbackPov.LOG.debug("Closing POV track", e); }
    }
}
