package com.minenash.seamless_loading_screen.mixin;

import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(DebugScreenOverlay.class)
public interface DebugHudAccesor {

    @Accessor("renderProfilerChart")
    void seamless$renderingChartVisible(boolean value);

    @Accessor("renderFpsCharts")
    void seamless$renderingAndTickChartsVisible(boolean value);
}
