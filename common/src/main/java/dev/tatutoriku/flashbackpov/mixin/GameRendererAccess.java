package dev.tatutoriku.flashbackpov.mixin;

import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GameRenderer.class)
public interface GameRendererAccess {
    @Accessor("guiRenderer") GuiRenderer pov$gui();
    @Accessor("guiRenderState") GuiRenderState pov$state();
    @Accessor("fogRenderer") FogRenderer pov$fog();
}
