package dev.tatutoriku.flashbackpov.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GuiTextRenderState.class)
public interface TextStateAccess {
    @Accessor("text") FormattedCharSequence pov$text();
    @Accessor("font") Font pov$font();
    @Accessor("x") int pov$x();
    @Accessor("y") int pov$y();
    @Accessor("color") int pov$color();
    @Accessor("backgroundColor") int pov$background();
    @Accessor("dropShadow") boolean pov$shadow();
}
