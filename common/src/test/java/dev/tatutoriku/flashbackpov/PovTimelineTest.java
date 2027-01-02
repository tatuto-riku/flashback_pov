package dev.tatutoriku.flashbackpov;

import com.google.gson.Gson;
import com.moulberry.flashback.keyframe.impl.CameraKeyframe;
import com.moulberry.flashback.keyframe.types.CameraKeyframeType;
import com.moulberry.flashback.state.KeyframeTrack;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class PovTimelineTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    // Flashback's constructors register key bindings and require a running game.
    private static PovKeyframe key(UUID uuid) {
        return new Gson().fromJson("{\"type\":\"flashback_pov\",\"target\":\"" + uuid + "\"}", PovKeyframe.class);
    }

    private static PovKeyframe key(UUID uuid, boolean stop) {
        return key(uuid).withStopState(stop, true);
    }

    private static PovKeyframe stop() {
        return key(PovKeyframe.SELF, true);
    }

    @Test void recorderIsSelectedAtFrameZero() {
        var track = new KeyframeTrack(PovKeyframe.TYPE);
        track.keyframesByTick.put(0, key(PovKeyframe.SELF));
        track.keyframesByTick.put(100, stop());
        assertEquals(PovKeyframe.SELF, PovTimeline.select(List.of(track), 0));
        assertNull(PovTimeline.select(List.of(track), 100));
    }

    @Test void singleKeyHoldsUntilStoppedAndChangesAtLeftEdge() {
        var track = new KeyframeTrack(PovKeyframe.TYPE);
        var tracks = List.of(track);
        track.keyframesByTick.put(10, key(A, false));
        assertNull(PovTimeline.select(tracks, 9.99));
        assertEquals(A, PovTimeline.select(tracks, 10));
        assertEquals(A, PovTimeline.select(tracks, 100));
        assertEquals(10, PovTimeline.firstActive(tracks, 0, 100));
        assertEquals(15, PovTimeline.firstActive(tracks, 15, 100));

        track.keyframesByTick.put(20, key(B, false));
        track.keyframesByTick.put(50, stop());
        assertNull(PovTimeline.select(tracks, 9.99));
        assertEquals(A, PovTimeline.select(tracks, 10));
        assertEquals(A, PovTimeline.select(tracks, 19.99));
        assertEquals(B, PovTimeline.select(tracks, 20));
        assertNull(PovTimeline.select(tracks, 50));
        assertNull(PovTimeline.select(tracks, 100));
        assertEquals(-1, PovTimeline.firstActive(tracks, 50, 100));
    }

    @Test void multipleShotsOnOneTrackYieldToLowerCameraAtStops() {
        var pov = new KeyframeTrack(PovKeyframe.TYPE);
        pov.keyframesByTick.put(10, key(PovKeyframe.SELF, false));
        pov.keyframesByTick.put(20, stop());
        pov.keyframesByTick.put(30, key(PovKeyframe.SELF, false));
        pov.keyframesByTick.put(40, stop());
        var camera = new KeyframeTrack(CameraKeyframeType.INSTANCE);
        var holdCam = new Gson().fromJson("{\"interpolationType\":\"HOLD\"}", CameraKeyframe.class);
        camera.keyframesByTick.put(0, holdCam);
        camera.keyframesByTick.put(50, holdCam);
        var tracks = List.of(pov, camera);

        assertNull(PovTimeline.select(tracks, 5));
        assertEquals(PovKeyframe.SELF, PovTimeline.select(tracks, 10));
        assertEquals(PovKeyframe.SELF, PovTimeline.select(tracks, 19));
        assertNull(PovTimeline.select(tracks, 20));
        assertNull(PovTimeline.select(tracks, 25));
        assertEquals(PovKeyframe.SELF, PovTimeline.select(tracks, 30));
        assertNull(PovTimeline.select(tracks, 40));

        var leadingStop = new KeyframeTrack(PovKeyframe.TYPE);
        leadingStop.keyframesByTick.put(10, stop());
        leadingStop.keyframesByTick.put(25, key(A, false));
        assertEquals(25, PovTimeline.firstActive(List.of(leadingStop), 0, 30));
    }

    @Test void shouldStopOnCreateAlternatesStartAndStop() {
        var track = new KeyframeTrack(PovKeyframe.TYPE);
        assertFalse(PovKeyframe.shouldStopOnCreate(track, 10));
        track.keyframesByTick.put(10, key(PovKeyframe.SELF, false));

        // Same tick keeps the start state; later ticks create Stop until a Stop keyframe appears.
        assertFalse(PovKeyframe.shouldStopOnCreate(track, 10));
        assertTrue(PovKeyframe.shouldStopOnCreate(track, 20));
        track.keyframesByTick.put(20, stop());

        assertFalse(PovKeyframe.shouldStopOnCreate(track, 30));
        track.keyframesByTick.put(30, key(PovKeyframe.SELF, false));
        assertTrue(PovKeyframe.shouldStopOnCreate(track, 40));
    }

    @Test void jsonAndLegacyMigrationPreserveStopState() {
        var legacy = key(A);
        assertFalse(legacy.stopped());
        assertFalse(legacy.hasExplicitStop());
        assertEquals(A, legacy.target());
        assertFalse(legacy.json().get("stop").getAsBoolean());

        var stopKey = key(A, true);
        assertTrue(stopKey.stopped());
        assertTrue(stopKey.hasExplicitStop());
        assertEquals(A, stopKey.target());
        var serialized = stopKey.json();
        assertEquals(PovKeyframe.ID, serialized.get("type").getAsString());
        assertEquals(A.toString(), serialized.get("target").getAsString());
        assertTrue(serialized.get("stop").getAsBoolean());

        var legacyPair = new KeyframeTrack(PovKeyframe.TYPE);
        legacyPair.keyframesByTick.put(10, key(A));
        legacyPair.keyframesByTick.put(20, key(A));
        var legacySingle = new KeyframeTrack(PovKeyframe.TYPE);
        legacySingle.keyframesByTick.put(10, key(A));
        var modernTrack = new KeyframeTrack(PovKeyframe.TYPE);
        modernTrack.keyframesByTick.put(10, key(PovKeyframe.SELF, false));
        modernTrack.keyframesByTick.put(20, key(PovKeyframe.SELF, false));
        var tracks = List.of(legacyPair, legacySingle, modernTrack);

        PovTimeline.migrateLegacyEndMarkers(tracks);
        assertTrue(((PovKeyframe) legacyPair.keyframesByTick.get(20)).stopped());
        assertFalse(((PovKeyframe) legacyPair.keyframesByTick.get(10)).stopped());
        assertFalse(((PovKeyframe) legacySingle.keyframesByTick.get(10)).stopped());
        assertFalse(((PovKeyframe) modernTrack.keyframesByTick.get(20)).stopped());
    }

    @Test void topActiveCameraWinsAndMutedTracksAreSkipped() {
        var first = new KeyframeTrack(PovKeyframe.TYPE);
        first.keyframesByTick.put(5, key(A));
        first.keyframesByTick.put(10, stop());
        var second = new KeyframeTrack(PovKeyframe.TYPE);
        second.keyframesByTick.put(0, key(B));
        second.keyframesByTick.put(15, stop());
        var camera = new KeyframeTrack(CameraKeyframeType.INSTANCE);
        var cameraKey = new Gson().fromJson("{\"interpolationType\":\"LINEAR\"}", CameraKeyframe.class);
        camera.keyframesByTick.put(6, cameraKey);
        camera.keyframesByTick.put(8, cameraKey);
        var tracks = List.of(camera, first, second);
        assertEquals(0, PovTimeline.firstActive(tracks, -1, -1));
        assertEquals(-1, PovTimeline.firstActive(tracks, 6, 8));
        assertEquals(9, PovTimeline.firstActive(tracks, 6, 12));
        assertEquals(-1, PovTimeline.firstActive(tracks, 15, 21));
        assertEquals(A, PovTimeline.select(tracks, 5));
        assertNull(PovTimeline.select(tracks, 7));
        assertEquals(A, PovTimeline.select(tracks, 9));
        assertEquals(A, PovTimeline.select(List.of(first, camera), 7));
        camera.enabled = false;
        assertEquals(A, PovTimeline.select(tracks, 7));
        assertEquals(B, PovTimeline.select(tracks, 10));
        first.enabled = false;
        assertEquals(B, PovTimeline.select(tracks, 7));
    }
}
