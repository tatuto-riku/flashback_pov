package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.PovCapture;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

@Mixin(Hud.class)
abstract class HudMixin {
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
