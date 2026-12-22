package com.coatt.tascade.world;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import java.util.Collections;
import java.util.List;
import java.util.Random;

// how much of some items a chest, or a few chests together, should hold
final class LootRange {
  private final int min;
  private final int max;
  private final boolean trims;
  private final Item[] items;

  LootRange(int min, int max, boolean trims, Item... items) {
    this.min = min;
    this.max = max;
    this.trims = trims;
    this.items = items;
  }

  static LootRange atLeast(int min, Item... items) {
    return new LootRange(min, min, false, items);
  }

  void apply(List<ItemStack> loot, Random random) {
    apply(Collections.singletonList(loot), 0, random);
  }

  // loot already in the range stays as it is, anything else becomes a random amount in it
  void apply(List<List<ItemStack>> chests, int picked, Random random) {
    int amount = min + random.nextInt(max - min + 1);
    int have = 0;
    for (List<ItemStack> loot : chests) {
      have += count(loot, items);
    }
    if (have < min) {
      add(chests.get(picked), new ItemStack(items[0], amount - have));
    } else if (have > max && trims) {
      int extra = have - amount;
      for (int i = 0; i < chests.size(); i++) {
        extra -= remove(chests.get((picked + i) % chests.size()), extra);
      }
    }
  }

  static int count(List<ItemStack> loot, Item... items) {
    int count = 0;
    for (ItemStack stack : loot) {
      if (isOneOf(stack, items)) count += stack.getCount();
    }
    return count;
  }

  private static void add(List<ItemStack> loot, ItemStack added) {
    // up to 65 nuggets is more than one stack
    while (!added.isEmpty()) {
      loot.add(added.split(added.getMaxCount()));
    }
  }

  private int remove(List<ItemStack> loot, int amount) {
    int left = amount;
    for (ItemStack stack : loot) {
      if (!isOneOf(stack, items)) continue;
      int taken = Math.min(left, stack.getCount());
      stack.decrement(taken);
      left -= taken;
    }
    loot.removeIf(ItemStack::isEmpty);
    return amount - left;
  }

  private static boolean isOneOf(ItemStack stack, Item[] items) {
    for (Item item : items) {
      if (stack.getItem() == item) return true;
    }
    return false;
  }
}
