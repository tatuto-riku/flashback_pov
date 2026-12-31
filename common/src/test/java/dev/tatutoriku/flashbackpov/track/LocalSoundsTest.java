package dev.tatutoriku.flashbackpov.track;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;

class LocalSoundsTest {
    @TempDir Path root;

    @Test void noDoublePlayOnRepeatedFramesOrSeek() throws IOException {
        var sound = new LocalSounds.Event(2.25, "minecraft:block.portal.trigger", "AMBIENT", .25f, .93f);
        LocalSounds.append(root, sound);
        var track = LocalSounds.load(root);
        var played = new ArrayList<LocalSounds.Event>();
        for (double time : new double[]{1, 2, 2.5, 2.5, 3, 0, 10})
            track.advance(time, false, false, played::add);
        assertEquals(List.of(sound), played);
        assertTrue(track.matches(sound.name(), 3));
        assertFalse(track.matches(sound.name(), 10));
        track.advance(2, false, true, played::add);
        track.advance(2.5, false, true, played::add);
        assertEquals(1, played.size());
        track.advance(2, true, true, played::add);
        track.advance(2.5, true, true, played::add);
        assertEquals(List.of(sound, sound), played);
    }

    @Test void oldAndTruncatedTracks() throws IOException {
        assertFalse(LocalSounds.load(root).matches("example", 0));
        LocalSounds.append(root, new LocalSounds.Event(0, "test", "AMBIENT", 1, 1));
        Files.write(root.resolve(Track.DIRECTORY).resolve("local_sounds.bin"), new byte[]{1}, StandardOpenOption.APPEND);
        assertThrows(IOException.class, () -> LocalSounds.load(root));
    }
}
