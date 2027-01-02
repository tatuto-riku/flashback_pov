package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.tatutoriku.flashbackpov.HudCommands;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import net.minecraft.client.gui.screens.inventory.tooltip.*;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.injection.At;
import java.util.List;

@Mixin(GuiGraphics.class)
abstract class GraphicsCommandsMixin {
    // Tooltips batch their background and submit text straight to Font.drawInBatch.
    // Only known text components can bypass the unknown-mesh fallback.
    @WrapMethod(method="renderTooltipInternal")
    private void pov$tooltip(Font font,List<ClientTooltipComponent> lines,int x,int y,
                             ClientTooltipPositioner positioner,Operation<Void> draw) {
        var graphics=(GuiGraphics)(Object)this;
        if (lines.stream().anyMatch(c->c.getClass()!=ClientTextTooltip.class)
                || !HudCommands.startTextTooltip(graphics)) {
            draw.call(font,lines,x,y,positioner);
            return;
        }
        try {
            draw.call(font,lines,x,y,positioner);
            graphics.flush();
        } finally { HudCommands.endTextTooltip(); }
    }

    @WrapMethod(method="flush")
    private void pov$tooltipBatch(Operation<Void> flush) {
        if (!HudCommands.textTooltip()) { flush.call(); return; }
        HudCommands.enter(this);
        try { flush.call(); } finally { HudCommands.leave(); }
    }

    @WrapOperation(method="renderTooltipInternal",at=@At(value="INVOKE",
            target="Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipComponent;renderText(Lnet/minecraft/client/gui/Font;IILorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;)V"))
    private void pov$tooltipLine(ClientTooltipComponent line,Font font,int x,int y,Matrix4f pose,
                                 MultiBufferSource.BufferSource buffer,Operation<Void> draw) {
        if (!HudCommands.textTooltip() || !(line instanceof TooltipTextAccess text)) {
            draw.call(line,font,x,y,pose,buffer);
            return;
        }
        HudCommands.text(font,text.pov$text(),x,y,-1,true);
        // Switching glyph pages can submit a mesh inside Font.drawInBatch, before GuiGraphics.flush.
        HudCommands.enter(this);
        try { draw.call(line,font,x,y,pose,buffer); }
        finally { HudCommands.leave(); }
    }

    @WrapMethod(method = "blitSprite(Lnet/minecraft/resources/ResourceLocation;IIIII)V")
    private void pov$blitSprite(ResourceLocation id, int x, int y, int z, int w, int h, Operation<Void> draw) {
        boolean outer = HudCommands.enter(this);
        try {
            if (outer) HudCommands.sprite(id, x, y, z, w, h, null);
            draw.call(id, x, y, z, w, h);
        } finally { HudCommands.leave(); }
    }

    @WrapMethod(method = "blitSprite(Lnet/minecraft/resources/ResourceLocation;IIIIIIIII)V")
    private void pov$blitSprite(ResourceLocation id, int sw, int sh, int u, int v, int x, int y, int z, int w, int h, Operation<Void> draw) {
        boolean outer = HudCommands.enter(this);
        try {
            if (outer) HudCommands.sprite(id, x, y, z, w, h, new dev.tatutoriku.flashbackpov.track.HudTrack.Region(sw, sh, u, v));
            draw.call(id, sw, sh, u, v, x, y, z, w, h);
        } finally { HudCommands.leave(); }
    }

    @WrapMethod(method = "innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFF)V")
    private void pov$innerBlit(ResourceLocation id, int x, int x2, int y, int y2, int z, float u, float u2, float v, float v2, Operation<Void> draw) {
        boolean outer = HudCommands.enter(this);
        try {
            if (outer) HudCommands.texture(id, x, x2, y, y2, z, u, u2, v, v2);
            draw.call(id, x, x2, y, y2, z, u, u2, v, v2);
        } finally { HudCommands.leave(); }
    }

    @WrapMethod(method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V")
    private void pov$renderItem(LivingEntity entity, Level level, ItemStack item, int x, int y, int seed, int z, Operation<Void> draw) {
        boolean outer = HudCommands.enter(this);
        try {
            if (outer) HudCommands.item(item, x, y, seed, entity == null);
            draw.call(entity, level, item, x, y, seed, z);
        } finally { HudCommands.leave(); }
    }

    @WrapMethod(method = "drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)I")
    private int pov$drawString(Font font, String text, int x, int y, int color, boolean shade, Operation<Integer> draw) {
        boolean outer = HudCommands.enter(this);
        try {
            if (outer) HudCommands.text(font, text, x, y, color, shade);
            return draw.call(font, text, x, y, color, shade);
        } finally { HudCommands.leave(); }
    }

    @WrapMethod(method = "drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)I")
    private int pov$drawString(Font font, FormattedCharSequence text, int x, int y, int color, boolean shade, Operation<Integer> draw) {
        boolean outer = HudCommands.enter(this);
        try {
            if (outer) HudCommands.text(font, text, x, y, color, shade);
            return draw.call(font, text, x, y, color, shade);
        } finally { HudCommands.leave(); }
    }

    @WrapMethod(method = "fill(Lnet/minecraft/client/renderer/RenderType;IIIIII)V")
    private void pov$fill(RenderType type, int x, int y, int x2, int y2, int z, int color, Operation<Void> draw) {
        boolean outer = HudCommands.enter(this);
        try {
            if (outer) HudCommands.fill(type, x, y, x2, y2, z, color, color);
            draw.call(type, x, y, x2, y2, z, color);
        } finally { HudCommands.leave(); }
    }

    @WrapMethod(method = "fillGradient(Lnet/minecraft/client/renderer/RenderType;IIIIIII)V")
    private void pov$fillGradient(RenderType type, int x, int y, int x2, int y2, int color, int end, int z, Operation<Void> draw) {
        boolean outer = HudCommands.enter(this);
        try {
            if (outer) HudCommands.fill(type, x, y, x2, y2, z, color, end);
            draw.call(type, x, y, x2, y2, color, end, z);
        } finally { HudCommands.leave(); }
    }

    @WrapMethod(method = "enableScissor(IIII)V")
    private void pov$enableScissor(int x, int y, int x2, int y2, Operation<Void> draw) {
        boolean outer = HudCommands.enter(this);
        try {
            if (outer) HudCommands.clip(x, y, x2, y2);
            draw.call(x, y, x2, y2);
        } finally { HudCommands.leave(); }
    }

    @WrapMethod(method = "disableScissor")
    private void pov$unclip(Operation<Void> draw) {
        boolean outer = HudCommands.enter(this);
        try {
            if (outer) HudCommands.unclip();
            draw.call();
        } finally { HudCommands.leave(); }
    }
}
