package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.tatutoriku.flashbackpov.mixin.ExtractorAccess;
import dev.tatutoriku.flashbackpov.track.HudTrack;
import dev.tatutoriku.flashbackpov.track.HudTrack.*;
import dev.tatutoriku.flashbackpov.track.Track;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** 1.21.1 submits draws immediately. Keep the live HUD untouched, then render only
 * non-reproducible icons into a small area of the now-unused recording layer. */
public final class HudCommands {
    private static boolean portraitPass;
    public static boolean drawingPortrait() { return portraitPass; }

    private static GuiGraphics owner;
    private static final ArrayList<Command> commands = new ArrayList<>();
    private record Icon(ItemStack item, int seed, int index, boolean preview) {}
    private static final ArrayList<Icon> icons = new ArrayList<>();
    private static int depth, clips, drawZ;
    private static float previousZ;
    private static boolean portrait;
    private static int textTooltips;

    static void begin(GuiGraphics graphics) {
        owner = graphics;
        commands.clear();
        icons.clear();
        clips = depth = drawZ = 0;
        previousZ = 0;
        portrait = false;
        textTooltips = 0;
    }

    public static boolean startTextTooltip(GuiGraphics graphics) {
        if (owner!=graphics || depth!=0) return false;
        textTooltips++;
        return true;
    }
    public static boolean textTooltip() { return textTooltips>0 && owner!=null; }
    public static void endTextTooltip() { textTooltips--; }

    // A direct mesh outside an observed call can contain arbitrary mod UI.
    public static void mesh() {
        if (owner != null && depth == 0 && RenderSystem.isOnRenderThread()) owner = null;
    }
    public static boolean enter(Object graphics) { return depth++ == 0 && owner != null && graphics == owner; }
    public static void leave() { depth--; }
    static void world(Runnable draw) {
        depth++;
        try { draw.run(); } finally { depth--; }
    }

    private static void add(Kind kind, String value, int x, int y, int w, int h, int color,
                            Region region, List<Run> runs, int detail, Uv uv) {
        var m = owner.pose().last().pose();
        float z = m.m32() + drawZ;
        drawZ = 0;
        if (Math.abs(z) > 4096 || commands.size() >= HudTrack.LIMIT || value.length() > 256 || !m.isFinite()
                || Math.abs(m.m00()) > 64 || Math.abs(m.m11()) > 64 || Math.abs(m.m10()) > 64
                || Math.abs(m.m01()) > 64 || Math.abs(m.m30()) > 65536 || Math.abs(m.m31()) > 65536
                || Math.abs((long)x) > 65536 || Math.abs((long)y) > 65536
                || Math.abs((long)w) > 16384 || Math.abs((long)h) > 16384) {
            owner = null;
            return;
        }
        // Counts and tooltips use z translations instead of explicit GUI strata on 1.21.1.
        if (z != previousZ) {
            if (commands.size() + 1 >= HudTrack.LIMIT) { owner = null; return; }
            layer(false, z);
        }
        commands.add(new Command(kind, value, x, y, w, h, color, m.m00(), m.m11(), m.m30(), m.m31(),
                region, runs, null, detail, uv, m.m01(), m.m10()));
    }

    static void layer(boolean clear, float z) {
        if (owner == null) return;
        if (commands.size() >= HudTrack.LIMIT) { owner = null; return; }
        previousZ = z;
        commands.add(new Command(Kind.LAYER, "", clear ? 1 : 0, 0, 0, 0, Float.floatToIntBits(z),
                1, 1, 0, 0, null, List.of(), null));
    }

    private static int tint() {
        var rgba = RenderSystem.getShaderColor();
        int color = 0;
        for (int i : CHANNELS) color = color << 8 | Math.clamp(Math.round(rgba[i]*255), 0, 255);
        return color;
    }
    private static final int[] CHANNELS = {3, 0, 1, 2};

