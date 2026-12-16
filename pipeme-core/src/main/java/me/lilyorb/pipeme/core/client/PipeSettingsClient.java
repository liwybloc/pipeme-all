package me.lilyorb.pipeme.core.client;

import me.lilyorb.pipeme.core.PipeCore;
import me.lilyorb.pipeme.core.menu.PipeSettingsPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = PipeCore.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class PipeSettingsClient {
    private PipeSettingsClient() {
    }
    @SubscribeEvent
    public static void setup(final FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            if (!PipeCore.menusConfigured()) return;
            MenuScreens.register(PipeCore.settingsMenu(), PipeSettingsScreen::new);
            me.lilyorb.pipeme.core.client.WrenchScreen.register(PipeCore.wrenchMenu());
        });
    }
    public static void update(final PipeSettingsPackets.State state) {
        if (Minecraft.getInstance().screen instanceof final PipeSettingsScreen screen
                && screen.getMenu().containerId == state.menu())
            screen.sync(state);
    }
}
