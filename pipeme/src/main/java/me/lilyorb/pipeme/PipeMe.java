package me.lilyorb.pipeme;

import me.lilyorb.pipeme.core.CoreContent;
import me.lilyorb.pipeme.core.block.PipeBlock;
import me.lilyorb.pipeme.core.block.WirelessPipeBlock;
import me.lilyorb.pipeme.core.wireless.TeamAccess;
import me.lilyorb.pipeme.network.ResourceType;
import me.lilyorb.pipeme.transport.PipeTier;
import me.lilyorb.pipeme.transport.PipeProtocol;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.RegistryObject;
import java.util.Optional;

@Mod(PipeMe.MODID)
public final class PipeMe {
    public static final String MODID = "pipeme";
    public static final RegistryObject<PipeBlock> ITEM_PIPE = CoreContent.registerPipe("item_pipe", ResourceType.ITEM, MapColor.METAL);
    public static final RegistryObject<PipeBlock> FLUID_PIPE = CoreContent.registerPipe("fluid_pipe", ResourceType.FLUID, MapColor.COLOR_ORANGE);
    public static final RegistryObject<PipeBlock> ENERGY_PIPE = CoreContent.registerPipe("energy_pipe", ResourceType.ENERGY, MapColor.GOLD);
    public static final Optional<RegistryObject<PipeBlock>> GAS_PIPE = ModList.get().isLoaded("mekanism")
            ? Optional.of(CoreContent.registerPipe("gas_pipe", ResourceType.CHEMICAL, MapColor.COLOR_GREEN))
            : Optional.empty();

    public static final RegistryObject<WirelessPipeBlock> WIRELESS_ITEM = CoreContent.registerWireless("wireless_item_pipe", ResourceType.ITEM, MapColor.METAL);
    public static final RegistryObject<WirelessPipeBlock> WIRELESS_FLUID = CoreContent.registerWireless("wireless_fluid_pipe", ResourceType.FLUID, MapColor.COLOR_ORANGE);
    public static final RegistryObject<WirelessPipeBlock> WIRELESS_ENERGY = CoreContent.registerWireless("wireless_energy_pipe", ResourceType.ENERGY, MapColor.GOLD);
    public static final Optional<RegistryObject<WirelessPipeBlock>> WIRELESS_GAS = ModList.get().isLoaded("mekanism")
            ? Optional.of(CoreContent.registerWireless("wireless_gas_pipe", ResourceType.CHEMICAL, MapColor.COLOR_GREEN)) : Optional.empty();
    public PipeMe() {
        if (ModList.get().isLoaded("ftbteams")) TeamAccess.configure(new TeamAccess.Teams() {
            @Override
            public java.util.UUID team(final net.minecraft.server.level.ServerPlayer player) {
                return me.lilyorb.pipeme.integration.FTBTeamAccess.team(player);
            }
            @Override
            public boolean member(final java.util.UUID team, final net.minecraft.server.level.ServerPlayer player) {
                return me.lilyorb.pipeme.integration.FTBTeamAccess.member(team,player);
            }
            @Override
            public boolean exists(final java.util.UUID team) {
                return me.lilyorb.pipeme.integration.FTBTeamAccess.exists(team);
            }
            @Override
            public String name(final java.util.UUID team) {
                return me.lilyorb.pipeme.integration.FTBTeamAccess.name(team);
            }
            @Override
            public void register() {
                me.lilyorb.pipeme.integration.FTBTeamAccess.register();
            }
        });
        CoreContent.install(new PipeProtocol(),java.util.List.of(PipeTier.values()),FMLJavaModLoadingContext.get().getModEventBus());
    }
}
