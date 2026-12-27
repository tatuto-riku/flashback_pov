package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.WorldClock;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void pov$clock(CallbackInfo ci) {
        WorldClock.update();
    }
}
