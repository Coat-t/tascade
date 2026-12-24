package com.coatt.tascade.chat;

import com.coatt.tascade.Colors;
import com.coatt.tascade.hud.HudScale;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.screen.DownloadingTerrainScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.options.ControlsOptionsScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.util.Rect2i;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.StringRenderable;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

@Environment(EnvType.CLIENT)
public final class MatchChatOverlay {
    private static final int FLOATING_X = 2;
    // clears the row of buttons most screens end with
    private static final int FLOATING_BOTTOM = 32;
    private static final int PADDING = 2;
    private static final int GAP = 2;
    private static final int LINE_HEIGHT = 9;
    private static final int INPUT_HEIGHT = 12;
    private static final int MIN_DOCKED_WIDTH = 100;
    private static final int SCROLL_LINES = 3;
    private static final int MAX_LENGTH = 256;
    private static final double MIN_SCALE = 0.25;

    private enum Surface { NONE, VANILLA, DOCKED, FLOATING }

    private static TextFieldWidget input;
    private static boolean focused = false;
    // applied next frame, once the key's own char has gone by
    private static boolean focusRequested = false;
    private static float originX = 0;
    private static float originY = 0;
    private static float drawnScale = 1f;
    private static Surface shown = Surface.NONE;
    private static int panelWidth = 0;
    private static int panelHeight = 0;
    private static int scroll = 0;
    // text field cursor blinks on ticks, which stop during worldgen, so it's ticked by the clock
    private static long lastCursorTickMs = 0;

    private static List<WrappedLine> wrapped = new ArrayList<>();
    private static int wrappedRevision = -1;
    private static int wrappedWidth = -1;

    private static final class WrappedLine {
        final StringRenderable text;
        final long addedAtMs;

        WrappedLine(StringRenderable text, long addedAtMs) {
            this.text = text;
            this.addedAtMs = addedAtMs;
        }
    }

    private MatchChatOverlay() {}

    // looks like the vanilla chat and follows its settings. docked lines stay, floating ones fade out
    public static void render(MinecraftClient client) {
        Surface surface = surface(client);
        if (surface == Surface.NONE || surface == Surface.VANILLA) {
            hide();
            return;
        }
        shown = surface;
        boolean docked = surface == Surface.DOCKED;
        Rect2i area = docked ? ((MatchChatDock) client.currentScreen).matchChatArea() : floatingArea(client);

        boolean canType = MatchChat.isOpen();
        if (!canType) focused = false;
        else if (focusRequested) focused = true;
        focusRequested = false;

        TextRenderer textRenderer = client.textRenderer;
        GameOptions options = client.options;
        float scale = scale(client);
        int width = (int) (area.getWidth() / scale);
        int chatHeight = ChatHud.getHeight(focused ? options.chatHeightFocused : options.chatHeightUnfocused);
        int fits = (int) (area.getHeight() / scale) - GAP - INPUT_HEIGHT;
        int maxLines = Math.max(1, Math.min(chatHeight, fits) / LINE_HEIGHT);

        List<WrappedLine> lines = wrap(textRenderer, width - PADDING * 2);
        int count = Math.min(maxLines, lines.size());
        scroll = Math.max(0, Math.min(scroll, lines.size() - count));
        int height = count * LINE_HEIGHT + GAP + INPUT_HEIGHT;
        int inputTop = height - INPUT_HEIGHT;

        originX = HudScale.snapToScreenPixel(client, area.getX());
        originY = HudScale.snapToScreenPixel(client, area.getY() + area.getHeight() - height * scale);
        drawnScale = scale;
        panelWidth = width;
        panelHeight = height;

        // GL matrix: the text field draws its selection straight to the buffer, ignoring MatrixStack
        RenderSystem.pushMatrix();
        RenderSystem.translatef(originX, originY, 0f);
        RenderSystem.scalef(scale, scale, 1f);
        MatrixStack matrices = new MatrixStack();
        RenderSystem.disableDepthTest();

        boolean fades = !docked && !focused;
        double textOpacity = options.chatOpacity * 0.9 + 0.1;
        int first = lines.size() - count - scroll;
        for (int i = 0; i < count; i++) {
            WrappedLine line = lines.get(first + i);
            double opacity = fades ? fade(line.addedAtMs) : 1;
            int textAlpha = (int) (255 * opacity * textOpacity);
            // alpha below 4 renders fully opaque
            if (textAlpha < 4) continue;
            int y = i * LINE_HEIGHT;
            int backgroundAlpha = (int) (255 * opacity * options.textBackgroundOpacity);
            DrawableHelper.fill(matrices, 0, y, width, y + LINE_HEIGHT, Colors.alpha(0, backgroundAlpha));
            RenderSystem.enableBlend();
            textRenderer.drawWithShadow(matrices, line.text, PADDING, y + 1, Colors.alpha(Colors.TEXT, textAlpha));
            RenderSystem.disableBlend();
        }

        if (docked || focused) renderInput(client, matrices, inputTop, width, canType);
        RenderSystem.enableDepthTest();
        RenderSystem.popMatrix();
    }

