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
                    interpolateLook ? yaw + t*turn : yaw, interpolateLook ? pitch + t*(b.pitch-pitch) : pitch,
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

    // Sample client-only screen effects on the camera clock, independently of HUD readback.
    public record Effects(boolean fire, float portal, float phase, boolean dimensionStart) {
        public Effects(boolean fire, float portal, float phase) {
            this(fire, portal, phase, false);
        }

        private static Effects blend(Effects a, Effects b, float t) {
            if (a == null || b == null || Math.abs(b.portal - a.portal) > .25f) return a;
            float phase = a.portal == 0 ? b.phase : b.portal == 0 ? a.phase
                    : a.phase + (b.phase - a.phase) * t;
            return new Effects(a.fire, a.portal + (b.portal - a.portal) * t, phase);
        }

        private static Effects read(DataInput in) throws IOException {
            int flags = in.readUnsignedByte();
            if (flags == 0) return null;
            float portal = (flags & 4) != 0 ? in.readFloat() : 0;
            float phase = (flags & 4) != 0 ? in.readFloat() : 0;
            if ((flags & ~14) != 1 || !(portal >= 0 && portal <= 1) || !Float.isFinite(phase))
                throw new IOException("Invalid POV screen effects");
            return new Effects((flags & 2) != 0, portal, phase, (flags & 8) != 0);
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

    private static Path file(Path root, int segment) {
        return root.resolve(Track.DIRECTORY).resolve("motion_" + segment + ".bin");
    }

    /** One batch per game tick, ordered by Flashback's saver thread. */
    public static void append(Path root, List<Frame> frames) throws IOException {
        if (frames.isEmpty()) return;
        int segment = (int)frames.getFirst().time / Track.SEGMENT;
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
                        | (e.dimensionStart ? 8 : 0));
                if (e != null && e.portal > 0) {
                    out.writeFloat(e.portal);
                    out.writeFloat(e.phase);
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

        public Frame at(double time, boolean interpolateLook) throws IOException {
            return at(time, interpolateLook, Double.POSITIVE_INFINITY);
        }

        // A tick-driven camera sampled at 30 fps often repeats a direction once between two
        // turns. Resample that short plateau only when the player was already turning.
        public Frame guestAt(double time,double rangeEnd) throws IOException {
            var result=at(time,true,rangeEnd);
            if (result==null || result.view==null) return result;
            var low=frames.floorEntry(time);
            if (low==null) return result;
            Frame left=low.getValue();
            var next=frames.higherEntry(low.getKey());
            if (next==null || left.view==null || next.getValue().view==null) return result;
            Frame right=next.getValue();
            Frame middle;
            if (sameLook(left,right)) {
                middle=right;
                var after=frames.higherEntry(right.time);
                if (after==null) return result;
                right=after.getValue();
            } else {
                middle=left;
                var prior=frames.lowerEntry(left.time);
                if (prior==null || !sameLook(prior.getValue(),left)) return result;
                left=prior.getValue();
            }
            var before=frames.lowerEntry(left.time);
            if (before==null || before.getValue().view==null || right.view==null || right.time>=rangeEnd
                    || right.time-left.time>1.6 || left.time-before.getKey()>1.6
                    || cut(before.getValue(),left) || cut(left,middle) || cut(middle,right)) return result;
            var v=left.view;
            var prev=before.getValue().view;
            var end=right.view;
            double yaw=Math.IEEEremainder(end.yaw-v.yaw,360), pitch=end.pitch-v.pitch;
            double dot=yaw*Math.IEEEremainder(v.yaw-prev.yaw,360)+pitch*(v.pitch-prev.pitch);
            if (dot<=0 || yaw*yaw+pitch*pitch>900) return result;
            double f=(time-left.time)/(right.time-left.time);
            var r=result.view;
            var smoothed=new View(r.x,r.y,r.z,(float)(v.yaw+f*yaw),(float)(v.pitch+f*pitch),
                    r.fov,r.dx,r.dy,r.dz,r.tilt);
            return new Frame(result.time,smoothed,result.pointer,result.mainHand,result.offHand,
                    result.sway,result.outline,result.effects);
        }

        private static boolean sameLook(Frame a,Frame b) {
            return a.view!=null && b.view!=null && a.view.yaw==b.view.yaw && a.view.pitch==b.view.pitch;
        }
        private static boolean cut(Frame a,Frame b) {
            return b.effects!=null && b.effects.dimensionStart || Math.abs(a.view.x-b.view.x)>8
                    || Math.abs(a.view.y-b.view.y)>8 || Math.abs(a.view.z-b.view.z)>8;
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
            if (lo == null) return hi != null && time < 3 && hi.getKey() < 3 ? hi.getValue() : null;
            Frame a = lo.getValue();
            if (time - a.time > 3) return null;
            if (hi == null || time == a.time || hi.getKey() - a.time > 2) return a;
            Frame b = hi.getValue();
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
