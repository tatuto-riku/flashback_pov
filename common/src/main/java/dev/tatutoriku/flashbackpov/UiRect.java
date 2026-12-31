package dev.tatutoriku.flashbackpov;

/** One fitted rectangle shared by the recorded image, cursor position and hotspot. */
public record UiRect(float x, float y, float width, float height) {
    static UiRect fit(int sourceW, int sourceH, float canvasW, float canvasH) {
        double scale = Math.min((double)canvasW / sourceW, (double)canvasH / sourceH);
        float w = (float)(scale * sourceW), h = (float)(scale * sourceH);
        return new UiRect((canvasW - w) / 2, (canvasH - h) / 2, w, h);
    }

    // Minecraft rounds the GUI extent up, but each unit still spans an integer
    // number of framebuffer pixels. The partial last row must not shrink the UI.
    UiRect commands(int pixelsW, int pixelsH, int guiW, int guiH) {
        int scale = Math.round((float)pixelsW / guiW);
        if (scale < 1 || Math.ceilDiv(pixelsW, scale) != guiW || Math.ceilDiv(pixelsH, scale) != guiH)
            return this;
        return new UiRect(x, y, width * (guiW * scale) / pixelsW, height * (guiH * scale) / pixelsH);
    }

    static boolean fullScreen(dev.tatutoriku.flashbackpov.track.HudTrack.Command c, int width, int height) {
        if (c.affine()) return false;
        return switch (c.kind()) {
            case SPRITE, REGION, UV, TEXTURE, ATLAS, GRADIENT, FILL ->
                    c.offsetX() + c.x() * c.scaleX() == 0 && c.offsetY() + c.y() * c.scaleY() == 0
                    && c.width() * c.scaleX() == width && c.height() * c.scaleY() == height;
            default -> false;
        };
    }

    float mapX(float u) { return x + u * width; }
    float mapY(float v) { return y + v * height; }

    static boolean opaque(byte[] rgba) {
        for (int i = 3; i < rgba.length; i += 4) {
            if (rgba[i] != (byte)255) return false;
        }
        return rgba.length > 0;
    }

    static boolean hasBackdrop(byte[] rgba, int width) {
        int last = rgba.length - 4, row = 4 * width;
        if ((rgba[3] & 255) < 16 || (rgba[3] & 255) == 255) return false;
        for (int c = 0; c < 4; c++) {
            int lower = rgba[c] & 255, upper = rgba[last+c] & 255;
            if (c < 3 && Math.max(lower, upper) > 48) return false;
            // Vanilla's inventory has a vertical gradient (alpha 192 through 208).
            if (Math.abs(lower - upper) > (c == 3 ? 32 : 5)) return false;
            if ((rgba[row-4+c] & 255) != lower || (rgba[last-row+4+c] & 255) != upper) return false;
        }
        return true;
    }

    // Image captures have no layer boundaries. Extend only continuous backgrounds.
    // Sample a thin, quiet line just inside each edge so text or opaque widgets
    // touching the edge don't turn into long streaks. Rows start at the bottom.
    record Edges(float left, float right, float top, float bottom) {}

    static Edges edges(byte[] pixels, int width) {
        int height = pixels.length / (4 * width);
        if (hasBackdrop(pixels, width)) return new Edges(0, 1, 1, 0);
        for (int y = 0; y < height; y += Math.max(1, (height - 1) / 16)) {
            for (int x = 0; x < width; x += Math.max(1, (width - 1) / 16)) {
                if (pixels[(y * width + x) * 4 + 3] == 0) return null;
            }
        }
        return new Edges(quietLine(pixels, 1, width, height, false),
                quietLine(pixels, 1, width, height, true),
                quietLine(pixels, width, height, width, true),
                quietLine(pixels, width, height, width, false));
    }

    private static float quietLine(byte[] pixels, int stride, int depth, int length, boolean reverse) {
        int step = stride == 1 ? depth : 1;
        int best = 0, minScore = Integer.MAX_VALUE;
        int reach = Math.max(1, depth / 5);
        for (int d = 0; d < reach; d += Math.max(1, reach / 32)) {
            int line = reverse ? depth - 1 - d : d;
            int score = 0;
            for (int i = 0; i < length; i += Math.max(1, length / 128)) {
                int a = pixels[(line * stride + i * step) * 4 + 3] & 255;
                if (a == 255 || a == 0) score++;
            }
            if (score < minScore) {
                best = line;
                minScore = score;
                if (score == 0) break;
            }
        }
        return (best + .5f) / depth;
    }
}
