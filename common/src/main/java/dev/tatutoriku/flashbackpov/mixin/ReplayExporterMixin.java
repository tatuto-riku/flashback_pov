package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.moulberry.flashback.record.ReplayExporter;
import dev.tatutoriku.flashbackpov.PovExport;
import dev.tatutoriku.flashbackpov.PovExtension;
import dev.tatutoriku.flashbackpov.track.Track;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.IOException;
import java.nio.file.Path;
import java.util.zip.ZipOutputStream;

@Mixin(value = ReplayExporter.class, remap = false)
abstract class ReplayExporterMixin {
    @Inject(method = "export", at = @At(value = "INVOKE",
            target = "Ljava/util/zip/ZipOutputStream;close()V", shift = At.Shift.AFTER))
    private static void pov$zipClosed(Path folder, Path output, String name, CallbackInfo ci) throws IOException {
        PovExport.zipClosed(output);
    }

    @Inject(method = "export", at = @At("RETURN"))
    private static void pov$saved(Path folder, Path output, String name, CallbackInfo ci) {
        if (!PovExport.suppressSavedCallback()) {
            PovExtension.onSaved(folder, output);
        }
    }

    @Inject(method = "export", at = @At(value = "INVOKE", target = "Ljava/util/zip/ZipOutputStream;close()V"))
    private static void pov$includeTrack(Path folder, Path output, String name, CallbackInfo ci,
                                         @Local ZipOutputStream archive) throws IOException {
        Track.include(folder, archive);
    }
}
