package dev.tatutoriku.flashbackpov;

import dev.tatutoriku.flashbackpov.track.HudTrack;
import dev.tatutoriku.flashbackpov.track.HudTrack.*;
import dev.tatutoriku.flashbackpov.track.Track;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.render.state.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.item.DyeColor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;

import dev.tatutoriku.flashbackpov.mixin.ExtractorAccess;
import dev.tatutoriku.flashbackpov.mixin.TextStateAccess;
import java.util.ArrayList;
import java.util.List;

/** Observe the real draw calls without changing them. Use small images for draws with a reusable GPU blit. */
public final class HudCommands {
    private static boolean portraitPass;
    public static boolean drawingPortrait() { return portraitPass; }

    private static GuiGraphics owner;
    private static final ArrayList<Command> commands = new ArrayList<>();
    private static final HudPatches patches = new HudPatches();
    private static boolean patchItem, patchTexture;
    private static int clips, spriteDepth, sprites, items, texts, fills, portraits;

    static void begin(GuiGraphics graphics) {
        owner = graphics;
        commands.clear();
        patches.reset();
        patchItem = patchTexture = false;
        clips = spriteDepth = sprites = items = texts = fills = portraits = 0;
    }

    public static boolean accepts(Object graphics) { return owner != null && graphics == owner; }

    private static void add(Kind kind, String value, int x, int y, int w, int h, int color) {
        add(kind, value, x, y, w, h, color, null);
    }

    private static void add(Kind kind, String value, int x, int y, int w, int h, int color, Region region) {
        add(kind, value, x, y, w, h, color, region, List.of(), null, owner.pose());
    }

    private static void add(Kind kind, String value, int x, int y, int w, int h, int color, Region region,
                            List<Run> runs, Texture texture, org.joml.Matrix3x2fc m) {
        add(kind, value, x, y, w, h, color, region, runs, texture, m, 0);
    }

    private static void add(Kind kind, String value, int x, int y, int w, int h, int color, Region region,
                            List<Run> runs, Texture texture, org.joml.Matrix3x2fc m, int detail) {
        add(kind, value, x, y, w, h, color, region, runs, texture, m, detail, null);
    }

    private static void add(Kind kind, String value, int x, int y, int w, int h, int color, Region region,
                            List<Run> runs, Texture texture, org.joml.Matrix3x2fc m, int detail, Uv uv) {
        if (commands.size() >= HudTrack.LIMIT || value.length() > 256 || Math.abs((long)x) > 65536
                || Math.abs((long)y) > 65536 || Math.abs((long)w) > 16384 || Math.abs((long)h) > 16384) {
            owner = null;
            return;
        }
        if (!m.isFinite() || Math.abs(m.m01()) > 64 || Math.abs(m.m10()) > 64 || Math.abs(m.m00()) > 64
                || Math.abs(m.m11()) > 64 || Math.abs(m.m20()) > 65536 || Math.abs(m.m21()) > 65536) {
            owner = null;
            return;
        }
        commands.add(new Command(kind, value, x, y, w, h, color, m.m00(), m.m11(), m.m20(), m.m21(), region, runs, texture, detail, uv, m.m01(), m.m10()));
    }

    // A single vanilla sprite may expand to many tiled or nine-sliced quads.
    public static boolean beginSprite() { return spriteDepth++ == 0; }
    public static void endSprite() { spriteDepth--; }
    public static void element(GuiRenderState state, GuiElementRenderState e) {
        if (owner == null || ((ExtractorAccess)owner).pov$state() != state) return;
        if (patchTexture) {
            patchTexture = false;
            if (!(e instanceof BlitRenderState blit)) owner = null;
            else if (blit.bounds() != null) {
                if (!patches.direct(commands, blit)) owner = null;
                else sprites++;
            }
            return;
        }
        // Vanilla discards draws with no intersection with the active scissor.
        if (e.bounds() == null) {
            if (e instanceof ColoredRectangleRenderState) fills--;
            else if (spriteDepth == 0 && e instanceof BlitRenderState) sprites--;
        } else if (spriteDepth > 0 && (e instanceof BlitRenderState || e instanceof TiledBlitRenderState)) sprites++;
    }

