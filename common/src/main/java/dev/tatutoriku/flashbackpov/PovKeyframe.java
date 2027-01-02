package dev.tatutoriku.flashbackpov;

import com.google.gson.JsonObject;
import com.moulberry.flashback.editor.ui.ImGuiHelper;
import com.moulberry.flashback.keyframe.Keyframe;
import com.moulberry.flashback.keyframe.KeyframeType;
import com.moulberry.flashback.keyframe.change.KeyframeChange;
import com.moulberry.flashback.keyframe.interpolation.InterpolationType;
import com.moulberry.flashback.state.KeyframeTrack;
import imgui.moulberry90.ImDrawList;
import imgui.moulberry90.ImGui;
import net.minecraft.client.resources.language.I18n;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;

public final class PovKeyframe extends Keyframe {
    public static final Type TYPE = new Type();
    public static final String ID = "flashback_pov";
    private static final int ANY_POPUP_FLAGS = 0xC00; // ImGuiPopupFlags.AnyPopupId | AnyPopupLevel
    // Flashback serializes history entries using the concrete runtime class.
    private final String type = ID;
    private UUID target;
    private boolean stop;
    private transient boolean hasExplicitStop;
    public static final UUID SELF = new UUID(0, 0);
    void select(UUID id) { target = id; }

    public PovKeyframe(UUID target) {
        this(target, false, true);
    }

    public PovKeyframe(UUID target, boolean stop) {
        this(target, stop, true);
    }

    private PovKeyframe(UUID target, boolean stop, boolean hasExplicitStop) {
        this.target = target;
        this.stop = stop;
        this.hasExplicitStop = hasExplicitStop;
        interpolationType(InterpolationType.HOLD);
    }

    public static PovKeyframe stop() {
        return new PovKeyframe(SELF, true);
    }

    public static boolean shouldStopOnCreate(KeyframeTrack track, int tick) {
        if (track != null) {
            var prev = track.keyframesByTick.lowerEntry(tick);
            if (prev != null && prev.getValue() instanceof PovKeyframe pov) {
                return !pov.stopped();
            }
        }
        return false;
    }

    public static PovKeyframe createForTrack(KeyframeTrack track, int tick) {
        if (PovExtension.instance != null) return null;
        return shouldStopOnCreate(track, tick) ? stop() : new PovKeyframe(SELF, false);
    }

    PovKeyframe withStopState(boolean stop, boolean hasExplicitStop) {
        this.stop = stop;
        this.hasExplicitStop = hasExplicitStop;
        return this;
    }

    public static PovKeyframe fromJson(JsonObject obj) {
        UUID id = obj.has("target") && !obj.get("target").isJsonNull()
                ? UUID.fromString(obj.get("target").getAsString())
                : SELF;
        boolean hasStop = obj.has("stop") && !obj.get("stop").isJsonNull();
        return new PovKeyframe(id, hasStop && obj.get("stop").getAsBoolean(), hasStop);
    }

    public UUID target() { return target; }
    public boolean stopped() { return stop || target == null; }
    void stop(boolean stop) { this.stop = stop; }
    boolean hasExplicitStop() { return hasExplicitStop; }

    @Override public KeyframeType<?> keyframeType() { return TYPE; }

    @Override public PovKeyframe copy() {
        return new PovKeyframe(target != null ? target : SELF, stop, hasExplicitStop);
    }

    public JsonObject json() {
        var json = new JsonObject();
        json.addProperty("type", type);
        json.addProperty("target", (target != null ? target : SELF).toString());
        json.addProperty("stop", stop);
        return json;
    }

    // The renderer resolves identity at draw time, also when scrubbing a paused scene.
    @Override public KeyframeChange createChange() { return null; }
    @Override public KeyframeChange createSmoothInterpolatedChange(Keyframe a, Keyframe b, Keyframe c,
            float t0, float t1, float t2, float t3, float amount) { return null; }
    @Override public KeyframeChange createHermiteInterpolatedChange(Map<Float, Keyframe> frames, float tick) { return null; }

