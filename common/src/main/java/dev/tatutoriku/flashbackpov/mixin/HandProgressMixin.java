package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ItemInHandRenderer.class)
abstract class HandProgressMixin {
    // Vanilla and Flashback both reach this point, including the Iris first-person passes.
    // Override render arguments only. Never swing the editor player or change gameplay state.
    @WrapMethod(method = "renderArmWithItem")
    private void pov$hand(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand,
                          float swing, ItemStack stack, float equip, PoseStack pose,
                          SubmitNodeCollector buffers, int light, Operation<Void> original) {
        var recorded = PovRenderer.handProgress(player, hand == InteractionHand.MAIN_HAND, swing, equip);
        if (recorded != null) {
            swing = recorded.swing();
            equip = recorded.equip();
        }
        original.call(player, partial, pitch, hand, swing, stack, equip, pose, buffers, light);
    }
}
