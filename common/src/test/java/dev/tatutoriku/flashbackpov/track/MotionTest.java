package dev.tatutoriku.flashbackpov.track;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.nio.file.*;
import java.util.List;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class MotionTest {
    @TempDir Path root;

    @Test void creditsFollowRecordedScrollThroughSeeksAndReversal() throws IOException {
        Motion.append(root, List.of(credits(39.75, 100)));
        Motion.append(root, List.of(credits(40.25, 110), credits(40.75, 100),
                new Motion.Frame(41, null, null, null, null, null, null, new Motion.Effects(false, 0, 0))));
        var reader = new Motion.Reader(root);
        assertEquals(105, reader.at(40.5, false).effects().credits().scroll());
        assertNull(reader.at(41, true).effects().credits());
        assertEquals(new Motion.Credits(105, 640, 360), reader.at(40, true).effects().credits());
        assertEquals(100, reader.at(39.75, false).effects().credits().scroll());
    }

    private static Motion.Frame credits(double tick, float scroll) {
        return new Motion.Frame(tick, null, null, null, null, null, null,
                new Motion.Effects(false, 0, 0, false, new Motion.Credits(scroll, 640, 360)));
    }

    @Test void irregularCaptureDoesNotRepeatAnglesAtSixtyFps() throws IOException {
        var samples = new java.util.ArrayList<Motion.Frame>();
        for (double tick : new double[] {0, .5, .66, 1.16, 1.32, 1.82, 2}) {
            var view = Motion.View.capture(0, 0, 0, (float)tick * 10, 0, 70, new Matrix4f());
            samples.add(new Motion.Frame(tick, view, null));
        }
        Motion.append(root, samples);
        var reader = new Motion.Reader(root);
        for (int i = 0; i <= 6; i++) {
            assertEquals(i * 10.0 / 3, reader.at(i / 3.0, true).view().yaw(), .0001);
        }
    }

    @Test void previousOutlineFormatHasNoRecordedEffects() throws IOException {
        Path dir = Files.createDirectories(root.resolve(Track.DIRECTORY));
        try (var out = new DataOutputStream(Files.newOutputStream(dir.resolve("motion_0.bin")))) {
            out.writeInt(0x504F4D04);
            out.writeByte(64);
            out.writeDouble(1);
            out.writeLong(123);
            out.writeByte(32);
            out.writeDouble(2);
        }
        var reader = new Motion.Reader(root);
        assertEquals(Motion.Outline.NONE, reader.at(2, true).outline());
        assertNull(reader.at(1, true).effects());
        assertEquals(new Motion.Outline(true, 123), reader.at(1, true).outline());
    }

    @Test void dimensionChangeIsACutEvenAtSimilarCoordinates() throws IOException {
        var before = new Motion.Effects(true, .8f, 80);
        var after = new Motion.Effects(false, .7f, 0, true);
        Motion.append(root, List.of(new Motion.Frame(2, null, null, null, null, null, null, before),
                new Motion.Frame(3, null, null, null, null, null, null, after)));
        var reader = new Motion.Reader(root);
        assertEquals(after, reader.at(3, true).effects());
        assertEquals(before, reader.at(2.99, true).effects());
    }

    @Test void effectsFollowReplayTimeAcrossSeeksAndPortalExit() throws IOException {
        var fire = new Motion.Effects(true, .5f, 100);
        var clear = new Motion.Effects(false, 0, 0);
        Motion.append(root, List.of(new Motion.Frame(1, null, null, null, null, null, null, fire),
                new Motion.Frame(2, null, null, null, null, null, null, new Motion.Effects(false, .6f, 120)),
                new Motion.Frame(3, null, null, null, null, null, null, clear)));
        var reader = new Motion.Reader(root);
        assertEquals(clear, reader.at(3, true).effects());
        assertEquals(new Motion.Effects(true, .55f, 110), reader.at(1.5, false).effects());
        assertEquals(.6f, reader.at(2.9, true).effects().portal());
        assertFalse(reader.at(2, true).effects().fire());
    }

    @Test void highFrequencyUiAndDirtyRows() throws IOException {
        var writer = new Track.Writer(root);
        byte[] data = new byte[32 * 4 * 4];
        writer.append(5, 32, 4, data, null);
        data[128] = 1;
        writer.append(5.2, 32, 4, data, null);
        data[256] = 2;
        writer.append(5.4, 32, 4, data, null);
        try (var reader = new Track.Reader(root)) {
            assertTrue(reader.seek(5.1));
            assertEquals(0, reader.pixels()[128]);
            assertTrue(reader.seek(5.3));
            assertEquals(1, reader.pixels()[128]);
            assertEquals(1, reader.firstRow());
            assertEquals(2, reader.endRow());
            assertTrue(reader.seek(5.45));
            assertArrayEquals(data, reader.pixels());
            assertTrue(reader.seek(5.25));
            assertEquals(0, reader.pixels()[256]);
            assertEquals(0, reader.firstRow());
            assertEquals(4, reader.endRow());
        }
    }

    @Test void readsOldTickOnlyReplay() throws IOException {
        Path path = Files.createDirectories(root.resolve("flashback_pov")).resolve("0.bin");
        try (var out = new DataOutputStream(Files.newOutputStream(path))) {
            out.writeInt(0x504F5601);
            out.writeByte(3);
            out.writeShort(32); out.writeShort(16);
            out.writeBoolean(true);
            out.writeFloat(.3f); out.writeFloat(.6f);
            out.writeInt(0);
        }
        try (var reader = new Track.Reader(root)) {
            assertTrue(reader.seek(3.5));
            assertEquals(new Track.Cursor(.3f, .6f), reader.cursor(3.5));
            assertNull(new Motion.Reader(root).at(3.5, false));
        }
    }

    @Test void exactLookAndRecordedBobSurviveZipAndSeek() throws IOException {
        var matrix = new Matrix4f().translation(.02f, -.09f, 0).rotateZ(.04f).rotateX(-.11f);
        var a = Motion.View.capture(2, 70, 0, 179, 5, 70, matrix);
        var b = Motion.View.capture(2.5, 70, 0, -179, 35, 76, new Matrix4f());
        var p = new Motion.Pointer(new Track.Cursor(.2f,.4f), 1, 1280, 720);
        var q = new Motion.Pointer(new Track.Cursor(.6f,.4f), 1, 1280, 720);
        Motion.append(root, List.of(new Motion.Frame(39.875, a, p)));
        Motion.append(root, List.of(new Motion.Frame(40.125, b, q)));
        var icon = new CursorShape(2, 2, 1, 0, new byte[16]);
        icon.rgba()[7] = (byte)255;
        icon.save(root, 1);
        var archive = root.resolve("replay.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(archive))) { Track.include(root, zip); }
        try (var fs = FileSystems.newFileSystem(archive)) {
            var reader = new Motion.Reader(fs.getPath("/"));
            var exact = reader.at(40, false);
            assertEquals(179f, exact.view().yaw());
            assertEquals(5f, exact.view().pitch());
            assertEquals(73f, exact.view().fov());
            assertEquals(.4f, exact.pointer().position().x(), 1e-5);
            assertEquals(180f, reader.at(40, true).view().yaw());
            assertEquals(-179f, reader.at(40.125, false).view().yaw());
            assertTrue(reader.at(39.875, false).view().transform().equals(matrix, .00001f));
            var shape = CursorShape.load(fs.getPath("/"), 1);
            assertEquals(1, shape.hotX());
            assertArrayEquals(icon.rgba(), shape.rgba());
        }
    }

    @Test void noSmoothingThroughTeleportOrVisibilityChange() throws IOException {
        var a = Motion.View.capture(0, 70, 0, 0, 0, 70, new Matrix4f());
        var b = Motion.View.capture(99, 70, 0, 90, 0, 70, new Matrix4f());
        var pointer = new Motion.Pointer(new Track.Cursor(.1f,.5f), 1, 800, 600);
        Motion.append(root, List.of(new Motion.Frame(1, a, null), new Motion.Frame(1.5, b, pointer)));
        var reader = new Motion.Reader(root);
        assertEquals(0, reader.at(1.4, true).view().x());
        assertNull(reader.at(1.4, true).pointer());
        assertEquals(99, reader.at(1.5, true).view().x());
        assertEquals(pointer, reader.at(1.5, true).pointer());
    }

    @Test void sustainedHandsSurviveSegmentBoundariesReleaseAndReverseSeek() throws IOException {
        var hold = Motion.Hand.of(1f / 6, 0);
        var off = Motion.Hand.of(.25f, .75f);
        Motion.append(root, List.of(new Motion.Frame(39.75, null, null, hold, off)));
        Motion.append(root, List.of(new Motion.Frame(40.25, null, null, hold, off),
                new Motion.Frame(40.75, null, null, Motion.Hand.of(0, 0), null)));
        var reader = new Motion.Reader(root);
        assertEquals(hold, reader.at(40, false).mainHand());
        assertEquals(off, reader.at(40, false).offHand());
        assertEquals(Motion.Hand.of(0, 0), reader.at(40.75, false).mainHand());
        assertNull(reader.at(40.75, false).offHand());
        assertEquals(hold, reader.at(39.75, true).mainHand());
        assertNull(reader.at(44, true));
    }

    @Test void swingResetDoesNotProduceABackwardsStrike() throws IOException {
        Motion.append(root, List.of(new Motion.Frame(5, null, null, Motion.Hand.of(.95f, 0), null),
                new Motion.Frame(6, null, null, Motion.Hand.of(.05f, 1), null)));
        assertEquals(Motion.Hand.of(.95f, .5f), new Motion.Reader(root).at(5.5, true).mainHand());
        assertNull(Motion.Hand.of(Float.NaN, 0));
        assertNull(Motion.Hand.of(-1, 0));
        assertNull(Motion.Hand.of(0, Float.POSITIVE_INFINITY));
    }

    @Test void outlineIsDiscreteAndMissDoesNotFallBackToEditorOnSeek() throws IOException {
        var selected = new Motion.Outline(true, 0L);
        var view = Motion.View.capture(0, 70, 0, 0, 0, 70, new Matrix4f());
        Motion.append(root, List.of(new Motion.Frame(39.75, view, null, null, null, null, selected)));
        Motion.append(root, List.of(new Motion.Frame(40.25, view, null, null, null, null, Motion.Outline.NONE),
                new Motion.Frame(41, view, null, null, null, null, new Motion.Outline(true, -10L))));
        var reader = new Motion.Reader(root);
        assertEquals(selected, reader.at(40.1, true).outline());
        assertEquals(Motion.Outline.NONE, reader.at(40.25, false).outline());
        assertEquals(-10L, reader.at(41, false).outline().position());
        assertEquals(selected, reader.at(39.75, false).outline());
    }

    @Test void previousCameraTrackUsesRaycastFallback() throws IOException {
        var file = Files.createDirectories(root.resolve("flashback_pov")).resolve("motion_0.bin");
        try (var out = new DataOutputStream(Files.newOutputStream(file))) {
            out.writeInt(0x504F4D03);
            out.writeByte(16);
            out.writeDouble(2);
            out.writeFloat(1);
            out.writeFloat(2);
        }
        var frame = new Motion.Reader(root).at(2, false);
        assertNull(frame.outline());
        assertEquals(new Motion.Sway(1, 2), frame.sway());
    }

    @Test void recordedSwayIsInterpolatedAcrossSegments() throws IOException {
        var a = new Motion.Sway(-4, 12);
        var b = new Motion.Sway(2, 6);
        Motion.append(root, List.of(new Motion.Frame(39.75, null, null, null, null, a)));
        Motion.append(root, List.of(new Motion.Frame(40.25, null, null, null, null, b)));
        var reader = new Motion.Reader(root);
        assertEquals(new Motion.Sway(-1, 9), reader.at(40, false).sway());
        assertEquals(b, reader.at(40.25, true).sway());
        assertEquals(a, reader.at(39.75, true).sway());
        assertEquals(a, reader.at(40, false, 40.25).sway());
        assertNull(Motion.Sway.of(Float.NaN, 0));
        assertNull(Motion.Sway.of(0, Float.POSITIVE_INFINITY));
    }

    @Test void previousFormatSwayDecaysAcrossYawWrapAndSurvivesSeeking() throws IOException {
        var file = Files.createDirectories(root.resolve("flashback_pov")).resolve("motion_0.bin");
        try (var out = new DataOutputStream(Files.newOutputStream(file))) {
            out.writeInt(0x504F4D02);
            for (int tick : new int[]{0, 1, 2, 3, 8}) {
                out.writeByte(5);
                out.writeDouble(tick);
                for (int i = 0; i < 3; i++) out.writeDouble(0);
                out.writeFloat(tick == 0 ? 179 : -179);
                out.writeFloat(tick == 0 ? 0 : 12);
                out.writeFloat(70);
                for (int i = 0; i < 6; i++) out.writeFloat(0);
                out.writeFloat(1);
                out.writeFloat(0);
                out.writeFloat(0);
            }
        }
        var reader = new Motion.Reader(root);
        assertEquals(new Motion.Sway(0, 0), reader.at(0, false).sway());
        assertEquals(new Motion.Sway(3, .5f), reader.at(3, false).sway());
        assertEquals(new Motion.Sway(0, 0), reader.at(8, false).sway());
        assertEquals(new Motion.Sway(12, 2), reader.at(1, true).sway());
        assertEquals(new Motion.Sway(6, 1), reader.at(2, false).sway());
    }

    @Test void oldMotionHasNoHandOverride() throws IOException {
        var file = Files.createDirectories(root.resolve("flashback_pov")).resolve("motion_0.bin");
        try (var out = new DataOutputStream(Files.newOutputStream(file))) {
            out.writeInt(0x504F4D01);
            out.writeByte(2); out.writeDouble(2);
            out.writeFloat(.2f); out.writeFloat(.4f); out.writeByte(0);
            out.writeShort(1280); out.writeShort(720);
        }
        var legacy = new Motion.Reader(root).at(2, false);
        assertNotNull(legacy.pointer());
        assertNull(legacy.mainHand());
        assertNull(legacy.offHand());
    }

    @Test void invalidCursorAndMotionAreRejected() throws IOException {
        Path dir = Files.createDirectories(root.resolve("flashback_pov"));
        try (var out = new DataOutputStream(Files.newOutputStream(dir.resolve("cursor_1.bin")))) {
            out.writeInt(0x43555201);
            out.writeShort(65535); out.writeShort(65535); out.writeInt(0);
        }
        assertThrows(IOException.class, () -> CursorShape.load(root, 1));
        try (var out = new DataOutputStream(Files.newOutputStream(dir.resolve("motion_0.bin")))) {
            out.writeInt(0x504F4D01);
            out.writeByte(0); out.writeDouble(Double.NaN);
        }
        assertThrows(IOException.class, () -> new Motion.Reader(root).at(0, false));
    }
}
