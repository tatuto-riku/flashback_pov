package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.tatutoriku.flashbackpov.PovCapture;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.HitResult;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Shadow public abstract Camera mainCamera();

    // The editor camera must keep its own entity between the update, extraction and draw passes.
    @WrapMethod(method = "update")
    private void pov$update(DeltaTracker timer, Operation<Void> original) {
        var camera = mainCamera();
        var previous = camera.entity();
        PovRenderer.beginWorld();
        var target = PovRenderer.cameraTarget();
        try {
            if (target != null) camera.setEntity(target);
            original.call(timer);
        } finally {
            if (target != null) camera.setEntity(previous);
            PovRenderer.endWorld();
        }
    }

    @WrapMethod(method = "extract")
    private void pov$extract(DeltaTracker timer, boolean advance, Operation<Void> original) {
        var camera = mainCamera();
        var previous = camera.entity();
        PovRenderer.resumeWorld();
        var target = PovRenderer.cameraTarget();
        try {
            if (target != null) camera.setEntity(target);
            original.call(timer, advance);
        } finally {
            if (target != null) camera.setEntity(previous);
            PovRenderer.endWorld();
        }
    }

    @WrapMethod(method = "renderLevel")
    private void pov$world(DeltaTracker timer, Operation<Void> original) {
        PovRenderer.resumeWorld();
        var camera = mainCamera();
        var previous = camera.entity();
        var target = PovRenderer.cameraTarget();
        try {
            if (target != null) camera.setEntity(target);
            original.call(timer);
        } finally {
            if (target != null) camera.setEntity(previous);
            PovRenderer.endWorld();
        }
    }

    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lorg/joml/Matrix4f;mul(Lorg/joml/Matrix4fc;)Lorg/joml/Matrix4f;", remap = false), index = 0)
    private Matrix4fc pov$captureBob(Matrix4fc transform) {
        if (PovCapture.wantsCamera()) PovCapture.recordView(transform);
        return transform;
    }

    // This pair runs for both the world and the hand. Apply the recorded combined transform once.
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void pov$applyBob(CameraRenderState state, PoseStack stack, CallbackInfo ci) {
        var view = PovRenderer.view();
        if (view != null) {
            stack.mulPose(view.transform());
            ci.cancel();
        }
    }

    @Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
    private void pov$skipDuplicateBob(CameraRenderState state, PoseStack stack, CallbackInfo ci) {
        if (PovRenderer.view() != null) ci.cancel();
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
    private void pov$draw(GuiRenderer gui, Operation<Void> original) {
        PovCapture.draw(gui, () -> original.call(gui));
    }

    @ModifyExpressionValue(method = "shouldRenderBlockOutline", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;hitResult:Lnet/minecraft/world/phys/HitResult;"))
    private HitResult pov$outline(HitResult editorHit) {
        return PovRenderer.outlineHit(editorHit);
    }

    @ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/Mth;lerp(FFF)F"))
    private float pov$portal(float intensity) {
        return PovCapture.portal(intensity);
    }

    @Shadow private float spinningEffectSpeed;

    @ModifyExpressionValue(method = "renderLevel", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/GameRenderer;spinningEffectTime:F"))
    private float pov$phase(float phase, DeltaTracker timer) {
        PovCapture.phase(phase + timer.getGameTimeDeltaPartialTick(true) * spinningEffectSpeed);
        var effects = PovRenderer.effects();
        return effects != null && effects.portal() > 0 ? effects.phase() : phase;
    }

    @ModifyExpressionValue(method = "renderLevel", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/GameRenderer;spinningEffectSpeed:F"))
    private float pov$speed(float speed) {
        var effects = PovRenderer.effects();
        return effects != null && effects.portal() > 0 ? 0 : speed;
    }
}
