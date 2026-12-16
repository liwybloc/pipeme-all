package me.lilyorb.pipeme.core;

import net.minecraftforge.fml.common.Mod;

@Mod(PipeCore.MODID)
public final class PipeCore {
    public static final String MODID = "pipeme_core";

    public static final String CONTENT_NAMESPACE = "pipeme";
    private static java.util.function
            .Supplier<net.minecraft.world.inventory.MenuType<me.lilyorb.pipeme.core.menu.PipeSettingsMenu>> settings;
    private static java.util.function
            .Supplier<net.minecraft.world.inventory.MenuType<me.lilyorb.pipeme.core.item.WrenchMenu>> wrench;
    private static java.util.function
            .Supplier<net.minecraft.world.inventory.MenuType<me.lilyorb.pipeme.core.wireless.WirelessMenu>> wireless;
    public static void configureMenus(
            java.util.function.Supplier<
                    net.minecraft.world.inventory.MenuType<me.lilyorb.pipeme.core.menu.PipeSettingsMenu>> settingsMenu,
            java.util.function.Supplier<net.minecraft.world.inventory.MenuType<me.lilyorb.pipeme.core.item.WrenchMenu>>
                    wrenchMenu,
            java.util.function
                    .Supplier<net.minecraft.world.inventory.MenuType<me.lilyorb.pipeme.core.wireless.WirelessMenu>>
                            wirelessMenu) {
        settings = settingsMenu;
        wrench = wrenchMenu;
        wireless = wirelessMenu;
    }
    public static net.minecraft.world.inventory.MenuType<me.lilyorb.pipeme.core.menu.PipeSettingsMenu> settingsMenu() {
        return settings.get();
    }
    public static net.minecraft.world.inventory.MenuType<me.lilyorb.pipeme.core.item.WrenchMenu> wrenchMenu() {
        return wrench.get();
    }
    public static net.minecraft.world.inventory.MenuType<me.lilyorb.pipeme.core.wireless.WirelessMenu> wirelessMenu() {
        return wireless.get();
    }
    public static boolean menusConfigured() {
        return settings != null;
    }
    public PipeCore() {
    }
}
