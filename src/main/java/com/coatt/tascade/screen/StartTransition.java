package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.hud.HudScale;
import com.coatt.tascade.network.TascadeClient;
import com.coatt.tascade.replay.gui.Icon;
import com.coatt.tascade.sound.MatchSounds;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.screen.ProgressScreen;
import net.minecraft.client.gui.screen.SaveLevelScreen;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.opengl.GL11;

// slides over everything when a run starts or changes seed, and away again once the world is loading.
// also takes the game from its loading screen to Tascade's menu at launch
@Environment(EnvType.CLIENT)
public final class StartTransition {
    private static final long SLIDE_MS = 550;
    // each row slides for this long, the rest of SLIDE_MS is how far the last one trails the first
    private static final long ROW_MS = 380;
    private static final long MIN_COVER_MS = 800;
    // a window that isn't drawing must not hold the run up
    private static final long COVER_TIMEOUT_MS = 2_000;

    private static final int ROWS = 8;
    private static final int STRIPE = 10;
    // the logo's teals
    private static final int[] STRIPES = {0x2A7365, 0x4A9C8B, Colors.ACCENT};

    private static final String NAME = "Tascade";
    private static final int NAME_SCALE = 2;
    private static final int NAME_HEIGHT = 7;
    private static final Icon[] ICONS = {Icon.RACE_START, Icon.ENTER_NETHER, Icon.ENTER_END};
    private static final float ICON_SCALE = 1.5f;
    private static final int ICON_GAP = 4;
    private static final int GAP = 6;

    private static volatile long startedAtMs = 0;
    private static volatile long coveredAtMs = 0;
    private static long leavingAtMs = 0;
    private static volatile Runnable onCovered = null;

    private StartTransition() {}

    public static void start() {
        start(null);
    }

    public static void start(Runnable whenCovered) {
        onCovered = whenCovered;
        coveredAtMs = 0;
        leavingAtMs = 0;
        startedAtMs = System.currentTimeMillis();
        MatchSounds.transitionIn();
    }

    public static boolean playing() {
        return startedAtMs > 0;
    }

    public static boolean slidingIn() {
        return startedAtMs > 0 && coveredAtMs == 0 && System.currentTimeMillis() - startedAtMs < COVER_TIMEOUT_MS;
    }

    public static void render(MinecraftClient client) {
        if (startedAtMs == 0) return;
        long now = System.currentTimeMillis();
        if (coveredAtMs == 0) {
            draw(client, now - startedAtMs, false);
            if (now - startedAtMs < SLIDE_MS) return;
            coveredAtMs = now;
            Runnable covered = onCovered;
            onCovered = null;
            if (covered != null) covered.run();
            return;
        }
        if (leavingAtMs == 0 && now - coveredAtMs >= MIN_COVER_MS && worldLoading(client)) {
            leavingAtMs = now;
            MatchSounds.transitionOut();
        }
        long leaving = leavingAtMs > 0 ? now - leavingAtMs : 0;
        if (leaving >= SLIDE_MS) startedAtMs = 0;
        else draw(client, leaving, true);
    }

    private static boolean worldLoading(MinecraftClient client) {
        return !TascadeClient.getInstance().worldStartPending() && !(client.currentScreen instanceof SaveLevelScreen)
                && !(client.currentScreen instanceof ProgressScreen) && !(client.currentScreen instanceof SeedChangeScreen);
    }

    private static void draw(MinecraftClient client, long elapsed, boolean away) {
        int width = client.getWindow().getScaledWidth();
        int height = client.getWindow().getScaledHeight();
        // what was drawn before can leave its own projection and depth behind
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, MinecraftClient.IS_SYSTEM_MAC);
        RenderSystem.matrixMode(GL11.GL_PROJECTION);
        RenderSystem.loadIdentity();
        RenderSystem.ortho(0, width, height, 0, 1000, 3000);
        RenderSystem.matrixMode(GL11.GL_MODELVIEW);
        RenderSystem.loadIdentity();
        RenderSystem.translatef(0, 0, -2000);

        MatrixStack matrices = new MatrixStack();
        for (int row = 0; row < ROWS; row++) {
            int top = height * row / ROWS;
            int bottom = height * (row + 1) / ROWS;
            float progress = (elapsed - (SLIDE_MS - ROW_MS) * row / (ROWS - 1f)) / ROW_MS;
            int front = Math.round(ease(MathHelper.clamp(progress, 0f, 1f)) * (width + STRIPES.length * STRIPE));
            int back = front - STRIPES.length * STRIPE;
            for (int i = 0; i < STRIPES.length; i++) {
                DrawableHelper.fill(matrices, back + i * STRIPE, top, back + (i + 1) * STRIPE, bottom, Colors.opaque(STRIPES[i]));
            }
            int left = away ? Math.min(front, width) : 0;
            int right = away ? width : Math.max(back, 0);
            if (left >= right) continue;
            DrawableHelper.fill(matrices, left, top, right, bottom, Colors.opaque(Colors.ON_COLOR));
            // the name stays put, each row shows its part of it
            TascadeScreen.enableScissor(left, top, right - left, bottom - top);
            drawName(client, matrices, width, height);
            TascadeScreen.disableScissor();
        }
    }

    private static void drawName(MinecraftClient client, MatrixStack matrices, int width, int height) {
        int nameHeight = NAME_HEIGHT * NAME_SCALE;
        // whole screen pixels per icon pixel, or some would come out wider than others
        float iconScale = HudScale.snapToScreenPixel(client, ICON_SCALE);
        int top = Math.round((height - nameHeight - GAP - Icon.HEIGHT * iconScale) / 2);
        matrices.push();
        // the last pixel of a string's width is the gap after it
        matrices.translate((width - (client.textRenderer.getWidth(NAME) - 1) * NAME_SCALE) / 2, top, 0);
        matrices.scale(NAME_SCALE, NAME_SCALE, 1f);
        client.textRenderer.drawWithShadow(matrices, NAME, 0, 0, Colors.TEXT);
        matrices.pop();

        int iconsWidth = -ICON_GAP;
        for (Icon icon : ICONS) iconsWidth += icon.width + ICON_GAP;
        matrices.push();
        matrices.translate(HudScale.snapToScreenPixel(client, (width - iconsWidth * iconScale) / 2), top + nameHeight + GAP, 0);
        matrices.scale(iconScale, iconScale, 1f);
        int x = 0;
        for (Icon icon : ICONS) {
            icon.draw(matrices, x, 0);
            x += icon.width + ICON_GAP;
        }
        matrices.pop();
    }

    private static float ease(float t) {
        return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(2 - 2 * t, 3) / 2;
    }
}
