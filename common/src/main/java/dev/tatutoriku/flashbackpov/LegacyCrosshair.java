package dev.tatutoriku.flashbackpov;

import dev.tatutoriku.flashbackpov.track.Track;
import java.nio.ByteBuffer;

/** Old HUDs baked the vanilla 9x9 white plus into the 15x15 sprite area.
 * Only replace an exact match surrounded by transparency, never menus or custom reticles. */
record LegacyCrosshair(int left, int bottom, int unit) {
    static LegacyCrosshair find(byte[] pixels, int w, int h) {
        int max = Math.min(w / 320, h / 240) + 1;
        for (int unit = 1; unit <= max; unit++) {
            int radius = 4 * unit;
            for (int x = w / 2 - unit; x <= w / 2 + unit; x++) {
                for (int y = h / 2 - unit; y <= h / 2 + unit; y++) {
                    int left = x - radius, bottom = y - radius;
                    if (left < unit || bottom < unit || x + 6*unit > w || y + 6*unit > h) continue;
                    if (!white(pixels, w, x, y) || !white(pixels, w, left, y)
                            || !white(pixels, w, x, bottom)) continue;
                    if (matches(pixels, w, left, bottom, unit)) return new LegacyCrosshair(left, bottom, unit);
                }
            }
        }
        return null;
    }

    private static boolean white(byte[] pixels, int w, int x, int y) {
        int i = (y*w+x)*4;
        return (pixels[i] & pixels[i+1] & pixels[i+2] & pixels[i+3]) == -1;
    }

    private static boolean matches(byte[] pixels, int w, int left, int bottom, int u) {
        for (int y = -u; y < 10*u; y++) {
            for (int x = -u; x < 10*u; x++) {
                boolean plus = x >= 0 && y >= 0 && x < 9*u && y < 9*u
                        && ((x >= 4*u && x < 5*u) || (y >= 4*u && y < 5*u));
                if (plus ? !white(pixels, w, left+x, bottom+y)
                        : pixels[((bottom+y)*w+left+x)*4+3] != 0) return false;
            }
        }
        return true;
    }

    Track.Crosshair bounds(int w, int h) {
        return Track.Crosshair.at(left-3*unit, h-bottom-12*unit, 15*unit, 15*unit, w, h);
    }

    int end() { return bottom + 9*unit; }

    // Keep the delta decoder intact. Only modify the temporary upload buffer.
    void erase(ByteBuffer buffer, int w, int first, int end) {
        for (int y = Math.max(first, bottom); y < Math.min(end, end()); y++) {
            for (int x = left; x < left + 9*unit; x++) buffer.putInt(((y-first)*w+x)*4, 0);
        }
    }
}
