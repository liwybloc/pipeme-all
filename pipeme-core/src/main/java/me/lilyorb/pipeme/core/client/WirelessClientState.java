package me.lilyorb.pipeme.core.client;

import me.lilyorb.pipeme.core.wireless.WirelessPackets;
import net.minecraft.client.Minecraft;

public final class WirelessClientState {
    private WirelessClientState() {
    }
    public static void update(final WirelessPackets.State state) {
        if (Minecraft.getInstance().screen instanceof final WirelessScreen screen
                && screen.getMenu().containerId == state.menu())
            screen.sync(state);
    }
}
