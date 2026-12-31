package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.systems.RenderSystem;
import com.moulberry.flashback.Flashback;
import com.moulberry.flashback.state.EditorStateManager;
import dev.tatutoriku.flashbackpov.track.Motion;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;

/**
 * Per-frame entry points for the mixins. Replay playback (first-person view and recorded UI) lives here;
 * live recording is delegated to {@link PovCapture}. Render thread only.
 */
public final class PovRenderer {
    private static Playback playback;
    private static Motion.View view;
    private static AbstractClientPlayer target;
    private static boolean renderingWorld, replayLayer;
    private static HitResult outlineHit;
    private static boolean outlineResolved;

    private PovRenderer() {}

    public static AbstractClientPlayer cameraTarget() {
        // In 26.4 Minecraft.getCameraEntity() already reads the main camera. Only
        // bind it during rendering so Flashback's seek/tick logic keeps its own camera.
        return renderingWorld && RenderSystem.isOnRenderThread() ? handTarget() : null;
    }

    public static AbstractClientPlayer handTarget() {
        var player = target;
        if (player == null || player.isRemoved()) return null;
        var level = Minecraft.getInstance().level;
        // A rewind can replace the player with another instance using the same ID.
        return level != null && player.level() == level && level.getEntity(player.getId()) == player ? player : null;
    }

    static boolean matchesSound(String name) {
        return replayLayer && playback != null && playback.matchesSound(name);
    }

    public static void beginWorld() {
        outlineHit = null;
        outlineResolved = false;
        WorldClock.update();
        PovCapture.beginWorld();
        var mc = Minecraft.getInstance();
        target = null;
        view = null;
        renderingWorld = true;
        replayLayer = false;
        var server = Flashback.getReplayServer();
        if (playback != null && playback.server != server) closePlayback();
        if (server == null || !FlashbackPov.settings.playback || mc.level == null) return;
        double time = PovTimeline.replayTime(server);
        var id = PovTimeline.select(EditorStateManager.getCurrent(), time);
        if (id == null) return;
        boolean self = PovKeyframe.SELF.equals(id);
        for (var player : mc.level.players()) {
            if (player != mc.player && !player.isRemoved() && (self ? player.getId() == server.getLocalPlayerId() : id.equals(player.getUUID()))) {
                target = player;
                break;
            }
        }
        // The recorder entity can arrive after frame zero. Camera samples are already in the archive.
        boolean local = self || target != null && target.getId() == server.getLocalPlayerId();
        if (!local && target == null) return;
        if (playback == null || !playback.owner.equals(id)) {
            closePlayback();
            playback = new Playback(server, id, local);
        }
        view = playback.prepare(time);
        if (playback.inGap()) target = null;
        replayLayer = target != null || local;
    }

    public static boolean watchingReplay() {
        if (!replayLayer || playback == null || Flashback.isExporting()) return false;
        var server = Flashback.getReplayServer();
        return server == playback.server && !server.replayPaused && !server.isPaused()
                && Minecraft.getInstance().isWindowActive();
    }

    public static void resumeWorld() { renderingWorld = true; }
    public static void endWorld() { renderingWorld = false; }

    public static Motion.Effects effects() {
        return firstPerson() && playback != null ? playback.effects() : null;
    }

    public static boolean burning(boolean vanilla) {
        var effects = effects();
        if (effects != null) return effects.fire();
        return firstPerson() && target != null ? !target.isSpectator() && target.isOnFire() : vanilla;
    }

    public static boolean firstPerson() { return renderingWorld && (target != null || view != null); }

    // Minecraft.pick runs between update and extraction, while the editor camera is restored.
    // Replace only the two render-time reads so editor controls keep their own hit result.
    public static HitResult outlineHit(HitResult editor) {
        if (!firstPerson() || playback == null) return editor;
        if (!outlineResolved) {
            outlineHit = resolveOutline();
            outlineResolved = true;
        }
        return outlineHit;
    }

    private static HitResult resolveOutline() {
        var player = handTarget();
        if (player == null) return null;
        var recorded = playback.outline();
        if (recorded != null) {
            if (!recorded.visible()) return null;
            var pos = BlockPos.of(recorded.position());
            return new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        }

        // Old recordings have no pick data. Cast from the rendered eyes, not the
        // remote player's pose (which can differ when swimming or crouching).
        var camera = Minecraft.getInstance().gameRenderer.mainCamera();
        var start = camera.position();
        var direction = Vec3.directionFromRotation(camera.xRot(), camera.yRot());
        var end = start.add(direction.scale(player.blockInteractionRange()));
        var block = player.level().clip(new ClipContext(start, end, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.BLOCK) return null;
        double reach = player.entityInteractionRange();
        var entity = ProjectileUtil.getEntityHitResult(player, start, end, new AABB(start, end).inflate(1),
                e -> !e.isSpectator() && e.isPickable() && e != Minecraft.getInstance().player,
                Math.min(reach * reach, start.distanceToSqr(block.getLocation())));
        return entity == null ? block : null;
    }

    public static Motion.View view() { return view; }

    public static double fov(double value) {
        PovCapture.recordFov(value);
        if (view == null) return value;
        var editor = EditorStateManager.getCurrent();
        return editor != null && editor.replayVisuals.overrideFov ? value : view.fov();
    }

    public static Motion.Sway handSway(float pitch, float yaw) {
        if (!renderingWorld) return null;
        if (target != null && playback != null) return view == null ? null : playback.sway();
        PovCapture.recordSway(pitch, yaw);
        return null;
    }

    public static Motion.Hand handProgress(boolean main, float swing, float equip) {
        if (!renderingWorld) return null;
        if (target != null && playback != null) return playback.hand(main);
        PovCapture.recordHand(Minecraft.getInstance().player, main, swing, equip);
        return null;
    }

    /** Replaces vanilla's HUD with the recorded UI when one is shown. Returns true if it did. */
    public static boolean begin(GuiGraphicsExtractor graphics) {
        var mc = Minecraft.getInstance();
        var server = Flashback.getReplayServer();
        if (server != null && replayLayer && FlashbackPov.settings.playback && playback != null && playback.server == server) {
            return playback.draw(mc, graphics);
        }
        return false;
    }

    static void disconnect() {
        WorldClock.reset();
        PovCapture.disconnect();
        closePlayback();
        target = null;
        view = null;
    }

    public static void close() {
        PovCapture.close();
        PovExport.flush();
        closePlayback();
        target = null;
        view = null;
        renderingWorld = replayLayer = false;
    }

    private static void closePlayback() {
        if (playback != null) playback.close();
        playback = null;
    }
}
