package com.minenash.seamless_loading_screen;

import com.minenash.seamless_loading_screen.config.SeamlessLoadingScreenConfig;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ARGB;
import org.slf4j.Logger;

import java.util.function.Consumer;

public class FadeScreen extends Screen {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final int fadeFrames;
    private int frames;
    private Consumer<Boolean> callback;
    private boolean done;

    public FadeScreen(int totalFrames, int fadeFrames) {
        super(Component.translatable("seamless_loading_screen.screen.loading_chunks"));
        this.fadeFrames = Math.min(totalFrames, fadeFrames);
        this.frames = totalFrames;
    }

    public FadeScreen then(Consumer<Boolean> callback) {
        this.callback = callback;

        return this;
    }

    @Override
    public void removed() {
        markDone(true);

        super.removed();
    }

    @Override
    protected void init() {
        if (SeamlessLoadingScreenConfig.get().playSoundEffect) {
            var id = Identifier.tryParse(SeamlessLoadingScreenConfig.get().soundEffect);

            if (id != null) {
                Holder<SoundEvent> soundEvent = BuiltInRegistries.SOUND_EVENT.get(id).<Holder<SoundEvent>>map(h -> h).orElse(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.ENDER_DRAGON_GROWL));

                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(soundEvent, SeamlessLoadingScreenConfig.get().soundPitch, SeamlessLoadingScreenConfig.get().soundVolume));
            } else {
                LOGGER.error("[SeamlessLoadingScreen]: Unable to parse the above SoundEffect due to it not being a valid Identifier. [Value: {}]", SeamlessLoadingScreenConfig.get().soundEffect);
            }
        }
    }

    private void markDone(boolean forceClosed) {
        if (this.done) return;

        this.done = true;

        this.frames = 0;

        if (this.callback != null) this.callback.accept(forceClosed);
        if (this.callback == null && !forceClosed && this.minecraft != null && this.minecraft.gui.screen() == this)
            this.minecraft.gui.setScreen(null);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context) {
        // The world shows through while the screenshot fades out, so there is no background.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        if (frames <= 0 || minecraft == null) return;

        boolean doFade = frames <= fadeFrames;

        float alpha = doFade ? Math.min(frames / (float) fadeFrames, 1.0f) : 1.0f;

        if (ScreenshotLoader.loaded) {
            int w = (int) (ScreenshotLoader.imageRatio * height);
            int h = height;
            int x = width / 2 - w / 2;
            int y = 0;

            context.blit(GuiPipeline.TEXTURED, ScreenshotLoader.SCREENSHOT, x, y, 0.0F, 0.0F, w, h, w, h, w, h, ARGB.white(alpha));

            if (w < width) {
                // The sides were drawn with no texture bound, which shows as black.
                context.fill(0, 0, x, height, ARGB.black(alpha));
                context.fill(x + w, 0, width, height, ARGB.black(alpha));
            }
        } else {
            context.fill(0, 0, width, height, ARGB.black(alpha));
        }

        ScreenshotLoader.renderAfterEffects(this, context, alpha);

        if (!doFade) {
            context.centeredText(minecraft.font, title, width / 2, 70, 0xFFFFFFFF);
            String progress = String.valueOf(minecraft.levelExtractor.countRenderedSections());
            context.centeredText(minecraft.font, progress, width / 2, 90, 0xFFFFFFFF);
        }

        frames--;

        if (frames == 0) markDone(false);
    }
}
