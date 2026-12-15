package com.minenash.seamless_loading_screen;

import com.minenash.seamless_loading_screen.config.SeamlessLoadingScreenConfig;
import com.minenash.seamless_loading_screen.mixin.DebugHudAccesor;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Util;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * Class used as a helper to deal with taking the screenshot after leaving
 */
public class OnLeaveHelper {

    private static final Logger LOGGER = LogUtils.getLogger();

    public static boolean attemptScreenShot = false;

    /**
     * Game ticks to wait for the screenshot before leaving without it
     */
    private static final int SCREENSHOT_TIMEOUT_TICKS = 100;

    private static boolean capturePending = false;
    private static int ticksWaiting = 0;

    public static Runnable onceFinished = () -> {
    };

    private static int old_FrameBufferWidth = 0;
    private static int old_FrameBufferHeight = 0;

    /**
     * Method to start the screenshot Task and setup the screen for the screenshot
     *
     * @param runnable Tasks to be performed after taking the screenshot
     */
    public static void beginScreenshotTask(Runnable runnable) {
        var client = Minecraft.getInstance();

        // Without a world, such as when a server disconnects the player before the world loads,
        // nothing is drawn to take a screenshot of
        if (ScreenshotLoader.displayMode == DisplayMode.FREEZE || client.level == null) {
            runnable.run();
            return;
        }

        // A screenshot is already on its way, so run this task after the first one
        if (attemptScreenShot || capturePending) {
            Runnable first = onceFinished;
            onceFinished = () -> {
                first.run();
                runnable.run();
            };
            return;
        }

        attemptScreenShot = true;
        ticksWaiting = 0;
        onceFinished = runnable;

        //Change First Person before screenshot
        client.options.setCameraType(CameraType.FIRST_PERSON);

        //Disable F3 menu due to profiler crashing
        if(client.debugEntries.isOverlayVisible()){
            client.debugEntries.toggleDebugOverlay();
        }
//        var debugHudAccess = (DebugHudAccesor) client.inGameHud.getDebugHud();
//        debugHudAccess.seamless$showDebugHud(false);
//        debugHudAccess.seamless$renderingAndTickChartsVisible(false);
//        debugHudAccess.seamless$renderingChartVisible(false);

        var resolution = SeamlessLoadingScreenConfig.get().resolution;

        if(resolution == SeamlessLoadingScreenConfig.ScreenshotResolution.Native) return;

        var window = Minecraft.getInstance().getWindow();

        old_FrameBufferWidth = window.getWidth();
        old_FrameBufferHeight = window.getHeight();

        window.setWidth(resolution.width);
        window.setHeight(resolution.height);

        client.resizeGui();
    }

    /**
     * Inject after World Rendering within {@link GameRenderer#render()}, before the GUI is drawn.
     * The frame is read back from the GPU later, so the rest of the work waits for the image.
     */
    public static void takeScreenShot() {
        var client = Minecraft.getInstance();

        attemptScreenShot = false;
        capturePending = true;

        String name = ScreenshotLoader.getFileName();

        // The callback runs during the next frame. Leaving the world from there could start a
        // nested frame, so the work moves to the main task queue.
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), nativeImage -> client.schedule(() -> onScreenshotTaken(name, nativeImage)));
    }

    /**
     * Called every game tick. If the screenshot has not been taken in time, for example because the world
     * stopped drawing, leave without it so the player is not stuck.
     */
    public static void tick() {
        if (!attemptScreenShot && !capturePending) return;
        if (++ticksWaiting < SCREENSHOT_TIMEOUT_TICKS) return;

        LOGGER.warn("[SeamlessLoadingScreen]: The screenshot was not taken in time, leaving without it");
        attemptScreenShot = false;
        capturePending = false;
        finish();
    }

    private static void onScreenshotTaken(String name, NativeImage nativeImage) {
        // The task already gave up waiting for this screenshot
        if (!capturePending) {
            nativeImage.close();
            return;
        }
        capturePending = false;

        var client = Minecraft.getInstance();

        try {
            File file = new File(name);

            Path path = Path.of(file.getParent());

            if(!Files.exists(path)){
                Files.createDirectories(path);
            }

            if(!file.exists()) {
                file.createNewFile();
            }

            nativeImage.writeToFile(file);

            if (SeamlessLoadingScreenConfig.get().archiveScreenshots) {
                String fileName = "screenshots/worlds/archive/" + name.substring(name.lastIndexOf("/"), name.length() - 4) + "_" + new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(new Date()) + ".png";

                File archiveFile = new File(fileName);

                if (!archiveFile.exists()) archiveFile.createNewFile();

                nativeImage.writeToFile(archiveFile);
            }
        } catch (IOException e) {
            LOGGER.error("[SeamlessLoadingScreen]: Unable to take a screenshot on leaving of a world, such will not be saved! [Name: {}]", name);
            LOGGER.error(e.toString());
        }

        if (SeamlessLoadingScreenConfig.get().updateWorldIcon && client.isLocalServer())
            updateIcon(client.getSingleplayerServer().getWorldScreenshotFile().get().toFile(), nativeImage);
        else
            nativeImage.close();

        finish();
    }

    private static void finish() {
        var client = Minecraft.getInstance();
        var resolution = SeamlessLoadingScreenConfig.get().resolution;

        if(resolution != SeamlessLoadingScreenConfig.ScreenshotResolution.Native) {
            var window = Minecraft.getInstance().getWindow();

            window.setWidth(old_FrameBufferWidth);
            window.setHeight(old_FrameBufferHeight);

            client.resizeGui();
        }

        ticksWaiting = 0;
        Runnable task = onceFinished;
        onceFinished = () -> {};
        task.run();
    }

    private static void updateIcon(File iconFile, NativeImage nativeImage) {
        Util.ioPool().execute(() -> {
            int i = nativeImage.getWidth();
            int j = nativeImage.getHeight();
            int k = 0;
            int l = 0;
            if (i > j) {
                k = (i - j) / 2;
                i = j;
            } else {
                l = (j - i) / 2;
                j = i;
            }

            try (NativeImage nativeImage2 = new NativeImage(64, 64, false)) {
                nativeImage.resizeSubRectTo(k, l, i, j, nativeImage2);
                nativeImage2.writeToFile(iconFile);
            } catch (IOException e) {
                LOGGER.error("[SeamlessLoadingScreen] Unable to update the world icon!", e);
            } finally {
                nativeImage.close();
            }
        });
    }
}
