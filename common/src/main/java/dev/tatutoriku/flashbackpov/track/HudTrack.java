package dev.tatutoriku.flashbackpov.track;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Independent of pixel deltas. A null snapshot switches back to the image track. */
public final class HudTrack {
    private static final int LEGACY = 0x50485501;
    private static final int V2 = 0x50485502;
    private static final int V3 = 0x50485503;
    private static final int V4 = 0x50485504;
    private static final int V5 = 0x50485505;
    private static final int V6 = 0x50485506;
    private static final int V7 = 0x50485507;
    private static final int V8 = 0x50485508;
    private static final int MAGIC = 0x50485509;
    private static final int AFFINE = 128;
    private static final int REUSE = 255;
    public static final int LIMIT = 1024;
    public enum Kind { SPRITE, ITEM, TEXT, FILL, REGION, TEXTURE, GRADIENT, LAYER, BLUR, PORTRAIT, GEAR, CLIP, UNCLIP, UV, ATLAS, TILE, ICON, CROSSHAIR, CROSSHAIR_REGION, BANNER, PATCH;
        boolean region() { return this == REGION || this == CROSSHAIR_REGION || this == PATCH; }
        boolean hasDetail() { return this == GRADIENT || this == PORTRAIT || this == GEAR || this == ICON; }
    }
    private static final Kind[] KINDS = Kind.values();
    public record Region(int width, int height, int u, int v) {}
    /** Visible formatting only. No click actions, hover contents or item data. */
    public record Run(int start, int flags, int rgb, Integer shadow, String font) {
        public Run(int start, int flags, int rgb, Integer shadow) {
            this(start, flags, rgb, shadow, null);
        }
    }
    public record Uv(float u0, float u1, float v0, float v1) {
        public boolean valid() {
            return Float.isFinite(u0) && Float.isFinite(u1) && Float.isFinite(v0) && Float.isFinite(v1);
        }
    }
    public record Texture(float u, float v, int sourceWidth, int sourceHeight, int atlasWidth, int atlasHeight) {
        public boolean validTile() {
            return valid() && u >= 0 && v >= 0 && u == (int)u && v == (int)v
                    && u + sourceWidth <= atlasWidth && v + sourceHeight <= atlasHeight;
        }
        public boolean valid() {
            return Float.isFinite(u) && Float.isFinite(v) && sourceWidth > 0 && sourceHeight > 0
                    && atlasWidth > 0 && atlasHeight > 0 && sourceWidth <= 65535 && sourceHeight <= 65535
                    && atlasWidth <= 65535 && atlasHeight <= 65535;
        }
    }
    // GRADIENT stores end color in detail. PORTRAIT uses color/detail for mouse X/Y.
    // GEAR extends ITEM with glint (height) and damage (detail). BLUR stores millionths of screen height.
    // ICON uses height bits for preview (1), foil (2) and tint type (4/8). Detail is the RGB tint.
    // ITEM uses height for the entity-free preview flag.
    // ITEM uses width for the count and color for the model seed. TEXT uses width for the shadow flag.
    public record Command(Kind kind, String value, int x, int y, int width, int height, int color,
                          float scaleX, float scaleY, float offsetX, float offsetY, Region region,
                          List<Run> runs, Texture texture, int detail, Uv uv, float m01, float m10) {
        public Command(Kind kind, String value, int x, int y, int width, int height, int color,
                       float scaleX, float scaleY, float offsetX, float offsetY, Region region,
                       List<Run> runs, Texture texture, int detail, Uv uv) {
            this(kind, value, x, y, width, height, color, scaleX, scaleY, offsetX, offsetY, region, runs, texture, detail, uv, 0, 0);
        }
        public boolean affine() { return m01 != 0 || m10 != 0; }
        public Command(Kind kind, String value, int x, int y, int width, int height, int color,
                       float scaleX, float scaleY, float offsetX, float offsetY, Region region,
                       List<Run> runs, Texture texture, int detail) {
            this(kind, value, x, y, width, height, color, scaleX, scaleY, offsetX, offsetY, region, runs, texture, detail, null);
        }
        public Command(Kind kind, String value, int x, int y, int width, int height, int color,
                       float scaleX, float scaleY, float offsetX, float offsetY, Region region,
                       List<Run> runs, Texture texture) {
            this(kind, value, x, y, width, height, color, scaleX, scaleY, offsetX, offsetY, region, runs, texture, 0);
        }
        public Command { runs = List.copyOf(runs); }
        public Command(Kind kind, String value, int x, int y, int width, int height, int color,
                       float scaleX, float scaleY, float offsetX, float offsetY, Region region) {
            this(kind, value, x, y, width, height, color, scaleX, scaleY, offsetX, offsetY, region, List.of(), null);
        }
    }
    public record Snapshot(int width, int height, Track.Crosshair crosshair, List<Command> commands) {
        public Snapshot { commands = List.copyOf(commands); }
        public Region atlas() {
            for (var c : commands) if (c.kind == Kind.PATCH) return c.region;
            return null;
        }
    }

