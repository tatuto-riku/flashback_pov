package dev.tatutoriku.flashbackpov;

import dev.tatutoriku.flashbackpov.track.HudTrack;
import dev.tatutoriku.flashbackpov.track.Track;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix3x2f;

import java.util.LinkedHashMap;
import java.util.List;

/** Pack only the prepared texture quads, never re-run a mod's 3D renderer or copy its background. */
final class HudPatches {
    private static final class Slot {
        final int index;
        int u, v;
        BlitRenderState blit;

        Slot(int index) { this.index = index; }
    }

    private final LinkedHashMap<ScreenRectangle, Slot> slots = new LinkedHashMap<>();
    private final GuiRenderState isolated = new GuiRenderState();
    private GuiRenderState source;
    private int matched, width, height;

    void reset() {
        source = null;
        matched = 0;
        if (!slots.isEmpty()) {
            slots.clear();
            isolated.reset();
        }
    }

    boolean reserve(List<HudTrack.Command> commands, ScreenRectangle bounds) {
        if (slots.size() >= 128 || commands.size() >= HudTrack.LIMIT || bounds.width() <= 0 || bounds.height() <= 0
                || slots.putIfAbsent(bounds, new Slot(commands.size())) != null) return false;
        commands.add(null); // filled once the atlas dimensions are known
        return true;
    }

    boolean direct(List<HudTrack.Command> commands, BlitRenderState blit) {
        if (!reserve(commands, blit.bounds())) return false;
        slots.get(blit.bounds()).blit = blit;
        matched++;
        return true;
    }

    boolean pack(GuiRenderState state, List<HudTrack.Command> commands, int w, int h, int scale) {
        if (slots.isEmpty()) return true;
        if (scale <= 0) return false;
        int u = 0, v = 0, row = 0, aw = 0;
        for (var entry : slots.entrySet()) {
            var b = entry.getKey();
            if (b.left() < 0 || b.top() < 0 || b.width() > w/scale || b.height() > h/scale
                    || b.left() > w/scale - b.width() || b.top() > h/scale - b.height()) return false;
            if (u + b.width() > w/scale) {
                v += row + 1;
                u = row = 0;
            }
            var slot = entry.getValue();
            slot.u = u;
            slot.v = v;
            u += b.width();
            aw = Math.max(aw, u);
            u++; // transparent gutter between filtered icons
            row = Math.max(row, b.height());
        }
        int ah = v + row;
        if (ah > h/scale || (long)aw*ah*scale*scale > Track.MAX_PIXELS || aw*scale > 8192 || ah*scale > 8192)
            return false;
        width = aw*scale;
        height = ah*scale;
        for (var entry : slots.entrySet()) {
            var b = entry.getKey();
            var slot = entry.getValue();
            commands.set(slot.index, new HudTrack.Command(HudTrack.Kind.PATCH, "", b.left(), b.top(),
                    b.width(), b.height(), 0, 1, 1, 0, 0,
                    new HudTrack.Region(aw, ah, slot.u, slot.v), List.of(), null));
        }
        source = state;
        return true;
    }

    void match(GuiRenderState layer, BlitRenderState blit) {
        if (source != layer) return;
        // Prepared atlas quads often omit bounds because vanilla already chose a layer.
        var bounds = blit.bounds();
        if (bounds == null) {
            bounds = new ScreenRectangle(blit.x0(), blit.y0(), blit.x1() - blit.x0(), blit.y1() - blit.y0())
                    .transformMaxBounds(blit.pose());
            if (blit.scissorArea() != null) bounds = bounds.intersection(blit.scissorArea());
        }
        var slot = slots.get(bounds);
        if (slot == null) return;
        if (slot.blit != null) {
            source = null; // ambiguous bounds, keep the regular full capture
            return;
        }
        slot.blit = blit;
        matched++;
    }

    boolean ready() { return source != null && matched == slots.size(); }
    int width() { return width; }
    int height() { return height; }

    GuiRenderState extract() {
        source = null;
        for (var entry : slots.entrySet()) {
            var b = entry.getKey();
            var slot = entry.getValue();
            var q = slot.blit;
            var pose = new Matrix3x2f().translation(slot.u - b.left(), slot.v - b.top()).mul(q.pose());
            isolated.addGuiElement(new BlitRenderState(q.pipeline(), q.textureSetup(), pose,
                    q.x0(), q.y0(), q.x1(), q.y1(), q.u0(), q.u1(), q.v0(), q.v1(), q.color(),
                    new ScreenRectangle(slot.u, slot.v, b.width(), b.height())));
        }
        return isolated;
    }
}
