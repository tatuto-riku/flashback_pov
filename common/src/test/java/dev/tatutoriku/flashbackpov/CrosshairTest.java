package dev.tatutoriku.flashbackpov;

import dev.tatutoriku.flashbackpov.track.Track;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class CrosshairTest {
    @Test void spriteVisibilityChangesWithoutHudDeltas(@TempDir Path root) throws IOException {
        var writer = new Track.Writer(root);
        var sprite = Track.Crosshair.at(152, 112, 15, 15, 320, 240);
        var pixels = new byte[320*240*4];
        pixels[3] = -1;
        writer.append(0, 320, 240, pixels, null, 0, null);
        writer.append(1, 320, 240, pixels, null, 0, sprite);
        writer.append(41, 320, 240, pixels, null, 0, null);
        try (var reader = new Track.Reader(root)) {
            assertTrue(reader.seek(40));
            assertEquals(sprite, reader.crosshair());
            assertFalse(reader.legacyCrosshair());
            assertTrue(reader.seek(41));
            assertNull(reader.crosshair());
            assertTrue(reader.seek(1));
            assertEquals(sprite, reader.crosshair());
            assertTrue(reader.seek(0));
            assertNull(reader.crosshair());
        }
        assertThrows(IOException.class, () -> writer.append(42, 320, 240, pixels, null, 0,
                new Track.Crosshair(0, Float.NaN, 1, 1)));
    }

    @Test void oldSpriteOnlyErasedFromUploadWhenIsolated() {
        int w = 960, h = 720;
        var pixels = new byte[w*h*4];
        var rgba = ByteBuffer.wrap(pixels);
        assertNull(LegacyCrosshair.find(pixels, w, h));
        for (int x=0; x<27; x++) {
            for (int y=0; y<27; y++) {
                if (x/3==4 || y/3==4) rgba.putInt(((348+y)*w+465+x)*4, -1);
            }
        }
        var match = LegacyCrosshair.find(pixels, w, h);
        assertNotNull(match);
        assertEquals(Track.Crosshair.at(456,336,45,45,w,h), match.bounds(w,h));
        var transfer = ByteBuffer.allocate(w*4);
        transfer.put(pixels, 360*w*4, w*4).flip();
        match.erase(transfer, w, 360, 361);
        assertEquals(0, transfer.getInt(478*4));
        assertEquals(-1, rgba.getInt((360*w+478)*4));
        rgba.putInt((348*w+465)*4, -1);
        assertNull(LegacyCrosshair.find(pixels, w, h));
    }
}
