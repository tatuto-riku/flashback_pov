package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.HudCommands;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InventoryScreen.class)
abstract class PortraitMixin {
    @Inject(method = "renderEntityInInventoryFollowsMouse(Lnet/minecraft/client/gui/GuiGraphics;IIIIIFFFLnet/minecraft/world/entity/LivingEntity;)V", at = @At("HEAD"))
    private static void pov$portrait(GuiGraphics graphics, int x, int y, int x2, int y2,
                                     int scale, float offset, float mouseX, float mouseY, net.minecraft.world.entity.LivingEntity entity, CallbackInfo ci) {
        if (HudCommands.accepts(graphics)) HudCommands.portrait(x, y, x2, y2, scale, offset, entity, Math.round(mouseX), Math.round(mouseY));
    }
}
