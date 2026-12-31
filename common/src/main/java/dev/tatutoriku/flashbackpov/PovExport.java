package dev.tatutoriku.flashbackpov;

import com.moulberry.flashback.Flashback;
import com.moulberry.flashback.FlashbackSystemToasts;
import com.moulberry.flashback.FlashbackTextComponents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Moves quicksave ZIP exporting off the render thread so finishing a recording stays responsive.
 * Writes to a sibling {@code .part} file and moves it into place only after the ZIP closes cleanly.
 */
public final class PovExport {
    @FunctionalInterface
    public interface Exporter {
        void export(Path folder, Path output, String name);
    }

    private static final class Pending {
        final Path part, target;
        boolean published;

        Pending(Path part, Path target) {
            this.part = part;
            this.target = target;
        }
    }

    private static final ThreadLocal<Pending> CURRENT = new ThreadLocal<>();

    private static final Object LOCK = new Object();
    private static final Set<Path> IN_FLIGHT = new HashSet<>();
    private static ExecutorService executor;
    private static volatile boolean stopping;

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(PovExport::flush, "Flashback POV export shutdown"));
    }

    private PovExport() {}

    // Flashback deletes the source folder just after closing the ZIP. Publish
    // before it does so an IOException leaves the recording available for recovery.
    public static void zipClosed(Path output) throws IOException {
        Pending job = CURRENT.get();
        if (job == null || !job.part.equals(output)) return;
        Files.move(job.part, job.target);
        job.published = true;
    }

    public static boolean suppressSavedCallback() {
        return CURRENT.get() != null;
    }

    public static void submit(Path folder, Path output, String name, Exporter exporter) {
        submit(folder, output, name, exporter,
                (source, target) -> Minecraft.getInstance().execute(() -> PovExtension.onSaved(source, target)),
                PovExport::toast);
    }

    static Path submit(Path folder, Path output, String name, Exporter exporter,
                       BiConsumer<Path, Path> onSaved, Consumer<Component> notify) {
        Path normalized = output.toAbsolutePath().normalize();
        Path target;
        notify.accept(Component.translatableWithFallback(
                "flashback_pov.toast.saving_background", "Saving replay in background..."));
        synchronized (LOCK) {
            if (stopping || executor == null || executor.isShutdown()) {
                stopping = false;
                executor = Executors.newSingleThreadExecutor(runnable -> {
                    Thread t = new Thread(runnable, "Flashback POV export");
                    t.setDaemon(true);
                    return t;
                });
            }
            target = reserveUnique(normalized);
            IN_FLIGHT.add(target);
            executor.execute(() -> save(folder, target, name, exporter, onSaved, notify));
        }
        return target;
    }

    private static void save(Path folder, Path target, String name, Exporter exporter,
                             BiConsumer<Path, Path> onSaved, Consumer<Component> notify) {
        Pending job = null;
        try {
            Files.createDirectories(target.getParent());
            Path part = Files.createTempFile(target.getParent(), "pov-", ".zip.part");
            job = new Pending(part, target);
            CURRENT.set(job);
            exporter.export(folder, part, name);
        } catch (IOException | RuntimeException e) {
            FlashbackPov.LOG.error("Failed to finish background replay export to {}", target, e);
        } finally {
            CURRENT.remove();
            if (job != null && !job.published) {
                try { Files.deleteIfExists(job.part); }
                catch (IOException e) { FlashbackPov.LOG.debug("Could not delete partial replay {}", job.part, e); }
            }
            synchronized (LOCK) {
                IN_FLIGHT.remove(target);
            }
        }
        if (job != null && job.published) {
            onSaved.accept(folder, target);
            notify.accept(Component.translatableWithFallback(
                    "flashback_pov.toast.saved", "Replay saved: %s", target.getFileName().toString()));
        } else {
            notify.accept(Component.translatableWithFallback(
                    "flashback_pov.toast.save_failed", "Failed to save replay. Recording folder kept."));
        }
    }

    private static Path reserveUnique(Path output) {
        if (!IN_FLIGHT.contains(output) && Files.notExists(output)) return output;
        String fileName = output.getFileName().toString();
        String base = fileName.endsWith(".zip") ? fileName.substring(0, fileName.length() - 4) : fileName;
        String ext = fileName.endsWith(".zip") ? ".zip" : "";
        Path parent = output.getParent();
        for (int i = 1; i < 10_000; i++) {
            Path candidate = parent.resolve(base + "_" + i + ext).toAbsolutePath().normalize();
            if (!IN_FLIGHT.contains(candidate) && Files.notExists(candidate)) return candidate;
        }
        return parent.resolve(java.util.UUID.randomUUID() + ".zip");
    }

    private static void toast(Component message) {
        if (stopping) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        mc.execute(() -> {
            if (stopping || mc.gui == null || !Flashback.getConfig().recordingControls.showRecordingToasts) return;
            SystemToast.add(mc.gui.toastManager(), FlashbackSystemToasts.RECORDING_TOAST,
                    FlashbackTextComponents.FLASHBACK, message);
        });
    }

    static void flush() {
        ExecutorService current;
        synchronized (LOCK) {
            stopping = true;
            current = executor;
        }
        if (current == null) return;
        current.shutdown();
        try {
            if (!current.awaitTermination(5, TimeUnit.MINUTES)) {
                FlashbackPov.LOG.warn("Timed out waiting for background replay export to finish");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
