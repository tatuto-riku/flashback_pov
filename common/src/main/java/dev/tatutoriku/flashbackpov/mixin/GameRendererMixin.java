package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.tatutoriku.flashbackpov.PovCapture;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @ModifyExpressionValue(method = "shouldRenderBlockOutline", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;hitResult:Lnet/minecraft/world/phys/HitResult;"))
    private HitResult pov$outline(HitResult editorHit) {
        return PovRenderer.outlineHit(editorHit);
    }

    @Shadow protected abstract void bobHurt(PoseStack stack, float tick);
    @Shadow protected abstract void bobView(PoseStack stack, float tick);
    // Camera.setup now precedes renderLevel. Resolve the POV before setup, including on frame zero.
    @WrapMethod(method = "render")
    private void pov$frame(DeltaTracker timer, boolean renderLevel, Operation<Void> original) {
        try {
            if (renderLevel) PovRenderer.beginWorld();
            original.call(timer, renderLevel);
        } finally {
            PovRenderer.endWorld();
        }
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void pov$endWorld(CallbackInfo ci) {
        PovRenderer.endWorld();
    }

    @ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;getFov(Lnet/minecraft/client/Camera;FZ)F", ordinal = 0))
    private float pov$fov(float value) {
        return (float)PovRenderer.fov(value);
    }

    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lorg/joml/Matrix4f;mul(Lorg/joml/Matrix4fc;)Lorg/joml/Matrix4f;", remap = false), index = 0)
    private Matrix4fc pov$captureBob(Matrix4fc transform) {
        if (PovCapture.wantsCamera()) {
            // Iris moves bobbing to the model-view pass. In that case the projection input is identity.
            if ((transform.properties() & org.joml.Matrix4fc.PROPERTY_IDENTITY) != 0 || transform.equals(new org.joml.Matrix4f(), 0f)) {
                var mc = Minecraft.getInstance();
                var stack = new PoseStack();
                float partial = mc.gameRenderer.getMainCamera().getPartialTickTime();
                bobHurt(stack, partial);
                if (mc.options.bobView().get()) bobView(stack, partial);
                PovCapture.recordView(stack.last().pose());
            } else {
                PovCapture.recordView(transform);
            }
        }
        return transform;
    }

    // This pair runs for both the world and the hand. Apply the recorded combined transform once.
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void pov$applyBob(PoseStack stack, float partial, CallbackInfo ci) {
        var view = PovRenderer.view();
        if (view != null) {
            stack.mulPose(view.transform());
            ci.cancel();
        }
    }

    @Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
    private void pov$skipDuplicateBob(CallbackInfo ci) {
        if (PovRenderer.view() != null) ci.cancel();
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Gui;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V"))
    private void pov$begin(Gui gui, GuiGraphics graphics, DeltaTracker timer, Operation<Void> original) {
        if (!PovRenderer.begin(graphics)) original.call(gui, graphics, timer);
        PovCapture.afterHud();
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;render(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V"))
    private void pov$commands(CallbackInfo ci) {
        PovCapture.prepareCommands();
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;render(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V",
            shift = At.Shift.AFTER))
    private void pov$finish(CallbackInfo ci) {
        PovCapture.finish();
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
