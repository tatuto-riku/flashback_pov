package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.tatutoriku.flashbackpov.PovCapture;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Supplier;

@Mixin(GuiRenderer.class)
abstract class GuiRendererMixin {
    // The crosshair inverts the destination colour. Always draw the prepared commands
    // directly over the world, then replay them into the transparent recording layer.
    @WrapOperation(method = "draw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;executeDrawRange(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/pipeline/RenderTarget;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;II)V"))
    private void pov$mirror(GuiRenderer gui, Supplier<String> label, RenderTarget main,
                            GpuBufferSlice transforms, int start, int end, Operation<Void> original) {
        if (!PovCapture.drawingPatches()) original.call(gui, label, main, transforms, start, end);
        var layer = PovCapture.recordingLayer();
        if (layer != null) original.call(gui, label, layer, transforms, start, end);
    }

    @WrapOperation(method = "draw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;processBlurEffect()V"))
    private void pov$blur(GameRenderer renderer, Operation<Void> original) {
        PovCapture.blurMenu(() -> original.call(renderer));
    }
}
