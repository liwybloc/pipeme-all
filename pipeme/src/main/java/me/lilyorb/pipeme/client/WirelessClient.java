package me.lilyorb.pipeme.client;

import me.lilyorb.pipeme.PipeMe;
import me.lilyorb.pipeme.core.wireless.WirelessMenu;
import me.lilyorb.pipeme.core.client.WirelessScreen;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = PipeMe.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WirelessClient {
    private WirelessClient() { }
    @SubscribeEvent public static void setup(final FMLClientSetupEvent event) { event.enqueueWork(() -> {
        WirelessScreen.configure(new net.minecraft.resources.ResourceLocation(PipeMe.MODID,"textures/gui/wireless.png"));
        MenuScreens.register(PipeMe.WIRELESS_MENU.get(), WirelessScreen::new);
    }); }
}
