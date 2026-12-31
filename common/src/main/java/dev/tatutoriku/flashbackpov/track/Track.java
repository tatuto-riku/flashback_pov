package dev.tatutoriku.flashbackpov.track;

import java.io.*;
import java.nio.file.*;
import java.util.Arrays;
import java.util.zip.*;

/** Tick-addressed segments. Each starts from transparent black, so seeking costs at most two seconds. */
public final class Track {
    public static final int MAX_PIXELS = 2560 * 1440;
    public static final int SEGMENT = 40;
    private static final int V1 = 0x504F5601; // byte offsets
    private static final int V2 = 0x504F5602; // double offsets, cursor flag
    private static final int V3 = 0x504F5603; // flag byte: cursor and backdrop blur
    private static final int MAGIC = 0x504F5604;
    private static final int CURSOR = 1, BLUR = 2, CROSSHAIR = 4;

    /** Sprite bounds relative to the entire recording, independent of UI downscaling. */
    public record Crosshair(float x, float y, float width, float height) {
        public static Crosshair at(float x, float y, float w, float h, float canvasW, float canvasH) {
            return new Crosshair(x / canvasW, y / canvasH, w / canvasW, h / canvasH);
        }

        boolean valid() {
            return x >= 0 && y >= 0 && width > 0 && height > 0 && x + width <= 1 && y + height <= 1;
        }
    }
    /** Largest stored blur radius, as a fraction of the frame height. Vanilla allows 10 px. */
    public static final float MAX_BLUR = 0.25f;
    private static final int BLOCK = 128; // 32 RGBA pixels
    private static final byte[] TRANSPARENT_BLOCK = new byte[BLOCK];
    static final String DIRECTORY = "flashback_pov";

    private static Path file(Path root, int segment) {
        return root.resolve(DIRECTORY).resolve(segment + ".bin");
    }

    private static final int COPY_BUFFER = 64 * 1024;

