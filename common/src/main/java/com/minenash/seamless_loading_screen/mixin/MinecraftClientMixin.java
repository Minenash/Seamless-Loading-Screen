package com.minenash.seamless_loading_screen.mixin;

import com.minenash.seamless_loading_screen.OnLeaveHelper;
import com.minenash.seamless_loading_screen.ScreenshotLoader;
import com.minenash.seamless_loading_screen.SeamlessLoadingScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Minecraft.class, priority = 900)
public abstract class MinecraftClientMixin {

    @Shadow
    static Minecraft instance;
    @Unique
    private boolean seamless_loading_screen$firstOccurrence = true;
    @Unique
    private boolean seamless_loading_screen$stopScreenshotPending = false;

    @Shadow
    public abstract void stop();

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void changeScreen(ClientLevel world, CallbackInfo ci) {
        if (SeamlessLoadingScreen.changeWorldJoinScreen) {
            SeamlessLoadingScreen.changeWorldJoinScreen = false;
            ScreenshotLoader.inFade = true;

            SeamlessLoadingScreen.terrainScreenReplaced = false;
        }
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void tickScreenshotTask(CallbackInfo ci) {
        OnLeaveHelper.tick();
    }

    //----

    @Inject(method = "stop", at = @At("HEAD"), cancellable = true)
    private void onWindowClose(CallbackInfo info) {
        if (!seamless_loading_screen$firstOccurrence || instance.player == null) return;

        info.cancel();

        // The window asks to stop every tick until it closes. Only the first request takes the screenshot.
        if (seamless_loading_screen$stopScreenshotPending) return;
        seamless_loading_screen$stopScreenshotPending = true;

        OnLeaveHelper.beginScreenshotTask(() -> {
            this.seamless_loading_screen$firstOccurrence = false;

            this.stop();
        });
    }
}