    private static void renderInput(MinecraftClient client, MatrixStack matrices, int top, int width, boolean canType) {
        TextRenderer textRenderer = client.textRenderer;
        DrawableHelper.fill(matrices, 0, top, width, top + INPUT_HEIGHT, client.options.getTextBackgroundColor(Integer.MIN_VALUE));
        int textY = top + (INPUT_HEIGHT - 8) / 2;
        if (!canType) {
            textRenderer.drawWithShadow(matrices, "Chat closed", PADDING, textY, Colors.MUTED);
            return;
        }
        TextFieldWidget field = input(client);
        field.setSelected(focused);
        long now = System.currentTimeMillis();
        if (focused && now - lastCursorTickMs >= 50) {
            field.tick();
            lastCursorTickMs = now;
        }
        field.x = PADDING;
        field.y = textY;
        field.setWidth(width - PADDING * 2);
        if (focused || !field.getText().isEmpty()) {
            field.render(matrices, (int) localX(mouseX(client)), (int) localY(mouseY(client)), 0f);
        } else if (canFocus(client)) {
            Text key = client.options.keyChat.getBoundKeyLocalizedText();
            textRenderer.drawWithShadow(matrices, new LiteralText("Press ").append(key).append(" to chat"),
                    field.x, textY, Colors.MUTED);
        }
    }

    // the same curve as ChatHud#getMessageOpacityMultiplier
    private static double fade(long addedAtMs) {
        double left = 1 - (System.currentTimeMillis() - addedAtMs) / (double) MatchChat.LINE_SHOWN_MS;
        double opacity = MathHelper.clamp(left * 10, 0, 1);
        return opacity * opacity;
    }

    private static Rect2i floatingArea(MinecraftClient client) {
        int width = Math.min(width(client), client.getWindow().getScaledWidth() - FLOATING_X * 2);
        return new Rect2i(FLOATING_X, 0, width, client.getWindow().getScaledHeight() - FLOATING_BOTTOM);
    }

    private static float scale(MinecraftClient client) {
        return (float) Math.max(MIN_SCALE, client.options.chatScale);
    }

    // the vanilla chat's width
    public static int width(MinecraftClient client) {
        return ChatHud.getWidth(client.options.chatWidth) + PADDING * 2;
    }

    // for a chat that shares the screen with a table
    public static int sideWidth(MinecraftClient client) {
        return Math.min(width(client), client.getWindow().getScaledWidth() * 2 / 5);
    }

    public static boolean hidesVanillaChat(MinecraftClient client) {
        Surface surface = surface(client);
        return surface == Surface.DOCKED || surface == Surface.FLOATING;
    }

