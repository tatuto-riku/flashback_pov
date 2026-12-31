package dev.tatutoriku.flashbackpov.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.moulberry.flashback.Flashback;
import dev.tatutoriku.flashbackpov.PovRenderer;
import net.minecraft.client.gui.screens.WinScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(WinScreen.class)
abstract class WinScreenMixin {
    // Never substitute the editor account name into someone else's recorded poem.
    @ModifyExpressionValue(method = "addPoemFile", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/User;getName()Ljava/lang/String;"))
    private String pov$playerName(String original) {
        if (Flashback.getReplayServer() == null || net.minecraft.client.Minecraft.getInstance().gui.screen() == (Object)this)
            return original;
        var player = PovRenderer.handTarget();
        return player == null ? "Player" : java.util.regex.Matcher.quoteReplacement(player.getScoreboardName());
    }
}
