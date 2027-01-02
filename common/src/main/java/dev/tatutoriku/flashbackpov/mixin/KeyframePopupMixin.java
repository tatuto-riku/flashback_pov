package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moulberry.flashback.editor.ui.windows.TimelineWindow;
import imgui.moulberry90.ImGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value=TimelineWindow.class,remap=false)
abstract class KeyframePopupMixin {
    @WrapOperation(method="renderKeyframeElements",at=@At(value="INVOKE",
            target="Lcom/moulberry/flashback/editor/ui/ImGuiHelper;beginPopup(Ljava/lang/String;)Z"))
    private static boolean pov$position(String name,Operation<Boolean> begin) {
        if ("##CreateKeyframe".equals(name) && ImGui.isPopupOpen(name)) {
            var viewport=ImGui.getMainViewport();
            ImGui.setNextWindowPos(viewport.getWorkCenterX(),viewport.getWorkCenterY(),0,0.5f,0.5f);
        }
        return begin.call(name);
    }
}