    public static boolean onKey(MinecraftClient client, int key, int scancode, int action, int modifiers) {
        if (action == GLFW.GLFW_RELEASE || !isShown() || !MatchChat.isOpen()) return false;
        if (focused) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                focused = false;
                return true;
            }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                submit(client);
                return true;
            }
            // function keys keep working while typing
            if (key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F25) return false;
            input(client).keyPressed(key, scancode, modifiers);
            return true;
        }
        if (action == GLFW.GLFW_PRESS && canFocus(client) && client.options.keyChat.matchesKey(key, scancode)
                && !screenIsTyping(client.currentScreen)) {
            focusRequested = true;
            return true;
        }
        return false;
    }

    public static boolean onChar(MinecraftClient client, int codePoint, int modifiers) {
        if (!focused || !isShown()) return false;
        if (Character.charCount(codePoint) == 1) input(client).charTyped((char) codePoint, modifiers);
        return true;
    }

    public static boolean onMouseClick(MinecraftClient client, double x, double y, int button) {
        if (!takesMouse(client)) return false;
        double localX = localX(x);
        double localY = localY(y);
        boolean overPanel = localX >= 0 && localX < panelWidth && localY >= 0 && localY < panelHeight;
        if (MatchChat.isOpen() && overPanel && localY >= panelHeight - INPUT_HEIGHT) {
            focused = true;
            TextFieldWidget field = input(client);
            field.setSelected(true);
            // the field drops focus on clicks outside it, and the strip is wider than the field
            double fieldX = Math.max(field.x, Math.min(localX, field.x + field.getWidth() - 1));
            field.mouseClicked(fieldX, field.y, button);
            return true;
        }
        if (overPanel) return true;
        focused = false;
        return false;
    }

    public static boolean onMouseScroll(MinecraftClient client, double x, double y, double amount) {
        if (!takesMouse(client)) return false;
        double localX = localX(x);
        double localY = localY(y);
        if (localX < 0 || localX >= panelWidth || localY < 0 || localY >= panelHeight) return false;
        scroll += (int) Math.signum(amount) * SCROLL_LINES;
        return true;
    }

    private static Surface surface(MinecraftClient client) {
        if (!MatchChat.isShowing() || client.getOverlay() != null) return Surface.NONE;
        Screen screen = client.currentScreen;
        if (screen instanceof MatchChatDock) {
            Rect2i area = ((MatchChatDock) screen).matchChatArea();
            float scale = scale(client);
            boolean fits = area != null && area.getWidth() / scale >= MIN_DOCKED_WIDTH
                    && area.getHeight() / scale >= LINE_HEIGHT + GAP + INPUT_HEIGHT;
            return fits ? Surface.DOCKED : Surface.FLOATING;
        }
        if (client.world != null && client.isInSingleplayer() && !(screen instanceof DownloadingTerrainScreen)) {
            return Surface.VANILLA;
        }
        return Surface.FLOATING;
    }

    private static boolean canFocus(MinecraftClient client) {
        return client.currentScreen != null;
    }

    // a floating chat nobody is typing in lets clicks through to the screen under it
    private static boolean takesMouse(MinecraftClient client) {
        return isShown() && canFocus(client) && (shown == Surface.DOCKED || focused);
    }

    private static boolean screenIsTyping(Screen screen) {
        if (screen == null) return false;
        if (screen instanceof ControlsOptionsScreen) return true;
        Element element = screen.getFocused();
        return element instanceof TextFieldWidget && ((TextFieldWidget) element).isFocused();
    }

    private static void submit(MinecraftClient client) {
        TextFieldWidget field = input(client);
        String text = field.getText().trim();
        field.setText("");
        focused = false;
        if (text.isEmpty()) return;
        client.inGameHud.getChatHud().addToMessageHistory(text);
        MatchChat.send(text);
    }

    private static void hide() {
        shown = Surface.NONE;
        focused = false;
        focusRequested = false;
    }

    private static boolean isShown() {
        return shown != Surface.NONE;
    }

    private static double localX(double x) {
        return (x - originX) / drawnScale;
    }

    private static double localY(double y) {
        return (y - originY) / drawnScale;
    }

    private static List<WrappedLine> wrap(TextRenderer textRenderer, int width) {
        if (wrappedRevision != MatchChat.revision() || wrappedWidth != width) {
            List<WrappedLine> lines = new ArrayList<>();
            for (MatchChat.Line line : MatchChat.history()) {
                for (StringRenderable part : textRenderer.wrapLines(line.text, width)) {
                    lines.add(new WrappedLine(part, line.addedAtMs));
                }
            }
            if (wrappedRevision != MatchChat.revision()) scroll = 0;
            wrapped = lines;
            wrappedRevision = MatchChat.revision();
            wrappedWidth = width;
        }
        return wrapped;
    }

    private static TextFieldWidget input(MinecraftClient client) {
        if (input == null) {
            input = new TextFieldWidget(client.textRenderer, 0, 0, 0, LINE_HEIGHT, new LiteralText(""));
            input.setMaxLength(MAX_LENGTH);
            input.setHasBorder(false);
            input.setEditableColor(Colors.TEXT);
        }
        return input;
    }

    private static double mouseX(MinecraftClient client) {
        return client.mouse.getX() * client.getWindow().getScaledWidth() / client.getWindow().getWidth();
    }

    private static double mouseY(MinecraftClient client) {
        return client.mouse.getY() * client.getWindow().getScaledHeight() / client.getWindow().getHeight();
    }
}
