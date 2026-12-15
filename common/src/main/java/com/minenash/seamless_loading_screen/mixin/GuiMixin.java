package com.minenash.seamless_loading_screen.mixin;

import com.minenash.seamless_loading_screen.FadeScreen;
import com.minenash.seamless_loading_screen.ScreenshotLoader;
import com.minenash.seamless_loading_screen.SeamlessLoadingScreen;
import com.minenash.seamless_loading_screen.config.SeamlessLoadingScreenConfig;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Screens are set through {@link Gui} in 26.4. This was part of MinecraftClientMixin.
 */
@Mixin(value = Gui.class, priority = 900)
public abstract class GuiMixin {

    @Unique
    private static final Logger seamless_loading_screen$LOGGER = LogUtils.getLogger();

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private @Nullable Screen screen;

    @Shadow
    public abstract void setScreen(@Nullable Screen screen);

    @ModifyVariable(method = "setScreen", at = @At(value = "HEAD"), argsOnly = true, index = 1)
    private Screen fadeScreen(Screen screen) {
        var screenCheck = this.screen instanceof LevelLoadingScreen levelLoadingScreen
                && ((DownloadingTerrainScreenAccessor) levelLoadingScreen).sls$loadTracker().isLevelReady();

        if (screenCheck && minecraft.level != null && ScreenshotLoader.loaded && ScreenshotLoader.inFade) {
            if (screen == null) {
                SeamlessLoadingScreen.terrainScreenReplaced = true;

                return new FadeScreen(SeamlessLoadingScreenConfig.get().time, SeamlessLoadingScreenConfig.get().fade).then((forced) -> {
                    if (!forced) setScreen(null);
                    ScreenshotLoader.inFade = false;
                });
            }

            seamless_loading_screen$LOGGER.warn("[SeamlessLoadingScreen] Fade screen has been skipped due to someone replacing the screen before we could add our own after {}", this.screen.getClass().getSimpleName());

            ScreenshotLoader.inFade = false;

            ScreenshotLoader.endBackgroundReplacment();
        }

        return screen;
    }

    @Inject(method = "setScreen", at = @At("HEAD"))
    private void failSafe(Screen screen, CallbackInfo ci) {
        //Failsafe injection to prevent mouse lockup or background issues due to other mod injection stuff
        if ((SeamlessLoadingScreen.terrainScreenReplaced && !(screen instanceof FadeScreen)) || (screen == null && (ScreenshotLoader.inFade || ScreenshotLoader.shouldReplaceBackground()))) {
            ScreenshotLoader.inFade = false;
            ScreenshotLoader.endBackgroundReplacment();

            SeamlessLoadingScreen.terrainScreenReplaced = false;
        }
    }
}
