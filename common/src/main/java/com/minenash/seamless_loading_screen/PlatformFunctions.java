package com.minenash.seamless_loading_screen;

import com.minenash.seamless_loading_screen.fabric.PlatformFunctionsImpl;

import java.nio.file.Path;

/**
 * The 26.4 build has no Architectury step, so these calls go straight to the Fabric implementation.
 */
public class PlatformFunctions {

    /**
     * This is our actual method to {@link PlatformFunctions#getConfigDirectory()}.
     */
    public static Path getConfigDirectory() {
        return PlatformFunctionsImpl.getConfigDirectory();
    }

    public static boolean isClientEnv() {
        return PlatformFunctionsImpl.isClientEnv();
    }

    //---

    public static Path getGameDir() {
        return PlatformFunctionsImpl.getGameDir();
    }

    public static boolean isDevEnv() {
        return PlatformFunctionsImpl.isDevEnv();
    }
}
