package dev.tatutoriku.flashbackpov.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.moulberry.flashback.Flashback;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// EntityCulling replaces occluded players with a placeholder EntityRenderState in
// LevelExtractor.extractEntity, which makes Flashback's MixinLevelExtractor.extractPlayerState
// throw "Expected an AvatarRenderState for the local player".
@Pseudo
@Mixin(targets = "dev.tr7zw.entityculling.util.NMSCullingHelper", remap = false)
abstract class EntityCullingMixin {
    @Inject(method = "ignoresCulling", require = 0, at = @At("HEAD"), cancellable = true)
    private static void pov$keepSpectatingPlayer(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity != null && RenderSystem.isOnRenderThread() && entity == Flashback.getSpectatingPlayer()) {
            cir.setReturnValue(true);
        }
    }
}
