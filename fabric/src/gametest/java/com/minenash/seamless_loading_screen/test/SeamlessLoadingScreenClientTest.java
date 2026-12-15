package com.minenash.seamless_loading_screen.test;

import com.minenash.seamless_loading_screen.DisplayMode;
import com.minenash.seamless_loading_screen.FadeScreen;
import com.minenash.seamless_loading_screen.OnLeaveHelper;
import com.minenash.seamless_loading_screen.ScreenshotLoader;
import com.minenash.seamless_loading_screen.SeamlessLoadingScreen;
import com.minenash.seamless_loading_screen.ServerInfoExtension;
import com.minenash.seamless_loading_screen.config.SeamlessLoadingScreenConfig;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ManageServerScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.network.chat.Component;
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
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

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
        int[] windowSize = context.computeOnClient(client -> new int[]{client.getWindow().getWidth(), client.getWindow().getHeight()});

        leaveThroughPauseMenu(context);
        check(Files.isRegularFile(file), "leaving the world wrote " + file.getFileName());
        int colors = distinctColors(file);
        check(colors > 16, "the saved screenshot shows the world (" + colors + " colors)");
        int[] windowAfter = context.computeOnClient(client -> new int[]{client.getWindow().getWidth(), client.getWindow().getHeight()});
        check(windowAfter[0] == windowSize[0] && windowAfter[1] == windowSize[1], "the window size is restored after the screenshot (" + windowAfter[0] + "x" + windowAfter[1] + ")");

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

        testLeaveWithoutScreenshot(context);
        testServerDisconnects(context);
        testServerEditSavesDisplayMode(context);
        LOGGER.info("All Seamless Loading Screen checks passed");
    }

    /**
     * A leave task must not wait for a screenshot that can never be taken.
     */
    private static void testLeaveWithoutScreenshot(ClientGameTestContext context) {
        // A server can disconnect the player before any world loads, so there is nothing to take a screenshot of.
        AtomicBoolean ranWithoutWorld = new AtomicBoolean();
        context.runOnClient(client -> OnLeaveHelper.beginScreenshotTask(() -> ranWithoutWorld.set(true)));
        check(ranWithoutWorld.get() && !OnLeaveHelper.attemptScreenShot, "with no world loaded, the leave task runs at once without a screenshot");

        // If the screenshot is never taken, the task gives up and leaves anyway. With no world the render hook
        // never runs, which stands in for a world that stops drawing.
        AtomicBoolean ranAfterTimeout = new AtomicBoolean();
        context.runOnClient(client -> {
            OnLeaveHelper.attemptScreenShot = true;
            OnLeaveHelper.onceFinished = () -> ranAfterTimeout.set(true);
        });
        context.waitTicks(20);
        check(!ranAfterTimeout.get(), "the leave task waits for the screenshot at first");
        context.waitFor(client -> ranAfterTimeout.get(), 200);
        check(!context.computeOnClient(client -> OnLeaveHelper.attemptScreenShot), "a screenshot that never comes is given up and the leave task runs");
    }

    /**
     * The server disconnects the player, the way a kick does.
     */
    private static void testServerDisconnects(ClientGameTestContext context) {
        for (DisplayMode mode : List.of(DisplayMode.FREEZE, DisplayMode.ENABLED)) {
            TestSingleplayerContext world = context.worldBuilder().create();
            world.getConnection().waitForChunksRender();
            String levelId = world.getWorldSave().getSaveDirectory().getFileName().toString();
            context.runOnClient(client -> {
                ScreenshotLoader.setScreenshot(levelId);
                ScreenshotLoader.endBackgroundReplacment();
                ScreenshotLoader.displayMode = mode;
            });
            Path file = context.computeOnClient(client -> client.gameDirectory.toPath().resolve(ScreenshotLoader.getFileName()));
            deleteIfExists(file);

            world.getServer().runOnServer(server -> server.getPlayerList().getPlayers()
                    .forEach(player -> player.connection.disconnect(Component.literal("Disconnected by the gametest"))));
            context.waitFor(client -> client.level == null && client.gui.screen() instanceof DisconnectedScreen, 1200);
            check(true, "a server disconnect in " + mode + " mode leaves the world and shows the disconnect screen");
            if (mode == DisplayMode.FREEZE) {
                check(!Files.exists(file), "a server disconnect in freeze mode takes no screenshot");
            } else {
                check(Files.isRegularFile(file), "a server disconnect takes the screenshot before leaving");
            }
            context.takeScreenshot("sls-disconnected-" + mode.name().toLowerCase());
            context.setScreen(TitleScreen::new);
            context.waitTicks(5);
        }
        context.runOnClient(client -> ScreenshotLoader.displayMode = DisplayMode.ENABLED);
    }

    /**
     * The display mode button on the edit server screen has to be saved with the server.
     */
    private static void testServerEditSavesDisplayMode(ClientGameTestContext context) {
        // An unreachable address, so pinging fails fast and nothing leaves the machine.
        context.runOnClient(client -> {
            ServerList servers = new ServerList(client);
            servers.load();
            while (servers.size() > 0) servers.remove(servers.get(0));
            servers.add(new ServerData("SLS test server", "127.0.0.1:1", ServerData.Type.OTHER), false);
            servers.save();
        });
        context.setScreen(() -> new JoinMultiplayerScreen(new TitleScreen()));
        context.waitFor(client -> serverEntry(client) != null);
        context.runOnClient(client -> serverList(client).setSelected(serverEntry(client)));
        context.clickScreenButton("selectServer.edit");
        context.waitFor(client -> client.gui.screen() instanceof ManageServerScreen);
        // The button label joins several texts, so it is found by its text and clicked with the mouse.
        double[] button = context.computeOnClient(client -> {
            for (var child : client.gui.screen().children()) {
                if (child instanceof Button b && b.getMessage().getString().startsWith("Seamless Screen")) {
                    double scale = (double) client.getWindow().getScreenWidth() / client.getWindow().getGuiScaledWidth();
                    return new double[]{(b.getX() + b.getWidth() / 2.0) * scale, (b.getY() + b.getHeight() / 2.0) * scale};
                }
            }
            throw new AssertionError("The display mode button is not on the edit server screen");
        });
        context.getInput().setCursorPos(button[0], button[1]);
        context.waitTick();
        // Minecraft 26.4 numbers mouse buttons from 1, see MouseButtonInfo.isLeftMouse
        context.getInput().pressMouse(1);
        check(context.computeOnClient(client -> ((ServerInfoExtension) editingServer(client)).getDisplayMode() == DisplayMode.FREEZE), "the display mode button changes the server being edited");
        context.clickScreenButton("gui.done");
        context.waitFor(client -> client.gui.screen() instanceof JoinMultiplayerScreen);
        DisplayMode saved = context.computeOnClient(client -> {
            ServerList servers = new ServerList(client);
            servers.load();
            return ((ServerInfoExtension) servers.get(0)).getDisplayMode();
        });
        check(saved == DisplayMode.FREEZE, "changing the display mode of an existing server is saved (" + saved + ")");
        context.setScreen(TitleScreen::new);
    }

    private static ServerData editingServer(Minecraft client) {
        try {
            Field field = ManageServerScreen.class.getDeclaredField("serverData");
            field.setAccessible(true);
            return (ServerData) field.get(client.gui.screen());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static ServerSelectionList serverList(Minecraft client) {
        if (!(client.gui.screen() instanceof JoinMultiplayerScreen screen)) return null;
        for (var child : screen.children()) {
            if (child instanceof ServerSelectionList list) return list;
        }
        return null;
    }

    private static ServerSelectionList.OnlineServerEntry serverEntry(Minecraft client) {
        ServerSelectionList list = serverList(client);
        if (list == null) return null;
        for (var entry : list.children()) {
            if (entry instanceof ServerSelectionList.OnlineServerEntry online) return online;
        }
        return null;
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
