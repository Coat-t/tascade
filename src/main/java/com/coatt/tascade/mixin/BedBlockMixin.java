package com.coatt.tascade.mixin;

import com.coatt.tascade.modifier.ModifierEffects;
import net.minecraft.block.BedBlock;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BedBlock.class)
public abstract class BedBlockMixin {
  @Inject(at = @At("HEAD"), method = "onUse", cancellable = true)
  private void tascade$lightSleeper(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand,
                                    BlockHitResult hit, CallbackInfoReturnable<ActionResult> cir) {
    if (ModifierEffects.bedsAreSafe(player)) cir.setReturnValue(ActionResult.CONSUME);
  }
}
