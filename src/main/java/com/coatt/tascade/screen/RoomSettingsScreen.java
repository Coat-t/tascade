package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.hud.RunLabels;
import com.coatt.tascade.modifier.RunModifier;
import com.coatt.tascade.modifier.RunModifiers;
import com.coatt.tascade.network.RoomState;
import com.coatt.tascade.network.TascadeClient;
import com.coatt.tascade.world.WorldSeeds;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.AbstractButtonWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.function.LongFunction;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

@Environment(EnvType.CLIENT)
public class RoomSettingsScreen extends TascadeScreen {
    private static final int LEFT = 14;
    private static final int TITLE_Y = 32;
    private static final int LIST_TOP = 48;
    private static final int PANEL_PADDING = 6;
    private static final int SECTION_HEIGHT = 14;
    private static final int SECTION_GAP = 6;
    private static final int COLUMN_GAP = 12;
    private static final int MIN_TWO_COLUMNS_WIDTH = 270;
    private static final int MAX_COLUMN_WIDTH = 340;
    private static final int FIELD_HEIGHT = 13;
    private static final int TEXT_WIDTH = 140;
    private static final int NUMBER_WIDTH = 40;
    private static final int MAX_PLAYERS = 32;
    private static final int BUTTON_WIDTH = 80;

    private static final List<String> SEED_MODES = Arrays.asList(
            RoomState.SEED_RANDOM, RoomState.SEED_TYPE, RoomState.SEED_CUSTOM, RoomState.SEED_ID);
    private static final List<String> GOALS = Arrays.asList(
            RoomState.GOAL_COMPLETIONS, RoomState.GOAL_TIME, RoomState.GOAL_FIRST_PLUS);
    private static final List<String> VOTES = Arrays.asList(
            RoomState.VOTE_OFF, RoomState.VOTE_MAJORITY, RoomState.VOTE_UNANIMOUS);
    private static final String[] VOTE_LABELS = {"Off", "Majority", "Unanimous"};

    private final Screen parent;
    private final boolean editable;
    private final RoomState.Settings settings;

    private String maxPlayersText;
    private String nameText;
    private String seedCustomText;
    private SettingRow.Slider finishersSlider;
    private String seedIdText;
    private String goalCountText;
    private String goalMinutesText;
    private String goalSecondsText;
    private String windowText;

    private final List<Row> rows = new ArrayList<>();
    private int columns;
    // sections before this row go in the left column
    private int rightColumnStart;
    private int columnWidth;
    private int columnsLeft;
    private int listBottom;
    private int listHeight;
    private int scroll = 0;
    private boolean discardArmed = false;
    private String error = null;

    private static final class Row {
        final String label;
        // null for a section heading
        final AbstractButtonWidget control;
        // the range, next to a text field
        final String note;
        int x;
        int y;

        Row(String label, AbstractButtonWidget control, String note) {
            this.label = label;
            this.control = control;
            this.note = note;
        }
    }

    public RoomSettingsScreen(Screen parent, boolean editable) {
        super(new LiteralText(editable ? "Room Settings" : "Room Rules"));
        this.parent = parent;
        this.editable = editable;
        RoomState.Room room = RoomState.room();
        this.settings = room != null ? room.settings.copy() : new RoomState.Settings();
        maxPlayersText = String.valueOf(settings.maxPlayers);
        nameText = settings.name;
        seedCustomText = settings.seedCustom != null ? settings.seedCustom : "";
        seedIdText = settings.seedId != null ? String.valueOf(settings.seedId) : "";
        goalCountText = String.valueOf(settings.goalCount);
        goalMinutesText = String.valueOf(settings.goalMinutes);
        goalSecondsText = String.valueOf(settings.goalSeconds);
        windowText = String.valueOf(settings.voteSeedWindowSec);
    }

