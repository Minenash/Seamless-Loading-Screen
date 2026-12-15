package com.minenash.seamless_loading_screen.mixin.custom_screenshots;

import com.minenash.seamless_loading_screen.ServerInfoExtension;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ManageServerScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ManageServerScreen.class)
public abstract class AddServerScreenMixin extends Screen {

    @Shadow
    @Final
    private ServerData serverData;

    @Unique
    private Button seamless_loading_screen$buttonDisplayMode;

    protected AddServerScreenMixin(Component title) {
        super(title);
    }

    @ModifyArg(method = "init", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/Button$Builder;bounds(IIII)Lnet/minecraft/client/gui/components/Button$Builder;", ordinal = 0), index = 0)
    private int adjust_addButton_x(int x) {
        return x + 103; // x + 103
    }

    @ModifyArg(method = "init", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/Button$Builder;bounds(IIII)Lnet/minecraft/client/gui/components/Button$Builder;", ordinal = 0), index = 1)
    private int adjust_addButton_y(int y) {
        return y + 24; // y + 24
    }

    @ModifyArg(method = "init", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/Button$Builder;bounds(IIII)Lnet/minecraft/client/gui/components/Button$Builder;", ordinal = 0), index = 2)
    private int adjust_addButton_width(int width) {
        return width - 103; // width - 103
    }


    @ModifyArg(method = "init", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/Button$Builder;bounds(IIII)Lnet/minecraft/client/gui/components/Button$Builder;", ordinal = 1), index = 2)
    private int adjust_cancelButton_wdith(int width) {
        return width - 103; // width - 103
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void buttonAllowCustomScreenshot(CallbackInfo info) {
        seamless_loading_screen$buttonDisplayMode = addRenderableWidget(Button.builder(getText(), buttonWidget -> {
            ((ServerInfoExtension) serverData).setDisplayMode(((ServerInfoExtension) serverData).getDisplayMode().next());
            seamless_loading_screen$buttonDisplayMode.setMessage(getText());
        }).bounds(width / 2 - 100, height / 4 + 72 + 24, 200, 20).build());
    }

    @Unique
    private Component getText() {
        return (Component.translatable("seamless_loading_screen.config.displayMode"))
                .append(": ")
                .append(Component.translatable(
                        "seamless_loading_screen.config.displayMode."
                                + (((ServerInfoExtension) serverData).getDisplayMode().toString().toLowerCase())));
    }

}
