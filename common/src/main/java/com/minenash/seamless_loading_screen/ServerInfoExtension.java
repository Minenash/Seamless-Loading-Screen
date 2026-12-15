package com.minenash.seamless_loading_screen;

import net.minecraft.client.multiplayer.ServerData;

public interface ServerInfoExtension {

    DisplayMode getDisplayMode();

    void setDisplayMode(DisplayMode mode);

    /**
     * Copies the stored display mode, ignoring the blacklist
     */
    void copyDisplayModeFrom(ServerData other);

}
