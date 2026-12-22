package com.coatt.tascade.world;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.LootTable;
import net.minecraft.loot.LootTables;
import net.minecraft.loot.context.LootContext;
import net.minecraft.loot.function.EnchantRandomlyLootFunction;
import net.minecraft.loot.function.LootFunction;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class TascadeLoot {
  private static final List<Identifier> SMITHS = Arrays.asList(
      LootTables.VILLAGE_ARMORER_CHEST, LootTables.VILLAGE_TOOLSMITH_CHEST, LootTables.VILLAGE_WEAPONSMITH_CHEST);
  private static final Item[] GOLDEN_TOOLS = {
      Items.GOLDEN_AXE, Items.GOLDEN_PICKAXE, Items.GOLDEN_SHOVEL, Items.GOLDEN_HOE};
  private static final LootFunction ENCHANT = EnchantRandomlyLootFunction.builder().build();
  private static final Map<Identifier, List<LootRange[]>> LEVELS = new HashMap<>();
  private static final Map<LootTable, Identifier> TABLES = Collections.synchronizedMap(new WeakHashMap<>());

  // {least, most} from Dream to Brutal, null where a level leaves the items as they are
  static {
    levels(LootTables.BURIED_TREASURE_CHEST, new int[][] {{12, 16}, {9, 14}, {8, 10}, {7, 9}, {7, 7}}, Items.IRON_INGOT);
    levels(LootTables.BURIED_TREASURE_CHEST, new int[][] {{3, 5}, {2, 4}, {0, 2}, {0, 1}, {0, 0}}, Items.DIAMOND);
    levels(LootTables.BURIED_TREASURE_CHEST, new int[][] {{5, 8}, {3, 5}, {2, 3}, {2, 3}, {0, 1}},
        Items.COOKED_SALMON, Items.COOKED_COD);
    levels(LootTables.BURIED_TREASURE_CHEST, new int[][] {{2, 3}, {1, 2}, {0, 1}, {0, 0}, {0, 0}}, Items.TNT);

    levels(LootTables.SHIPWRECK_TREASURE_CHEST, new int[][] {{10, 14}, {8, 12}, {8, 10}, {7, 9}, {7, 7}}, Items.IRON_INGOT);
    levels(LootTables.SHIPWRECK_TREASURE_CHEST, new int[][] {{3, 4}, {1, 3}, {0, 2}, {0, 1}, {0, 0}}, Items.DIAMOND);
    levels(LootTables.SHIPWRECK_TREASURE_CHEST, new int[][] {{2, 4}, {1, 3}, {0, 2}, {0, 2}, {0, 2}}, Items.GOLD_INGOT);

    levels(LootTables.SHIPWRECK_SUPPLY_CHEST, new int[][] {{12, 16}, {8, 11}, {5, 8}, {4, 6}, {3, 4}}, Items.CARROT);
    levels(LootTables.SHIPWRECK_SUPPLY_CHEST, new int[][] {{24, 30}, {15, 20}, {9, 12}, {6, 8}, {6, 6}}, Items.WHEAT);

    // all four chests together, see DesertTempleLoot
    levels(LootTables.DESERT_PYRAMID_CHEST, new int[][] {{12, 15}, {10, 12}, {8, 10}, {7, 9}, {7, 8}}, Items.IRON_INGOT);
    levels(LootTables.DESERT_PYRAMID_CHEST, new int[][] {{28, 35}, {22, 28}, {15, 21}, {14, 17}, {8, 11}}, Items.ROTTEN_FLESH);
    levels(LootTables.DESERT_PYRAMID_CHEST, new int[][] {{2, 3}, {1, 2}, {0, 1}, {0, 1}, {0, 1}}, Items.GOLDEN_APPLE);
    levels(LootTables.DESERT_PYRAMID_CHEST, new int[][] {null, null, {0, 2}, {0, 1}, {0, 0}}, Items.DIAMOND);

    for (Identifier smith : SMITHS) {
      levels(smith, new int[][] {{10, 12}, {7, 9}, {4, 6}, null, null}, Items.IRON_INGOT);
    }

    // only the seed's own portal
    levels(LootTables.RUINED_PORTAL_CHEST, new int[][] {{54, 65}, {36, 53}, {27, 35}, {27, 35}, {27, 27}}, Items.IRON_NUGGET);
    levels(LootTables.RUINED_PORTAL_CHEST, new int[][] {null, null, {2, 2}, {1, 1}, {0, 1}}, Items.GOLDEN_APPLE);
    levels(LootTables.RUINED_PORTAL_CHEST, new int[][] {{1, 1}, {1, 1}, null, null, null}, Items.ENCHANTED_GOLDEN_APPLE);
  }

  private TascadeLoot() {
  }

  private static void levels(Identifier table, int[][] amounts, Item... items) {
    LootRange[] ranges = new LootRange[amounts.length];
    for (int i = 0; i < amounts.length; i++) {
      // Dream and Easy keep lucky rolls
      boolean trims = i + 1 >= WorldSeeds.MEDIUM;
      if (amounts[i] != null) ranges[i] = new LootRange(amounts[i][0], amounts[i][1], trims, items);
    }
    LEVELS.computeIfAbsent(table, id -> new ArrayList<>()).add(ranges);
  }

  static List<LootRange> ranges(Identifier table, int difficulty) {
    List<LootRange> ranges = new ArrayList<>();
    for (LootRange[] levels : LEVELS.get(table)) {
      if (levels[difficulty - 1] != null) ranges.add(levels[difficulty - 1]);
    }
    return ranges;
  }

  public static void track(Identifier id, LootTable table) {
    if (LEVELS.containsKey(id) && table != LootTable.EMPTY) {
      TABLES.put(table, id);
    }
  }

  public static void adjust(LootTable table, List<ItemStack> loot, LootContext context, BlockPos pos) {
    Identifier id = TABLES.get(table);
    if (id == null || DesertTempleLoot.isDesertTempleTable(id)) {
      return;
    }
    adjust(id, loot, context, WorldSeeds.difficulty(), pos != null && pos.equals(WorldSeeds.portalChest()));
  }

  static void adjust(Identifier table, List<ItemStack> loot, LootContext context, int difficulty, boolean seedPortal) {
    boolean portal = LootTables.RUINED_PORTAL_CHEST.equals(table);
    if (!portal || seedPortal) {
      for (LootRange range : ranges(table, difficulty)) {
        range.apply(loot, context.getRandom());
      }
    }
    if (portal) {
      LootRange.atLeast(1, Items.FLINT_AND_STEEL, Items.FIRE_CHARGE).apply(loot, context.getRandom());
      if (seedPortal) addGoldenTool(loot, context, difficulty);
    }
    if (difficulty > WorldSeeds.MEDIUM && SMITHS.contains(table) && !hasPickaxe(loot)) {
      LootRange.atLeast(3, Items.IRON_INGOT).apply(loot, context.getRandom());
    }
  }

  private static boolean hasPickaxe(List<ItemStack> loot) {
    return LootRange.count(loot, Items.IRON_PICKAXE) > 0 || LootRange.count(loot, Items.DIAMOND) >= 3;
  }

  private static void addGoldenTool(List<ItemStack> loot, LootContext context, int difficulty) {
    if (difficulty > WorldSeeds.MEDIUM) return;
    Item[] tools = difficulty == WorldSeeds.MEDIUM ? GOLDEN_TOOLS : new Item[] {Items.GOLDEN_AXE};
    if (LootRange.count(loot, tools) > 0) return;
    loot.add(ENCHANT.apply(new ItemStack(tools[context.getRandom().nextInt(tools.length)]), context));
  }
}
