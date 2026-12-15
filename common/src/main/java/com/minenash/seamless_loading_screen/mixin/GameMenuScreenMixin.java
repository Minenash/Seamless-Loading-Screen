package com.minenash.seamless_loading_screen.mixin;

import com.minenash.seamless_loading_screen.OnLeaveHelper;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(PauseScreen.class)
public abstract class GameMenuScreenMixin {

    // The disconnect button is the only DraftIconButton on the pause menu.
    @ModifyArg(method = "createPauseMenu",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/reporting/DraftIconButton;<init>(IILnet/minecraft/network/chat/Component;Lnet/minecraft/client/gui/components/Button$OnPress;Lnet/minecraft/client/gui/components/Tooltip;Ljava/util/function/Predicate;)V"),
            index = 3)
    private Button.OnPress adjust(Button.OnPress onPress) {
        return button -> {
            // Vanilla turns the button off in its action, which now runs after the screenshot,
            // so turn it off here to stop a second click from leaving twice
            button.active = false;
            OnLeaveHelper.beginScreenshotTask(() -> {
                onPress.onPress(button);
            });
        };
    }

}
