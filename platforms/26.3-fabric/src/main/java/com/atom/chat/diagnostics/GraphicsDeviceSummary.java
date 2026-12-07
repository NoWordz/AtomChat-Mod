package com.atom.chat.diagnostics;

import com.mojang.blaze3d.systems.RenderSystem;

/** Queries the active device through Minecraft so the diagnostic works on both render backends. */
public final class GraphicsDeviceSummary {
    private GraphicsDeviceSummary() {}

    public static String describe() {
        var device = RenderSystem.tryGetDevice();
        if (device == null) return "unavailable (graphics device is not initialized)";
        var info = device.getDeviceInfo();
        return info.backendName() + " | " + info.name() + " | " + info.driverInfo() + " | " + info.vendorName();
    }
}
