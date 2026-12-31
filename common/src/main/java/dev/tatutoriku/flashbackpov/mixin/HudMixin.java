package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.tatutoriku.flashbackpov.PovCapture;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Hud.class)
abstract class HudMixin {
    // Only the main sprite uses this path. Leave the attack indicator and debug axes alone.
    @WrapOperation(method = "extractCrosshair", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private void pov$crosshair(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite,
                               int x, int y, int w, int h, Operation<Void> original) {
        original.call(PovCapture.crosshair(graphics, x, y, w, h), pipeline, sprite, x, y, w, h);
    }

    // The vignette multiplies the world colour. On transparent black it would turn the entire view opaque.
    @WrapMethod(method = "extractVignette")
    private void pov$world(GuiGraphicsExtractor graphics, Entity entity, Operation<Void> original) {
        original.call(PovCapture.vignette(graphics), entity);
    }

    @Inject(method = "getCameraPlayer", at = @At("HEAD"), cancellable = true)
    private void pov$fallback(CallbackInfoReturnable<Player> cir) {
        var player = PovRenderer.handTarget();
        if (player != null) cir.setReturnValue(player);
    }
}
