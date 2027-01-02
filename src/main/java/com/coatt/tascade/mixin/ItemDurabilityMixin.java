package com.coatt.tascade.mixin;

import com.coatt.tascade.modifier.ModifierEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.Random;

@Mixin(ItemStack.class)
public abstract class ItemDurabilityMixin {
  @ModifyVariable(method = "damage(ILjava/util/Random;Lnet/minecraft/server/network/ServerPlayerEntity;)Z",
      at = @At("HEAD"), argsOnly = true)
  private int tascade$brittle(int amount, int original, Random random, ServerPlayerEntity player) {
    return ModifierEffects.wear((ItemStack) (Object) this, player, amount);
  }
}