    // Mods can submit atlas sprites directly instead of resolving an identifier.
    // Only use the sprite name if the replay GUI can resolve it in the same atlas.
    public static Identifier guiName(net.minecraft.client.renderer.texture.TextureAtlasSprite sprite) {
        var name = sprite.contents().name();
        return ((ExtractorAccess)owner).pov$atlas().getSprite(name) == sprite ? name : null;
    }

    // A direct draw can use any registered atlas, including animated block sprites.
    // Resolve by resource name on playback, since atlas packing can change on reload.
    public static void direct(RenderPipeline pipeline, TextureAtlasSprite sprite, int x, int y, int w, int h, int color) {
        Identifier gui = guiName(sprite);
        if (gui != null) {
            sprite(pipeline, gui, x, y, w, h, color);
            return;
        }
        if (pipeline != net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED) { owner = null; return; }
        var name = sprite.contents().name();
        int before = commands.size();
        Minecraft.getInstance().getAtlasManager().forEach((id, atlas) -> {
            if (owner != null && commands.size() == before && atlas.location().equals(sprite.atlasLocation())
                    && atlas.getSprite(name) == sprite)
                add(Kind.ATLAS, sprite.atlasLocation() + "|" + name, x, y, w, h, color);
        });
        if (before == commands.size()) owner = null;
    }

    // Direct tiled draws are used by ingredient grids for fluid swatches.
    public static void tile(RenderPipeline pipeline, TextureAtlasSprite sprite, int x, int y, int w, int h,
                            int u, int v, int tw, int th, int sw, int sh, int color) {
        if (w <= 0 || h <= 0) return;
        var source = new Texture(u, v, tw, th, sw, sh);
        if (pipeline != net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED || !source.validTile()
                || (long)Math.ceilDiv(w, tw) * Math.ceilDiv(h, th) > 65536) {
            owner = null;
            return;
        }
        var key = sprite.atlasLocation() + "|" + sprite.contents().name();
        add(Kind.TILE, key, x, y, w, h, color, null, List.of(), source, owner.pose());
    }

    public static void sprite(RenderPipeline pipeline, Identifier id, int x, int y, int w, int h, int color) {
        if (id == null || (pipeline != net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED && pipeline != net.minecraft.client.renderer.RenderPipelines.CROSSHAIR)) { owner = null; return; }
        add(pipeline == net.minecraft.client.renderer.RenderPipelines.CROSSHAIR ? Kind.CROSSHAIR : Kind.SPRITE, id.toString(), x, y, w, h, color);
    }

    public static void region(RenderPipeline pipeline, Identifier id, int width, int height, int u, int v,
                              int x, int y, int w, int h, int color) {
        if (id == null || (pipeline != net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED && pipeline != net.minecraft.client.renderer.RenderPipelines.CROSSHAIR)
                || width <= 0 || height <= 0 || width > 65535 || height > 65535
                || u < 0 || v < 0 || w < 0 || h < 0 || u + w > width || v + h > height) {
            owner = null;
            return;
        }
        add(pipeline == net.minecraft.client.renderer.RenderPipelines.CROSSHAIR ? Kind.CROSSHAIR_REGION : Kind.REGION, id.toString(), x, y, w, h, color, new Region(width, height, u, v));
    }

    public static void fill(RenderPipeline pipeline, int x, int y, int x2, int y2, int color) {
        if (pipeline != net.minecraft.client.renderer.RenderPipelines.GUI) { owner = null; return; }
        fills++;
        add(Kind.FILL, "", x, y, x2 - x, y2 - y, color);
    }

