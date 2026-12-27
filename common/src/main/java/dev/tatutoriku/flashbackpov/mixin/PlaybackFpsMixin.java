package dev.tatutoriku.flashbackpov.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import com.mojang.blaze3d.platform.FramerateLimitTracker.FramerateThrottleReason;
import dev.tatutoriku.flashbackpov.PovRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FramerateLimitTracker.class)
abstract class PlaybackFpsMixin {
    // Watching a replay does not generate keyboard or mouse events. Leave the
    // actual idle timer intact so normal throttling resumes immediately on pause.
    @Inject(method = "getThrottleReason", at = @At("RETURN"), cancellable = true)
    private void pov$watchingReplay(CallbackInfoReturnable<FramerateThrottleReason> cir) {
        var reason = cir.getReturnValue();
        if ((reason == FramerateThrottleReason.SHORT_AFK || reason == FramerateThrottleReason.LONG_AFK)
                && PovRenderer.watchingReplay()) {
            cir.setReturnValue(FramerateThrottleReason.NONE);
        }
    }
}
