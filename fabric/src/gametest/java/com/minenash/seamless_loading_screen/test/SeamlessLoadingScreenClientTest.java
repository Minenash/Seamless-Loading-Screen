package com.minenash.seamless_loading_screen.test;

import com.minenash.seamless_loading_screen.FadeScreen;
import com.minenash.seamless_loading_screen.ScreenshotLoader;
import com.minenash.seamless_loading_screen.SeamlessLoadingScreen;
import com.minenash.seamless_loading_screen.config.SeamlessLoadingScreenConfig;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.world.entity.player.ChatVisiblity;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/**
 * Leaves a world from the pause menu, checks that the screenshot is written, then rejoins the world from the
 * world list and checks that the loading screen and the fade screen show it.
 */
public class SeamlessLoadingScreenClientTest implements FabricClientGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("seamless_loading_screen-gametest");

    @Override
    public void runTest(ClientGameTestContext context) {
        // Load every mixin target now, so hooks for screens this test does not open (server editing,
        // Realms, connecting) are checked too. A missing target fails here.
        context.runOnClient(client -> MixinEnvironment.getCurrentEnvironment().audit());
        LOGGER.info("Check passed: all mixins apply");

        // The test world is never closed through the context, because the mod has to see the player leave
        // through the pause menu.
        TestSingleplayerContext world = context.worldBuilder().create();
        world.getConnection().waitForChunksRender();
        context.runOnClient(client -> client.options.chatVisibility().set(ChatVisiblity.HIDDEN));
        String levelId = world.getWorldSave().getSaveDirectory().getFileName().toString();
        // The gametest world builder does not go through CreateWorldScreen.onCreate, so the file name
        // is set the way the world list does it.
        context.runOnClient(client -> ScreenshotLoader.setScreenshot(levelId));
        Path file = context.computeOnClient(client -> client.gameDirectory.toPath().resolve(ScreenshotLoader.getFileName()));
        LOGGER.info("Screenshot file: {}", file);
        deleteIfExists(file);
        // A file left by an earlier run would have been loaded above, so load again without it.
        context.runOnClient(client -> {
            ScreenshotLoader.setScreenshot(levelId);
            ScreenshotLoader.endBackgroundReplacment();
        });
        check(!context.computeOnClient(client -> ScreenshotLoader.loaded), "there is no screenshot before leaving the world");
        context.takeScreenshot("sls-in-world");

        leaveThroughPauseMenu(context);
        check(Files.isRegularFile(file), "leaving the world wrote " + file.getFileName());
        int colors = distinctColors(file);
        check(colors > 16, "the saved screenshot shows the world (" + colors + " colors)");
        check(context.computeOnClient(client -> client.getWindow().getWidth() != 4000), "the window size is restored after the screenshot");

        // Rejoin through the world list, which is what sets the screenshot for a singleplayer world.
        // The blur is turned on so its path runs too. It is off by default.
        context.runOnClient(client -> {
            SeamlessLoadingScreenConfig.get().enableScreenshotBlur = true;
            SeamlessLoadingScreenConfig.get().screenshotBlurQuality = 8f;
        });
        context.runOnClient(client -> ScreenshotLoader.setScreenshot("not-this-world"));
        check(!context.computeOnClient(client -> ScreenshotLoader.loaded), "no screenshot is loaded for another world");
        context.setScreen(() -> new SelectWorldScreen(new TitleScreen()));
        context.waitFor(client -> worldList(client) != null && firstWorld(worldList(client)) != null);
        context.runOnClient(client -> {
            WorldSelectionList.WorldListEntry entry = firstWorld(worldList(client));
            check(levelId.equals(entry.getLevelSummary().getLevelId()), "the first world in the list is the test world");
            entry.joinWorld();
        });
        check(context.computeOnClient(client -> ScreenshotLoader.loaded), "joining from the world list loads the screenshot");
        check(context.computeOnClient(client -> client.gameDirectory.toPath().resolve(ScreenshotLoader.getFileName()).equals(file)), "the world list uses the same file name");

        context.waitFor(client -> client.gui.screen() instanceof LevelLoadingScreen, 600);
        check(context.computeOnClient(client -> ScreenshotLoader.shouldReplaceBackground()), "the loading screen background is replaced");
        Path loading = context.takeScreenshot("sls-loading-screen");
        // The saved screenshot shows the sky at the top left, where a menu background would be dark.
        int sky = meanColor(loading, 0, 0, 80, 40);
        check(blue(sky) > red(sky) + 20 && blue(sky) > 120, "the loading screen draws the saved screenshot (top left " + Integer.toHexString(sky) + ")");

        context.waitFor(client -> client.gui.screen() instanceof FadeScreen, 1200);
        check(context.computeOnClient(client -> ScreenshotLoader.inFade), "the fade screen starts after the level loads");
        Path fadeStart = context.takeScreenshot("sls-fade-start");
        // The screen lasts 80 frames and fades over the last 20. A tick can render more than one frame,
        // so the test reads the frame counter to catch the middle of the fade.
        int[] fadeTicks = {0};
        Path fadeMiddle = null;
        while (context.computeOnClient(client -> client.gui.screen() instanceof FadeScreen) && fadeTicks[0] < 600) {
            context.waitTick();
            fadeTicks[0]++;
            int framesLeft = context.computeOnClient(SeamlessLoadingScreenClientTest::fadeFramesLeft);
            if (fadeMiddle == null && framesLeft >= 6 && framesLeft <= 14) {
                LOGGER.info("Taking the mid-fade screenshot with {} of 20 fade frames left", framesLeft);
                fadeMiddle = context.takeScreenshot("sls-fade-middle");
            }
        }
        check(fadeMiddle != null, "a screenshot was taken during the fade");
        LOGGER.info("The fade screen was open for {} ticks", fadeTicks[0]);
        context.waitFor(client -> client.gui.screen() == null && client.level != null, 600);
        check(!context.computeOnClient(client -> ScreenshotLoader.inFade), "the fade ends and returns to the game");
        check(!context.computeOnClient(client -> ScreenshotLoader.shouldReplaceBackground()), "background replacement ends in game");
        Path afterFade = context.takeScreenshot("sls-after-fade");
        // The health bar is not in the saved screenshot. It is covered when the fade starts, shows
        // through part way during the fade, and is fully visible after it. The hearts are red over
        // green grass, so the red minus green value tracks how much of the bar shows.
        int heartsStart = redness(meanColor(fadeStart, 246, 404, 158, 12));
        int heartsMiddle = redness(meanColor(fadeMiddle, 246, 404, 158, 12));
        int heartsAfter = redness(meanColor(afterFade, 246, 404, 158, 12));
        float progress = (heartsMiddle - heartsStart) / (float) (heartsAfter - heartsStart);
        LOGGER.info("Health bar red minus green: start {}, middle {}, after {}", heartsStart, heartsMiddle, heartsAfter);
        check(heartsAfter - heartsStart > 40, "the fade start covers the health bar");
        check(progress > 0.2f && progress < 0.9f, "the screenshot is partly transparent during the fade (" + progress + " of the way)");

        // Leave again so the test ends on the title screen with the world saved.
        leaveThroughPauseMenu(context);

        // The settings key opens the YACL config screen.
        context.runOnClient(SeamlessLoadingScreen::openSettingsScreen);
        context.waitTicks(5);
        String configScreen = context.computeOnClient(client -> client.gui.screen() == null ? "none" : client.gui.screen().getClass().getName());
        context.runOnClient(client -> SeamlessLoadingScreenConfig.get().enableScreenshotBlur = false);
        check(configScreen.startsWith("dev.isxander.yacl3"), "the settings open the YACL config screen (" + configScreen + ")");
        context.takeScreenshot("sls-config-screen");
        context.setScreen(TitleScreen::new);
        LOGGER.info("All Seamless Loading Screen checks passed");
    }

    private static void leaveThroughPauseMenu(ClientGameTestContext context) {
        context.runOnClient(client -> client.pauseGame(false));
        context.waitTicks(2);
        context.clickScreenButton("menu.returnToMenu");
        context.waitFor(client -> client.level == null && client.gui.screen() instanceof TitleScreen, 1200);
        context.waitTicks(5);
    }

    private static int fadeFramesLeft(Minecraft client) {
        if (!(client.gui.screen() instanceof FadeScreen screen)) return -1;
        try {
            Field frames = FadeScreen.class.getDeclaredField("frames");
            frames.setAccessible(true);
            return frames.getInt(screen);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static WorldSelectionList worldList(Minecraft client) {
        if (!(client.gui.screen() instanceof SelectWorldScreen screen)) return null;
        for (var child : screen.children()) {
            if (child instanceof WorldSelectionList list) return list;
        }
        return null;
    }

    private static WorldSelectionList.WorldListEntry firstWorld(WorldSelectionList list) {
        for (var entry : list.children()) {
            if (entry instanceof WorldSelectionList.WorldListEntry worldEntry) return worldEntry;
        }
        return null;
    }

    private static int distinctColors(Path file) {
        try (InputStream in = Files.newInputStream(file); NativeImage image = NativeImage.read(in)) {
            LOGGER.info("Screenshot size: {}x{}", image.getWidth(), image.getHeight());
            Set<Integer> colors = new HashSet<>();
            for (int y = 0; y < image.getHeight(); y += 8) {
                for (int x = 0; x < image.getWidth(); x += 8) {
                    colors.add(image.getPixel(x, y));
                }
            }
            return colors.size();
        } catch (IOException e) {
            throw new AssertionError("Could not read " + file, e);
        }
    }

    private static int meanColor(Path file, int x0, int y0, int w, int h) {
        try (InputStream in = Files.newInputStream(file); NativeImage image = NativeImage.read(in)) {
            long r = 0, g = 0, b = 0;
            for (int y = y0; y < y0 + h; y++) {
                for (int x = x0; x < x0 + w; x++) {
                    int c = image.getPixel(x, y);
                    r += red(c);
                    g += (c >> 8) & 0xFF;
                    b += blue(c);
                }
            }
            int n = w * h;
            return (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
        } catch (IOException e) {
            throw new AssertionError("Could not read " + file, e);
        }
    }

    private static int red(int color) {
        return (color >> 16) & 0xFF;
    }

    private static int blue(int color) {
        return color & 0xFF;
    }

    private static int redness(int color) {
        return red(color) - ((color >> 8) & 0xFF);
    }

    private static void deleteIfExists(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError("Check failed: " + message);
        LOGGER.info("Check passed: {}", message);
    }
}