    @Override
    protected void init() {
        this.client.keyboard.enableRepeatEvents(true);
        rows.clear();
        finishersSlider = null;
        section("Room");
        text("Room name", nameText, RoomState.NAME_MAX, text -> nameText = text);
        // the server refuses fewer than the players already in the room
        RoomState.Room current = RoomState.room();
        int fewestPlayers = Math.max(1, current != null ? current.members.size() : 1);
        slider("Max players", fewestPlayers, MAX_PLAYERS, () -> parseOr(maxPlayersText, settings.maxPlayers),
                count -> {
                    maxPlayersText = String.valueOf(count);
                    if (finishersSlider != null) limitFinishers((int) count);
                }, count -> count + (count == 1 ? " player" : " players"));
        toggle("Ready system", () -> settings.readyCheck, on -> settings.readyCheck = on);
        int banned = current != null ? current.banned.size() : 0;
        if (editable && banned > 0) {
            link("Banned players", String.valueOf(banned), () -> this.client.openScreen(new BannedPlayersScreen(this)));
        }

        section("Race");
        choice("Finish goal", GOALS, new String[] {"Finishers", "Time limit", "First + time"},
                () -> settings.goalType, goal -> settings.goalType = goal);
        switch (settings.goalType) {
            case RoomState.GOAL_TIME:
                number("Minutes", goalMinutesText, 3, text -> goalMinutesText = text, "1-180");
                break;
            case RoomState.GOAL_FIRST_PLUS:
                number("Extra time (seconds)", goalSecondsText, 4, text -> goalSecondsText = text, "10-3600");
                break;
            default:
                int maxPlayers = parseOr(maxPlayersText, settings.maxPlayers);
                finishersSlider = slider("Finishers", 1, maxPlayers, () -> parseOr(goalCountText, settings.goalCount),
                        count -> goalCountText = String.valueOf(count),
                        count -> count == 1 ? "First to finish" : count + " finishers");
                limitFinishers(maxPlayers);
                break;
        }
        toggle("Cheats", () -> settings.cheats, on -> settings.cheats = on);
        List<String> modifierRules = RoomLobbyScreen.modifierRules(settings);
        link("Modifier rules", modifierRules.isEmpty() ? "All allowed" : String.join("; ", modifierRules),
                () -> this.client.openScreen(new RoomModifierRulesScreen(this, settings, editable)));

        rightColumnStart = rows.size();
        section("Seed");
        choice("Seed", SEED_MODES, new String[] {"Random", "Type", "Custom", "ID"}, () -> settings.seedMode, mode -> {
            settings.seedMode = mode;
            if (RoomState.SEED_TYPE.equals(mode) && settings.seedType == null) settings.seedType = RoomState.SEED_TYPES.get(0);
        });
        switch (settings.seedMode) {
            case RoomState.SEED_TYPE:
                String[] types = RoomState.SEED_TYPES.stream().map(RunLabels::seedType).toArray(String[]::new);
                choice("Seed type", RoomState.SEED_TYPES, types, () -> settings.seedType, type -> settings.seedType = type);
                break;
            case RoomState.SEED_CUSTOM:
                text("Custom seed", seedCustomText, 32, text -> seedCustomText = text);
                break;
            case RoomState.SEED_ID:
                number("Seed id", seedIdText, 9, text -> seedIdText = text, null);
                break;
            default:
                break;
        }
        difficultySlider();

        section("Votes");
        choice("Seed vote", VOTES, VOTE_LABELS, () -> settings.voteSeed, vote -> settings.voteSeed = vote);
        if (!RoomState.VOTE_OFF.equals(settings.voteSeed)) {
            number("Seed vote window (seconds)", windowText, 4, text -> windowText = text, "0 = any");
        }
        choice("End-race vote", VOTES, VOTE_LABELS, () -> settings.voteEnd, vote -> settings.voteEnd = vote);

        layout();

        int y = this.height - 20 - 10;
        this.addButton(new FlatButton(this.width / 2 - BUTTON_WIDTH / 2, y, BUTTON_WIDTH, 20,
                new LiteralText("Close"), buttonWidget -> onClose(), this::closeTooltip));
    }

    // rows

    private void toggle(String label, BooleanSupplier value, Consumer<Boolean> onChange) {
        row(new SettingRow.Toggle(new LiteralText(label), value, on -> {
            onChange.accept(on);
            error = null;
        }));
    }