    public static void layer(boolean blur) {
        var mc = Minecraft.getInstance();
        int radius = blur ? Math.round(1000000f * Math.min(Track.MAX_BLUR,
                (float)mc.options.getMenuBackgroundBlurriness() / mc.getWindow().getHeight())) : 0;
        add(blur ? Kind.BLUR : Kind.LAYER, "", 0, 0, 0, 0, radius);
    }

    public static void gradient(int x, int y, int x2, int y2, int top, int bottom) {
        fills++;
        add(Kind.GRADIENT, "", x, y, x2 - x, y2 - y, top, null, List.of(), null, owner.pose(), bottom);
    }

    public static void portrait(int x, int y, int x2, int y2, float scale, float offset,
                                net.minecraft.world.entity.Entity entity, int mouseX, int mouseY) {
        if (entity != Minecraft.getInstance().player || scale != 30 || offset != 0.0625f
                || portraits != 0 || x2 - x != 49 || y2 - y != 70
                || Math.abs((long)mouseX) > 65536 || Math.abs((long)mouseY) > 65536) {
            owner = null;
            return;
        }
        portraits++;
        add(Kind.PORTRAIT, "", x, y, x2 - x, y2 - y, mouseX, null, List.of(), null, owner.pose(), mouseY);
    }

    public static void item(ItemStack stack, int x, int y, int seed, LivingEntity player, Level level,
                            TrackingItemStackRenderState model) {
        boolean preview = player == null;
        if (stack.isEmpty()) return;
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        items++;
        if (!preview && (id.getPath().contains("compass") || id.getPath().equals("clock"))) {
            patchItem = true;
            return;
        }
        var patch = stack.getComponentsPatch();
        if (patch.isEmpty()) {
            add(Kind.ITEM, id.toString(), x, y, stack.getCount(), preview ? 1 : 0, seed);
        } else if (stack.has(DataComponents.BANNER_PATTERNS) && patch.forget(key ->
                key == DataComponents.BANNER_PATTERNS || key == DataComponents.TOOLTIP_DISPLAY
                || key == DataComponents.ITEM_NAME || key == DataComponents.RARITY).isEmpty()) {
            var key = new StringBuilder(id.toString());
            for (var layer : stack.get(DataComponents.BANNER_PATTERNS).layers()) {
                var pattern = layer.pattern().unwrapKey();
                if (pattern.isEmpty()) { patchItem = true; return; }
                key.append('|').append(layer.color().getId()).append(',').append(pattern.get().identifier());
            }
            add(Kind.BANNER, key.toString(), x, y, stack.getCount(), preview ? 1 : 0, seed);
        } else if (stack.isDamageableItem() && patch.forget(key -> key == DataComponents.DAMAGE
                || key == DataComponents.ENCHANTMENTS || key == DataComponents.ENCHANTMENT_GLINT_OVERRIDE
                || key == DataComponents.REPAIR_COST).isEmpty()) {
            add(Kind.GEAR, id.toString(), x, y, stack.getCount(), stack.hasFoil() ? 1 : 0, seed,
                    null, List.of(), null, owner.pose(), stack.getDamageValue());
        } else {
            // Keep only visible properties. Tooltips are separate text commands.
            int flags = (preview ? 1 : 0) | (stack.hasFoil() ? 2 : 0);
            int tint = 0;
            var potion = stack.get(DataComponents.POTION_CONTENTS);
            var explosion = stack.get(DataComponents.FIREWORK_EXPLOSION);
            if (potion != null && patch.forget(key -> key == DataComponents.POTION_CONTENTS).isEmpty()) {
                flags |= 4;
                tint = potion.getColor();
            } else if (explosion != null
                    && patch.forget(key -> key == DataComponents.FIREWORK_EXPLOSION).isEmpty()) {
                flags |= 8;
                var mc = Minecraft.getInstance();
                tint = new net.minecraft.client.color.item.Firework().calculate(stack, mc.level, mc.player) & 0xffffff;
            } else if (!patch.forget(key -> key == DataComponents.SUSPICIOUS_STEW_EFFECTS
                    || key == DataComponents.OMINOUS_BOTTLE_AMPLIFIER
                    || key == DataComponents.STORED_ENCHANTMENTS
                    || key == DataComponents.ENCHANTMENTS || key == DataComponents.ENCHANTMENT_GLINT_OVERRIDE).isEmpty()) {
                if (sameIcon(stack, player, level, seed, model)) {
                    add(Kind.ITEM, id.toString(), x, y, stack.getCount(), preview ? 1 : 0, seed);
                    return;
                }
                patchItem = true;
                return;
            }
            add(Kind.ICON, id.toString(), x, y, stack.getCount(), flags, seed, null, List.of(), null, owner.pose(), tint);
        }
    }

