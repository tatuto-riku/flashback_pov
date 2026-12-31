package dev.tatutoriku.flashbackpov.mixin;

import dev.tatutoriku.flashbackpov.HudCommands;
import net.minecraft.client.gui.*;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiGraphicsExtractor.class)
abstract class GraphicsCommandsMixin {
    @Inject(method = "blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIII)V", at = @At("HEAD"))
    private void pov$sprite(RenderPipeline pipeline, Identifier id, int x, int y, int w, int h, int color, CallbackInfo ci) {
        if (HudCommands.accepts(this) && HudCommands.beginSprite()) HudCommands.sprite(pipeline, id, x, y, w, h, color);
    }

    @Inject(method = "blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIIIIIII)V", at = @At("HEAD"))
    private void pov$region(RenderPipeline pipeline, Identifier id, int width, int height, int u, int v,
                            int x, int y, int w, int h, int color, CallbackInfo ci) {
        if (HudCommands.accepts(this) && HudCommands.beginSprite()) HudCommands.region(pipeline, id, width, height, u, v, x, y, w, h, color);
    }

    @Inject(method = "blitNineSlicedSprite", at = @At("HEAD"))
    private void pov$nine(RenderPipeline pipeline, TextureAtlasSprite sprite, GuiSpriteScaling.NineSlice slice,
                          int x, int y, int w, int h, int color, CallbackInfo ci) {
        if (HudCommands.accepts(this) && HudCommands.beginSprite())
            HudCommands.sprite(pipeline, HudCommands.guiName(sprite), x, y, w, h, color);
    }

    @Inject(method = "blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;IIIII)V", at = @At("HEAD"))
    private void pov$direct(RenderPipeline pipeline, TextureAtlasSprite sprite, int x, int y, int w, int h, int color, CallbackInfo ci) {
        if (HudCommands.accepts(this) && HudCommands.beginSprite())
            HudCommands.direct(pipeline, sprite, x, y, w, h, color);
    }

    @Inject(method = "blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;IIIIIIIII)V", at = @At("HEAD"))
    private void pov$directRegion(RenderPipeline pipeline, TextureAtlasSprite sprite, int width, int height, int u, int v,
                                  int x, int y, int w, int h, int color, CallbackInfo ci) {
        if (HudCommands.accepts(this) && HudCommands.beginSprite())
            HudCommands.region(pipeline, HudCommands.guiName(sprite), width, height, u, v, x, y, w, h, color);
    }

    @Inject(method = "blitTiledSprite", at = @At("HEAD"))
    private void pov$tile(RenderPipeline pipeline, TextureAtlasSprite sprite, int x, int y, int w, int h, int u, int v,
                          int tw, int th, int sw, int sh, int color, CallbackInfo ci) {
        if (HudCommands.accepts(this) && HudCommands.beginSprite())
            HudCommands.tile(pipeline, sprite, x, y, w, h, u, v, tw, th, sw, sh, color);
    }

    @Inject(method = {
            "blitTiledSprite",
            "blitNineSlicedSprite",
            "blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;IIIIIIIII)V",
            "blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;IIIII)V",
            "blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIII)V",
            "blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIIIIIII)V"
    }, at = @At("RETURN"))
    private void pov$endSprite(CallbackInfo ci) {
        if (HudCommands.accepts(this)) HudCommands.endSprite();
    }

    @Inject(method = "fill(Lcom/mojang/blaze3d/pipeline/RenderPipeline;IIIII)V", at = @At("HEAD"))
    private void pov$fill(RenderPipeline pipeline, int x, int y, int x2, int y2, int color, CallbackInfo ci) {
        if (HudCommands.accepts(this)) HudCommands.fill(pipeline, x, y, x2, y2, color);
    }

    @Inject(method = "innerBlit(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIIFFFFI)V", at = @At("HEAD"))
    private void pov$uv(RenderPipeline pipeline, Identifier id, int x1, int x2, int y1, int y2,
                        float u0, float u1, float v0, float v1, int color, CallbackInfo ci) {
        if (HudCommands.accepts(this)) HudCommands.uv(pipeline, id, x1, x2, y1, y2, u0, u1, v0, v1, color);
    }

    @Inject(method = "item(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;addItem(Lnet/minecraft/client/renderer/state/gui/GuiItemRenderState;)V"))
    private void pov$item(LivingEntity player, Level level, ItemStack stack, int x, int y, int seed, CallbackInfo ci,
                          @com.llamalad7.mixinextras.sugar.Local net.minecraft.client.renderer.item.TrackingItemStackRenderState model) {
        if (HudCommands.accepts(this)) HudCommands.item(stack, x, y, seed, player, level, model);
    }

    @Inject(method = "enableScissor", at = @At("HEAD"))
    private void pov$clip(int x, int y, int x2, int y2, CallbackInfo ci) {
        if (HudCommands.accepts(this)) HudCommands.clip(x, y, x2, y2);
    }

    @Inject(method = "disableScissor", at = @At("HEAD"))
    private void pov$unclip(CallbackInfo ci) {
        if (HudCommands.accepts(this)) HudCommands.unclip();
    }

    @Inject(method = "nextStratum", at = @At("HEAD"))
    private void pov$layer(CallbackInfo ci) {
        if (HudCommands.accepts(this)) HudCommands.layer(false);
    }

    @Inject(method = "blurBeforeThisStratum", at = @At("HEAD"))
    private void pov$blur(CallbackInfo ci) {
        if (HudCommands.accepts(this)) HudCommands.layer(true);
    }

    @Inject(method = "fillGradient", at = @At("HEAD"))
    private void pov$gradient(int x, int y, int x2, int y2, int top, int bottom, CallbackInfo ci) {
        if (HudCommands.accepts(this)) HudCommands.gradient(x, y, x2, y2, top, bottom);
    }
}
