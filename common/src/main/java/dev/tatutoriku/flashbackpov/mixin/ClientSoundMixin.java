package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.ClientSounds;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundManager.class)
abstract class ClientSoundMixin {
    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void pov$localSound(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> ci) {
        if (ClientSounds.observe(sound)) ci.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
    }
}
