package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.PovCapture;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.GuiGraphics;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

@Mixin(Gui.class)
abstract class GuiMixin {
    // Only the main sprite uses this path. Leave the attack indicator and debug axes alone.
    @WrapOperation(method = "renderCrosshair", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private void pov$crosshair(GuiGraphics graphics, RenderPipeline pipeline, Identifier sprite,
                               int x, int y, int w, int h, Operation<Void> original) {
        PovCapture.crosshair(x, y, w, h, () -> original.call(graphics, pipeline, sprite, x, y, w, h));
    }

    // The vignette multiplies the world colour. On transparent black it would turn the entire view opaque.
    @WrapMethod(method = "renderVignette")
    private void pov$world(GuiGraphics graphics, Entity entity, Operation<Void> original) {
        PovCapture.worldPass(() -> original.call(graphics, entity));
    }

    @Inject(method = "getCameraPlayer", at = @At("HEAD"), cancellable = true)
    private void pov$fallback(CallbackInfoReturnable<Player> cir) {
        var player = PovRenderer.handTarget();
        if (player != null) cir.setReturnValue(player);
    }
}
