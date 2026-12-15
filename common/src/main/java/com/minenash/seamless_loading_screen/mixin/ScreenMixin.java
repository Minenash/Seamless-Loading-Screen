package com.minenash.seamless_loading_screen.mixin;

import com.minenash.seamless_loading_screen.ScreenshotLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Screen.class, priority = 900)
public abstract class ScreenMixin {

    @Inject(method = "extractMenuBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"), cancellable = true)
    private void renderScreenBackground_AfterTexture(GuiGraphicsExtractor context, CallbackInfo ci) {
        if (!ScreenshotLoader.shouldReplaceBackground()) return;

        ScreenshotLoader.render((Screen) (Object) this, context);

        ci.cancel();
    }

    @Inject(method = "extractPanorama", at = @At("HEAD"), cancellable = true)
    private void disablePanoramaBackground(GuiGraphicsExtractor context, CallbackInfo ci) {
        if (!ScreenshotLoader.shouldReplaceBackground()) return;

        ci.cancel();
    }

    /**
     * The menu blur now runs once per frame on everything drawn before it, so it waits until the
     * screenshot is drawn (see {@link ScreenshotLoader#renderBlur}).
     */
    @Inject(method = "extractBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void disableMenuBlur(GuiGraphicsExtractor context, CallbackInfo ci) {
        if (!ScreenshotLoader.shouldReplaceBackground()) return;

        ci.cancel();
    }

    @Inject(method = "onClose", at = @At("HEAD"))
    private void stopBackgroundReplacment(CallbackInfo ci) {
        if (!(((Screen) (Object) this) instanceof LevelLoadingScreen)) return;

        ScreenshotLoader.endBackgroundReplacment();
    }
}
