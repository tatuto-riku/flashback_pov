package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.textures.FilterMode;
import dev.tatutoriku.flashbackpov.mixin.GameRendererAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

import java.util.Optional;

/** Screen-space drawing shared by capture and playback using RenderPearl. Render thread only. */
final class UiBlit {
    private UiBlit() {}

    private static final RenderPipeline COMPOSITE = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("flashback_pov", "pipeline/composite"))
            .withVertexShader("core/screenquad").withFragmentShader("core/blit_screen")
            .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
            .withColorTargetState(new ColorTargetState(
                    Optional.of(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA),
                    GpuFormat.RGBA8_UNORM, ColorTargetState.WRITE_ALL))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).build();

    static void composite(RenderTarget source, RenderTarget dest) {
        draw(source, dest, COMPOSITE, FilterMode.NEAREST);
    }

    static void downscale(RenderTarget source, RenderTarget dest) {
        draw(source, dest, RenderPipelines.TRACY_BLIT, FilterMode.LINEAR);
    }

    private static void draw(RenderTarget source, RenderTarget dest, RenderPipeline pipeline, FilterMode filter) {
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "POV UI", dest.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.bindTexture("InSampler", source.getColorTextureView(),
                    RenderSystem.getSamplerCache().getClampToEdge(filter));
            pass.draw(3, 1, 0, 0);
        }
    }

    // Queue playback in vanilla GUI order, before the editor. Recorded UI rows start at the bottom.
    static void blit(RenderTarget texture, float x, float y, float w, float h, boolean topDown) {
        quad(texture, x, y, w, h, 0, 1, topDown ? 0 : 1, topDown ? 1 : 0);
    }

    static void blitLayer(RenderTarget texture, UiRect r, UiRect.Edges edges) {
        float x = r.x(), y = r.y(), w = r.width(), h = r.height();
        blit(texture, x, y, w, h, false);
        if (edges == null) return;
        if (y > 0) {
            quad(texture, 0, 0, w, y, 0, 1, edges.top(), edges.top());
            quad(texture, 0, y+h, w, y, 0, 1, edges.bottom(), edges.bottom());
        }
        if (x > 0) {
            quad(texture, 0, 0, x, h, edges.left(), edges.left(), 1, 0);
            quad(texture, x+w, 0, x, h, edges.right(), edges.right(), 1, 0);
        }
    }

    static void quad(RenderTarget texture, float x, float y, float w, float h, float left, float right, float top, float bottom) {
        var setup = TextureSetup.singleTexture(texture.getColorTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        var pose = new Matrix3x2f().translation(x, y).scale(w, h);
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(new BlitRenderState(
                net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA, setup, pose,
                0, 0, 1, 1, left, right, top, bottom, -1, null));
    }

    static void blurWorld(float fraction) {
        var mc = Minecraft.getInstance();
        int radius = Math.round(fraction * mc.gameRenderer.mainRenderTarget().height);
        if (radius < 1) return;
        int original = mc.options.getMenuBackgroundBlurriness();
        try {
            if (radius != original) updateBlur(mc, radius);
            mc.gameRenderer.processBlurEffect();
        } finally {
            if (radius != original) updateBlur(mc, original);
        }
    }

    // Restore the frame's original blur radius before the editor draws its own menus.
    private static void updateBlur(Minecraft mc, int radius) {
        var frame = mc.gameRenderer.gameRenderState();
        var level = frame.levelRenderState;
        ((GameRendererAccess) mc.gameRenderer).pov$globals().update(frame.windowRenderState.width,
                frame.windowRenderState.height, frame.optionsRenderState.glintStrength, level.gameTime,
                mc.getDeltaTracker(), radius, level.cameraRenderState.pos,
                frame.optionsRenderState.textureFiltering == TextureFilteringMethod.RGSS);
    }
}