    public static void sprite(ResourceLocation id, int x, int y, int z, int w, int h, Region r) {
        if (r != null && (r.width() < 1 || r.height() < 1 || r.width() > 65535 || r.height() > 65535
                || r.u() < 0 || r.v() < 0 || w < 0 || h < 0 || r.u()+w > r.width() || r.v()+h > r.height())) {
            owner = null;
            return;
        }
        boolean attack = id.getPath().startsWith("hud/crosshair_attack_indicator");
        var kind = r == null ? (attack ? Kind.CROSSHAIR : Kind.SPRITE) : (attack ? Kind.CROSSHAIR_REGION : Kind.REGION);
        drawZ = z;
        add(kind, id.toString(), x, y, w, h, tint(), r, List.of(), 0, null);
    }

    public static void texture(ResourceLocation id, int x, int x2, int y, int y2, int z, float u, float u2, float v, float v2) {
        var uv = new Uv(u, u2, v, v2);
        if (!uv.valid() || !id.getPath().endsWith(".png")) { owner = null; return; }
        drawZ = z;
        add(Kind.UV, id.toString(), x, y, x2-x, y2-y, tint(), null, List.of(), 0, uv);
    }

    public static void fill(RenderType type, int x, int y, int x2, int y2, int z, int color, int end) {
        if (type != RenderType.gui() && type != RenderType.guiOverlay()) { owner = null; return; }
        drawZ = z;
        add(color == end ? Kind.FILL : Kind.GRADIENT, "", x, y, x2-x, y2-y, color, null, List.of(), end, null);
    }

    public static void clip(int x, int y, int x2, int y2) {
        if (++clips > 32 || x2 < x || y2 < y) { owner = null; return; }
        add(Kind.CLIP, "", x, y, x2-x, y2-y, 0, null, List.of(), 0, null);
    }

    public static void unclip() {
        if (--clips < 0) { owner = null; return; }
        add(Kind.UNCLIP, "", 0, 0, 0, 0, 0, null, List.of(), 0, null);
    }

    static void blur(float radius) {
        if (owner != null) add(Kind.BLUR, "", 0, 0, 0, 0, Math.round(radius*1000000), null, List.of(), 0, null);
    }

    public static void text(Font font, Object text, int x, int y, int color, boolean shadow) {
        if (text == null) return;
        if (font != Minecraft.getInstance().font) { owner = null; return; }
        var line = new HudLine();
        var seq = text instanceof String s ? net.minecraft.network.chat.Component.literal(s).getVisualOrderText()
                : (FormattedCharSequence)text;
        if (!seq.accept(line)) { owner = null; return; }
        add(Kind.TEXT, line.value.toString(), x, y, shadow ? 1 : 0, 0, color, null, line.runs, 0, null);
    }

    public static void portrait(int x, int y, int x2, int y2, int scale, float offset,
                                net.minecraft.world.entity.Entity entity, int mx, int my) {
        if (entity != Minecraft.getInstance().player || scale != 30 || offset != .0625f || portrait
                || x2-x != 49 || y2-y != 70 || Math.abs((long)mx)>65536 || Math.abs((long)my)>65536) {
            owner = null;
            return;
        }
        portrait = true;
        add(Kind.PORTRAIT, "", x, y, 49, 70, mx, null, List.of(), my, null);
    }

    public static void item(ItemStack stack, int x, int y, int seed, boolean preview) {
        if (stack.isEmpty()) return;
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (stack.getComponentsPatch().isEmpty() && !stack.is(Items.CLOCK) && !id.getPath().contains("compass")) {
            add(Kind.ITEM, id.toString(), x, y, stack.getCount(), preview ? 1 : 0, seed, null, List.of(), 0, null);
        } else {
            if (icons.size() >= 128) { owner = null; return; }
            add(Kind.PATCH, "", x, y, 16, 16, 0, null, List.of(), 0, null);
            if (owner != null) icons.add(new Icon(stack.copy(), seed, commands.size()-1, preview));
        }
    }