    // Compare the same keys that Minecraft uses to cache GUI item renders. A
    // component such as a device configuration need not be saved if it does not
    // affect the icon. Never copy arbitrary stack data into the replay.
    private static boolean sameIcon(ItemStack stack, LivingEntity player, Level level, int seed,
                                    TrackingItemStackRenderState model) {
        Object key = model.getModelIdentity();
        if (!(key instanceof List<?> parts) || parts.isEmpty()) return false;
        try {
            var plain = new ItemStack(stack.getItem(), stack.getCount());
            if (stack.hasFoil() != plain.hasFoil()) return false;
            var candidate = new TrackingItemStackRenderState();
            Minecraft.getInstance().getItemModelResolver().updateForTopItem(candidate, plain,
                    ItemDisplayContext.GUI, level, player, seed);
            return key.equals(candidate.getModelIdentity());
        } catch (RuntimeException unsupported) {
            // Some mod items cannot even be resolved without their components.
            return false;
        }
    }

    public static void clip(int x, int y, int x2, int y2) {
        if (spriteDepth != 0) return;
        if (++clips > 32 || x2 < x || y2 < y) { owner = null; return; }
        add(Kind.CLIP, "", x, y, x2 - x, y2 - y, 0);
    }

    public static void unclip() {
        if (spriteDepth != 0) return;
        if (--clips < 0) { owner = null; return; }
        add(Kind.UNCLIP, "", 0, 0, 0, 0, 0);
    }

    public static void uv(RenderPipeline pipeline, Identifier id, int x1, int x2, int y1, int y2,
                          float u0, float u1, float v0, float v1, int color) {
        if (spriteDepth != 0) return;
        var uv = new Uv(u0, u1, v0, v1);
        if (pipeline != net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED || !uv.valid() || !id.getPath().endsWith(".png")
                || (!id.getPath().startsWith("textures/atlas/") && !id.getPath().startsWith("textures/gui/")
                && Minecraft.getInstance().getResourceManager().getResource(id).isEmpty())) {
            // Dynamic textures (skins, maps, mod render targets) may lack a replay resource.
            if (uv.valid() && (pipeline == net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED || pipeline == net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA))
                patchTexture = true;
            else owner = null;
            return;
        }
        sprites++;
        add(Kind.UV, id.toString(), x1, y1, x2 - x1, y2 - y1, color, null, List.of(), null, owner.pose(), 0, uv);
    }

    public static void text(GuiRenderState layer, GuiTextRenderState state) {
        if (owner == null || ((ExtractorAccess)owner).pov$state() != layer || state.bounds() == null) return;
        var text = (TextStateAccess)(Object)state;
        if (text.pov$font() != Minecraft.getInstance().font || text.pov$background() != 0) {
            owner = null;
            return;
        }
        var line = new HudLine();
        if (!text.pov$text().accept(line)) { owner = null; return; }
        texts++;
        add(Kind.TEXT, line.value.toString(), text.pov$x(), text.pov$y(), text.pov$shadow() ? 1 : 0, 0,
                text.pov$color(), null, line.runs, null, state.pose);
    }

    public static void itemState(GuiRenderState layer, GuiItemRenderState item) {
        if (!patchItem || owner == null || ((ExtractorAccess)owner).pov$state() != layer) return;
        patchItem = false;
        if (item.bounds() == null) items--;
        else if (!patches.reserve(commands, item.bounds())) owner = null;
    }

