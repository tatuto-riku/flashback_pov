package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.moulberry.flashback.Flashback;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

// Iris bypasses GameRenderer.renderItemInHand for both shader passes.
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pathways.HandRenderer", remap = false)
abstract class IrisHandMixin {
    @ModifyExpressionValue(method = "canRender", require = 0, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;getPlayerMode()Lnet/minecraft/world/level/GameType;"))
    private GameType pov$mode(GameType mode) {
        var player = Flashback.getSpectatingPlayer();
        return player == null ? mode : player.isSpectator() ? GameType.SPECTATOR : GameType.SURVIVAL;
    }
}
