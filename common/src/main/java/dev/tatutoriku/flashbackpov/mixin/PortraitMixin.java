package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.HudCommands;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityPortraitWidget.class)
abstract class PortraitMixin {
    @Inject(method = "extractEntityInInventoryFollowsMouse(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIIIFFLnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"))
    private static void pov$portrait(GuiGraphicsExtractor graphics, int x, int y, int x2, int y2,
                                     float scale, float offset, Entity entity, CallbackInfo ci) {
        if (HudCommands.accepts(graphics)) HudCommands.portrait(x, y, x2, y2, scale, offset, entity);
    }
}
