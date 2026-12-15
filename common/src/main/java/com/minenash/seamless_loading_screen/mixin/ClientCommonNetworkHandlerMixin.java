package com.minenash.seamless_loading_screen.mixin;

import com.minenash.seamless_loading_screen.OnLeaveHelper;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.DisconnectionDetails;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonNetworkHandlerMixin {
    @Shadow public abstract void onDisconnect(DisconnectionDetails info);

    @Unique
    private boolean seamless_loading_screen$haltDisconnect = true;

    @Inject(method = "onDisconnect", at = @At("HEAD"), cancellable = true)
    private void onServerOrderedDisconnect(DisconnectionDetails info, CallbackInfo ci) {
        if (seamless_loading_screen$haltDisconnect) {
            OnLeaveHelper.beginScreenshotTask(() -> this.onDisconnect(info));

            ci.cancel();
        }

        seamless_loading_screen$haltDisconnect = !seamless_loading_screen$haltDisconnect;
    }
}
