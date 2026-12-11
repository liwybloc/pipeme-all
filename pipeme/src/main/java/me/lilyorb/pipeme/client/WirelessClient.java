package me.lilyorb.pipeme.client;

import me.lilyorb.pipeme.PipeMe;
import me.lilyorb.pipeme.wireless.WirelessPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = PipeMe.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WirelessClient {
    private WirelessClient() { }
    @SubscribeEvent public static void setup(final FMLClientSetupEvent event) { event.enqueueWork(() -> MenuScreens.register(PipeMe.WIRELESS_MENU.get(), WirelessScreen::new)); }
    public static void update(final WirelessPackets.State state) {
        if (Minecraft.getInstance().screen instanceof final WirelessScreen screen && screen.getMenu().containerId == state.menu()) screen.sync(state);
    }
}
