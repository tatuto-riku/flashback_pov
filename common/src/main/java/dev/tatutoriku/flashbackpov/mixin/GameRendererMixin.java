package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.minecraft.client.gui.components.toasts.ToastComponent;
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
    @WrapMethod(method = "renderLevel")
    private void pov$world(DeltaTracker timer, Operation<Void> original) {
        try {
            PovRenderer.beginWorld();
            original.call(timer);
        } finally {
            PovRenderer.endWorld();
        }
    }

    @ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;getFov(Lnet/minecraft/client/Camera;FZ)D"))
    private double pov$fov(double value) {
        return PovRenderer.fov(value);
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
    private void pov$begin(Gui gui, GuiGraphics graphics, DeltaTracker timer, Operation<Void> original,
                           @Share("povRecordedHud") LocalBooleanRef recorded) {
        recorded.set(PovRenderer.begin(graphics));
        if (!recorded.get()) original.call(gui, graphics, timer);
        PovCapture.afterHud(graphics);
    }

    // Vanilla draws notifications after Gui.render. A recorded HUD already contains its own toasts.
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/toasts/ToastComponent;render(Lnet/minecraft/client/gui/GuiGraphics;)V"))
    private void pov$toasts(ToastComponent toasts, GuiGraphics graphics, Operation<Void> original,
                            @Share("povRecordedHud") LocalBooleanRef recorded) {
        if (!recorded.get()) original.call(toasts, graphics);
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;flush()V"))
    private void pov$finish(GuiGraphics graphics, Operation<Void> original) {
        original.call(graphics);
        PovCapture.finish();
    }

    @ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/Mth;lerp(FFF)F"))
    private float pov$portal(float intensity) {
        return PovCapture.portal(intensity);
    }

    @ModifyExpressionValue(method = "renderLevel", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/GameRenderer;confusionAnimationTick:I"))
    private int pov$phase(int tick) {
        PovCapture.phase(tick);
        var effects = PovRenderer.effects();
        return effects != null && effects.portal() > 0 ? (int) effects.phase() : tick;
    }
}
