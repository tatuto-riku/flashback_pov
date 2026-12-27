package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPosition(double x, double y, double z);

    // Flashback replaces the eye position at RETURN using the replay entity's pose.
    // Apply the recorded client camera after all setup callbacks, regardless of mixin order.
    @WrapMethod(method = "setup")
    private void pov$setup(Level level, Entity entity, boolean detached, boolean mirrored,
                           float partialTick, Operation<Void> original) {
        original.call(level, entity, detached, mirrored, partialTick);
        if ((Object)this != net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera()) return;
        var view = PovRenderer.view();
        if (view != null) {
            setPosition(view.x(), view.y(), view.z());
            setRotation(view.yaw(), view.pitch());
        }
    }
}