    // other rows can depend on the pick
    private void choice(String label, List<String> values, String[] labels, Supplier<String> value, Consumer<String> onPick) {
        row(new SettingRow.Choice(new LiteralText(label), labels, () -> Math.max(0, values.indexOf(value.get())), picked -> {
            onPick.accept(values.get(picked));
            error = null;
            this.init(this.client, this.width, this.height);
        }));
    }

    private SettingRow.Slider slider(String label, int min, int max, LongSupplier value, LongConsumer onChange,
                                     LongFunction<String> format) {
        SettingRow.Slider slider = new SettingRow.Slider(new LiteralText(label), min, max, value, count -> {
            onChange.accept(count);
            error = null;
        }, format);
        row(slider);
        slider.active = editable && max > min;
        return slider;
    }

    private void limitFinishers(int maxPlayers) {
        finishersSlider.max = maxPlayers;
        finishersSlider.active = editable && maxPlayers > 1;
        int count = parseOr(goalCountText, settings.goalCount);
        goalCountText = String.valueOf(Math.max(1, Math.min(maxPlayers, count)));
    }

    private void link(String label, String value, Runnable open) {
        SettingRow.Link link = new SettingRow.Link(new LiteralText(label), value, open);
        row(link);
        link.active = true;
    }

    private void row(SettingRow row) {
        row.active = editable;
        rows.add(new Row(null, this.addButton(row), null));
    }

    private void difficultySlider() {
        // a filtered seed picked by id has its own difficulty
        if (RoomState.SEED_ID.equals(settings.seedMode)) return;
        boolean custom = RoomState.SEED_CUSTOM.equals(settings.seedMode);
        // custom seeds without a difficulty get Medium loot
        int unset = custom ? WorldSeeds.MEDIUM : 0;
        slider(custom ? "Loot difficulty" : "Seed difficulty", custom ? 1 : 0, RoomState.DIFFICULTIES.size(),
                () -> settings.difficulty != null ? settings.difficulty : unset,
                level -> settings.difficulty = level == 0 ? null : (Integer) (int) level,
                level -> level == 0 ? "Easy to Hard" : RoomState.DIFFICULTIES.get((int) level - 1));
    }

    private static int parseOr(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void number(String label, String value, int maxLength, Consumer<String> onChange, String note) {
        FlatField field = field(label, value, maxLength, NUMBER_WIDTH, onChange, note);
        field.setTextPredicate(text -> text.matches("\\d*"));
    }

    private void text(String label, String value, int maxLength, Consumer<String> onChange) {
        field(label, value, maxLength, TEXT_WIDTH, onChange, null);
    }

    private FlatField field(String label, String value, int maxLength, int width, Consumer<String> onChange, String note) {
        FlatField field = new FlatField(this.textRenderer, 0, 0, width, FIELD_HEIGHT, new LiteralText(label));
        field.setMaxLength(maxLength);
        field.setText(value);
        field.setCursorToStart();
        field.setChangedListener(text -> {
            onChange.accept(text);
            error = null;
        });
        rows.add(new Row(label, field, note));
        if (editable) this.children.add(field);
        return field;
    }

    private void section(String label) {
        rows.add(new Row(label, null, null));
    }

    private void layout() {
        int available = this.width - 2 * (LEFT + PANEL_PADDING);
        int twoColumns = (available - COLUMN_GAP) / 2;
        columns = twoColumns >= MIN_TWO_COLUMNS_WIDTH ? 2 : 1;
        columnWidth = Math.min(MAX_COLUMN_WIDTH, columns == 2 ? twoColumns : available);
        int totalWidth = columns * columnWidth + (columns - 1) * COLUMN_GAP;
        columnsLeft = (this.width - totalWidth) / 2;
        listBottom = this.height - 20 - 10 - PANEL_PADDING - 14;
        placeRows();
        int clamped = Math.max(0, Math.min(scroll, maxScroll()));
        if (clamped == scroll) return;
        scroll = clamped;
        placeRows();
    }

    private int maxScroll() {
        return Math.max(0, listHeight - (listBottom - LIST_TOP));
    }

    private void placeRows() {
        int column = 0;
        int y = 0;
        listHeight = 0;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (columns == 2 && i == rightColumnStart) {
                column = 1;
                y = 0;
            }
            if (row.control == null && y > 0) y += SECTION_GAP;
            row.x = columnsLeft + column * (columnWidth + COLUMN_GAP);
            row.y = LIST_TOP + y - scroll;
            y += row.control == null ? SECTION_HEIGHT : SettingRow.HEIGHT;
            listHeight = Math.max(listHeight, y);
            if (row.control == null) continue;
            AbstractButtonWidget control = row.control;
            boolean inView = inView(row);
            if (control instanceof FlatField) {
                control.x = row.x + columnWidth - 4 - control.getWidth();
                control.y = row.y + (SettingRow.HEIGHT - FIELD_HEIGHT) / 2;
                ((FlatField) control).setVisible(inView);
            } else {
                control.x = row.x;
                control.y = row.y;
                control.setWidth(columnWidth);
                control.visible = inView;
            }
        }
    }