    public static void preview(GuiRenderState layer, net.minecraft.client.gui.render.state.pip.PictureInPictureRenderState e) {
        if (owner == null || ((ExtractorAccess)owner).pov$state() != layer || e.bounds() == null
                || e instanceof net.minecraft.client.gui.render.state.pip.GuiEntityRenderState) return;
        if (!patches.reserve(commands, e.bounds())) owner = null;
        else portraits++;
    }

    public static void prepared(GuiRenderState layer, BlitRenderState blit) {
        patches.match(layer, blit);
    }

    static HudPatches patches() { return patches; }

    static void world(Runnable draw) {
        var previous = owner;
        owner = null;
        try { draw.run(); } finally { owner = previous; }
    }

    static Snapshot finish(GuiRenderState state, Track.Crosshair crosshair) {
        boolean active = owner != null;
        owner = null;
        if (!active || patchItem || patchTexture || clips != 0 || spriteDepth != 0) return null;
        if (!verify(state)) return null;
        var window = Minecraft.getInstance().getWindow();
        if (!patches.pack(state, commands, window.getWidth(), window.getHeight(), window.getGuiScale())) return null;
        return new Snapshot(window.getGuiScaledWidth(), window.getGuiScaledHeight(), crosshair, commands);
    }

    static void flush(GuiRenderState state) {
        if (owner != null && !verify(state)) owner = null;
    }

    private static boolean verify(GuiRenderState state) {
        // Check everything actually submitted, including draws bypassing GuiGraphics.
        boolean[] unsupported = {false};
        state.forEachElement(e -> {
            if (e instanceof BlitRenderState || e instanceof TiledBlitRenderState) sprites--;
            else if (e instanceof ColoredRectangleRenderState) fills--;
            else unsupported[0] = true;
        }, GuiRenderState.TraverseRange.ALL);
        state.forEachText(e -> texts--);
        state.forEachItem(e -> items--);
        state.forEachPictureInPicture(e -> portraits--);
        return !unsupported[0] && sprites == 0 && fills == 0 && items == 0 && texts == 0 && portraits == 0;
    }

    // Cache one draw list per playback. A delta references the same immutable
    // command instance, so static text and resource names need no per-frame parsing.
    private final BannerPatternLayers[] banners = new BannerPatternLayers[HudTrack.LIMIT];
    private final org.joml.Matrix3x2f transform = new org.joml.Matrix3x2f();
    private final Command[] last = new Command[HudTrack.LIMIT];
    private final Material[] atlasSprites = new Material[HudTrack.LIMIT];
    private final Identifier[] names = new Identifier[HudTrack.LIMIT];
    private final net.minecraft.util.FormattedCharSequence[] lines =
            new net.minecraft.util.FormattedCharSequence[HudTrack.LIMIT];

    void draw(Snapshot snapshot, GuiGraphics graphics, UiRect rect, com.mojang.blaze3d.pipeline.RenderTarget atlas) {
        int index = 0, depth = 0;
        UiRect canvas = new UiRect(0, 0, graphics.guiWidth(), graphics.guiHeight());
        try {
            for (var c : snapshot.commands()) {
                if (c.kind() == Kind.PATCH) {
                    if (atlas == null) { index++; continue; }
                    var r = c.region();
                    float sx = rect.width() / snapshot.width(), sy = rect.height() / snapshot.height();
                    UiBlit.quad(atlas, rect.x() + sx*c.x(), rect.y() + sy*c.y(), sx*c.width(), sy*c.height(),
                            (float)r.u()/r.width(), (float)(r.u()+c.width())/r.width(),
                            1f-(float)r.v()/r.height(), 1f-(float)(r.v()+c.height())/r.height());
                } else if (c.kind() == Kind.UNCLIP) {
                    graphics.disableScissor();
                    depth--;
                } else {
                    boolean background = depth == 0 && UiRect.fullScreen(c, snapshot.width(), snapshot.height());
                    drawCommand(snapshot, graphics, background ? canvas : rect, index, c);
                    if (c.kind() == Kind.CLIP) depth++;
                }
                index++;
            }
        } finally {
            while (depth-- > 0) graphics.disableScissor();
        }
    }

