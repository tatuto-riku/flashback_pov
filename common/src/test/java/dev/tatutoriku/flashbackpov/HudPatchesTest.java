package dev.tatutoriku.flashbackpov;

import dev.tatutoriku.flashbackpov.track.HudTrack;
import java.util.ArrayList;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HudPatchesTest {
    @Test void packsDirectAndPreparedDrawsWithoutTheirBackground() {
        var patches = new HudPatches();
        var commands = new ArrayList<HudTrack.Command>();
        var state = new GuiRenderState();
        var icon = new ScreenRectangle(8, 10, 16, 16);
        assertTrue(patches.reserve(commands, icon));
        var direct = new BlitRenderState(null, null, new Matrix3x2f(), 80, 10, 96, 26,
                0, 1, 0, 1, -1, null, new ScreenRectangle(80, 10, 16, 16));
        assertTrue(patches.direct(commands, direct));
        assertTrue(patches.pack(state, commands, 600, 400, 2));
        assertFalse(patches.ready());
        var prepared = new BlitRenderState(null, null, new Matrix3x2f().translation(8, 10),
                0, 0, 16, 16, 0, 1, 0, 1, -1, null, null);
        patches.match(state, prepared);
        assertTrue(patches.ready());
        assertEquals(66, patches.width());
        assertEquals(32, patches.height());
        assertEquals(17, commands.get(1).region().u());
        assertEquals(80, commands.get(1).x());
        patches.match(state, prepared);
        assertFalse(patches.ready());
        patches.reset();
        assertFalse(patches.ready());
    }

    @Test void rejectsAmbiguousAndOutOfFrameDraws() {
        var patches = new HudPatches();
        var commands = new ArrayList<HudTrack.Command>();
        var icon = new ScreenRectangle(295, 30, 16, 16);
        assertTrue(patches.reserve(commands, icon));
        assertFalse(patches.reserve(commands, icon));
        assertFalse(patches.pack(new GuiRenderState(), commands, 600, 400, 2));
    }
}