    private boolean inView(Row row) {
        return row.y >= LIST_TOP && row.y + (row.control == null ? 8 : SettingRow.HEIGHT) <= listBottom;
    }

    // saving

    @Override
    public void tick() {
        super.tick();
        if (!RoomState.inRoom()) {
            leave();
            return;
        }
        for (Row row : rows) {
            if (row.control instanceof TextFieldWidget) ((TextFieldWidget) row.control).tick();
        }
    }

    private void closeTooltip(ButtonWidget button, MatrixStack matrices, int mouseX, int mouseY) {
        if (!editable) return;
        this.renderTooltip(matrices, new LiteralText(canSaveNow()
                ? "Saves your changes"
                : "The rules can only change in the lobby, between races"), mouseX, mouseY);
    }

    private static boolean canSaveNow() {
        RoomState.Room room = RoomState.room();
        return room != null && RoomState.PHASE_LOBBY.equals(room.phase);
    }

    private void close() {
        if (!editable) {
            leave();
            return;
        }
        if (!validate()) return;
        RoomState.Room room = RoomState.room();
        if (room == null || !changedFrom(room.settings)) {
            leave();
            return;
        }
        if (!canSaveNow()) {
            if (discardArmed) {
                leave();
                return;
            }
            discardArmed = true;
            error = "The rules can't change during a race. Close again to discard your changes.";
            return;
        }
        TascadeClient.getInstance().updateRoomSettings(settings);
        leave();
    }

    private boolean changedFrom(RoomState.Settings current) {
        List<String> ids = new ArrayList<>();
        for (RunModifier.Type type : RunModifier.Type.values()) {
            for (RunModifier modifier : RunModifiers.ofType(type)) ids.add(modifier.id);
        }
        return !settings.toJson(ids).similar(current.toJson(ids));
    }

    private void leave() {
        if (this.client != null) this.client.openScreen(parent);
    }

