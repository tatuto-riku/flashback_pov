package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.tatutoriku.flashbackpov.PovCapture;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(GuiRenderer.class)
abstract class GuiRendererMixin {
    // Resolve each pass separately. Vanilla draws the HUD and menu on opposite sides of the blur.
    @ModifyVariable(method = "executeDrawRange", at = @At("HEAD"), argsOnly = true)
    private RenderTarget pov$target(RenderTarget main) {
        return PovCapture.target(main);
    }

    @WrapOperation(method = "draw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;processBlurEffect()V"))
    private void pov$blur(GameRenderer renderer, Operation<Void> original) {
        PovCapture.blurMenu(() -> original.call(renderer));
    }
}
