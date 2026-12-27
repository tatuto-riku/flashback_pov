package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.PovRenderer;
import dev.tatutoriku.flashbackpov.PovCapture;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.phys.HitResult;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.state.LevelRenderState;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {

    @ModifyExpressionValue(method = "extractBlockOutline", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;hitResult:Lnet/minecraft/world/phys/HitResult;"))
    private HitResult pov$outline(HitResult editorHit) {
        return PovRenderer.outlineHit(editorHit);
    }

    @Inject(method = "extractBlockOutline", at = @At("RETURN"))
    private void pov$recordOutline(Camera camera, LevelRenderState state, CallbackInfo ci) {
        var block = state.blockOutlineRenderState;
        if (block != null) PovCapture.recordOutline(block.pos());
    }
}
