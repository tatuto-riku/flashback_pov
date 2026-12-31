package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moulberry.flashback.Flashback;
import dev.tatutoriku.flashbackpov.PovExport;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.file.Path;

@Mixin(value = Flashback.class, remap = false)
abstract class FlashbackMixin {
    // Hand equipment is also updated between renders by ItemInHandRenderer.tick.
    @Inject(method = "getSpectatingPlayer", at = @At("HEAD"), cancellable = true)
    private static void pov$player(CallbackInfoReturnable<AbstractClientPlayer> cir) {
        var target = PovRenderer.handTarget();
        if (target != null) cir.setReturnValue(target);
    }

    // Quicksave exports run synchronously on the render thread and freeze the game for large replays.
    @WrapOperation(method = "finishRecordingReplay()V", at = @At(value = "INVOKE",
            target = "Lcom/moulberry/flashback/record/ReplayExporter;export(Ljava/nio/file/Path;Ljava/nio/file/Path;Ljava/lang/String;)V"))
    private static void pov$exportAsync(Path folder, Path output, String name, Operation<Void> original) {
        PovExport.submit(folder, output, name, original::call);
    }
}
