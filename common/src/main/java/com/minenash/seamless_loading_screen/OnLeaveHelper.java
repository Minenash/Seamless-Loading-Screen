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
        if (ScreenshotLoader.displayMode == DisplayMode.FREEZE) {
            runnable.run();
            return;
        }

        attemptScreenShot = true;
        onceFinished = runnable;

        var client = Minecraft.getInstance();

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

        String name = ScreenshotLoader.getFileName();

        // The callback runs during the next frame. Leaving the world from there could start a
        // nested frame, so the work moves to the main task queue.
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), nativeImage -> client.schedule(() -> onScreenshotTaken(name, nativeImage)));
    }

    private static void onScreenshotTaken(String name, NativeImage nativeImage) {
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

        //--

        var resolution = SeamlessLoadingScreenConfig.get().resolution;

        if(resolution != SeamlessLoadingScreenConfig.ScreenshotResolution.Native) {
            var window = Minecraft.getInstance().getWindow();

            window.setWidth(old_FrameBufferWidth);
            window.setHeight(old_FrameBufferHeight);

            client.resizeGui();
        }

        //--

        onceFinished.run();

        onceFinished = () -> {};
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
