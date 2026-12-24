package com.coatt.tascade;

import net.minecraft.text.LiteralText;
import net.minecraft.text.MutableText;
import net.minecraft.text.TextColor;

// every color the mod draws with. color carries meaning: anything that isn't an action, a result or you is white or grey
public final class Colors {
    public static final int TEXT = 0xFFFFFF;
    public static final int MUTED = 0x99A0A0;
    // titles, headings, your name
    public static final int ACCENT = 0x87CEBE;
    // won, faster, ready, easier
    public static final int GOOD = ACCENT;
    // lost, slower, errors, deadlines, harder
    public static final int BAD = 0xE57573;
    // first place, the host, notices
    public static final int HIGHLIGHT = 0xE1B66C;
    // text on top of a filled GOOD, BAD or HIGHLIGHT, without a shadow
    public static final int ON_COLOR = 0x091714;

    // with alpha. PANEL keeps text readable over the brightest spots of the backgrounds
    public static final int PANEL = 0xB40C0F0F;
    public static final int HUD_PANEL = 0x90000000;
    public static final int HOVER = 0x30FFFFFF;
    public static final int LINE = 0x20FFFFFF;
    // what buttons, text fields and unpicked values are filled with
    public static final int CONTROL = 0xFF3A4141;
    public static final int SCROLL_TRACK = 0x30FFFFFF;
    public static final int SCROLL_THUMB = 0x80FFFFFF;
    public static final int SCROLL_THUMB_ACTIVE = 0xC0FFFFFF;

    public static final int OVERWORLD = 0x5FA84A;
    public static final int NETHER = 0xF26464;
    public static final int END = 0xEBECC8;

    private Colors() {}

    public static MutableText text(String text, int rgb) {
        return color(new LiteralText(text), rgb);
    }

    public static MutableText color(MutableText text, int rgb) {
        return text.styled(style -> style.withColor(TextColor.fromRgb(rgb)));
    }

    public static int opaque(int rgb) {
        return 0xFF000000 | rgb;
    }

    // alpha 0-255 on top of a plain color
    public static int alpha(int rgb, int alpha) {
        return alpha << 24 | (rgb & 0xFFFFFF);
    }

    // scales a color's own alpha, for fading a panel in
    public static int fade(int argb, float alpha) {
        return Math.round((argb >>> 24) * alpha) << 24 | (argb & 0xFFFFFF);
    }
}
