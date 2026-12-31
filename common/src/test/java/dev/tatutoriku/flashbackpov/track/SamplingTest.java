package dev.tatutoriku.flashbackpov.track;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class SamplingTest {
    @TempDir Path root;

    private static Motion.Frame frame(double tick, float yaw) {
        var view = Motion.View.capture(0, 0, 0, yaw, 0, 70, new Matrix4f());
        return new Motion.Frame(tick, view, null);
    }

    @Test void realSamplesOnBothSidesOfDeadline() throws IOException {
        var sampler = new Motion.Sampler();
        var samples = new ArrayList<Motion.Frame>();
        for (var f : List.of(frame(39.5, 1), frame(39.6, 2), frame(39.8, 3), frame(40.06, 4),
                frame(40.06, 9), frame(40.25, 5), frame(40.5, 6))) sampler.accept(f, 60, samples);
        assertEquals(4, samples.size());
        assertEquals(2, samples.get(1).view().yaw());
        assertEquals(4, samples.get(2).view().yaw());
        assertEquals(5, samples.get(3).view().yaw());
        assertEquals(40, samples.get(2).time());
        Motion.append(root, samples);
        var reader = new Motion.Reader(root);
        assertEquals(4, reader.at(39.95, false).view().yaw());
        assertEquals(2, reader.at(39.7, false).view().yaw());
        assertEquals(5, reader.at(40.3, false).view().yaw());
    }

    @Test void highRefreshCapturePicksRealFramesOnAUniformGrid() {
        var sampler = new Motion.Sampler();
        var samples = new ArrayList<Motion.Frame>();
        for (int frame = 0; frame <= 144; frame++) {
            sampler.accept(frame(frame * 20.0 / 144, frame), 60, samples);
        }
        assertEquals(61, samples.size());
        for (int i = 0; i <= 60; i++) {
            assertEquals(i / 3.0, samples.get(i).time(), 1e-8);
            assertEquals(Math.round(i * 144f / 60), samples.get(i).view().yaw());
        }
    }

    @Test void stallsAndRateChangesDoNotFillLongGaps() {
        var sampler = new Motion.Sampler();
        var samples = new ArrayList<Motion.Frame>();
        sampler.accept(frame(0, 1), 60, samples);
        sampler.accept(frame(60, 2), 60, samples);
        sampler.accept(frame(60.25, 3), 120, samples);
        sampler.accept(frame(60.35, 4), 120, samples);
        assertEquals(4, samples.size());
        assertEquals(60 + 1.0 / 3, samples.getLast().time(), 1e-8);
    }

    @Test void imageFallbackAndRewind() throws IOException {
        var commands = List.of(new HudTrack.Command(HudTrack.Kind.SPRITE, "minecraft:hud/heart/full",
                1, 2, 9, 9, -1, 1, 1, 0, 0, null),
                new HudTrack.Command(HudTrack.Kind.REGION, "minecraft:hud/experience_bar_progress",
                        3, 4, 64, 5, -1, 1, 1, 0, 0, new HudTrack.Region(182, 5, 0, 0)));
        var frame = new HudTrack.Snapshot(640, 360, new Track.Crosshair(.4f,.4f,.05f,.05f), commands);
        HudTrack.append(root, 39.5, frame);
        HudTrack.append(root, 40.5, null);
        HudTrack.append(root, 42, frame);
        var reader = new HudTrack.Reader(root);
        assertEquals(frame, reader.at(40));
        assertNull(reader.at(41));
        assertEquals(frame, reader.at(42));
        assertEquals(frame, reader.at(39.75));
        assertNull(reader.at(38));
        assertNull(reader.at(41));
    }

    @Test void styledTextAndTextureSurviveDeltaAndSeek() throws IOException {
        var runs = List.of(new HudTrack.Run(0, 3, 0xffffff, null), new HudTrack.Run(2, 4, 0x22ff11, 123));
        var text = new HudTrack.Command(HudTrack.Kind.TEXT, "ABCD", 3, 9, 1, 0, -1,
                1, 1, 0, 0, null, runs, null);
        var blit = new HudTrack.Command(HudTrack.Kind.TEXTURE, "example:ui.png", 10, 18, 16, 16, -1,
                1, 1, 0, 0, null, List.of(), new HudTrack.Texture(.5f, 0, 16, 16, 256, 256));
        var a = new HudTrack.Snapshot(800, 450, null, List.of(text, blit));
        var b = new HudTrack.Snapshot(800, 450, null, List.of(text));
        HudTrack.append(root, 1, a);
        HudTrack.append(root, 2, b, a);
        HudTrack.append(root, 3, null, b);
        HudTrack.append(root, 4, a);
        HudTrack.append(root, 40, b, a);
        var reader = new HudTrack.Reader(root);
        assertEquals(b, reader.at(40));
        assertEquals(a, reader.at(4));
        assertNull(reader.at(3));
        assertEquals(b, reader.at(2));
        assertEquals(a, reader.at(1));
    }

    @Test void oldCommandRecordingsRemainReadable() throws IOException {
        Path dir = java.nio.file.Files.createDirectories(root.resolve(Track.DIRECTORY));
        try (var out = new java.io.DataOutputStream(java.nio.file.Files.newOutputStream(dir.resolve("hud_0.bin")))) {
            out.writeInt(0x50485501);
            out.writeByte(1); out.writeDouble(1);
            out.writeShort(640); out.writeShort(360); out.writeBoolean(false);
            out.writeShort(1); out.writeByte(2); out.writeUTF("legacy");
            for (int i : new int[]{1, 2, 1, 0, -1}) out.writeInt(i);
            for (float f : new float[]{1, 1, 0, 0}) out.writeFloat(f);
        }
        var result = new HudTrack.Reader(root).at(1).commands().getFirst();
        assertEquals("legacy", result.value());
        assertTrue(result.runs().isEmpty());
    }

    @Test void rejectsReusingCommandsAfterImageFallback() throws IOException {
        var text = new HudTrack.Command(HudTrack.Kind.TEXT, "test", 1, 2, 0, 0, -1,
                1, 1, 0, 0, null);
        var list = new HudTrack.Snapshot(320, 180, null, List.of(text));
        HudTrack.append(root, 0, list);
        HudTrack.append(root, 1, null);
        HudTrack.append(root, 2, list, list);
        assertThrows(IOException.class, () -> new HudTrack.Reader(root).at(2));
    }

    @Test void rejectsStyleThatSplitsSurrogatePair() throws IOException {
        var text = new HudTrack.Command(HudTrack.Kind.TEXT, Character.toString(0x1f680), 1, 2, 0, 0, -1,
                1, 1, 0, 0, null, List.of(new HudTrack.Run(1, 1, -1, null)), null);
        HudTrack.append(root, 0, new HudTrack.Snapshot(320, 180, null, List.of(text)));
        assertThrows(IOException.class, () -> new HudTrack.Reader(root).at(0));
    }

    @Test void inventoryCommandsSurviveDeltasAndRewind() throws IOException {
        var gear = new HudTrack.Command(HudTrack.Kind.GEAR, "minecraft:diamond_pickaxe", 4, 5, 1, 1, 42,
                1, 1, 0, 0, null, List.of(), null, 500);
        var portrait = new HudTrack.Command(HudTrack.Kind.PORTRAIT, "", 30, 50, 49, 70, 120,
                1, 1, 0, 0, null, List.of(), null, 102);
        var gradient = new HudTrack.Command(HudTrack.Kind.GRADIENT, "", 0, 0, 640, 360, 0xaa000000,
                1, 1, 0, 0, null, List.of(), null, 0xbb443322);
        var menu = new HudTrack.Snapshot(640, 360, null, List.of(gradient, gear, portrait));
        HudTrack.append(root, 2, menu);
        HudTrack.append(root, 3, menu, menu);
        HudTrack.append(root, 4, null);
        var reader = new HudTrack.Reader(root);
        assertEquals(menu, reader.at(3));
        assertNull(reader.at(4));
        assertEquals(menu, reader.at(2));
    }

    @Test void readsVersionTwoWithReuse() throws IOException {
        var command = new HudTrack.Command(HudTrack.Kind.TEXT, "Chest", 5, 4, 0, 0, -1, 1, 1, 0, 0, null);
        var menu = new HudTrack.Snapshot(640, 360, null, List.of(command));
        HudTrack.append(root, 0, menu);
        HudTrack.append(root, 1, menu, menu);
        try (var file = new java.io.RandomAccessFile(root.resolve(Track.DIRECTORY).resolve("hud_0.bin").toFile(), "rw")) {
            file.writeInt(0x50485502);
        }
        assertEquals(menu, new HudTrack.Reader(root).at(1));
    }

    @Test void clippedRecipeGridSupportsMoreThan256Draws() throws IOException {
        var clip = new HudTrack.Command(HudTrack.Kind.CLIP, "", 10, 10, 400, 300, 0, 1, 1, 0, 0, null);
        var end = new HudTrack.Command(HudTrack.Kind.UNCLIP, "", 0, 0, 0, 0, 0, 1, 1, 0, 0, null);
        var sprite = new HudTrack.Command(HudTrack.Kind.UV, "example:textures/atlas/gui.png", 4, 5, 16, 16, -1,
                1, 1, 0, 0, null, List.of(), null, 0, new HudTrack.Uv(.25f, .5f, .5f, .75f));
        var list = new ArrayList<HudTrack.Command>();
        list.add(clip);
        list.addAll(Collections.nCopies(370, sprite));
        list.add(end);
        var frame = new HudTrack.Snapshot(640, 360, null, list);
        HudTrack.append(root, 0, frame);
        HudTrack.append(root, 1, frame, frame);
        assertEquals(frame, new HudTrack.Reader(root).at(1));
    }

    @Test void rejectsUnbalancedReusedClips() throws IOException {
        var clip = new HudTrack.Command(HudTrack.Kind.CLIP, "", 10, 10, 400, 300, 0, 1, 1, 0, 0, null);
        var end = new HudTrack.Command(HudTrack.Kind.UNCLIP, "", 0, 0, 0, 0, 0, 1, 1, 0, 0, null);
        var frame = new HudTrack.Snapshot(640, 360, null, List.of(clip, end));
        HudTrack.append(root, 0, frame);
        HudTrack.append(root, 1, new HudTrack.Snapshot(640, 360, null, List.of(clip)), frame);
        assertThrows(IOException.class, () -> new HudTrack.Reader(root).at(1));
    }

    @Test void animatedAtlasDrawReusesItsResourceNames() throws IOException {
        var sprite = new HudTrack.Command(HudTrack.Kind.ATLAS,
                "minecraft:textures/atlas/blocks.png|minecraft:block/nether_portal",
                0, 0, 480, 257, 0x80ffffff, 1, 1, 0, 0, null);
        var snapshot = new HudTrack.Snapshot(480, 257, null, List.of(sprite));
        HudTrack.append(root, 1, snapshot);
        HudTrack.append(root, 2, snapshot, snapshot);
        assertEquals(snapshot, new HudTrack.Reader(root).at(2));
        try (var file = new java.io.RandomAccessFile(root.resolve(Track.DIRECTORY).resolve("hud_0.bin").toFile(), "rw")) {
            file.writeInt(0x50485505);
        }
        assertEquals(snapshot, new HudTrack.Reader(root).at(2));
    }

    @Test void fluidAndItemIconDeltasRemainCommands() throws IOException {
        var tile = new HudTrack.Command(HudTrack.Kind.TILE, "minecraft:textures/atlas/blocks.png|minecraft:block/water_still",
                20, 20, 18, 16, 0xff123456, 1, 1, 0, 0, null, List.of(),
                new HudTrack.Texture(0, 0, 16, 16, 16, 16));
        var book = new HudTrack.Command(HudTrack.Kind.ICON, "minecraft:enchanted_book",
                38, 20, 1, 3, 0, 1, 1, 0, 0, null, List.of(), null, 0);
        var arrow = new HudTrack.Command(HudTrack.Kind.ICON, "minecraft:tipped_arrow",
                56, 20, 1, 5, 0, 1, 1, 0, 0, null, List.of(), null, 0xaabbcc);
        var grid = new HudTrack.Snapshot(480, 257, null, List.of(tile, book, arrow));
        HudTrack.append(root, 20, grid);
        HudTrack.append(root, 21, grid, grid);
        assertEquals(grid, new HudTrack.Reader(root).at(21));
        try (var file = new java.io.RandomAccessFile(root.resolve(Track.DIRECTORY).resolve("hud_0.bin").toFile(), "rw")) {
            file.writeInt(0x50485506);
        }
        assertEquals(grid, new HudTrack.Reader(root).at(21));
        assertFalse(java.nio.file.Files.exists(root.resolve(Track.DIRECTORY).resolve("0.bin")));
    }

    @Test void rejectsMalformedTileBounds() throws IOException {
        var tile = new HudTrack.Command(HudTrack.Kind.TILE, "a|b", 0, 0, 16, 16, -1, 1, 1, 0, 0,
                null, List.of(), new HudTrack.Texture(2, 0, 16, 16, 16, 16));
        HudTrack.append(root, 0, new HudTrack.Snapshot(480, 257, null, List.of(tile)));
        assertThrows(IOException.class, () -> new HudTrack.Reader(root).at(0));
    }

    @Test void attackIndicatorUsesInvertPipelineWithPartialWidth() throws IOException {
        var base = new HudTrack.Command(HudTrack.Kind.CROSSHAIR, "minecraft:hud/crosshair_attack_indicator_background",
                232, 137, 16, 4, -1, 1, 1, 0, 0, null);
        var bar = new HudTrack.Command(HudTrack.Kind.CROSSHAIR_REGION, "minecraft:hud/crosshair_attack_indicator_progress",
                232, 137, 7, 4, -1, 1, 1, 0, 0, new HudTrack.Region(16, 4, 0, 0));
        var frame = new HudTrack.Snapshot(480, 257, null, List.of(base, bar));
        HudTrack.append(root, 1, frame);
        HudTrack.append(root, 2, frame, frame);
        assertEquals(frame, new HudTrack.Reader(root).at(2));
    }

    @Test void bannerPreviewKeepsOrderedLayers() throws IOException {
        var banner = new HudTrack.Command(HudTrack.Kind.BANNER,
                "minecraft:white_banner|9,minecraft:rhombus|15,minecraft:border",
                7, 9, 1, 1, 0, 1, 1, 0, 0, null);
        var frame = new HudTrack.Snapshot(768, 411, null, List.of(banner));
        HudTrack.append(root, 39.5, frame);
        HudTrack.append(root, 40, frame, frame);
        var reader = new HudTrack.Reader(root);
        assertEquals(frame, reader.at(40));
        assertEquals(frame, reader.at(39.5));
    }

    @Test void rotatedAndSkewedModTextSurvivesReuseAndSeek() throws IOException {
        var text = new HudTrack.Command(HudTrack.Kind.TEXT, "7x", 6, 8, 1, 0, -1,
                0, 0, 20, 50, null, List.of(new HudTrack.Run(0, 3, 0x123456, null, "example:digits"),
                new HudTrack.Run(1, 0, -1, null, "example:icons|example:power")), null, 0, null, 1, -.5f);
        var snapshot = new HudTrack.Snapshot(480, 257, null, List.of(text));
        HudTrack.append(root, 3, snapshot);
        HudTrack.append(root, 4, snapshot, snapshot);
        HudTrack.append(root, 40, snapshot);
        var reader = new HudTrack.Reader(root);
        assertEquals(snapshot, reader.at(40));
        assertEquals(snapshot, reader.at(4));
        assertEquals(snapshot, reader.at(3));
    }

    @Test void invalidModMatrixRejected() throws IOException {
        var draw = new HudTrack.Command(HudTrack.Kind.FILL, "", 6, 8, 1, 1, -1,
                1, 1, 0, 0, null, List.of(), null, 0, null, Float.NaN, 0);
        HudTrack.append(root, 0, new HudTrack.Snapshot(480, 257, null, List.of(draw)));
        assertThrows(IOException.class, () -> new HudTrack.Reader(root).at(0));
    }

    private static HudTrack.Command patch(int x, int u, int width) {
        return new HudTrack.Command(HudTrack.Kind.PATCH, "", x, 10, 16, 16, 0, 1, 1, 0, 0,
                new HudTrack.Region(width, 16, u, 0), List.of(), null);
    }

    @Test void mixedFramesKeepOrderAcrossModeSwitchesAndSeeks() throws IOException {
        var label = new HudTrack.Command(HudTrack.Kind.TEXT, "A", 2, 5, 0, 0, -1,
                1, 1, 0, 0, null, List.of(), null);
        var mixed = new HudTrack.Snapshot(400, 240, null, List.of(patch(90, 0, 33), label, patch(30, 17, 33)));
        var plain = new HudTrack.Snapshot(400, 240, null, List.of(label));
        HudTrack.append(root, 0, plain);
        HudTrack.append(root, 2, mixed, plain);
        HudTrack.append(root, 3, mixed, mixed);
        HudTrack.append(root, 4, null);
        HudTrack.append(root, 40, mixed);
        HudTrack.append(root, 80, plain);
        var reader = new HudTrack.Reader(root);
        assertNull(reader.at(80).atlas());
        assertEquals(mixed, reader.at(40));
        assertNull(reader.at(4));
        assertEquals(mixed, reader.at(3));
        assertEquals(33, reader.at(2).atlas().width());
        assertNull(reader.at(1).atlas());
    }

    @Test void rejectsOutOfBoundsPatch() throws IOException {
        HudTrack.append(root, 0, new HudTrack.Snapshot(400, 240, null, List.of(patch(1, 18, 33))));
        assertThrows(IOException.class, () -> new HudTrack.Reader(root).at(0));
    }

    @Test void rejectsMismatchedPatchAtlas() throws IOException {
        HudTrack.append(root, 0, new HudTrack.Snapshot(400, 240, null, List.of(patch(1, 0, 33), patch(2, 0, 34))));
        assertThrows(IOException.class, () -> new HudTrack.Reader(root).at(0));
    }
}
