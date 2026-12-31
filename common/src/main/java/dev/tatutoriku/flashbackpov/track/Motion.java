package dev.tatutoriku.flashbackpov.track;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Small samples independent of UI readback. Times are Flashback ticks including the render fraction. */
public final class Motion {
    private static final int LEGACY = 0x504F4D01;
    private static final int HANDS = 0x504F4D02;
    private static final int SWAY = 0x504F4D03;
    private static final int OUTLINE = 0x504F4D04;
    private static final int MAGIC = 0x504F4D05;
    private static final int MAX_SAMPLES = 1024;
    public record View(double x, double y, double z, float yaw, float pitch, float fov,
                       float dx, float dy, float dz, Quaternionf tilt) {
        public static View capture(double x, double y, double z, float yaw, float pitch, float fov, Matrix4fc bob) {
            return new View(x, y, z, yaw, pitch, fov, bob.m30(), bob.m31(), bob.m32(),
                    bob.getUnnormalizedRotation(new Quaternionf()));
        }

        public Matrix4f transform() {
            return new Matrix4f().translation(dx, dy, dz).rotate(tilt);
        }

        private View blend(View b, float t, boolean interpolateLook) {
            // A teleport must not send the camera through the intervening terrain.
            if (Math.abs(b.x-x) > 8 || Math.abs(b.y-y) > 8 || Math.abs(b.z-z) > 8) return this;
            float turn = (float)Math.IEEEremainder(b.yaw - yaw, 360);
            return new View(x + t*(b.x-x), y + t*(b.y-y), z + t*(b.z-z),
                    interpolateLook ? yaw + t*turn : (t > .5f ? b.yaw : yaw),
                    interpolateLook ? pitch + t*(b.pitch-pitch) : (t > .5f ? b.pitch : pitch),
                    fov + t*(b.fov-fov),
                    dx + t*(b.dx-dx), dy + t*(b.dy-dy), dz + t*(b.dz-dz), tilt.slerp(b.tilt, t, new Quaternionf()));
        }

        private void write(DataOutput out) throws IOException {
            out.writeDouble(x); out.writeDouble(y); out.writeDouble(z);
            out.writeFloat(yaw); out.writeFloat(pitch); out.writeFloat(fov);
            out.writeFloat(dx); out.writeFloat(dy); out.writeFloat(dz);
            out.writeFloat(tilt.x); out.writeFloat(tilt.y); out.writeFloat(tilt.z); out.writeFloat(tilt.w);
        }

        private static View read(DataInput in) throws IOException {
            var view = new View(in.readDouble(), in.readDouble(), in.readDouble(),
                    in.readFloat(), in.readFloat(), in.readFloat(),
                    in.readFloat(), in.readFloat(), in.readFloat(),
                    new Quaternionf(in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat()));
            if (!(Math.abs(view.x) <= 32e6 && Math.abs(view.y) <= 32e6 && Math.abs(view.z) <= 32e6
                    && Float.isFinite(view.yaw) && Float.isFinite(view.pitch) && view.fov > 0 && view.fov < 180
                    && Math.abs(view.dx) <= 8 && Math.abs(view.dy) <= 8 && Math.abs(view.dz) <= 8
                    && Math.abs(view.tilt.lengthSquared() - 1) < .01f)) throw new IOException("Invalid POV view");
            return view;
        }
    }

    public record Pointer(Track.Cursor position, int shape, int width, int height) {}
    // These are the two values Minecraft actually passed to its first-person renderer.
    // A sustained local swing can have no corresponding network animation after tick one.
    public record Hand(float swing, float equip) {
        public static Hand of(float swing, float equip) {
            if (!(swing >= 0 && swing <= 1 && Math.abs(equip) <= 4)) return null;
            return swing == 0 && equip == 0 ? IDLE : new Hand(swing, equip);
        }

        private static final Hand IDLE = new Hand(0, 0);

        private void write(DataOutput out) throws IOException {
            out.writeFloat(swing);
            out.writeFloat(equip);
        }

        private static Hand read(DataInput in) throws IOException {
            Hand value = of(in.readFloat(), in.readFloat());
            if (value == null) throw new IOException("Invalid POV hand progress");
            return value;
        }

