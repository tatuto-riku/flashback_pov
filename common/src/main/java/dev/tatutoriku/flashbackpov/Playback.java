package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.GlStateManager;
import com.moulberry.flashback.playback.ReplayServer;
import dev.tatutoriku.flashbackpov.mixin.ServerAccess;
import dev.tatutoriku.flashbackpov.track.Track;
import dev.tatutoriku.flashbackpov.track.HudTrack;
import dev.tatutoriku.flashbackpov.track.Motion;
import dev.tatutoriku.flashbackpov.track.CursorShape;
import dev.tatutoriku.flashbackpov.track.RecordingRanges;
import com.sun.jna.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.io.IOException;
import java.nio.ByteBuffer;
import net.minecraft.resources.ResourceLocation;
import java.nio.file.Path;
import java.util.UUID;

final class Playback {
    final ReplayServer server;
    private Track.Reader reader;
    private HudTrack.Reader commands;
    private dev.tatutoriku.flashbackpov.track.ScreenSizes screens;
    private final HudCommands hud = new HudCommands();
    private Path root;
    private Motion.Reader motion;
    private final java.util.List<PovExtension.Source> clips = new java.util.ArrayList<>();
    private RecordingRanges ranges;
    private Motion.Frame frame;
    private double time;
    private boolean active, motionFailed;
    private int cursorTexture = -1, cursorId = -1;
    private CursorShape shape;
    private long uploaded = -1;
    private long opacityRevision = -1;
    private boolean opaque;
    private int texture = -1, width, height;
    private ByteBuffer transfer;
    private LegacyCrosshair legacyCrosshair;
    private static final ResourceLocation RETICLE = ResourceLocation.withDefaultNamespace("hud/crosshair");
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
        try { screens = dev.tatutoriku.flashbackpov.track.ScreenSizes.load(root); }
        catch (IOException e) { FlashbackPov.LOG.warn("Invalid recorded screen dimensions", e); }
        motion = new Motion.Reader(root);
        uploaded = opacityRevision = cursorId = -1;
        width = height = 0;
        failed = motionFailed = false;
    }

    float screenAspect() {
        var size=screens==null ? null : screens.at(time);
        return size==null ? 0 : (float)size.width()/size.height();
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
        if (!active) return null;
        if (!motionFailed) {
            try { frame = !clips.isEmpty() && FlashbackPov.settings.guestLook
                    ? motion.guestAt(time,end) : motion.at(time,clips.isEmpty() && FlashbackPov.settings.interpolateLook,end); }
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

    Motion.Hand hand(boolean main) {
        if (!active || frame == null) return null;
        return main ? frame.mainHand() : frame.offHand();
    }

    boolean draw(Minecraft mc, GuiGraphics graphics) {
        if (!active || failed || reader==null || mc.options.hideGui) return false;
        try {
            if (commands != null) {
                try {
                    var snapshot = commands.at(time);
                    if (snapshot != null) {
                        var atlas = snapshot.atlas();
                        // Missing or incomplete atlas data must never replace the rest of the HUD.
                        int patches = -1;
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
                                (float)win.getWidth() / (float)win.getGuiScale(), (float)win.getHeight() / (float)win.getGuiScale());
                        if (snapshot.crosshair() != null) drawCrosshair(graphics, area, snapshot.crosshair());
                        hud.draw(snapshot, graphics, size == null ? area : area.commands(
                                size.width(), size.height(), snapshot.width(), snapshot.height()), patches);
                        if (FlashbackPov.settings.cursor && frame != null && frame.pointer() != null) {
                            graphics.flush();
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
            graphics.flush();
            var window = mc.getWindow();
            var recorded = screens == null ? null : screens.at(time);
            UiRect rect = UiRect.fit(recorded == null ? width : recorded.width(),
                    recorded == null ? height : recorded.height(), (float)(window.getWidth() / window.getGuiScale()),
                    (float)(window.getHeight() / window.getGuiScale()));
            // Menus record only the UI. The replay's own world shows through, blurred as it was live.
            if (reader.blur() > 0) UiBlit.blurWorld(reader.blur());
            // 0.6.5 to 0.6.7 stored paused menus as whole game images. Do not expose a
            // moving replay in the margins of such a frozen, fitted screen.
            if (rect.x() >= 0.5f || rect.y() >= 0.5f) {
                if (opacityRevision != reader.revision()) {
                    opaque = UiRect.opaque(reader.pixels());
                    opacityRevision = reader.revision();
                }
                if (opaque) {
                    graphics.fill(0, 0, window.getGuiScaledWidth(), window.getGuiScaledHeight(), 0xff000000);
                    graphics.flush();
                }
            }
            var crosshair = reader.crosshair();
            if (legacyCrosshair != null) crosshair = legacyCrosshair.bounds(width, height);
            if (crosshair != null) drawCrosshair(graphics, rect, crosshair);
            UiBlit.blitLayer(texture, rect, reader.pixels(), width);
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

    private static void drawCrosshair(GuiGraphics graphics, UiRect r, Track.Crosshair crosshair) {
        var pose = graphics.pose();
        pose.pushPose();
        RenderSystem.enableBlend();
        try {
            pose.translate(r.mapX(crosshair.x()), r.mapY(crosshair.y()), 0);
            pose.scale(r.width()*crosshair.width()/15, r.height()*crosshair.height()/15, 1);
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR,
                    GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR, GlStateManager.SourceFactor.ONE,
                    GlStateManager.DestFactor.ZERO);
            graphics.blitSprite(RETICLE, 0, 0, 15, 15);
            graphics.flush();
        } finally {
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            pose.popPose();
        }
    }

    private void upload() {
        if (texture == -1) texture = TextureUtil.generateTextureId();
        if (width != reader.width() || height != reader.height()) {
            width = reader.width();
            height = reader.height();
            TextureUtil.prepareImage(texture, width, height);
            clampTexture(texture);
        }
        RenderSystem.bindTexture(texture);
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
        unpack();
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, first, width, rows, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, transfer);
        uploaded = reader.revision();
    }

    private static void unpack() {
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
    }

    // Avoid repeating the left edge of the cursor at the right edge on fractional positions.
    private static void clampTexture(int id) {
        RenderSystem.bindTexture(id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }

    private void drawPointer(GuiGraphics graphics, Motion.Pointer pointer, UiRect rect) {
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
                if (cursorTexture == -1) cursorTexture = TextureUtil.generateTextureId();
                TextureUtil.prepareImage(cursorTexture, shape.width(), shape.height());
                clampTexture(cursorTexture);
                ByteBuffer upload = ByteBuffer.allocateDirect(shape.rgba().length).put(shape.rgba()).flip();
                unpack();
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, shape.width(), shape.height(),
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, upload);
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

    private static void drawCursor(GuiGraphics graphics, Track.Cursor cursor, UiRect rect) {
        var pose = graphics.pose();
        pose.pushPose();
        float unit = rect.height() / 360;
        pose.translate(rect.mapX(cursor.x()), rect.mapY(cursor.y()), 100);
        pose.scale(unit, unit, 1);
        for (int y = 0; y < ARROW.length; y++) {
            for (int x = 0; x < ARROW[y].length(); x++) {
                char pixel = ARROW[y].charAt(x);
                if (pixel != ' ') graphics.fill(x, y, x + 1, y + 1, pixel == '#' ? 0xFF151515 : 0xFFFFFFFF);
            }
        }
        pose.popPose();
        graphics.flush();
    }

    void close() {
        RenderSystem.setShaderTexture(0, 0);
        if (cursorTexture != -1) TextureUtil.releaseTextureId(cursorTexture);
        cursorTexture = -1;
        if (texture != -1) TextureUtil.releaseTextureId(texture);
        texture = -1;
        transfer = null;
        try { if (reader!=null) reader.close(); }
        catch (IOException e) { FlashbackPov.LOG.debug("Closing POV track", e); }
    }
}