    private static Path file(Path root, int segment) {
        return root.resolve(Track.DIRECTORY).resolve("hud_" + segment + ".bin");
    }

    public static void append(Path root, double time, Snapshot frame) throws IOException {
        append(root, time, frame, null);
    }

    public static void append(Path root, double time, Snapshot frame, Snapshot previous) throws IOException {
        Path path = file(root, (int)time / Track.SEGMENT);
        Files.createDirectories(path.getParent());
        boolean first = Files.notExists(path);
        try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(path,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND)))) {
            if (first) out.writeInt(MAGIC);
            out.writeByte(frame == null ? 0 : 1);
            out.writeDouble(time);
            if (frame == null) return;
            out.writeShort(frame.width);
            out.writeShort(frame.height);
            var c = frame.crosshair;
            out.writeBoolean(c != null);
            if (c != null) {
                out.writeFloat(c.x()); out.writeFloat(c.y());
                out.writeFloat(c.width()); out.writeFloat(c.height());
            }
            out.writeShort(frame.commands.size());
            for (int i = 0; i < frame.commands.size(); i++) {
                var cmd = frame.commands.get(i);
                if (!first && previous != null && i < previous.commands.size() && cmd.equals(previous.commands.get(i))) {
                    out.writeByte(REUSE);
                    continue;
                }
                out.writeByte(cmd.kind.ordinal() | (cmd.affine() ? AFFINE : 0));
                if (cmd.affine()) {
                    out.writeFloat(cmd.m01);
                    out.writeFloat(cmd.m10);
                }
                out.writeUTF(cmd.value);
                out.writeInt(cmd.x); out.writeInt(cmd.y);
                out.writeInt(cmd.width); out.writeInt(cmd.height);
                out.writeInt(cmd.color);
                out.writeFloat(cmd.scaleX); out.writeFloat(cmd.scaleY);
                out.writeFloat(cmd.offsetX); out.writeFloat(cmd.offsetY);
                if (cmd.kind.hasDetail()) out.writeInt(cmd.detail);
                if (cmd.kind == Kind.TEXT) {
                    out.writeShort(cmd.runs.size());
                    for (var run : cmd.runs) {
                        out.writeShort(run.start);
                        out.writeByte(run.flags | (run.font == null ? 0 : 32));
                        out.writeInt(run.rgb);
                        out.writeBoolean(run.shadow != null);
                        if (run.shadow != null) out.writeInt(run.shadow);
                        if (run.font != null) out.writeUTF(run.font);
                    }
                }
                if (cmd.kind == Kind.UV) {
                    out.writeFloat(cmd.uv.u0); out.writeFloat(cmd.uv.u1);
                    out.writeFloat(cmd.uv.v0); out.writeFloat(cmd.uv.v1);
                }
                if (cmd.kind == Kind.TEXTURE || cmd.kind == Kind.TILE) {
                    var t = cmd.texture;
                    out.writeFloat(t.u); out.writeFloat(t.v);
                    out.writeShort(t.sourceWidth); out.writeShort(t.sourceHeight);
                    out.writeShort(t.atlasWidth); out.writeShort(t.atlasHeight);
                }
                if (cmd.kind.region()) {
                    out.writeShort(cmd.region.width); out.writeShort(cmd.region.height);
                    out.writeShort(cmd.region.u); out.writeShort(cmd.region.v);
                }
            }
        }
    }

    private static List<Run> readRuns(DataInput in, String text, int version) throws IOException {
        int count = in.readUnsignedShort();
        if (count > text.length()) throw new IOException("Excessive text styles");
        if (count == 0) return List.of();
        var runs = new ArrayList<Run>(count);
        int last = -1;
        for (int i = 0; i < count; i++) {
            int start = in.readUnsignedShort(), flags = in.readUnsignedByte(), rgb = in.readInt();
            if (start <= last || start >= text.length() || Character.isLowSurrogate(text.charAt(start))
                    || flags > (version <= V7 ? 31 : 63) || rgb < -1 || rgb > 0xffffff) throw new IOException("Invalid text style");
            Integer shadow = in.readBoolean() ? in.readInt() : null;
            String font = (flags & 32) == 0 ? null : in.readUTF();
            if (font != null && (font.isEmpty() || font.length() > 256))
                throw new IOException("Invalid HUD font");
            runs.add(new Run(start, flags & 31, rgb, shadow, font));
            last = start;
        }
        return runs;
    }

    private static Snapshot read(DataInput in, int version, Snapshot previous) throws IOException {
        boolean legacy = version == LEGACY;
        int w = in.readUnsignedShort(), h = in.readUnsignedShort();
        if (w == 0 || h == 0) throw new IOException("Invalid HUD size");
        Track.Crosshair crosshair = null;
        if (in.readBoolean()) {
            crosshair = new Track.Crosshair(in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat());
            if (!crosshair.valid()) throw new IOException("Invalid HUD crosshair");
        }
        int count = in.readUnsignedShort();
        if (count > LIMIT) throw new IOException("Too many HUD commands");
        var commands = new ArrayList<Command>(count);
        boolean portrait = false;
        for (int i = 0; i < count; i++) {
            int kind = in.readUnsignedByte();
            if (!legacy && kind == REUSE) {
                if (previous == null || i >= previous.commands.size()) throw new IOException("Missing HUD base");
                var reused = previous.commands.get(i);
                if (reused.kind == Kind.PORTRAIT) {
                    if (portrait || w < 49 || h < 70) throw new IOException("Invalid inventory preview");
                    portrait = true;
                }
                commands.add(reused);
                continue;
            }
            if ((version == V6 && kind > Kind.ICON.ordinal()) || (version == V5 && kind > Kind.ATLAS.ordinal()) || (version == V4 && kind > Kind.UV.ordinal())
                    || (version == V3 && kind > Kind.GEAR.ordinal())
                    || (legacy && kind > Kind.REGION.ordinal()) || (version == V2 && kind > Kind.TEXTURE.ordinal()))
                throw new IOException("Invalid legacy draw");
            float m01 = 0, m10 = 0;
            if (version > V7 && (kind & AFFINE) != 0) {
                kind &= ~AFFINE;
                m01 = in.readFloat();
                m10 = in.readFloat();
                if (!(Math.abs(m01) <= 64 && Math.abs(m10) <= 64)) throw new IOException("Invalid HUD matrix");
            }
            String value = in.readUTF();
            if (kind >= KINDS.length || value.length() > 256) throw new IOException("Invalid HUD command");
            var cmd = new Command(KINDS[kind], value, in.readInt(), in.readInt(), in.readInt(),
                    in.readInt(), in.readInt(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(),
                    KINDS[kind].region() ? new Region(in.readUnsignedShort(), in.readUnsignedShort(),
                            in.readUnsignedShort(), in.readUnsignedShort()) : null,
                    !legacy && kind == Kind.TEXT.ordinal() ? readRuns(in, value, version) : List.of(),
                    (kind == Kind.TEXTURE.ordinal() || kind == Kind.TILE.ordinal()) ? new Texture(in.readFloat(), in.readFloat(),
                            in.readUnsignedShort(), in.readUnsignedShort(), in.readUnsignedShort(), in.readUnsignedShort()) : null,
                    KINDS[kind].hasDetail() ? in.readInt() : 0,
                    kind == Kind.UV.ordinal() ? new Uv(in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat()) : null, m01, m10);
            if (cmd.uv != null && !cmd.uv.valid()) throw new IOException("Invalid HUD UV");
            if (cmd.kind == Kind.ICON && (cmd.width <= 0 || cmd.height < 0 || cmd.height > 11))
                throw new IOException("Invalid icon flags");
            if (cmd.kind == Kind.GEAR && (cmd.height < 0 || cmd.height > 1 || cmd.detail < 0 || cmd.width <= 0)
                    || cmd.kind == Kind.PORTRAIT && (portrait || w < 49 || h < 70 || cmd.width != 49 || cmd.height != 70
                    || Math.abs((long)cmd.color) > 65536 || Math.abs((long)cmd.detail) > 65536)
                    || cmd.kind == Kind.BLUR && (cmd.color < 0 || cmd.color > Track.MAX_BLUR * 1000000))
                throw new IOException("Invalid HUD detail");
            if (cmd.texture != null && !cmd.texture.valid()) throw new IOException("Invalid HUD texture");
            if (cmd.kind == Kind.TILE && (!cmd.texture.validTile() || cmd.width <= 0 || cmd.height <= 0
                    || (long)Math.ceilDiv(cmd.width, cmd.texture.sourceWidth) * Math.ceilDiv(cmd.height, cmd.texture.sourceHeight) > 65536))
                throw new IOException("Invalid HUD tile");
            if (cmd.region != null && (cmd.region.width == 0 || cmd.region.height == 0
                    || cmd.region.u + cmd.width > cmd.region.width || cmd.region.v + cmd.height > cmd.region.height))
                throw new IOException("Invalid HUD sprite region");
            if (!(Math.abs(cmd.scaleX) <= 64 && Math.abs(cmd.scaleY) <= 64
                    && Math.abs(cmd.offsetX) <= 65536 && Math.abs(cmd.offsetY) <= 65536
                    && Math.abs((long)cmd.x) <= 65536 && Math.abs((long)cmd.y) <= 65536
                    && Math.abs((long)cmd.width) <= 16384 && Math.abs((long)cmd.height) <= 16384))
                throw new IOException("Invalid HUD transform");
            portrait |= cmd.kind == Kind.PORTRAIT;
            commands.add(cmd);
        }
        int depth = 0;
        Region atlas = null;
        int patches = 0;
        for (var command : commands) {
            if (command.kind == Kind.PATCH) {
                var r = command.region;
                if (version <= V8 || ++patches > 128 || command.width <= 0 || command.height <= 0
                        || r.width > w || r.height > h || command.x < 0 || command.y < 0
                        || command.x + command.width > w || command.y + command.height > h
                        || atlas != null && (r.width != atlas.width || r.height != atlas.height))
                    throw new IOException("Invalid HUD patch");
                atlas = r;
            }
            if (command.kind == Kind.CLIP && (++depth > 32 || command.width < 0 || command.height < 0))
                throw new IOException("Invalid HUD clip");
            if (command.kind == Kind.UNCLIP && --depth < 0) throw new IOException("Unexpected HUD clip end");
        }
        if (depth != 0) throw new IOException("Unclosed HUD clip");
        return new Snapshot(w, h, crosshair, commands);
    }

    public static final class Reader {
        private final Path root;
        private final NavigableMap<Double, Snapshot> frames = new TreeMap<>();
        private int segment = -1;

        public Reader(Path root) { this.root = root; }

        public Snapshot at(double time) throws IOException {
            int index = (int)time / Track.SEGMENT;
            if (segment != index) {
                frames.clear();
                segment = index;
                load(index - 1);
                load(index);
            }
            var entry = frames.floorEntry(time);
            if (entry == null && time < 2 && !frames.isEmpty() && frames.firstKey() <= 2)
                entry = frames.firstEntry();
            return entry == null ? null : entry.getValue();
        }

        private void load(int index) throws IOException {
            Path path = file(root, index);
            if (index < 0 || Files.notExists(path)) return;
            if (Files.size(path) > 16L * 1024 * 1024) throw new IOException("Oversized HUD segment");
            try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))) {
                int version = in.readInt();
                Snapshot previous = null;
                if (version < LEGACY || version > MAGIC) throw new IOException("Unknown HUD version");
                int count = 0;
                for (int flag; (flag = in.read()) != -1;) {
                    double tick = in.readDouble();
                    if (flag > 1 || ++count > 512 || !Double.isFinite(tick) || tick < 0
                            || (int)tick / Track.SEGMENT != index) throw new IOException("Invalid HUD timing");
                    previous = flag == 0 ? null : read(in, version, previous);
                    frames.put(tick, previous);
                }
            }
        }
    }
}