    static Snapshot finish(Track.Crosshair crosshair) {
        boolean valid = owner != null && depth == 0 && clips == 0;
        owner = null;
        if (!valid) return null;
        var win = Minecraft.getInstance().getWindow();
        int cols = Math.min(icons.size(), (int)(win.getWidth()/win.getGuiScale()+1)/17);
        if (!icons.isEmpty()) {
            if (cols == 0) return null;
            int w = cols*17-1, h = Math.ceilDiv(icons.size(), cols)*17-1;
            double scale = win.getGuiScale();
            double budget = FlashbackPov.settings.quality.scale(win.getWidth(), win.getHeight());
            if (h*scale > win.getHeight() || w*scale > 8192 || h*scale > 8192
                    || w*scale*h*scale >= budget*win.getWidth()*budget*win.getHeight()) return null;
            for (int i=0; i<icons.size(); i++) {
                int index = icons.get(i).index;
                var c = commands.get(index);
                if (c.x()<0 || c.y()<0 || c.x()+16>win.getGuiScaledWidth() || c.y()+16>win.getGuiScaledHeight()) return null;
                commands.set(index, new Command(c.kind(), "", c.x(), c.y(), 16, 16, 0, c.scaleX(), c.scaleY(),
                        c.offsetX(), c.offsetY(), new Region(w,h,i%cols*17,i/cols*17), List.of(), null, 0, null, c.m01(), c.m10()));
            }
        }
        return new Snapshot(win.getGuiScaledWidth(), win.getGuiScaledHeight(), crosshair, commands);
    }

    static void renderIcons(Snapshot frame) {
        var mc = Minecraft.getInstance();
        var g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        for (var icon : icons) {
            var r = frame.commands().get(icon.index).region();
            g.enableScissor(r.u(), r.v(), r.u()+16, r.v()+16);
            try {
                if (icon.preview) g.renderFakeItem(icon.item, r.u(), r.v(), icon.seed);
                else g.renderItem(icon.item, r.u(), r.v(), icon.seed);
                g.flush();
            } finally { g.disableScissor(); }
        }
    }

