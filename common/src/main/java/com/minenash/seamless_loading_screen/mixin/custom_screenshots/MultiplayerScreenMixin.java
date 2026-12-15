package com.minenash.seamless_loading_screen.mixin.custom_screenshots;

import com.llamalad7.mixinextras.sugar.Local;
import com.minenash.seamless_loading_screen.ScreenshotLoader;
import com.minenash.seamless_loading_screen.ServerInfoExtension;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(JoinMultiplayerScreen.class)
public abstract class MultiplayerScreenMixin {

    @Shadow
    private ServerData editingServer;

    // Saving an edited server copies its fields one by one, so copy the display mode too
    @Inject(method = "editServerCallback", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ServerList;save()V"))
    private void saveDisplayMode(boolean result, CallbackInfo callback, @Local ServerData current) {
        ((ServerInfoExtension) current).copyDisplayModeFrom(editingServer);
    }

    @Inject(method = "join(Lnet/minecraft/client/multiplayer/ServerData;)V", at = @At("HEAD"))
    private void getAllowCustomScreenshot(ServerData info, CallbackInfo callback) {
        ScreenshotLoader.displayMode = ((ServerInfoExtension) info).getDisplayMode();
    }

}
