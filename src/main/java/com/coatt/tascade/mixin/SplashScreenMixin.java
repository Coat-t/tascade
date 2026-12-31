package com.coatt.tascade.mixin;

import com.coatt.tascade.TascadeConfig;
import com.coatt.tascade.screen.MainScreen;
import com.coatt.tascade.screen.StartTransition;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.SplashScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SplashScreen.class)
public abstract class SplashScreenMixin {
  @Shadow @Final private MinecraftClient client;
  @Shadow @Final private boolean reloading;

  // runs once, when loading is done. reloading is only false for the game's launch
  @Inject(method = "render", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
          target = "Lnet/minecraft/client/gui/screen/Screen;init(Lnet/minecraft/client/MinecraftClient;II)V"))
  private void tascade$openOnLaunch(CallbackInfo ci) {
    if (reloading || !TascadeConfig.openOnLaunch() || !(client.currentScreen instanceof TitleScreen)) return;
    // a failed load has already put up a second loading screen
    if (client.getOverlay() != (Object) this) return;
    StartTransition.start(() -> {
      client.setOverlay(null);
      // not the launch's own title screen, which would still fade in from white on the way back
      if (client.currentScreen instanceof TitleScreen) client.openScreen(new MainScreen(new TitleScreen()));
    });
  }
}
