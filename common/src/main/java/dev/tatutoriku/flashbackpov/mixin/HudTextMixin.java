package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.HudCommands;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderState.class)
abstract class HudTextMixin {
    @Inject(method = "addItem", at = @At("HEAD"))
    private void pov$item(net.minecraft.client.renderer.state.gui.GuiItemRenderState item, CallbackInfo ci) {
        HudCommands.itemState((GuiRenderState)(Object)this, item);
    }

    @Inject(method = "addPicturesInPictureState", at = @At("HEAD"))
    private void pov$preview(net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState state, CallbackInfo ci) {
        HudCommands.preview((GuiRenderState)(Object)this, state);
    }

    @Inject(method = "addBlitToCurrentLayer", at = @At("HEAD"))
    private void pov$prepared(net.minecraft.client.renderer.state.gui.BlitRenderState blit, CallbackInfo ci) {
        HudCommands.prepared((GuiRenderState)(Object)this, blit);
    }

    @Inject(method = "addGuiElement", at = @At("HEAD"))
    private void pov$element(net.minecraft.client.renderer.state.gui.GuiElementRenderState state, CallbackInfo ci) {
        HudCommands.element((GuiRenderState)(Object)this, state);
    }

    @Inject(method = "addText", at = @At("HEAD"))
    private void pov$text(GuiTextRenderState state, CallbackInfo ci) {
        HudCommands.text((GuiRenderState)(Object)this, state);
    }
}
