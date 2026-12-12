package me.lilyorb.pipeme.client;

import me.lilyorb.pipeme.PipeMe;
import me.lilyorb.pipeme.menu.PipeSettingsPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = PipeMe.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class PipeSettingsClient {
    private PipeSettingsClient() { }
    @SubscribeEvent public static void setup(final FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            MenuScreens.register(PipeMe.PIPE_SETTINGS_MENU.get(),PipeSettingsScreen::new);
            me.lilyorb.pipeme.core.client.WrenchScreen.register(PipeMe.WRENCH_MENU.get());
        });
    }
    public static void update(final PipeSettingsPackets.State state) {
        if (Minecraft.getInstance().screen instanceof final PipeSettingsScreen screen && screen.getMenu().containerId == state.menu()) screen.sync(state);
    }
}
