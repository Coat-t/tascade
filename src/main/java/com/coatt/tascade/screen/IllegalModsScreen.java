package com.coatt.tascade.screen;

import com.coatt.tascade.Colors;
import com.coatt.tascade.network.ModCheck;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;

// shown in place of the Play screen when the backend found mods off the MCSR legal list (see ModCheck)
@Environment(EnvType.CLIENT)
public class IllegalModsScreen extends TascadeScreen {
  private static final int BUTTON_WIDTH = 120;
  private static final int LINE_HEIGHT = 12;
  private static final int MAX_LISTED = 8;

  private final Screen parent;

  public IllegalModsScreen(Screen parent) {
    super(new LiteralText("Mods not allowed"));
    this.parent = parent;
  }

  @Override
  protected void init() {
    this.addButton(new ButtonWidget(this.width / 2 - BUTTON_WIDTH / 2, this.height / 2 + 10 + listHeight(), BUTTON_WIDTH, 20,
            new LiteralText("Open mods folder"),
            buttonWidget -> Util.getOperatingSystem().open(FabricLoader.getInstance().getGameDir().resolve("mods").toFile())));
    this.addButton(new ButtonWidget(14, this.height - 20 - 10, 80, 20, new LiteralText("Back"), buttonWidget -> onClose()));
  }

  @Override
  public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
    this.renderBackground(matrices);
    renderTopBar(matrices);
    List<String> lines = lines();
    int y = this.height / 2 - 10 - 2 * LINE_HEIGHT;
    for (int i = 0; i < lines.size(); i++) {
      drawCenteredString(matrices, this.textRenderer, lines.get(i), this.width / 2, y + i * LINE_HEIGHT,
              i == 0 ? Colors.TEXT : Colors.MUTED);
    }
    super.render(matrices, mouseX, mouseY, delta);
  }

  private static int listHeight() {
    return Math.min(ModCheck.illegal().size(), MAX_LISTED + 1) * LINE_HEIGHT;
  }

  private static List<String> lines() {
    List<String> lines = new ArrayList<>();
    lines.add("Some of your mods aren't allowed in Tascade runs");
    lines.add("Tascade allows the MCSR legal mods, as released. Remove or update these:");
    lines.add("");
    List<ModCheck.Illegal> illegal = ModCheck.illegal();
    for (int i = 0; i < illegal.size() && i < MAX_LISTED; i++) lines.add(describe(illegal.get(i)));
    if (illegal.size() > MAX_LISTED) lines.add("and " + (illegal.size() - MAX_LISTED) + " more");
    return lines;
  }

  private static String describe(ModCheck.Illegal mod) {
    String name = mod.id + " " + mod.version;
    if ("wrong-version".equals(mod.reason) && mod.legalVersion != null) return name + ": get " + mod.legalVersion;
    if ("not-allowed".equals(mod.reason)) return name + ": not allowed in Tascade";
    return name + ": not a legal mod";
  }

  @Override
  public void onClose() {
    if (this.client != null) this.client.openScreen(this.parent);
  }
}
