package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.moulberry.flashback.combo_options.Sizing;
import com.moulberry.flashback.editor.ui.ReplayUI;
import dev.tatutoriku.flashbackpov.PovRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value=ReplayUI.class,remap=false)
abstract class EditorAspectMixin {
    // Use Flashback's own viewport fit and mouse conversion without modifying saved editor state.
    @ModifyExpressionValue(method="drawOverlayInternal",at=@At(value="FIELD",
            target="Lcom/moulberry/flashback/visuals/ReplayVisuals;sizing:Lcom/moulberry/flashback/combo_options/Sizing;"))
    private static Sizing pov$frameMode(Sizing original) {
        return original!=Sizing.UNDERLAY && PovRenderer.editorAspect()>0 ? Sizing.CHANGE_ASPECT_RATIO : original;
    }

    @ModifyExpressionValue(method="drawOverlayInternal",at=@At(value="INVOKE",
            target="Lcom/moulberry/flashback/combo_options/AspectRatio;aspectRatio()F"))
    private static float pov$frameAspect(float original) {
        float aspect=PovRenderer.editorAspect();
        return aspect>0 ? aspect : original;
    }
}
