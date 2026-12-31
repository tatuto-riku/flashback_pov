package dev.tatutoriku.flashbackpov;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuFence;
import dev.tatutoriku.flashbackpov.track.Track;

import java.util.ArrayDeque;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Semaphore;

/** Issue pixel reads into GPU buffers. Copy a completed read only after its fence signals. */
final class Readback implements AutoCloseable {
    private static final int READBACK_USAGE = GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST;

    private static final class Slot {
        GpuBuffer buffer;
        GpuFence fence;
        int bytes, w, h;
        double time;
        float blur;
        Track.Crosshair crosshair;

        void closeFence() {
            if (fence != null) {
                fence.close();
                fence = null;
            }
        }

        void close() {
            closeFence();
            if (buffer != null) {
                buffer.close();
                buffer = null;
            }
            bytes = 0;
        }
    }

    private final ArrayDeque<Slot> pending = new ArrayDeque<>();
    private final ArrayDeque<Slot> free = new ArrayDeque<>();
    private final ArrayBlockingQueue<byte[]> pool = new ArrayBlockingQueue<>(3);
    private final Semaphore copies = new Semaphore(3);
    private final Capture owner;

    Readback(Capture owner) {
        this.owner = owner;
    }

    boolean full() { return pending.size() >= 3; }

    void issue(double time, RenderTarget source, float blur, Track.Crosshair crosshair) {
        issue(time, source, blur, crosshair, source.width, source.height);
    }

    void issue(double time, RenderTarget source, float blur, Track.Crosshair crosshair, int width, int height) {
        var slot = free.isEmpty() ? new Slot() : free.removeFirst();
        var device = RenderSystem.getDevice();
        int bytes = Math.multiplyExact(Math.multiplyExact(width, height), 4);
        if (slot.buffer == null || slot.bytes != bytes) {
            if (slot.buffer != null) slot.buffer.close();
            slot.buffer = device.createBuffer(() -> "POV readback", READBACK_USAGE, bytes);
            slot.bytes = bytes;
        }
        slot.w = width;
        slot.h = height;
        slot.time = time;
        slot.blur = blur;
        slot.crosshair = crosshair;
        try {
            var encoder = device.createCommandEncoder();
            encoder.copyTextureToBuffer(source.getColorTexture(), slot.buffer, 0L, () -> {}, 0, 0, source.height - height, width, height);
            slot.fence = encoder.createFence();
            pending.addLast(slot);
        } catch (RuntimeException e) {
            slot.close();
            free.addLast(slot);
            throw e;
        }
    }

    void drain(boolean finish) {
        if (finish && !pending.isEmpty()) RenderSystem.getDevice().createCommandEncoder().submit();
        while (!pending.isEmpty()) {
            var slot = pending.getFirst();
            if (slot.fence != null && !slot.fence.awaitCompletion(finish ? Long.MAX_VALUE : 0L)) {
                if (finish) throw new IllegalStateException("POV readback did not complete");
                return;
            }
            if (!finish && !copies.tryAcquire()) return;
            pending.removeFirst();
            slot.closeFence();
            free.addLast(slot);
            try {
                byte[] spare = pool.poll();
                byte[] pixels = spare != null && spare.length == slot.bytes ? spare : new byte[slot.bytes];
                try (var mapped = slot.buffer.map(0L, slot.bytes, true, false)) {
                    mapped.data().get(0, pixels);
                }
                owner.submit(slot.time, slot.w, slot.h, pixels, slot.blur, slot.crosshair, () -> {
                    pool.offer(pixels);
                    if (!finish) copies.release();
                });
            } catch (RuntimeException e) {
                if (!finish) copies.release();
                throw e;
            }
        }
    }

    @Override public void close() {
        for (var slot : pending) slot.close();
        for (var slot : free) slot.close();
        free.clear();
        pending.clear();
    }
}