    @Override public void renderEditKeyframe(Consumer<Consumer<Keyframe>> update) {
        if (PovExtension.instance != null) PovExtension.instance.edit(this, update);
        boolean current = stopped();
        if (ImGui.checkbox(I18n.get("flashback_pov.stop_first_person"), current)) {
            boolean next = !current;
            update.accept(frame -> ((PovKeyframe) frame).stop(next));
        }
        ImGuiHelper.tooltip(I18n.get("flashback_pov.stop_first_person.tip"));
    }

    @Override
    public void drawOnTimeline(ImDrawList drawList, int keyframeSize, float x, float y, int color,
                               float ticksPerPixel, float minX, float maxX, int tick,
                               TreeMap<Integer, Keyframe> keyframes) {
        float r = keyframeSize;
        int alpha = color & 0xFF000000;
        boolean selected = (color & 0x00FFFFFF) != 0x00FFFFFF;
        boolean disabled = (color >>> 24) < 0xF0;

        if (!stopped()) {
            var next = keyframes != null ? keyframes.higherEntry(tick) : null;
            float spanEnd = next == null || ticksPerPixel <= 0f
                    ? maxX
                    : Math.min(maxX, x + (next.getKey() - tick) / ticksPerPixel);
            float barLeft = Math.max(minX, x);
            float barRight = Math.min(maxX, spanEnd);
            if (barRight > barLeft) {
                int barFill = (disabled ? 0x22000000 : 0x45000000) | 0x0072D566;
                int barLine = (disabled ? 0x55000000 : 0xB0000000) | 0x0072D566;
                drawList.addRectFilled(barLeft, y - r * 0.65f, barRight, y + r * 0.65f, barFill, 2.0f);
                drawList.addLine(barLeft, y, barRight, y, barLine, 1.5f);
            }
        }

        if (x + r * 1.3f < minX || x - r * 1.3f > maxX) return;

        int outline = selected ? (alpha | 0x00FFFFFF) : (disabled ? 0x55000000 : 0xC0000000);
        float borderWidth = selected ? 1.5f : 1.0f;
        if (stopped()) {
            int fill = selected ? color : (alpha | 0x005858E8);
            float s = r * 0.85f;
            drawList.addRectFilled(x - s, y - s, x + s, y + s, fill, 1.5f);
            drawList.addRect(x - s, y - s, x + s, y + s, outline, 1.5f, 0, borderWidth);
        } else {
            int fill = selected ? color : (alpha | 0x0072D566);
            float left = x - r * 0.75f;
            float right = x + r * 1.05f;
            drawList.addTriangleFilled(left, y - r, left, y + r, right, y, fill);
            drawList.addTriangle(left, y - r, left, y + r, right, y, outline, borderWidth);
        }

        if (!ImGui.isPopupOpen("", ANY_POPUP_FLAGS)
                && Math.abs(ImGui.getMousePosX() - x) <= r
                && Math.abs(ImGui.getMousePosY() - y) <= r
                && x >= minX && x <= maxX) {
            ImGuiHelper.drawTooltip(I18n.get(stopped()
                    ? "flashback_pov.keyframe.stop_tip"
                    : "flashback_pov.keyframe.start_tip"));
        }
    }

    public static final class Type implements KeyframeType<PovKeyframe> {
        @Override public String id() { return ID; }
        @Override public String name() { return I18n.get("flashback_pov.keyframe"); }
        @Override public String icon() { return "\ue8f4"; }
        @Override public boolean allowChangingInterpolationType() { return false; }
        @Override public boolean neverApplyLastKeyframe() { return true; }
        @Override public boolean cullKeyframesInTimelineToTheLeft() { return false; }
        @Override public Class<? extends KeyframeChange> keyframeChangeType() { return null; }
        @Override public PovKeyframe createDirect() {
            return PovExtension.instance == null ? new PovKeyframe(SELF) : null;
        }
        @Override public KeyframeCreatePopup<PovKeyframe> createPopup() {
            return PovExtension.instance == null ? null : PovExtension.instance.popup();
        }
    }
}
