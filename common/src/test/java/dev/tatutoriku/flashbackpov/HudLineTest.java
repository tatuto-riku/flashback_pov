package dev.tatutoriku.flashbackpov;

import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HudLineTest {
    @Test void styleOffsetsRespectUnicodeAndDoNotStoreActions() {
        var line = new HudLine();
        var decorated = Style.EMPTY.withBold(true).withColor(0x012345).withShadowColor(0x22334455)
                .withItalic(true).withStrikethrough(true).withUnderlined(true);
        assertTrue(line.accept(0, Style.EMPTY, 0x1f680));
        assertTrue(line.accept(2, decorated.withInsertion("private"), 0x65e5));
        assertTrue(line.accept(3, decorated, 0x672c));
        assertTrue(line.accept(4, Style.EMPTY, 'x'));
        assertEquals(2, line.runs.size());
        assertEquals(2, line.runs.getFirst().start());
        assertEquals(4, line.runs.getLast().start());
        var decoded = new HudLine();
        assertTrue(HudLine.replay(line.value.toString(), line.runs).accept((i, style, codepoint) -> {
            assertNull(style.getInsertion());
            return decoded.accept(i, style, codepoint);
        }));
        assertEquals(line.runs, decoded.runs);
        assertEquals(line.value.toString(), decoded.value.toString());
    }

    @Test void namedFontsAndAtlasIconsReturnToDefaultStyle() {
        var line = new HudLine();
        var font = new FontDescription.Resource(Identifier.parse("example:digits"));
        var icon = new FontDescription.AtlasSprite(Identifier.parse("example:icons"), Identifier.parse("example:power"));
        assertTrue(line.accept(0, Style.EMPTY.withFont(font), '1'));
        assertTrue(line.accept(1, Style.EMPTY.withFont(icon), 'x'));
        assertTrue(line.accept(2, Style.EMPTY, 'a'));
        assertEquals(3, line.runs.size());
        var decoded = new HudLine();
        assertTrue(HudLine.replay(line.value.toString(), line.runs).accept(decoded));
        assertEquals(line.runs, decoded.runs);
        assertNull(decoded.runs.getLast().font());
    }
}
