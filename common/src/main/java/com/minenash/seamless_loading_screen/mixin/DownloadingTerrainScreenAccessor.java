package com.minenash.seamless_loading_screen.mixin;

import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The terrain screen was merged into {@link LevelLoadingScreen} in 26.4.
 */
@Mixin(LevelLoadingScreen.class)
public interface DownloadingTerrainScreenAccessor {

    @Accessor("loadTracker")
    LevelLoadTracker sls$loadTracker();
}
