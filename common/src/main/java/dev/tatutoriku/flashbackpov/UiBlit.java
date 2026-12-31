package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.tatutoriku.flashbackpov.mixin.GameRendererAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.BlitRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

import java.util.OptionalInt;

/** Screen-space drawing shared by capture and playback. Render thread only. */
final class UiBlit {
    private UiBlit() {}

    private static final RenderPipeline COMPOSITE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("flashback_pov", "pipeline/composite"))
            .withVertexShader("core/screenquad").withFragmentShader("core/blit_screen")
            .withSampler("InSampler").withBlend(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA)
            .withDepthWrite(false).withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES).build();

    static GameRendererAccess renderer() {
        return (GameRendererAccess) Minecraft.getInstance().gameRenderer;
    }

    static void flush() {
        var renderer = renderer();
        renderer.pov$gui().render(renderer.pov$fog().getBuffer(FogRenderer.FogMode.NONE));
    }

    // These passes run after extraction. Preserve destination alpha for the menu + HUD recording.
    static void composite(RenderTarget source, RenderTarget dest) {
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "POV UI composite", dest.getColorTextureView(), OptionalInt.empty())) {
            pass.setPipeline(COMPOSITE);
            RenderSystem.bindDefaultUniforms(pass);
            pass.bindTexture("InSampler", source.getColorTextureView(),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(0, 3);
        }
    }

    // Queue playback in vanilla GUI order, before the editor. Recorded UI rows start at the bottom.
    static void blit(RenderTarget texture, float x, float y, float w, float h, boolean topDown) {
        quad(texture, x, y, w, h, topDown ? 0 : 1, topDown ? 1 : 0);
    }

    static void blitLayer(RenderTarget texture, UiRect r, byte[] pixels, int stride) {
        float x = r.x(), y = r.y(), w = r.width(), h = r.height();
        blit(texture, x, y, w, h, false);
        if ((x <= 0 && y <= 0) || !UiRect.hasBackdrop(pixels, stride)) return;
        if (y > 0) {
            quad(texture, 0, 0, w, y, 1, 1);
            quad(texture, 0, y+h, w, y, 0, 0);
        }
        if (x > 0) {
            quad(texture, 0, 0, x, h, 1, 1);
            quad(texture, x+w, 0, x, h, 1, 1);
        }
    }

    private static void quad(RenderTarget texture, float x, float y, float w, float h, float top, float bottom) {
        quad(texture, x, y, w, h, 0, 1, top, bottom);
    }

    static void quad(RenderTarget texture, float x, float y, float w, float h,
                     float left, float right, float top, float bottom) {
        var setup = TextureSetup.singleTexture(texture.getColorTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        var pose = new Matrix3x2f().translation(x, y).scale(w, h);
        renderer().pov$state().submitGuiElement(new BlitRenderState(
                RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA, setup, pose,
                0, 0, 1, 1, left, right, top, bottom, -1, null));
    }

    static void blurWorld(float fraction) {
        var mc = Minecraft.getInstance();
        int radius = Math.round(fraction * mc.getMainRenderTarget().height);
        if (radius < 1) return;
        int original = mc.options.getMenuBackgroundBlurriness();
        try {
            if (radius != original) updateBlur(mc, radius);
            mc.gameRenderer.processBlurEffect();
        } finally {
            if (radius != original) updateBlur(mc, original);
        }
    }

    // 1.21.11 reads the menu radius from the global uniform buffer, shared by subsequent passes.
    private static void updateBlur(Minecraft mc, int radius) {
        var window = mc.getWindow();
        mc.gameRenderer.getGlobalSettingsUniform().update(window.getWidth(), window.getHeight(),
                mc.options.glintStrength().get(), mc.level == null ? 0L : mc.level.getGameTime(),
                mc.getDeltaTracker(), radius, mc.gameRenderer.getMainCamera(),
                mc.options.textureFiltering().get() == TextureFilteringMethod.RGSS);
    }
}