    void draw(Snapshot frame, GuiGraphics g, UiRect rect, int atlas) {
        var pose = g.pose();
        int depth = 0;
        float z = 0;
        try {
            for (var cmd : frame.commands()) {
                if (cmd.kind() == Kind.LAYER) {
                    z = Float.intBitsToFloat(cmd.color());
                    if (!(Math.abs(z) <= 4096)) z = 0;
                    if (cmd.x() == 1) {
                        g.flush();
                        RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
                    }
                    continue;
                }
                if (cmd.kind() == Kind.UNCLIP) {
                    g.disableScissor();
                    depth--;
                    continue;
                }
                var r = depth == 0 && UiRect.fullScreen(cmd, frame.width(), frame.height())
                        ? new UiRect(0, 0, g.guiWidth(), g.guiHeight()) : rect;
                float sx = r.width()/frame.width(), sy = r.height()/frame.height();
                int x = cmd.x(), y = cmd.y(), w = cmd.width(), h = cmd.height(), color = cmd.color();
                if (cmd.kind() == Kind.BLUR) {
                    g.flush();
                    UiBlit.blurWorld(color/1000000f);
                    continue;
                }
                if (cmd.kind() == Kind.PORTRAIT) {
                    var player = PovRenderer.handTarget();
                    if (player != null) {
                        float cx = r.x()+sx*(x+w*.5f), cy = r.y()+sy*(y+h*.5f);
                        int left = (int)Math.floor(r.x()+sx*x), top = (int)Math.floor(r.y()+sy*y);
                        int right = (int)Math.ceil(r.x()+sx*(x+w)), bottom = (int)Math.ceil(r.y()+sy*(y+h));
                        float midX = (left+right)*.5f, midY = (top+bottom)*.5f;
                        // Vanilla puts the model at Z=50. Scaling its depth with the preview
                        // pushes the tilted head through the inventory background. Apply the
                        // screen transform only to XY, leaving model normals and depth intact.
                        pose.pushPose();
                        portraitPass = true;
                        try {
                            pose.last().pose().translate(cx,cy,0).scale(sx,sy,1).translate(-midX,-midY,0);
                            net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventoryFollowsMouse(
                                    g, left, top, right, bottom, 30, .0625f,
                                    midX+(color-x-w*.5f), midY+(cmd.detail()-y-h*.5f), player);
                        } finally {
                            portraitPass = false;
                            pose.popPose();
                        }
                    }
                    continue;
                }
                pose.pushPose();
                try {
                    pose.translate(r.x(), r.y(), z);
                    pose.scale(sx, sy, 1);
                    pose.mulPose(new org.joml.Matrix4f().m00(cmd.scaleX()).m11(cmd.scaleY()).m01(cmd.m01())
                            .m10(cmd.m10()).m30(cmd.offsetX()).m31(cmd.offsetY()));
                    switch (cmd.kind()) {
                        case CLIP -> {
                            // 1.21.1 scissor bounds are absolute GUI coordinates, independent of the pose.
                            // Round outwards so fractional preview scales keep the edge pixels.
                            g.enableScissor((int)Math.floor(r.x()+sx*x), (int)Math.floor(r.y()+sy*y),
                                    (int)Math.ceil(r.x()+sx*(x+w)), (int)Math.ceil(r.y()+sy*(y+h)));
                            depth++;
                        }
                        case FILL -> g.fill(x,y,x+w,y+h,color);
                        case GRADIENT -> g.fillGradient(x,y,x+w,y+h,color,cmd.detail());
                        case TEXT -> g.drawString(Minecraft.getInstance().font, HudLine.replay(cmd.value(),cmd.runs()),x,y,color,w!=0);
                        case ITEM -> {
                            var id = ResourceLocation.parse(cmd.value());
                            if (BuiltInRegistries.ITEM.containsKey(id)) {
                                var stack = new ItemStack(BuiltInRegistries.ITEM.get(id), w);
                                if (h == 1) g.renderFakeItem(stack,x,y,color);
                                else g.renderItem(stack,x,y,color);
                            }
                        }
                        case PATCH -> {
                            g.flush();
                            if (atlas >= 0) UiBlit.patch(atlas,pose.last().pose(),x,y,cmd.region());
                        }
                        case SPRITE, REGION, CROSSHAIR, CROSSHAIR_REGION, UV -> {
                            var id = ResourceLocation.parse(cmd.value());
                            RenderSystem.enableBlend();
                            if (cmd.kind() == Kind.CROSSHAIR || cmd.kind() == Kind.CROSSHAIR_REGION)
                                RenderSystem.blendFuncSeparate(org.lwjgl.opengl.GL11.GL_ONE_MINUS_DST_COLOR,
                                        org.lwjgl.opengl.GL11.GL_ONE_MINUS_SRC_COLOR, 1, 0);
                            RenderSystem.setShaderColor((color>>16&255)/255f, (color>>8&255)/255f, (color&255)/255f, (color>>>24)/255f);
                            try {
                                var src = cmd.region();
                                var uv = cmd.uv();
                                if (uv != null) ((ExtractorAccess)g).pov$blit(id,x,x+w,y,y+h,0,uv.u0(),uv.u1(),uv.v0(),uv.v1());
                                else if (src != null) g.blitSprite(id,src.width(),src.height(),src.u(),src.v(),x,y,w,h);
                                else g.blitSprite(id,x,y,w,h);
                            } finally {
                                RenderSystem.setShaderColor(1,1,1,1);
                                RenderSystem.defaultBlendFunc();
                                RenderSystem.disableBlend();
                            }
                        }
                        default -> {}
                    }
                } finally { pose.popPose(); }
            }
        } finally {
            while (depth-- > 0) g.disableScissor();
            g.flush();
        }
    }
}
