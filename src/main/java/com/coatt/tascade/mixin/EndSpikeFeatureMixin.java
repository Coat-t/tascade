package com.coatt.tascade.mixin;

import com.coatt.tascade.modifier.ModifierEffects;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.gen.feature.EndSpikeFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EndSpikeFeature.class)
public abstract class EndSpikeFeatureMixin {
  @ModifyExpressionValue(method = "generateSpike", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/world/gen/feature/EndSpikeFeature$Spike;isGuarded()Z"))
  private boolean tascade$caged(boolean guarded) {
    return guarded || ModifierEffects.caged();
  }
}
