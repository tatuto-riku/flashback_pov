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
import net.minecraft.client.gui.GuiGraphics;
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
        return renderingWorld && target != null && RenderSystem.isOnRenderThread() ? target : null;
    }

    public static AbstractClientPlayer handTarget() {
        return target != null && !target.isRemoved() && target.level() == Minecraft.getInstance().level ? target : null;
    }

    public static void beginWorld() {
        outlineHit = null;
        outlineResolved = false;
        WorldClock.update();
        PovCapture.beginWorld();
        var mc = Minecraft.getInstance();
        var previous = target;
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
        if (target != null && target != previous) mc.gameRenderer.itemInHandRenderer.tick();
    }

    private static com.moulberry.flashback.playback.ReplayServer aspectServer;
    private static dev.tatutoriku.flashbackpov.track.ScreenSizes recordedSizes;

    public static float editorAspect() {
        if (!FlashbackPov.settings.editorAspect || Flashback.isExporting()) return 0;
        var server=Flashback.getReplayServer();
        if (server==null) return 0;
        if (replayLayer && playback!=null && playback.server==server) {
            float aspect=playback.screenAspect();
            if (aspect>0) return aspect;
        }
        if (aspectServer!=server) {
            aspectServer=server;
            recordedSizes=null;
            try {
                var archive=((dev.tatutoriku.flashbackpov.mixin.ServerAccess)server).pov$archive();
                recordedSizes=dev.tatutoriku.flashbackpov.track.ScreenSizes.load(archive.getPath("/"));
            } catch (java.io.IOException | RuntimeException ignored) { }
        }
        var size=recordedSizes==null ? null : recordedSizes.at(server.getReplayTick());
        return size==null ? 0 : (float)size.width()/size.height();
    }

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

    // Override render-time picks only. Keep the editor hit result intact.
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
        if (player == null || player.level().getEntity(player.getId()) != player) return null;
        var recorded = playback.outline();
        if (recorded != null) {
            if (!recorded.visible()) return null;
            var pos = BlockPos.of(recorded.position());
            return new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        }

        // Old recordings have no pick data. Cast from the rendered eyes, not the
        // remote player's pose (which can differ when swimming or crouching).
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        var start = view == null ? camera.getPosition() : new Vec3(view.x(), view.y(), view.z());
        var direction = view == null ? Vec3.directionFromRotation(camera.getXRot(), camera.getYRot())
                : Vec3.directionFromRotation(view.pitch(), view.yaw());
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

    public static Motion.Hand handProgress(AbstractClientPlayer player, boolean main, float swing, float equip) {
        if (!renderingWorld) return null;
        if (player == target && playback != null) return playback.hand(main);
        PovCapture.recordHand(player, main, swing, equip);
        return null;
    }

    /** Replaces vanilla's HUD with the recorded UI when one is shown. Returns true if it did. */
    public static boolean begin(GuiGraphics graphics) {
        var mc = Minecraft.getInstance();
        var server = Flashback.getReplayServer();
        if (server != null && replayLayer && FlashbackPov.settings.playback && playback != null && playback.server == server) {
            return playback.draw(mc, graphics);
        }
        PovCapture.beginHud(mc, graphics);
        return false;
    }

    static void disconnect() {
        recordedSizes=null;
        aspectServer=null;
        WorldClock.reset();
        PovCapture.disconnect();
        closePlayback();
        target = null;
        view = null;
    }

    public static void close() {
        PovCapture.close();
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
