package com.coatt.tascade.mixin;

import com.coatt.tascade.world.RunWorldOpening;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "me.voidxwalker.worldpreview.WorldPreview", remap = false)
public abstract class WorldPreviewMixin {
  // false is its own "not ready yet", which leaves the dirt screen up
  @Inject(method = "configure", at = @At("HEAD"), cancellable = true, require = 0)
  private static void tascade$noPreviewInRuns(CallbackInfoReturnable<Boolean> cir) {
    if (RunWorldOpening.active()) cir.setReturnValue(false);
  }
}