    private static boolean isSegmentFile(String name) {
        if (!name.endsWith(".bin") || name.length() <= 4) return false;
        for (int i = 0; i < name.length() - 4; i++) {
            char c = name.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    public static void include(Path root, ZipOutputStream archive) throws IOException {
        Path dir = root.resolve(DIRECTORY);
        if (!Files.isDirectory(dir)) return;
        byte[] buffer = new byte[COPY_BUFFER];
        CRC32 crc = new CRC32();
        try (var files = Files.newDirectoryStream(dir, "*.bin")) {
            for (Path path : files) {
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) continue;
                String name = path.getFileName().toString();
                ZipEntry entry = new ZipEntry(DIRECTORY + "/" + name);
                if (isSegmentFile(name)) {
                    // Segment files are already Deflater-compressed; avoid wasting CPU re-deflating them.
                    long size = 0;
                    crc.reset();
                    try (InputStream in = Files.newInputStream(path)) {
                        for (int read; (read = in.read(buffer)) != -1; ) {
                            crc.update(buffer, 0, read);
                            size += read;
                        }
                    }
                    entry.setMethod(ZipEntry.STORED);
                    entry.setSize(size);
                    entry.setCompressedSize(size);
                    entry.setCrc(crc.getValue());
                }
                archive.putNextEntry(entry);
                try (InputStream in = Files.newInputStream(path)) {
                    for (int read; (read = in.read(buffer)) != -1; ) {
                        archive.write(buffer, 0, read);
                    }
                }
                archive.closeEntry();
            }
        }
    }

    public record Cursor(float x, float y) {
        public static Cursor at(double x, double y, int width, int height) {
            if (width <= 0 || height <= 0 || !(x >= 0 && x < width && y >= 0 && y < height)) return null;
            return new Cursor((float)(x / width), (float)(y / height));
        }

        Cursor lerp(Cursor next, float t) {
            return new Cursor(x + (next.x - x) * t, y + (next.y - y) * t);
        }
    }

    private static int size(int width, int height) throws IOException {
        if (width <= 0 || height <= 0 || width > 8192 || height > 8192 || (long)width * height > MAX_PIXELS)
            throw new IOException("Invalid POV dimensions");
        return width * height * 4;
    }

    /** Runs on Flashback's saver thread. The caller may recycle the input buffer after append returns. */
    public static final class Writer {
        private final Path root;
        private double lastTick = -1;
        private int width, height;
        private byte[] previous;
        private Cursor lastCursor;
        private float lastBlur;
        private Crosshair lastCrosshair;
        private boolean resumed;

        public Writer(Path root) {
            this.root = root;
        }

        /** Never carry a paused UI into an unrelated segment when capturing resumes. */
        public void beginRange() { resumed = lastTick >= 0; }

        public void append(double tick, int w, int h, byte[] pixels, Cursor cursor) throws IOException {
            append(tick, w, h, pixels, cursor, 0);
        }

        /**
         * @param blur radius of the menu blur applied to the world behind this UI, as a fraction of the
         *             frame height. Playback blurs its own world by the same amount. Zero for none.
         */
        public void append(double tick, int w, int h, byte[] pixels, Cursor cursor, float blur) throws IOException {
            append(tick, w, h, pixels, cursor, blur, null);
        }

        public void append(double tick, int w, int h, byte[] pixels, Cursor cursor, float blur,
                           Crosshair crosshair) throws IOException {
            if (crosshair != null && !crosshair.valid()) throw new IOException("Invalid crosshair");
            if (!Double.isFinite(tick) || tick < 0 || tick <= lastTick || size(w, h) != pixels.length
                    || !(blur >= 0 && blur <= MAX_BLUR))
                throw new IOException("Invalid POV sample");
            // Flashback takes its initial snapshot before the first rendered tick.
            if (lastTick == -1 && tick > 0 && tick <= 2) append(0, w, h, pixels, cursor, blur, crosshair);
            // Slow frames can straddle a segment boundary. Seed it with the last displayed UI.
            int boundary = (int)tick / SEGMENT * SEGMENT;
            if (!resumed && lastTick >= 0 && lastTick < boundary && tick > boundary) {
                append(boundary, width, height, previous, lastCursor, lastBlur, lastCrosshair);
            }
            resumed = false;
            boolean first = lastTick < boundary;
            boolean reset = first || w != width || h != height;
            // A segment starts on transparent black. Reuse the previous image instead
            // of allocating another 8 MiB every two seconds at 1080p. A boundary
            // seed can itself be "previous", so never clear it before encoding.
            if (previous == null || previous.length != pixels.length) {
                previous = new byte[pixels.length];
            }
            if (reset) {
                width = w;
                height = h;
            }
            boolean changed = reset || !Arrays.equals(pixels, previous);
            // A seek holds the previous UI until the next delta. Keep segment seeds and legacy cursor events.
            if (!changed && !reset && cursor == null && lastCursor == null && blur == lastBlur
                    && java.util.Objects.equals(crosshair, lastCrosshair)) {
                lastTick = tick;
                return;
            }
            var delta = new ByteArrayOutputStream();
            if (changed) {
                Deflater deflater = new Deflater(Deflater.BEST_SPEED);
                try (var out = new DataOutputStream(new DeflaterOutputStream(delta, deflater, 8192))) {
                    for (int i = 0; i < pixels.length; i += BLOCK) {
                        int end = Math.min(i + BLOCK, pixels.length);
                        boolean same = reset
                                ? Arrays.equals(pixels, i, end, TRANSPARENT_BLOCK, 0, end - i)
                                : Arrays.equals(pixels, i, end, previous, i, end);
                        if (!same) {
                            out.writeInt(i);
                            out.write(pixels, i, end - i);
                            if (!reset) System.arraycopy(pixels, i, previous, i, end - i);
                        }
                    }
                    if (reset && pixels != previous) System.arraycopy(pixels, 0, previous, 0, pixels.length);
                    out.writeInt(-1);
                } finally {
                    deflater.end();
                }
            }
            Path path = file(root, (int)tick / SEGMENT);
            if (first) Files.createDirectories(path.getParent());
            try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(path,
                    StandardOpenOption.CREATE, first ? StandardOpenOption.TRUNCATE_EXISTING : StandardOpenOption.APPEND)))) {
                if (first) out.writeInt(MAGIC);
                out.writeDouble(tick - boundary);
                out.writeShort(w);
                out.writeShort(h);
                out.writeByte((cursor != null ? CURSOR : 0) | (blur > 0 ? BLUR : 0)
                        | (crosshair != null ? CROSSHAIR : 0));
                if (cursor != null) {
                    out.writeFloat(cursor.x);
                    out.writeFloat(cursor.y);
                }
                if (blur > 0) out.writeFloat(blur);
                if (crosshair != null) {
                    out.writeFloat(crosshair.x);
                    out.writeFloat(crosshair.y);
                    out.writeFloat(crosshair.width);
                    out.writeFloat(crosshair.height);
                }
                out.writeInt(delta.size());
                delta.writeTo(out);
            }
            lastTick = tick;
            lastCursor = cursor;
            lastBlur = blur;
            lastCrosshair = crosshair;
        }
    }

    private record Header(double tick, int width, int height, Cursor cursor, float blur, Crosshair crosshair, int length) {}

    /** A single forward decoder with one header of lookahead for sub-tick cursor interpolation. */
    public static final class Reader implements Closeable {
        private final Path root;
        private int segment = -1;
        private DataInputStream in;
        private Header current, next, following;
        private byte[] pixels;
        // Only a pristine segment start is reusable. Retain at most one small compressed
        // image, never a collection of full-size decoded frames indexed by seek history.
        private byte[] seed;
        private int seedWidth, seedHeight, seedVersion;
        private long revision;
        private int version;
        private int decoded;
        private int firstDirty, lastDirty;
        private boolean hasData;

        public Reader(Path root) {
            this.root = root;
        }

        public boolean seek(double time) throws IOException {
            if (!Double.isFinite(time) || time < 0 || time > Integer.MAX_VALUE) return false;
            int tick = (int)time;
            firstDirty = Integer.MAX_VALUE;
            lastDirty = 0;
            if (tick / SEGMENT != segment || (current != null && current.tick > time)) {
                closeStream();
                segment = tick / SEGMENT;
                Path path = file(root, segment);
                if (!Files.exists(path)) return false;
                in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)));
                version = in.readInt();
                if (!known(version)) throw new IOException("Unknown POV format");
                decoded = 0;
                next = readHeader(in, segment, version);
            }
            while (next != null && next.tick <= time) {
                if (++decoded > 512) throw new IOException("Excessive POV samples in segment");
                boolean reset = current == null || current.width != next.width || current.height != next.height;
                current = next;
                if (reset || current.length > 0) decode(reset);
                next = readHeader(in, segment, version);
                if (next == null && current.cursor != null) {
                    Path path = file(root, segment + 1);
                    if (Files.exists(path)) {
                        try (var ahead = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))) {
                            int magic = ahead.readInt();
                            if (known(magic)) following = readHeader(ahead, segment + 1, magic);
                        }
                    }
                }
            }
            return current != null;
        }

        private static boolean known(int magic) { return magic == MAGIC || magic == V3 || magic == V2 || magic == V1; }

        private Header readHeader(DataInputStream in, int segment, int version) throws IOException {
            in.mark(1);
            if (in.read() == -1) return null;
            in.reset();
            double offset = version == V1 ? in.readUnsignedByte() : in.readDouble();
            double tick = (double)segment * SEGMENT + offset;
            if (!(offset >= 0 && offset < SEGMENT) || (current != null && tick <= current.tick))
                throw new IOException("Invalid POV time");
            int w = in.readUnsignedShort(), h = in.readUnsignedShort();
            int bytes = size(w, h);
            int flags = version == MAGIC || version == V3 ? in.readUnsignedByte() : in.readBoolean() ? CURSOR : 0;
            if ((flags & ~(CURSOR | BLUR | (version == MAGIC ? CROSSHAIR : 0))) != 0) throw new IOException("Invalid POV flags");
            Cursor cursor = null;
            if ((flags & CURSOR) != 0) {
                cursor = Cursor.at(in.readFloat(), in.readFloat(), 1, 1);
                if (cursor == null) throw new IOException("Invalid POV coordinates");
            }
            float blur = 0;
            if ((flags & BLUR) != 0) {
                blur = in.readFloat();
                if (!(blur > 0 && blur <= MAX_BLUR)) throw new IOException("Invalid POV blur");
            }
            Crosshair crosshair = null;
            if ((flags & CROSSHAIR) != 0) {
                crosshair = new Crosshair(in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat());
                if (!crosshair.valid()) throw new IOException("Invalid POV crosshair");
            }
            int length = in.readInt();
            if (length < 0 || length > bytes * 2 + 64) throw new IOException("Invalid POV frame length");
            return new Header(tick, w, h, cursor, blur, crosshair, length);
        }

        private void decode(boolean reset) throws IOException {
            byte[] data = new byte[current.length];
            in.readFully(data);
            if (reset && seed != null && seedWidth == current.width && seedHeight == current.height
                    && seedVersion == version && Arrays.equals(seed, data)) return;

            seed = null;
            if (reset) {
                int length = size(current.width, current.height);
                if (pixels == null || pixels.length != length) pixels = new byte[length];
                else Arrays.fill(pixels, (byte)0);
                firstDirty = 0;
                lastDirty = length;
                hasData = false;
            }
            revision++;
            if (data.length == 0) return;
            applyDelta(data);
            hasData = true;
            if (reset && data.length <= 512 * 1024) {
                seed = data;
                seedWidth = current.width;
                seedHeight = current.height;
                seedVersion = version;
            }
        }

        private void applyDelta(byte[] data) throws IOException {
            try (var raw = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(data)))) {
                int last = -1;
                for (int i = raw.readInt(); i != -1; i = raw.readInt()) {
                    if (i <= last || i % BLOCK != 0 || i >= pixels.length) throw new IOException("Invalid POV block");
                    raw.readFully(pixels, i, Math.min(BLOCK, pixels.length - i));
                    firstDirty = Math.min(firstDirty, i);
                    lastDirty = Math.max(lastDirty, Math.min(pixels.length, i + BLOCK));
                    last = i;
                }
                if (raw.read() != -1) throw new IOException("Trailing POV data");
            }
        }

        public Cursor cursor(double time) {
            if (current == null || current.cursor == null) return null;
            Header target = next != null ? next : following;
            if (target == null || target.cursor == null || target.tick - current.tick > 3) return current.cursor;
            return current.cursor.lerp(target.cursor, (float)Math.clamp((time - current.tick) / (target.tick - current.tick), 0, 1));
        }

        /** Blur radius behind the current UI, as a fraction of the frame height. Zero for none. */
        public float blur() { return current == null ? 0 : current.blur; }
        public int width() { return current.width; }
        public int height() { return current.height; }
        public byte[] pixels() { return pixels; }
        public Crosshair crosshair() { return current == null ? null : current.crosshair; }
        public boolean legacyCrosshair() { return version != MAGIC; }
        public boolean hasData() { return current != null && (hasData || current.crosshair != null); }
        public long revision() { return revision; }
        public int firstRow() { return firstDirty / (width() * 4); }
        public int endRow() { return (lastDirty + width() * 4 - 1) / (width() * 4); }

        @Override public void close() throws IOException {
            pixels = seed = null;
            closeStream();
        }

        private void closeStream() throws IOException {
            segment = -1;
            next = current = following = null;
            if (in != null) in.close();
            in = null;
        }
    }
}
