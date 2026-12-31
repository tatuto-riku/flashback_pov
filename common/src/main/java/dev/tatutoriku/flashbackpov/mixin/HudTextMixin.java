package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.HudCommands;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.gui.render.state.GuiTextRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderState.class)
abstract class HudTextMixin {
    @Inject(method = "submitItem", at = @At("HEAD"))
    private void pov$item(net.minecraft.client.gui.render.state.GuiItemRenderState item, CallbackInfo ci) {
        HudCommands.itemState((GuiRenderState)(Object)this, item);
    }

    @Inject(method = "submitPicturesInPictureState", at = @At("HEAD"))
    private void pov$preview(net.minecraft.client.gui.render.state.pip.PictureInPictureRenderState state, CallbackInfo ci) {
        HudCommands.preview((GuiRenderState)(Object)this, state);
    }

    @Inject(method = "submitBlitToCurrentLayer", at = @At("HEAD"))
    private void pov$prepared(net.minecraft.client.gui.render.state.BlitRenderState blit, CallbackInfo ci) {
        HudCommands.prepared((GuiRenderState)(Object)this, blit);
    }

    @Inject(method = "submitGuiElement", at = @At("HEAD"))
    private void pov$element(net.minecraft.client.gui.render.state.GuiElementRenderState state, CallbackInfo ci) {
        HudCommands.element((GuiRenderState)(Object)this, state);
    }

    @Inject(method = "submitText", at = @At("HEAD"))
    private void pov$text(GuiTextRenderState state, CallbackInfo ci) {
        HudCommands.text((GuiRenderState)(Object)this, state);
    }
}