        private static Hand blend(Hand a, Hand b, float t) {
            if (a == null || b == null || a.equals(b)) return a;
            // A swing wraps to zero. Never play a backwards swing across the reset.
            float swing = b.swing < a.swing ? a.swing : a.swing + (b.swing - a.swing) * t;
            return of(swing, a.equip + (b.equip - a.equip) * t);
        }
    }

    // Shared pitch/yaw lag before vanilla applies its 0.1 hand rotation factor.
    public record Sway(float pitch, float yaw) {
        public static Sway of(float pitch, float yaw) {
            return Math.abs(pitch) <= 360 && Math.abs(yaw) <= 360 ? new Sway(pitch, yaw) : null;
        }

        private static Sway blend(Sway a, Sway b, float t) {
            if (a == null || b == null) return a;
            return new Sway(a.pitch + (b.pitch - a.pitch) * t, a.yaw + (b.yaw - a.yaw) * t);
        }
    }

    // null is an older recording; NONE explicitly clears a previous block selection.
    public record Outline(boolean visible, long position) {
        public static final Outline NONE = new Outline(false, 0);
    }

    public record Credits(float scroll, int width, int height) {
        private static Credits blend(Credits a, Credits b, float t) {
            if (a == null || b == null || a.width != b.width || a.height != b.height) return a;
            return new Credits(a.scroll + (b.scroll - a.scroll) * t, a.width, a.height);
        }

        private static Credits read(DataInput in) throws IOException {
            float scroll = in.readFloat();
            int width = in.readUnsignedShort(), height = in.readUnsignedShort();
            if (!(scroll >= 0 && scroll < 1e7f) || width == 0 || height == 0)
                throw new IOException("Invalid credit scroll");
            return new Credits(scroll, width, height);
        }
    }

    // Sample client-only screen effects on the camera clock, independently of HUD readback.
    public record Effects(boolean fire, float portal, float phase, boolean dimensionStart, Credits credits) {
        public Effects(boolean fire, float portal, float phase, boolean dimensionStart) {
            this(fire, portal, phase, dimensionStart, null);
        }

        public Effects(boolean fire, float portal, float phase) {
            this(fire, portal, phase, false);
        }

        private static Effects blend(Effects a, Effects b, float t) {
            if (a == null || b == null || Math.abs(b.portal - a.portal) > .25f) return a;
            float phase = a.portal == 0 ? b.phase : b.portal == 0 ? a.phase
                    : a.phase + (b.phase - a.phase) * t;
            return new Effects(a.fire, a.portal + (b.portal - a.portal) * t, phase, false,
                    Credits.blend(a.credits, b.credits, t));
        }

        private static Effects read(DataInput in) throws IOException {
            int flags = in.readUnsignedByte();
            if (flags == 0) return null;
            float portal = (flags & 4) != 0 ? in.readFloat() : 0;
            float phase = (flags & 4) != 0 ? in.readFloat() : 0;
            if ((flags & ~30) != 1 || !(portal >= 0 && portal <= 1) || !Float.isFinite(phase))
                throw new IOException("Invalid POV screen effects");
            return new Effects((flags & 2) != 0, portal, phase, (flags & 8) != 0,
                    (flags & 16) != 0 ? Credits.read(in) : null);
        }
    }

    public record Frame(double time, View view, Pointer pointer, Hand mainHand, Hand offHand,
                        Sway sway, Outline outline, Effects effects) {
        public Frame(double time, View view, Pointer pointer, Hand mainHand, Hand offHand,
                     Sway sway, Outline outline) {
            this(time, view, pointer, mainHand, offHand, sway, outline, null);
        }

        public Frame(double time, View view, Pointer pointer, Hand mainHand, Hand offHand, Sway sway) {
            this(time, view, pointer, mainHand, offHand, sway, null);
        }

        public Frame(double time, View view, Pointer pointer, Hand mainHand, Hand offHand) {
            this(time, view, pointer, mainHand, offHand, null);
        }

        public Frame(double time, View view, Pointer pointer) {
            this(time, view, pointer, null, null);
        }
    }

    /** One pending real render sample. Select the closest side of each absolute FPS deadline. */
    public static final class Sampler {
        private Frame previous;
        private long slot;
        private int rate;

        public void reset() { previous = null; }

