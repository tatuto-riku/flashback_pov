package dev.tatutoriku.flashbackpov;

import com.moulberry.flashback.keyframe.change.*;
import com.moulberry.flashback.keyframe.interpolation.InterpolationType;
import com.moulberry.flashback.state.EditorState;
import com.moulberry.flashback.state.KeyframeTrack;

import java.util.List;
import java.util.UUID;

public final class PovTimeline {
    /** The replay time being rendered: the export clock while exporting, else the editor's partial tick. */
    static double replayTime(com.moulberry.flashback.playback.ReplayServer server) {
        return com.moulberry.flashback.Flashback.isExporting()
                ? com.moulberry.flashback.Flashback.EXPORT_JOB.getSettings().startTick()
                        + com.moulberry.flashback.Flashback.EXPORT_JOB.getCurrentTickDouble()
                : server.getPartialReplayTick();
    }

    /** The editor state governing the frame being rendered, preserving per-job snapshots during exports. */
    static EditorState activeState() {
        var job = com.moulberry.flashback.Flashback.EXPORT_JOB;
        if (com.moulberry.flashback.Flashback.isExporting() && job != null && job.getSettings().editorState() != null) {
            return job.getSettings().editorState();
        }
        return com.moulberry.flashback.state.EditorStateManager.getCurrent();
    }

    /** Upgrades pre-stop 0.7.0 tracks (2+ keys, none with an explicit stop flag) so their final marker stops playback. */
    public static void migrateLegacyEndMarkers(EditorState state) {
        if (state == null) return;
        long stamp = state.acquireWrite();
        try {
            for (var scene : state.getScenes(stamp)) {
                migrateLegacyEndMarkers(scene.keyframeTracks);
            }
        } finally {
            state.release(stamp);
        }
    }

    static void migrateLegacyEndMarkers(List<KeyframeTrack> tracks) {
        for (var track : tracks) {
            if (track.keyframeType != PovKeyframe.TYPE || track.keyframesByTick.size() < 2) continue;
            boolean allLegacy = true;
            for (var key : track.keyframesByTick.values()) {
                if (!(key instanceof PovKeyframe pov) || pov.hasExplicitStop()) {
                    allLegacy = false;
                    break;
                }
            }
            if (allLegacy && track.keyframesByTick.lastEntry().getValue() instanceof PovKeyframe last) {
                last.stop(true);
            }
        }
    }

    public static int firstActive(EditorState state, int start, int end) {
        if (state==null || !FlashbackPov.settings.playback) return -1;
        long stamp=state.acquireRead();
        try { return firstActive(state.getCurrentScene(stamp).keyframeTracks,start,end); }
        finally { state.release(stamp); }
    }

    static int firstActive(List<KeyframeTrack> tracks, int start, int end) {
        int from=Math.max(0,start), to=end<0?Integer.MAX_VALUE:end;
        // Track priority can change at any POV keyframe or at a camera track's start/end boundaries.
        var boundaries=new java.util.TreeSet<Integer>();
        boundaries.add(from);
        for (var track:tracks) {
            var keys=track.keyframesByTick;
            if (!track.enabled || keys.isEmpty()) continue;
            if (track.keyframeType == PovKeyframe.TYPE) {
                boundaries.addAll(keys.keySet());
                continue;
            }
            boundaries.add(keys.firstKey());
            boundaries.add(keys.lastKey());
            if (keys.lastKey()<Integer.MAX_VALUE) boundaries.add(keys.lastKey()+1);
        }
        for (int tick:boundaries.tailSet(from)) {
            if (tick>to) break;
            if (select(tracks,tick)!=null) return tick;
        }
        return -1;
    }

    public static UUID soundSource(EditorState state, int tick) {
        if (state.audioSourceEntity!=null || !FlashbackPov.settings.playback) return state.audioSourceEntity;
        return select(state,tick);
    }

    static UUID select(EditorState state, double time) {
        if (state == null) return null;
        long stamp = state.acquireRead();
        try { return select(state.getCurrentScene(stamp).keyframeTracks, time); }
        finally { state.release(stamp); }
    }

    static UUID select(List<KeyframeTrack> tracks, double time) {
        if (!Double.isFinite(time) || time < 0) return null;
        int tick = (int)time;
        for (var track : tracks) {
            var keys = track.keyframesByTick;
            if (!track.enabled || keys.isEmpty() || tick < keys.firstKey()) continue;
            if (track.keyframeType == PovKeyframe.TYPE) {
                if (keys.floorEntry(tick).getValue() instanceof PovKeyframe pov && !pov.stopped()) {
                    return pov.target();
                }
                continue;
            }
            var change = track.keyframeType.keyframeChangeType();
            if (change == KeyframeChangeCameraPosition.class || change == KeyframeChangeCameraPositionOrbit.class
                    || change == KeyframeChangeTrackEntity.class) {
                // Same active range as KeyframeTrack.createKeyframeChange, excluding last-value fallback.
                if (tick <= keys.lastKey() || keys.lastEntry().getValue().interpolationType() == InterpolationType.HOLD)
                    return null;
            }
        }
        return null;
    }
}
