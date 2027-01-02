package dev.tatutoriku.flashbackpov.mixin;

import com.moulberry.flashback.state.EditorState;
import dev.tatutoriku.flashbackpov.PovTimeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.file.Path;

@Mixin(value = EditorState.class, remap = false)
abstract class EditorStateMixin {
    @Inject(method = "load", at = @At("RETURN"))
    private static void pov$migrateLegacyEndMarkers(Path path, CallbackInfoReturnable<EditorState> cir) {
        PovTimeline.migrateLegacyEndMarkers(cir.getReturnValue());
    }
}