    private boolean validate() {
        RoomState.Room room = RoomState.room();
        int members = room != null ? room.members.size() : 1;
        String name = nameText.trim().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > RoomState.NAME_MAX || name.indexOf('\u00a7') >= 0) {
            error = "Give the room a name (up to " + RoomState.NAME_MAX + " characters, no formatting codes).";
            return false;
        }
        Integer maxPlayers = parse(maxPlayersText);
        if (maxPlayers == null || maxPlayers < 1 || maxPlayers > 32) {
            error = "Max players must be from 1 to 32.";
            return false;
        }
        if (maxPlayers < members) {
            error = "Max players can't be below the " + members + " players in the room.";
            return false;
        }
        String custom = seedCustomText.trim();
        Integer seedId = parse(seedIdText);
        switch (settings.seedMode) {
            case RoomState.SEED_TYPE:
                if (settings.seedType == null) {
                    error = "Pick a seed type.";
                    return false;
                }
                break;
            case RoomState.SEED_CUSTOM:
                if (custom.isEmpty() || custom.length() > 32) {
                    error = "Enter a seed (up to 32 characters).";
                    return false;
                }
                break;
            case RoomState.SEED_ID:
                if (seedId == null) {
                    error = "Enter the filtered seed's id.";
                    return false;
                }
                break;
            default:
                break;
        }
        Integer goal;
        switch (settings.goalType) {
            case RoomState.GOAL_TIME:
                goal = parse(goalMinutesText);
                if (goal == null || goal < 1 || goal > 180) {
                    error = "The time limit must be from 1 to 180 minutes.";
                    return false;
                }
                settings.goalMinutes = goal;
                break;
            case RoomState.GOAL_FIRST_PLUS:
                goal = parse(goalSecondsText);
                if (goal == null || goal < 10 || goal > 3600) {
                    error = "The extra time must be from 10 to 3600 seconds.";
                    return false;
                }
                settings.goalSeconds = goal;
                break;
            default:
                goal = parse(goalCountText);
                if (goal == null || goal < 1 || goal > maxPlayers) {
                    error = "Finishers must be from 1 to the room's " + maxPlayers + " max players.";
                    return false;
                }
                settings.goalCount = goal;
                break;
        }
        Integer window = parse(windowText);
        if (window == null || window < 0 || window > 3600) {
            error = "The seed vote window must be from 0 to 3600 seconds.";
            return false;
        }
        settings.name = name;
        settings.maxPlayers = maxPlayers;
        settings.voteSeedWindowSec = window;
        if (!custom.isEmpty()) settings.seedCustom = custom;
        if (seedId != null) settings.seedId = seedId;
        return true;
    }

    private static Integer parse(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // screen

    @Override
    public void removed() {
        this.client.keyboard.enableRepeatEvents(false);
    }

    // Esc does what Close does: it saves
    @Override
    public void onClose() {
        close();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (maxScroll() > 0 && mouseY >= LIST_TOP && mouseY < listBottom) {
            scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.round(amount * SettingRow.HEIGHT)));
            placeRows();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.renderBackground(matrices);
        renderTopBar(matrices);
        drawCenteredText(matrices, this.textRenderer, this.title, this.width / 2, TITLE_Y, Colors.ACCENT);

        int left = columnsLeft - PANEL_PADDING;
        panel(matrices, left, LIST_TOP - PANEL_PADDING, this.width - left, Math.min(listBottom, LIST_TOP + listHeight) + PANEL_PADDING, 1f);
        for (Row row : rows) {
            if (row.label == null || !inView(row)) continue;
            if (row.control == null) {
                this.textRenderer.drawWithShadow(matrices, row.label, row.x + 4, row.y + 2, Colors.ACCENT);
                continue;
            }
            int textY = row.y + 5;
            this.textRenderer.drawWithShadow(matrices, row.label, row.x + 4, textY, editable ? Colors.TEXT : Colors.MUTED);
            int right = row.x + columnWidth - 4;
            if (editable) {
                row.control.render(matrices, mouseX, mouseY, delta);
                right = row.control.x - 6;
            } else {
                String value = ((FlatField) row.control).getText();
                right -= this.textRenderer.getWidth(value);
                this.textRenderer.drawWithShadow(matrices, value, right, textY, Colors.TEXT);
            }
            if (editable && row.note != null) {
                this.textRenderer.drawWithShadow(matrices, row.note, right - this.textRenderer.getWidth(row.note), textY, Colors.MUTED);
            }
        }
        int maxScroll = maxScroll();
        if (maxScroll > 0) {
            int barX = this.width - columnsLeft + PANEL_PADDING + 3;
            int track = listBottom - LIST_TOP;
            int thumb = Math.max(8, track * track / (track + maxScroll));
            int thumbTop = LIST_TOP + (track - thumb) * scroll / maxScroll;
            fill(matrices, barX, LIST_TOP, barX + 2, listBottom, Colors.SCROLL_TRACK);
            fill(matrices, barX, thumbTop, barX + 2, thumbTop + thumb, Colors.SCROLL_THUMB);
        }

        if (error != null) {
            drawCenteredString(matrices, this.textRenderer, error, this.width / 2, listBottom + PANEL_PADDING + 3, Colors.BAD);
        } else if (!editable) {
            drawCenteredString(matrices, this.textRenderer, "Only the host and co-hosts can change these.",
                    this.width / 2, listBottom + PANEL_PADDING + 3, Colors.MUTED);
        }
        super.render(matrices, mouseX, mouseY, delta);
    }

    @Environment(EnvType.CLIENT)
    static final class BannedPlayersScreen extends TascadeScreen {
        private static final int ROW = 24;
        private static final int FACE_SIZE = 8;
        private static final int UNBAN_WIDTH = 60;
        private static final int LIST_WIDTH = 240;

        private final Screen parent;
        private List<RoomState.Banned> shown = new ArrayList<>();
        private int first = 0;
        private int listLeft;
        private int listWidth;

        BannedPlayersScreen(Screen parent) {
            super(new LiteralText("Banned Players"));
            this.parent = parent;
        }

        @Override
        protected void init() {
            RoomState.Room room = RoomState.room();
            shown = room != null ? room.banned : new ArrayList<>();
            listWidth = Math.min(LIST_WIDTH, this.width - 2 * LEFT);
            listLeft = (this.width - listWidth) / 2;
            int fits = fits();
            first = Math.max(0, Math.min(first, shown.size() - fits));
            for (int i = first; i < shown.size() && i < first + fits; i++) {
                String uuid = shown.get(i).uuid;
                int y = LIST_TOP + (i - first) * ROW;
                this.addButton(new FlatButton(listLeft + listWidth - UNBAN_WIDTH, y, UNBAN_WIDTH, 20,
                        new LiteralText("Unban"), buttonWidget -> {
                            TascadeClient.getInstance().unbanFromRoom(uuid);
                            buttonWidget.active = false;
                        }));
            }
            this.addButton(new FlatButton(this.width / 2 - BUTTON_WIDTH / 2, this.height - 20 - 10, BUTTON_WIDTH, 20,
                    new LiteralText("Back"), buttonWidget -> onClose()));
        }

        private int fits() {
            return Math.max(1, (this.height - 20 - 10 - 8 - LIST_TOP) / ROW);
        }

        @Override
        public void tick() {
            super.tick();
            RoomState.Room room = RoomState.room();
            if (room == null || !room.amPrivileged()) {
                onClose();
                return;
            }
            if (room.banned != shown) this.init(this.client, this.width, this.height);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
            if (shown.size() > fits()) {
                first -= (int) Math.round(amount);
                this.init(this.client, this.width, this.height);
                return true;
            }
            return super.mouseScrolled(mouseX, mouseY, amount);
        }

        @Override
        public void onClose() {
            if (this.client != null) this.client.openScreen(parent);
        }

        @Override
        public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
            this.renderBackground(matrices);
            renderTopBar(matrices);
            drawCenteredText(matrices, this.textRenderer, this.title, this.width / 2, TITLE_Y, Colors.ACCENT);
            int shownRows = Math.max(1, Math.min(fits(), shown.size()));
            panel(matrices, listLeft - PANEL_PADDING, LIST_TOP - PANEL_PADDING, listLeft + listWidth + PANEL_PADDING,
                    LIST_TOP + shownRows * ROW - 4 + PANEL_PADDING, 1f);
            if (shown.isEmpty()) {
                drawCenteredString(matrices, this.textRenderer, "Nobody is banned.", this.width / 2, LIST_TOP + 6,
                        Colors.MUTED);
            }
            int fits = fits();
            for (int i = first; i < shown.size() && i < first + fits; i++) {
                RoomState.Banned banned = shown.get(i);
                int y = LIST_TOP + (i - first) * ROW;
                PlayerHeads.draw(matrices, banned.uuid, listLeft, y + 6, FACE_SIZE);
                int nameWidth = listWidth - UNBAN_WIDTH - FACE_SIZE - 12;
                String name = this.textRenderer.getWidth(banned.username) <= nameWidth ? banned.username
                        : this.textRenderer.trimToWidth(banned.username, nameWidth - this.textRenderer.getWidth("...")) + "...";
                this.textRenderer.drawWithShadow(matrices, name, listLeft + FACE_SIZE + 4, y + 6, Colors.TEXT);
            }
            if (shown.size() > first + fits) {
                drawCenteredString(matrices, this.textRenderer, "+" + (shown.size() - first - fits) + " more (scroll)",
                        this.width / 2, LIST_TOP + fits * ROW, Colors.MUTED);
            }
            super.render(matrices, mouseX, mouseY, delta);
        }
    }
}
