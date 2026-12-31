package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.PovRenderer;
import dev.tatutoriku.flashbackpov.WorldClock;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    // A replay player is a remote entity, but its inventory portrait has no name tag.
    @Inject(method = "renderNames", at = @At("HEAD"), cancellable = true)
    private static void pov$portrait(CallbackInfoReturnable<Boolean> cir) {
        if (dev.tatutoriku.flashbackpov.HudCommands.drawingPortrait()) cir.setReturnValue(false);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void pov$clock(CallbackInfo ci) {
        WorldClock.update();
    }

    // Override only the rendered view. The editor camera and server spectate state stay intact.
    @Inject(method = "getCameraEntity", at = @At("HEAD"), cancellable = true)
    private void pov$camera(CallbackInfoReturnable<Entity> cir) {
        var target = PovRenderer.cameraTarget();
        if (target != null) cir.setReturnValue(target);
    }
}