    private void drawCommand(Snapshot snapshot, GuiGraphics graphics, UiRect rect, int i, Command c) {
        var pose = graphics.pose();
        if (last[i] != c) {
            if (c.kind() == Kind.ATLAS || c.kind() == Kind.TILE) {
                int split = c.value().indexOf('|');
                atlasSprites[i] = new Material(Identifier.parse(c.value().substring(0, split)),
                        Identifier.parse(c.value().substring(split + 1)));
            }
            names[i] = switch (c.kind()) {
                case SPRITE, REGION, CROSSHAIR, CROSSHAIR_REGION, TEXTURE, UV, ITEM, GEAR, ICON -> Identifier.parse(c.value());
                case BANNER -> {
                    String[] parts = c.value().split("[|]");
                    var patterns = Minecraft.getInstance().level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
                    var layers = new ArrayList<BannerPatternLayers.Layer>();
                    for (int n = 1; n < parts.length; n++) {
                        int comma = parts[n].indexOf(',');
                        var color = DyeColor.byId(Integer.parseInt(parts[n].substring(0, comma)));
                        patterns.get(Identifier.parse(parts[n].substring(comma + 1))).ifPresent(
                                pattern -> layers.add(new BannerPatternLayers.Layer(pattern, color)));
                    }
                    banners[i] = new BannerPatternLayers(layers);
                    yield Identifier.parse(parts[0]);
                }
                default -> null;
            };
            lines[i] = c.kind() == Kind.TEXT ? HudLine.replay(c.value(), c.runs()) : null;
            last[i] = c;
        }
        pose.pushMatrix();
        try {
            pose.translate(rect.x(), rect.y());
            pose.scale(rect.width() / snapshot.width(), rect.height() / snapshot.height());
            pose.translate(c.offsetX(), c.offsetY());
            if (c.affine()) pose.mul(transform.set(c.scaleX(), c.m01(), c.m10(), c.scaleY(), 0, 0));
            else pose.scale(c.scaleX(), c.scaleY());
            switch (c.kind()) {
                case CLIP -> graphics.enableScissor(c.x(), c.y(), c.x() + c.width(), c.y() + c.height());
                case UV -> ((ExtractorAccess)graphics).pov$blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, names[i],
                        c.x(), c.x() + c.width(), c.y(), c.y() + c.height(),
                        c.uv().u0(), c.uv().u1(), c.uv().v0(), c.uv().v1(), c.color());
                case TILE -> {
                    var t = c.texture();
                    ((ExtractorAccess)graphics).pov$tile(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
                            Minecraft.getInstance().getAtlasManager().get(atlasSprites[i]),
                            c.x(), c.y(), c.width(), c.height(), (int)t.u(), (int)t.v(),
                            t.sourceWidth(), t.sourceHeight(), t.atlasWidth(), t.atlasHeight(), c.color());
                }
                case ATLAS -> graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
                        Minecraft.getInstance().getAtlasManager().get(atlasSprites[i]),
                        c.x(), c.y(), c.width(), c.height(), c.color());
                case SPRITE, CROSSHAIR -> graphics.blitSprite(c.kind() == Kind.CROSSHAIR ? net.minecraft.client.renderer.RenderPipelines.CROSSHAIR : net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, names[i],
                        c.x(), c.y(), c.width(), c.height(), c.color());
                case TEXTURE -> {
                    var t = c.texture();
                    graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, names[i], c.x(), c.y(),
                            t.u(), t.v(), c.width(), c.height(), t.sourceWidth(), t.sourceHeight(),
                            t.atlasWidth(), t.atlasHeight(), c.color());
                }
                case REGION, CROSSHAIR_REGION -> graphics.blitSprite(c.kind() == Kind.CROSSHAIR_REGION ? net.minecraft.client.renderer.RenderPipelines.CROSSHAIR : net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, names[i],
                        c.region().width(), c.region().height(), c.region().u(), c.region().v(),
                        c.x(), c.y(), c.width(), c.height(), c.color());
                case TEXT -> graphics.drawString(Minecraft.getInstance().font,
                        lines[i],
                        c.x(), c.y(), c.color(), c.width() != 0);
                case ITEM, GEAR, ICON, BANNER -> {
                    var id = names[i];
                    if (BuiltInRegistries.ITEM.containsKey(id)) {
                        var item = new ItemStack(BuiltInRegistries.ITEM.getValue(id), c.width());
                        if (c.kind() == Kind.GEAR) {
                            item.setDamageValue(c.detail());
                            item.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, c.height() == 1);
                        }
                        if (c.kind() == Kind.BANNER) item.set(DataComponents.BANNER_PATTERNS, banners[i]);
                        if (c.kind() == Kind.ICON) restoreIcon(item, c.height(), c.detail());
                        if (c.kind() != Kind.GEAR && (c.height() & 1) != 0)
                            graphics.renderFakeItem(item, c.x(), c.y(), c.color());
                        else graphics.renderItem(item, c.x(), c.y(), c.color());
                    }
                }
                case GRADIENT -> graphics.fillGradient(c.x(), c.y(), c.x() + c.width(), c.y() + c.height(),
                        c.color(), c.detail());
                case LAYER -> graphics.nextStratum();
                case BLUR -> UiBlit.blurWorld(c.color() / 1000000f);
                case PORTRAIT -> drawPortrait(graphics, snapshot, rect, c);
                case FILL -> graphics.fill(c.x(), c.y(), c.x() + c.width(), c.y() + c.height(), c.color());
            }
        } finally {
            pose.popMatrix();
        }
    }

    private static void restoreIcon(ItemStack item, int flags, int tint) {
        item.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, (flags & 2) != 0);
        if ((flags & 4) != 0) {
            item.set(DataComponents.POTION_CONTENTS, new net.minecraft.world.item.alchemy.PotionContents(
                    java.util.Optional.empty(), java.util.Optional.of(tint), List.of(), java.util.Optional.empty()));
        } else if ((flags & 8) != 0) {
            item.set(DataComponents.FIREWORK_EXPLOSION, new net.minecraft.world.item.component.FireworkExplosion(
                    net.minecraft.world.item.component.FireworkExplosion.DEFAULT.shape(),
                    it.unimi.dsi.fastutil.ints.IntList.of(tint), it.unimi.dsi.fastutil.ints.IntList.of(), false, false));
        }
    }

    // Entity previews bypass the GUI pose. Scale the bounds explicitly but keep
    // the cursor distance in original GUI units for vanilla's angle calculation.
    private static void drawPortrait(GuiGraphics graphics, Snapshot frame, UiRect rect, Command c) {
        var player = PovRenderer.handTarget();
        if (player == null) return;
        float sx = rect.width() / frame.width(), sy = rect.height() / frame.height();
        int x = Math.round(rect.x() + sx * c.x()), y = Math.round(rect.y() + sy * c.y());
        int w = Math.round(sx * c.width()), h = Math.round(sy * c.height());
        if (w <= 0 || h <= 0) return;
        int mx = c.color() + x - c.x() + Math.round((w - c.width()) * 0.5f);
        int my = c.detail() + y - c.y() + Math.round((h - c.height()) * 0.5f);
        var preview = new GuiGraphics(Minecraft.getInstance(), ((ExtractorAccess)graphics).pov$state(), mx, my);
        portraitPass = true;
        try {
            net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventoryFollowsMouse(
                    preview, x, y, x + w, y + h, Math.max(1, Math.round(30 * sy)), 0.0625f, mx, my, player);
        } finally { portraitPass = false; }
    }
}