        public void accept(Frame current, int fps, List<Frame> output) {
            double now = current.time;
            if (previous != null && now <= previous.time) return;
            if (previous == null || rate != fps || now - previous.time > 2) {
                rate = fps;
                slot = (long)Math.floor(now * fps / 20) + 1;
                output.add(current);
            } else {
                while (slot * 20.0 / fps <= now) {
                    double tick = slot++ * 20.0 / fps;
                    if (tick <= previous.time) continue;
                    Frame f = tick - previous.time <= now - tick ? previous : current;
                    // A dimension boundary belongs only to the first sample of the new world.
                    Effects fx = f.effects;
                    if (fx != null && fx.dimensionStart)
                        fx = new Effects(fx.fire, fx.portal, fx.phase, false, fx.credits);
                    output.add(new Frame(tick, f.view, f.pointer, f.mainHand, f.offHand, f.sway, f.outline, fx));
                }
            }
            previous = current;
        }
    }

    private static Path file(Path root, int segment) {
        return root.resolve(Track.DIRECTORY).resolve("motion_" + segment + ".bin");
    }

    /** One batch per game tick, ordered by Flashback's saver thread. */
    public static void append(Path root, List<Frame> frames) throws IOException {
        if (frames.isEmpty()) return;
        int segment = (int)frames.getFirst().time / Track.SEGMENT;
        // The first frame of a tick may complete deadlines from the previous segment.
        int split = 1;
        while (split < frames.size() && (int)frames.get(split).time / Track.SEGMENT == segment) split++;
        if (split < frames.size()) {
            append(root, frames.subList(0, split));
            append(root, frames.subList(split, frames.size()));
            return;
        }
        Path path = file(root, segment);
        Files.createDirectories(path.getParent());
        boolean first = Files.notExists(path);
        try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(path,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND)))) {
            if (first) out.writeInt(MAGIC);
            for (Frame f : frames) {
                if ((int)f.time / Track.SEGMENT != segment) throw new IOException("Mixed POV segments");
                out.writeByte((f.view != null ? 1 : 0) | (f.pointer != null ? 2 : 0)
                        | (f.mainHand != null ? 4 : 0) | (f.offHand != null ? 8 : 0) | (f.sway != null ? 16 : 0)
                        | (f.outline == null ? 0 : f.outline.visible ? 64 : 32));
                out.writeDouble(f.time);
                if (f.view != null) f.view.write(out);
                if (f.pointer != null) {
                    out.writeFloat(f.pointer.position.x());
                    out.writeFloat(f.pointer.position.y());
                    out.writeByte(f.pointer.shape);
                    out.writeShort(f.pointer.width);
                    out.writeShort(f.pointer.height);
                }
                if (f.mainHand != null) f.mainHand.write(out);
                if (f.offHand != null) f.offHand.write(out);
                if (f.sway != null) {
                    out.writeFloat(f.sway.pitch);
                    out.writeFloat(f.sway.yaw);
                }
                if (f.outline != null && f.outline.visible) out.writeLong(f.outline.position);
                Effects e = f.effects;
                out.writeByte(e == null ? 0 : 1 | (e.fire ? 2 : 0) | (e.portal > 0 ? 4 : 0)
                        | (e.dimensionStart ? 8 : 0) | (e.credits != null ? 16 : 0));
                if (e != null && e.portal > 0) {
                    out.writeFloat(e.portal);
                    out.writeFloat(e.phase);
                }
                if (e != null && e.credits != null) {
                    out.writeFloat(e.credits.scroll);
                    out.writeShort(e.credits.width);
                    out.writeShort(e.credits.height);
                }
            }
        }
    }

    public static final class Reader {
        private final Path root;
        private final NavigableMap<Double, Frame> frames = new TreeMap<>();
        private int segment = -1;

        public Reader(Path root) { this.root = root; }

        private void load(int index) throws IOException {
            Path path = file(root, index);
            if (index < 0 || Files.notExists(path)) return;
            try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))) {
                int version = in.readInt();
                int maxFlags = switch (version) {
                    case LEGACY -> 3;
                    case HANDS -> 15;
                    case SWAY -> 31;
                    case OUTLINE, MAGIC -> 95; // 32 (miss) and 64 (block) are mutually exclusive
                    default -> throw new IOException("Bad POV motion version");
                };
                int count = 0;
                for (int flags; (flags = in.read()) != -1;) {
                    double time = in.readDouble();
                    if (++count > MAX_SAMPLES || flags > maxFlags || !Double.isFinite(time) || time < 0 ||
                            (int)time / Track.SEGMENT != index) throw new IOException("Invalid POV timing");
                    View view = (flags & 1) != 0 ? View.read(in) : null;
                    Pointer pointer = null;
                    if ((flags & 2) != 0) {
                        var pos = Track.Cursor.at(in.readFloat(), in.readFloat(), 1, 1);
                        int shape = in.readUnsignedByte(), w = in.readUnsignedShort(), h = in.readUnsignedShort();
                        if (pos == null || w == 0 || h == 0) throw new IOException("Invalid POV pointer");
                        pointer = new Pointer(pos, shape, w, h);
                    }
                    Hand main = (flags & 4) != 0 ? Hand.read(in) : null;
                    Hand off = (flags & 8) != 0 ? Hand.read(in) : null;
                    Sway sway = null;
                    if ((flags & 16) != 0) {
                        sway = Sway.of(in.readFloat(), in.readFloat());
                        if (sway == null) throw new IOException("Invalid POV hand rotation");
                    }
                    Outline outline = (flags & 64) != 0 ? new Outline(true, in.readLong())
                            : (flags & 32) != 0 ? Outline.NONE : null;
                    frames.put(time, new Frame(time, view, pointer, main, off, sway, outline,
                            version == MAGIC ? Effects.read(in) : null));
                }
            }
        }

        // Older recordings only contain the camera. Approximate vanilla's half-lag per tick
        // from recorded angular changes, independent of preview speed, frame rate and seek order.
        private Frame withSway(Frame frame) {
            if (frame.sway != null || frame.view == null) return frame;
            Frame current = frame;
            double pitch = 0, yaw = 0;
            while (frame.time - current.time < 12) {
                if (current.effects != null && current.effects.dimensionStart) break;
                var entry = frames.lowerEntry(current.time);
                if (entry == null) break;
                Frame prev = entry.getValue();
                if (prev.view == null || current.time - prev.time > 2) break;
                View a = prev.view, b = current.view;
                if (Math.abs(b.x-a.x) > 8 || Math.abs(b.y-a.y) > 8 || Math.abs(b.z-a.z) > 8) break;
                double weight = Math.pow(0.5, frame.time - current.time);
                pitch += weight * (b.pitch - a.pitch);
                yaw += weight * Math.IEEEremainder(b.yaw - a.yaw, 360);
                current = prev;
            }
            return new Frame(frame.time, frame.view, frame.pointer, frame.mainHand, frame.offHand,
                    Sway.of((float)pitch, (float)yaw), frame.outline, frame.effects);
        }

        public Frame at(double time, boolean interpolateLook) throws IOException {
            return at(time, interpolateLook, Double.POSITIVE_INFINITY);
        }

        public Frame at(double time, boolean interpolateLook, double rangeEnd) throws IOException {
            if (!Double.isFinite(time) || time < 0) return null;
            int index = (int)time / Track.SEGMENT;
            if (index != segment) {
                frames.clear();
                load(index - 1);
                load(index);
                load(index + 1);
                segment = index;
            }
            var lo = frames.floorEntry(time);
            var hi = frames.ceilingEntry(time);
            if (hi != null && hi.getKey() >= rangeEnd) hi = null;
            if (lo == null) return hi != null && time < 3 && hi.getKey() < 3 ? withSway(hi.getValue()) : null;
            Frame a = withSway(lo.getValue());
            if (time - a.time > 3) return null;
            if (hi == null || time == a.time || hi.getKey() - a.time > 2) return a;
            Frame b = withSway(hi.getValue());
            if (b.effects != null && b.effects.dimensionStart) return a;
            float t = (float)((time - a.time) / (b.time - a.time));
            View view = a.view != null && b.view != null ? a.view.blend(b.view, t, interpolateLook) : a.view;
            Pointer p = a.pointer;
            if (p != null && b.pointer != null) {
                p = new Pointer(p.position.lerp(b.pointer.position, t), p.shape, p.width, p.height);
            }
            return new Frame(time, view, p, Hand.blend(a.mainHand, b.mainHand, t),
                    Hand.blend(a.offHand, b.offHand, t), Sway.blend(a.sway, b.sway, t), a.outline,
                    Effects.blend(a.effects, b.effects, t));
        }
    }
}
