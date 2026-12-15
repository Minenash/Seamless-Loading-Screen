package com.minenash.seamless_loading_screen;

import com.minenash.seamless_loading_screen.config.SeamlessLoadingScreenConfig;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FileUtil;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.awt.*;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.regex.Pattern;

public class ScreenshotLoader {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Pattern RESERVED_FILENAMES_PATTERN = Pattern.compile(".*\\.|(?:COM|CLOCK\\$|CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\\..*)?", Pattern.CASE_INSENSITIVE);
    public static Identifier SCREENSHOT = Identifier.fromNamespaceAndPath(SeamlessLoadingScreen.MODID, "screenshot");
    public static double imageRatio = 1;
    public static boolean loaded = false;
    public static DisplayMode displayMode = DisplayMode.ENABLED;
    public static boolean inFade = false;
    public static int time;
    public static float timeDelta;
    public static boolean replacebg = false;
    private static String fileName = "";
    private static @Nullable TextureResources texture;

    public static void endBackgroundReplacment() {
        replacebg = false;
    }

    public static boolean shouldReplaceBackground() {
        return replacebg;
    }

    public static String getFileName() {
        return fileName;
    }

    private static void setFileName(String newFileName) {
        var session = Minecraft.getInstance().getUser();

        var offlineUUID = UUIDUtil.createOfflinePlayerUUID(session.getName());
        var sessionUUID = session.getProfileId();

        var baseFileDir = "screenshots/worlds/";

        if(SeamlessLoadingScreenConfig.get().saveScreenshotsByUsername) {
            var userDir = (sessionUUID != null && !sessionUUID.equals(offlineUUID))
                    ? cleanFileName(session.getName())
                    : "offline";

            baseFileDir = "screenshots/" + userDir + "/worlds/";
        }

        fileName = baseFileDir + newFileName;
        setScreenshot();
    }

    public static void setScreenshot(String address, int port) {
        setFileName("screenshots/worlds/servers/" + cleanFileName(address) + "_" + port + ".png");
    }

    public static void setScreenshot(String worldName) {
        setFileName("screenshots/worlds/singleplayer/" + worldName + ".png");
    }

    public static void setRealmScreenshot(String realmName) {
        setFileName("screenshots/worlds/realms/" + cleanFileName(realmName) + ".png");
    }

    private static void setScreenshot() {
        loaded = false;

        if (displayMode == DisplayMode.DISABLED) return;

        try (InputStream in = new FileInputStream(ScreenshotLoader.fileName)) {
            if (PlatformFunctions.isDevEnv()) {
                LOGGER.info("Name: " + ScreenshotLoader.fileName);
            }

            try (NativeImage image = NativeImage.read(in)) {
                TextureManager textureManager = Minecraft.getInstance().getTextureManager();
                if (texture != null) {
                    textureManager.release(SCREENSHOT);
                    texture.close();
                    texture = null;
                }
                texture = TextureResources.from2dImage(() -> "Seamless Loading Screen screenshot", image);
                textureManager.registerProvider(SCREENSHOT, new ExternalTextureProvider(texture));
                imageRatio = image.getWidth() / (double) image.getHeight();
            }
            loaded = true;
            time = SeamlessLoadingScreenConfig.get().time;
            timeDelta = 1F / SeamlessLoadingScreenConfig.get().fade;
            replacebg = true;
        } catch (FileNotFoundException ignore) {
        } catch (IOException e) {
            LOGGER.error("[SeamlessLoadingScreen]: An Issue has occurred when attempting to set a Screenshot: [name: {}]", ScreenshotLoader.fileName);
            LOGGER.error(String.valueOf(e));
        }
    }

    private static String cleanFileName(String fileName) {
        for (char c : FileUtil.ILLEGAL_FILE_CHARACTERS) fileName = fileName.replace(c, '_');

        if (RESERVED_FILENAMES_PATTERN.matcher(fileName).matches()) fileName = "_" + fileName + "_";

        if (fileName.length() > 255 - 4) fileName = fileName.substring(0, 255 - 4);

        return fileName;
    }

    public static void render(Screen screen, GuiGraphicsExtractor context) {
        int w = (int) (imageRatio * screen.height);
        context.blit(GuiPipeline.TEXTURED, SCREENSHOT, screen.width / 2 - w / 2, 0, 0.0F, 0.0F, w, screen.height, w, screen.height);

        renderAfterEffects(screen, context, 1f);
    }

    public static void renderAfterEffects(Screen screen, GuiGraphicsExtractor context, float fadeValue) {
        renderTint(screen, context, fadeValue);

        if (SeamlessLoadingScreenConfig.get().enableScreenshotBlur) {
            renderBlur(context, SeamlessLoadingScreenConfig.get().screenshotBlurQuality);
        }
    }

    public static void renderTint(Screen screen, GuiGraphicsExtractor context, float fadeValue) {
        Color color = SeamlessLoadingScreenConfig.get().tintColor;

        int red = color.getRed();
        int green = color.getGreen();
        int blue = color.getBlue();
        int alpha = Math.round(255 * (SeamlessLoadingScreenConfig.get().tintStrength * fadeValue));

        int argb_color = getArgb(alpha, red, green, blue);

        context.fill(0, 0, screen.width, screen.height, argb_color);
    }

    public static int getArgb(int alpha, int red, int green, int blue) {
        return alpha << 24 | red << 16 | green << 8 | blue;
    }

    //-----

    /**
     * The GUI is drawn after extraction in 26.4, so the blur is requested for everything drawn so far
     * (the screenshot and tint). The blur shader reads its radius from the menu blur setting of this
     * frame, which is replaced here with the configured quality.
     */
    public static void renderBlur(GuiGraphicsExtractor context, float quality) {
        context.nextStratum();
        try {
            context.blurBeforeThisStratum();
        } catch (IllegalStateException e) {
            // Another element already blurred this frame, and the GUI can only blur once per frame.
            return;
        }
        Minecraft.getInstance().gameRenderer.gameRenderState().optionsRenderState.menuBackgroundBlurriness = Math.round(quality);
    }
}
