package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.tatutoriku.flashbackpov.PovCapture;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ScreenEffectRenderer.class)
abstract class ScreenEffectMixin {
    // The replay editor is a spectator even when the recorded player was burning.
    @ModifyExpressionValue(method = "submit", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;isSpectator:Z"))
    private boolean pov$spectator(boolean spectator) {
        return spectator && !PovRenderer.burning(false);
    }

    @ModifyExpressionValue(method = "submit", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/state/level/PlayerRenderState;isOnFire:Z"))
    private boolean pov$fire(boolean burning) {
        PovCapture.fire(burning);
        return PovRenderer.burning(burning);
    }
}
