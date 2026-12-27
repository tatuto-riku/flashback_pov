package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPosition(double x, double y, double z);

    @ModifyExpressionValue(method = "update", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;calculateFov(F)F"))
    private float pov$fov(float value) {
        return (float)PovRenderer.fov(value);
    }

    // Flashback's RETURN callback rebuilds eye height from the replay entity's pose.
    // Restore the recorded client camera after all update callbacks have finished.
    @WrapMethod(method = "update")
    private void pov$update(DeltaTracker timer, Operation<Void> original) {
        original.call(timer);
        pov$applyView();
    }

    // Frustum and fluid detection also need the recorded eye position during update.
    @Inject(method = "update", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;alignWithEntity(F)V", shift = At.Shift.AFTER))
    private void pov$setup(CallbackInfo ci) {
        pov$applyView();
    }

    private void pov$applyView() {
        if ((Object)this != net.minecraft.client.Minecraft.getInstance().gameRenderer.mainCamera()) return;
        var view = PovRenderer.view();
        if (view != null) {
            setPosition(view.x(), view.y(), view.z());
            setRotation(view.yaw(), view.pitch());
        }
    }
}
