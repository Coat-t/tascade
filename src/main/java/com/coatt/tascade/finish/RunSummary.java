package com.coatt.tascade.finish;

import com.coatt.tascade.Colors;
import com.coatt.tascade.hud.RunLabels;
import net.minecraft.text.LiteralText;
import net.minecraft.text.MutableText;

import java.util.Collections;
import java.util.Map;

public final class RunSummary {
    public enum Outcome { COMPLETED, VICTORY, DEFEAT, DRAW, ENDED }

    public final Outcome outcome;
    public final boolean ranked;
    public final boolean forfeit;
    public volatile long timeMs;
    public final String timeHolder;
    public final String playerName;
    public final String opponentName;
    public final String seedType;
    public final String bastionType;
    public final Map<String, Long> playerSplits;
    public final Map<String, Long> opponentSplits;
    public final boolean unrated;

    public volatile boolean provisional;

    public volatile boolean room;
    public volatile int place;

    public volatile boolean ratingKnown;
    public volatile int eloDelta;
    public volatile Integer newElo;
    public volatile double ppAwarded = Double.NaN;
    public volatile double newTotalPP = Double.NaN;

    RunSummary(Outcome outcome, boolean ranked, boolean forfeit, long timeMs, String timeHolder,
               String playerName, String opponentName, String seedType, String bastionType,
               Map<String, Long> playerSplits, Map<String, Long> opponentSplits, boolean unrated) {
        this.outcome = outcome;
        this.ranked = ranked;
        this.forfeit = forfeit;
        this.timeMs = timeMs;
        this.timeHolder = timeHolder;
        this.playerName = playerName;
        this.opponentName = opponentName;
        this.seedType = seedType;
        this.bastionType = bastionType;
        this.playerSplits = Collections.unmodifiableMap(playerSplits);
        this.opponentSplits = Collections.unmodifiableMap(opponentSplits);
        this.unrated = unrated;
    }

    public MutableText title() {
        if (room) {
            switch (outcome) {
                case COMPLETED:
                    if (place <= 0) return Colors.text("Finished!", Colors.GOOD);
                    return Colors.text(ordinal(place) + " place", place == 1 ? Colors.HIGHLIGHT : Colors.GOOD);
                case DEFEAT: return Colors.text("Gave Up", Colors.BAD);
                default: return Colors.text("Race Over", Colors.TEXT);
            }
        }
        switch (outcome) {
            case VICTORY: return Colors.text("Victory", Colors.GOOD);
            case DEFEAT: return Colors.text("Defeat", Colors.BAD);
            case DRAW: return Colors.text("Match Drawn", Colors.TEXT);
            case COMPLETED: return Colors.text("Completed", Colors.GOOD);
            default: return Colors.text("Match Ended", Colors.TEXT);
        }
    }

    public MutableText subtitle() {
        String time = RunLabels.time(timeMs);
        return new LiteralText(timeHolder != null ? timeHolder + " (" + time + ")" : time);
    }

    public static String ordinal(int n) {
        int lastTwo = n % 100;
        if (lastTwo >= 11 && lastTwo <= 13) return n + "th";
        switch (n % 10) {
            case 1: return n + "st";
            case 2: return n + "nd";
            case 3: return n + "rd";
            default: return n + "th";
        }
    }

    public String reason() {
        if (room) {
            switch (outcome) {
                case COMPLETED: return "You finished the run.";
                case DEFEAT: return "You gave up the race.";
                default: return "The race ended before you finished.";
            }
        }
        String opponent = opponentName != null ? opponentName : "Your opponent";
        switch (outcome) {
            case VICTORY: return forfeit ? opponent + " forfeited." : "You finished first.";
            case DEFEAT: return forfeit ? "You forfeited." : opponent + " finished first.";
            case DRAW: return "Both players agreed to a draw.";
            case COMPLETED: return "Run complete.";
            default: return "The match ended without a result.";
        }
    }
}
