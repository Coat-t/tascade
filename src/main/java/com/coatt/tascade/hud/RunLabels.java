package com.coatt.tascade.hud;

import net.minecraft.text.LiteralText;
import net.minecraft.text.MutableText;
import net.minecraft.text.TranslatableText;
import net.minecraft.util.Language;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

public final class RunLabels {
    private RunLabels() {}

    public static String versus(boolean mixed) {
        return mixed ? "Mixed" : "Ranked";
    }

    // the backend's name for a mode
    public static String mode(String mode) {
        return "solo".equals(mode) ? "Solo" : versus("mixed".equals(mode));
    }

    public static String seedType(String seedType) {
        return titleCase(seedType);
    }

    public static String bastion(String bastionType) {
        return titleCase(bastionName(bastionType)) + " Bastion";
    }

    // what players call it, the game has its own names for some
    public static String bastionName(String bastionType) {
        String type = bastionType.toLowerCase(Locale.ROOT);
        switch (type) {
            case "units":
                return "housing";
            case "hoglin_stable":
            case "hoglin_stables":
            case "stable":
                return "stables";
            default:
                return type;
        }
    }

    public static MutableText split(String name) {
        String key = "tascade.split." + name;
        return Language.getInstance().hasTranslation(key)
                ? new TranslatableText(key)
                : new LiteralText(titleCase(name));
    }

    public static String pp(double pp) {
        return Math.round(pp) + "pp";
    }

    public static String time(long ms) {
        long total = Math.max(0, ms);
        long hours = total / 3_600_000;
        long minutes = total / 60_000 % 60;
        long seconds = total / 1000 % 60;
        long millis = total % 1000;
        return hours > 0
                ? String.format("%d:%02d:%02d.%03d", hours, minutes, seconds, millis)
                : String.format("%02d:%02d.%03d", minutes, seconds, millis);
    }

    // to the second: "14:42", "1:02:04"
    public static String clock(long ms) {
        String time = time(ms);
        return time.substring(0, time.length() - 4);
    }

    // signed, to a tenth: "-13.7", "+1:02.4"
    public static String gap(long ms) {
        return (ms <= -50 ? "-" : ms >= 50 ? "+" : "") + tenths(Math.abs(ms));
    }

    public static String tenths(long ms) {
        long tenths = (ms + 50) / 100;
        long minutes = tenths / 600;
        return minutes > 0
                ? String.format("%d:%02d.%d", minutes, tenths / 10 % 60, tenths % 10)
                : String.format("%d.%d", tenths / 10, tenths % 10);
    }

    public static String ago(String timestamp) {
        ZonedDateTime then;
        try {
            then = OffsetDateTime.parse(timestamp).atZoneSameInstant(ZoneId.systemDefault());
        } catch (DateTimeParseException | NullPointerException e) {
            return "";
        }
        ZonedDateTime now = ZonedDateTime.now();
        long seconds = Math.max(0, now.toEpochSecond() - then.toEpochSecond());
        if (seconds < 60) return "just now";
        if (seconds < 3600) return seconds / 60 + "m ago";
        if (seconds < 86_400) return seconds / 3600 + "h ago";
        if (seconds < 7 * 86_400) return seconds / 86_400 + "d ago";
        String pattern = then.getYear() == now.getYear() ? "MMM d" : "MMM d, yyyy";
        return then.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH));
    }

    private static String titleCase(String snakeCase) {
        StringBuilder out = new StringBuilder();
        for (String word : snakeCase.split("_")) {
            if (word.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }
}
