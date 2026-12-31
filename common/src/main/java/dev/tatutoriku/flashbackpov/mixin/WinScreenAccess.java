package dev.tatutoriku.flashbackpov.mixin;

import net.minecraft.client.gui.screens.WinScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WinScreen.class)
public interface WinScreenAccess {
    @Accessor("poem") boolean pov$poem();
    @Accessor("scroll") float pov$scroll();
    @Accessor("scroll") void pov$scroll(float value);
    @Accessor("scrollSpeed") void pov$speed(float value);
}
