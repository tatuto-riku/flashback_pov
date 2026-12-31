package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Cancellable;
import com.moulberry.flashback.playback.ReplayGamePacketHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ReplayGamePacketHandler.class, remap = false)
abstract class ReplayLightMixin {
    // Flashback 0.43.6 resolves the current dimension on a lighting worker. A seek or
    // respawn can unload it or install a different one before either callback runs.
    @ModifyExpressionValue(method = {"lambda$applyLightData$0", "lambda$applyLightData$1"}, require = 2,
            at = @At(value = "INVOKE", target = "Lcom/moulberry/flashback/playback/ReplayGamePacketHandler;level()Lnet/minecraft/server/level/ServerLevel;"))
    private ServerLevel pov$checkLevel(ServerLevel level, int x, int z, LevelLightEngine engine,
                                       @Cancellable CallbackInfo ci) {
        if (level == null || level.getChunkSource().getLightEngine() != engine) ci.cancel();
        return level;
    }
}
