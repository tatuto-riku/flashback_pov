package dev.tatutoriku.flashbackpov;

import com.moulberry.flashback.Flashback;
import dev.tatutoriku.flashbackpov.mixin.SoundAccess;
import dev.tatutoriku.flashbackpov.track.LocalSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;

public final class ClientSounds {
    private static boolean playing;

    private static boolean supported(SoundSource source) {
        return switch (source) {
            case AMBIENT, BLOCKS, PLAYERS, WEATHER, HOSTILE, NEUTRAL, UI -> true;
            default -> false;
        };
    }

    public static boolean observe(SoundInstance sound) {
        if (!(sound instanceof SimpleSoundInstance) || !Minecraft.getInstance().isSameThread() || playing
                || !sound.isRelative() || sound.isLooping() || !supported(sound.getSource())
                || sound.getAttenuation() != SoundInstance.Attenuation.NONE) return false;
        String name = sound.getIdentifier().toString();
        // Level events may also reach the listener via Flashback. Prefer the recorded local variant.
        if (Flashback.getReplayServer() != null) return sound.getSource() != SoundSource.UI
                && PovRenderer.matchesSound(name);
        var raw = (SoundAccess)sound;
        PovCapture.sound(name, sound.getSource().name(), raw.pov$volume(), raw.pov$pitch());
        return false;
    }

    static void play(LocalSounds.Event event) {
        var id = Identifier.tryParse(event.name());
        if (id == null) return;
        SoundSource source;
        try { source = SoundSource.valueOf(event.source()); }
        catch (IllegalArgumentException ignored) { return; }
        if (!supported(source)) return;
        playing = true;
        try {
            Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(id, source,
                    event.volume(), event.pitch(), SoundInstance.createUnseededRandom(), false, 0,
                    SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        } finally {
            playing = false;
        }
    }
}
