package dev.tatutoriku.flashbackpov;

import dev.tatutoriku.flashbackpov.track.HudTrack.Run;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Records visual-order glyphs, never the original interactive chat component. */
final class HudLine implements FormattedCharSink {
    final StringBuilder value = new StringBuilder();
    final ArrayList<Run> runs = new ArrayList<>();
    private Style last = Style.EMPTY;
    private int flags, rgb = -1;
    private Integer shadow;
    private String font;

    @Override public boolean accept(int index, Style style, int point) {
        if (value.length() + Character.charCount(point) > 256) return false;
        if (style != last) {
            String resource = null;
            if (!style.getFont().equals(Style.EMPTY.getFont())) {
                if (style.getFont() instanceof FontDescription.Resource f) resource = f.id().toString();
                else if (style.getFont() instanceof FontDescription.AtlasSprite f)
                    resource = f.atlasId() + "|" + f.spriteId();
                else return false;
                if (resource.length() > 256) return false;
            }
            int bits = (style.isBold() ? 1 : 0) | (style.isItalic() ? 2 : 0)
                    | (style.isUnderlined() ? 4 : 0) | (style.isStrikethrough() ? 8 : 0)
                    | (style.isObfuscated() ? 16 : 0);
            int color = style.getColor() == null ? -1 : style.getColor().getValue() & 0xffffff;
            Integer shade = style.getShadowColor();
            if (bits != flags || color != rgb || !Objects.equals(shadow, shade) || !Objects.equals(font, resource)) {
                runs.add(new Run(value.length(), bits, color, shade, resource));
                font = resource;
                flags = bits;
                rgb = color;
                shadow = shade;
            }
            last = style;
        }
        value.appendCodePoint(point);
        return true;
    }

    static FormattedCharSequence replay(String text, List<Run> runs) {
        if (runs.isEmpty()) return FormattedCharSequence.forward(text, Style.EMPTY);
        var parts = new ArrayList<FormattedCharSequence>();
        int start = 0;
        Style style = Style.EMPTY;
        for (var run : runs) {
            if (run.start() > start) parts.add(FormattedCharSequence.forward(text.substring(start, run.start()), style));
            start = run.start();
            int bits = run.flags();
            style = Style.EMPTY;
            if (run.font() != null) {
                int separator = run.font().indexOf('|');
                style = style.withFont(separator < 0
                        ? new FontDescription.Resource(Identifier.parse(run.font()))
                        : new FontDescription.AtlasSprite(Identifier.parse(run.font().substring(0, separator)),
                                Identifier.parse(run.font().substring(separator + 1))));
            }
            if (run.rgb() >= 0) style = style.withColor(run.rgb());
            if (run.shadow() != null) style = style.withShadowColor(run.shadow());
            if ((bits & 1) != 0) style = style.withBold(true);
            if ((bits & 2) != 0) style = style.withItalic(true);
            if ((bits & 4) != 0) style = style.withUnderlined(true);
            if ((bits & 8) != 0) style = style.withStrikethrough(true);
            if ((bits & 16) != 0) style = style.withObfuscated(true);
        }
        parts.add(FormattedCharSequence.forward(text.substring(start), style));
        return FormattedCharSequence.composite(parts);
    }
}
