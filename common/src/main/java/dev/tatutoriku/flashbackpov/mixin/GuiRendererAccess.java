package dev.tatutoriku.flashbackpov.mixin;

import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiRenderer.class)
public interface GuiRendererAccess {
    @Accessor("renderState") GuiRenderState pov$state();
    @Mutable @Accessor("renderState") void pov$state(GuiRenderState state);
}
