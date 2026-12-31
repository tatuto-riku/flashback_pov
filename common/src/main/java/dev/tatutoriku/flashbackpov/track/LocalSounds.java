package dev.tatutoriku.flashbackpov.track;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

/** Relative one-shot sound events only. Never stores audio samples. */
public final class LocalSounds {
    private static final int MAGIC = 0x504c5301;
    private static final int LIMIT = 65536;
    public record Event(double tick, String name, String source, float volume, float pitch) {
        public boolean valid() {
            return Double.isFinite(tick) && tick >= 0 && name.length() <= 256 && source.length() <= 32
                    && volume > 0 && volume <= 16 && pitch > 0 && pitch <= 8;
        }
    }
    private final NavigableMap<Double,List<Event>> events = new TreeMap<>();
    private double last = Double.NaN;
    private boolean exporting;

    private static Path file(Path root) { return root.resolve(Track.DIRECTORY).resolve("local_sounds.bin"); }

    public static void append(Path root, Event event) throws IOException {
        if (!event.valid()) return;
        Path path = file(root);
        Files.createDirectories(path.getParent());
        boolean first = Files.notExists(path);
        try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(path,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND)))) {
            if (first) out.writeInt(MAGIC);
            out.writeByte(1);
            out.writeDouble(event.tick);
            out.writeUTF(event.name);
            out.writeUTF(event.source);
            out.writeFloat(event.volume);
            out.writeFloat(event.pitch);
        }
    }

    public static LocalSounds load(Path root) throws IOException {
        var result = new LocalSounds();
        Path path = file(root);
        if (Files.notExists(path)) return result;
        if (Files.size(path) > 24 * 1024 * 1024) throw new IOException("Oversized local sound track");
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))) {
            if (in.readInt() != MAGIC) throw new IOException("Unknown local sound track");
            int count = 0;
            for (int flag; (flag = in.read()) != -1;) {
                var event = new Event(in.readDouble(), in.readUTF(), in.readUTF(), in.readFloat(), in.readFloat());
                if (flag != 1 || ++count > LIMIT || !event.valid()) throw new IOException("Invalid local sound");
                var group = result.events.computeIfAbsent(event.tick, ignored -> new ArrayList<>());
                if (group.size() < 32) group.add(event);
            }
        }
        return result;
    }

    public void reset() { last = Double.NaN; }

    public boolean matches(String name, double time) {
        for (var group : events.subMap(time - 3, true, time + 3, true).values())
            for (var event : group) if (name.equals(event.name)) return true;
        return false;
    }

    public void advance(double time, boolean export, boolean paused, Consumer<Event> play) {
        double previous = last;
        last = time;
        if (exporting != export) {
            exporting = export;
            previous = Double.NaN;
        }
        if (paused && !export || events.isEmpty()) return;
        if (Double.isNaN(previous)) previous = Math.nextDown(Math.floor(time));
        if (time <= previous || time - previous > 5) return;
        int budget = 32;
        for (var group : events.subMap(previous, false, time, true).values()) {
            for (var event : group) {
                if (--budget < 0) return;
                play.accept(event);
            }
        }
    }
}
