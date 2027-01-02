package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.moulberry.flashback.editor.ui.windows.TimelineWindow;
import com.moulberry.flashback.keyframe.Keyframe;
import com.moulberry.flashback.keyframe.KeyframeType;
import com.moulberry.flashback.state.KeyframeTrack;
import dev.tatutoriku.flashbackpov.PovKeyframe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = TimelineWindow.class, remap = false)
abstract class TimelineWindowMixin {
    @WrapOperation(method = "createNewKeyframe", at = @At(value = "INVOKE",
            target = "Lcom/moulberry/flashback/keyframe/KeyframeType;createDirect()Lcom/moulberry/flashback/keyframe/Keyframe;"))
    private static Keyframe pov$createDirect(KeyframeType<?> type, Operation<Keyframe> original,
                                             @Local(argsOnly = true, ordinal = 1) int tick,
                                             @Local(argsOnly = true) KeyframeTrack track) {
        if (type == PovKeyframe.TYPE) return PovKeyframe.createForTrack(track, tick);
        return original.call(type);
    }
}
