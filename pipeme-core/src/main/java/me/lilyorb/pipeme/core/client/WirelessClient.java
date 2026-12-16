package me.lilyorb.pipeme.core.client;

import me.lilyorb.pipeme.core.PipeCore;
import me.lilyorb.pipeme.core.client.WirelessScreen;
import me.lilyorb.pipeme.core.wireless.WirelessMenu;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = PipeCore.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WirelessClient {
    private WirelessClient() {
    }
    @SubscribeEvent
    public static void setup(final FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            if (!PipeCore.menusConfigured()) return;
            WirelessScreen.configure(new net.minecraft.resources.ResourceLocation(
                    PipeCore.CONTENT_NAMESPACE, "textures/gui/wireless.png"));
            MenuScreens.register(PipeCore.wirelessMenu(), WirelessScreen::new);
        });
    }
}
