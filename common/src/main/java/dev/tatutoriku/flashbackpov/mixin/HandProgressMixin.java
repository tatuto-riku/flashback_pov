package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ItemInHandRenderer.class)
abstract class HandProgressMixin {
    @WrapMethod(method = "submitHandsWithItems")
    private void pov$sway(float partial, PoseStack pose, SubmitNodeCollector buffers,
                          LocalPlayer player, int light, Operation<Void> original) {
        float x0 = player.xBobO, x1 = player.xBob, y0 = player.yBobO, y1 = player.yBob;
        float pitch = player.getViewXRot(partial), yaw = player.getViewYRot(partial);
        var sway = PovRenderer.handSway(pitch - (x0 + partial * (x1 - x0)),
                yaw - (y0 + partial * (y1 - y0)));
        if (sway == null) {
            original.call(partial, pose, buffers, player, light);
            return;
        }
        try {
            player.xBobO = player.xBob = pitch - sway.pitch();
            player.yBobO = player.yBob = yaw - sway.yaw();
            original.call(partial, pose, buffers, player, light);
        } finally {
            player.xBobO = x0;
            player.xBob = x1;
            player.yBobO = y0;
            player.yBob = y1;
        }
    }

    // Vanilla and Flashback both reach this point, including the Iris first-person passes.
    // Override render arguments only. Never swing the editor player or change gameplay state.
    @WrapMethod(method = "submitArmWithItem")
    private void pov$hand(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand,
                          float swing, ItemStack stack, float equip, PoseStack pose,
                          SubmitNodeCollector buffers, int light, Operation<Void> original) {
        var recorded = PovRenderer.handProgress(hand == InteractionHand.MAIN_HAND, swing, equip);
        if (recorded != null) {
            swing = recorded.swing();
            equip = recorded.equip();
        }
        original.call(player, partial, pitch, hand, swing, stack, equip, pose, buffers, light);
    }
}
