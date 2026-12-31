package dev.tatutoriku.flashbackpov.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiGraphicsExtractor.class)
public interface ExtractorAccess {
    @Accessor("guiRenderState") GuiRenderState pov$state();

    @Accessor("guiSprites") net.minecraft.client.renderer.texture.TextureAtlas pov$atlas();

    @org.spongepowered.asm.mixin.gen.Invoker("innerBlit")
    void pov$blit(com.mojang.blaze3d.pipeline.RenderPipeline pipeline, net.minecraft.resources.Identifier id,
                  int x1, int x2, int y1, int y2, float u0, float u1, float v0, float v1, int color);

    @org.spongepowered.asm.mixin.gen.Invoker("blitTiledSprite")
    void pov$tile(com.mojang.blaze3d.pipeline.RenderPipeline pipeline, net.minecraft.client.renderer.texture.TextureAtlasSprite sprite,
                  int x, int y, int width, int height, int u, int v, int tw, int th, int sw, int sh, int color);
}
