package me.lilyorb.pipeme;

import me.lilyorb.pipeme.core.wireless.TeamAccess;
import me.lilyorb.pipeme.core.wireless.WirelessMenu;
import me.lilyorb.pipeme.core.wireless.WirelessPackets;
import me.lilyorb.pipeme.core.PipeConfig;
import me.lilyorb.pipeme.core.routing.VisualRouting;

import me.lilyorb.pipeme.core.routing.VisualSync;

import me.lilyorb.pipeme.block.PipeBlock;
import me.lilyorb.pipeme.block.WirelessPipeBlock;
import me.lilyorb.pipeme.wireless.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import me.lilyorb.pipeme.core.item.PipeWrenchItem;
import me.lilyorb.pipeme.core.item.PipeUpgrade;
import me.lilyorb.pipeme.transport.PipeTier;
import me.lilyorb.pipeme.core.crafting.InfinityEnabledCondition;
import net.minecraftforge.common.crafting.CraftingHelper;
import me.lilyorb.pipeme.network.ResourceType;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.Optional;

@Mod(PipeMe.MODID)
public final class PipeMe {

    public static final String MODID = "pipeme";

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MODID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, MODID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final RegistryObject<PipeBlock> ITEM_PIPE = registerPipe("item_pipe", ResourceType.ITEM, MapColor.METAL);
    public static final RegistryObject<PipeBlock> FLUID_PIPE = registerPipe("fluid_pipe", ResourceType.FLUID, MapColor.COLOR_ORANGE);
    public static final RegistryObject<PipeBlock> ENERGY_PIPE = registerPipe("energy_pipe", ResourceType.ENERGY, MapColor.GOLD);
    public static final Optional<RegistryObject<PipeBlock>> GAS_PIPE = ModList.get().isLoaded("mekanism")
            ? Optional.of(registerPipe("gas_pipe", ResourceType.CHEMICAL, MapColor.COLOR_GREEN))
            : Optional.empty();

    public static final RegistryObject<WirelessPipeBlock> WIRELESS_ITEM = registerWireless("wireless_item_pipe", ResourceType.ITEM, MapColor.METAL);
    public static final RegistryObject<WirelessPipeBlock> WIRELESS_FLUID = registerWireless("wireless_fluid_pipe", ResourceType.FLUID, MapColor.COLOR_ORANGE);
    public static final RegistryObject<WirelessPipeBlock> WIRELESS_ENERGY = registerWireless("wireless_energy_pipe", ResourceType.ENERGY, MapColor.GOLD);
    public static final Optional<RegistryObject<WirelessPipeBlock>> WIRELESS_GAS = ModList.get().isLoaded("mekanism")
            ? Optional.of(registerWireless("wireless_gas_pipe", ResourceType.CHEMICAL, MapColor.COLOR_GREEN)) : Optional.empty();
    public static final java.util.EnumMap<PipeTier, RegistryObject<PipeBlock>> TIER_PIPES = new java.util.EnumMap<>(PipeTier.class);
    public static final java.util.EnumMap<PipeTier, RegistryObject<WirelessPipeBlock>> TIER_WIRELESS = new java.util.EnumMap<>(PipeTier.class);
    static {
        for (final PipeTier tier : PipeTier.values()) {
            final String name = tier == PipeTier.NONE ? "pipe" : tier.id() + "_pipe";
            final RegistryObject<PipeBlock> pipe = BLOCKS.register(name,() -> new PipeBlock(tier,pipeProperties()));
            TIER_PIPES.put(tier,pipe);
            ITEMS.register(name,() -> new me.lilyorb.pipeme.core.item.TierPipeItem(pipe.get(),tier));
            final String wirelessName = "wireless_" + name;
            final RegistryObject<WirelessPipeBlock> wireless = BLOCKS.register(wirelessName,() -> new WirelessPipeBlock(tier,pipeProperties()));
            TIER_WIRELESS.put(tier,wireless);
            ITEMS.register(wirelessName,() -> new me.lilyorb.pipeme.core.item.TierPipeItem(wireless.get(),tier));
        }
    }
    private static BlockBehaviour.Properties pipeProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5F,6.0F)
                .sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion();
    }
    public static final RegistryObject<BlockEntityType<me.lilyorb.pipeme.interop.ConduitEntity>> CONDUIT_ENTITY = BLOCK_ENTITIES.register("conduit_port", () -> {
        final java.util.List<Block> blocks = new java.util.ArrayList<>(java.util.List.of(ITEM_PIPE.get(),FLUID_PIPE.get(),ENERGY_PIPE.get()));
        GAS_PIPE.ifPresent(block -> blocks.add(block.get()));
        TIER_PIPES.values().forEach(block -> blocks.add(block.get()));
        return BlockEntityType.Builder.of(me.lilyorb.pipeme.interop.ConduitEntity::new,blocks.toArray(new Block[0])).build(null);
    });

    public static final RegistryObject<BlockEntityType<WirelessPipeEntity>> WIRELESS_ENTITY = BLOCK_ENTITIES.register("wireless_pipe", () -> {
        final java.util.List<Block> blocks = new java.util.ArrayList<>(java.util.List.of(WIRELESS_ITEM.get(), WIRELESS_FLUID.get(), WIRELESS_ENERGY.get()));
        WIRELESS_GAS.ifPresent(block -> blocks.add(block.get()));
        TIER_WIRELESS.values().forEach(block -> blocks.add(block.get()));
        return BlockEntityType.Builder.of(WirelessPipeEntity::new, blocks.toArray(new Block[0])).build(null);
    });
    public static final RegistryObject<MenuType<me.lilyorb.pipeme.core.item.WrenchMenu>> WRENCH_MENU = MENUS.register("wrench_me",() -> IForgeMenuType.create(me.lilyorb.pipeme.core.item.WrenchMenu::client));
    public static final RegistryObject<MenuType<me.lilyorb.pipeme.menu.PipeSettingsMenu>> PIPE_SETTINGS_MENU = MENUS.register("pipe_settings", () -> IForgeMenuType.create(me.lilyorb.pipeme.menu.PipeSettingsMenu::client));
    public static final RegistryObject<MenuType<WirelessMenu>> WIRELESS_MENU = MENUS.register("wireless_pipe", () -> IForgeMenuType.create(WirelessMenu::client));

    public static final RegistryObject<Item> PIPE_WRENCH = ITEMS.register("pipe_wrench", () -> new PipeWrenchItem(new Item.Properties().stacksTo(1)));

    public static final java.util.EnumMap<PipeTier, RegistryObject<Item>> UPGRADES = registerUpgrades();

    private static java.util.EnumMap<PipeTier, RegistryObject<Item>> registerUpgrades() {
        final java.util.EnumMap<PipeTier, RegistryObject<Item>> upgrades = new java.util.EnumMap<>(PipeTier.class);
        for (final PipeTier tier : PipeTier.values()) if (tier != PipeTier.NONE) {
            upgrades.put(tier, ITEMS.register(tier.id() + "_upgrade", () -> new PipeUpgrade(tier)));
        }
        return upgrades;
    }

    public static final RegistryObject<CreativeModeTab> PIPE_TAB = CREATIVE_MODE_TABS.register("pipes", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.pipeme.pipes"))
            .icon(() -> TIER_PIPES.get(PipeTier.NONE).get().asItem().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(PIPE_WRENCH.get());
                TIER_PIPES.forEach((tier,pipe) -> {
                    if (!tier.infinite() || PipeConfig.INFINITY.get()) output.accept(pipe.get());
                    if (tier == PipeTier.NONE) {
                        output.accept(me.lilyorb.pipeme.core.item.TierPipeItem.stack(pipe.get().asItem(),PipeBlock.Variant.EPHEMERAL));
                        output.accept(me.lilyorb.pipeme.core.item.TierPipeItem.stack(pipe.get().asItem(),PipeBlock.Variant.FUNCTIONAL));
                    }
                });
                TIER_WIRELESS.forEach((tier,pipe) -> { if (!tier.infinite() || PipeConfig.INFINITY.get()) output.accept(pipe.get()); });
                UPGRADES.forEach((tier, item) -> { if (!tier.infinite() || PipeConfig.INFINITY.get()) output.accept(item.get()); });
            })
            .build());

    public PipeMe() {
        PipeUpgrade.configure(me.lilyorb.pipeme.network.ResourceType::values,
                kind -> kind != me.lilyorb.pipeme.network.ResourceType.CHEMICAL || net.minecraftforge.fml.ModList.get().isLoaded("mekanism"));
        me.lilyorb.pipeme.core.item.WrenchMenu.configure(WRENCH_MENU);
        me.lilyorb.pipeme.core.item.PipeWrenchItem.configure(new me.lilyorb.pipeme.core.item.PipeWrenchItem.Actions() {
            @Override public void openMenu(final net.minecraft.server.level.ServerPlayer player, final net.minecraft.world.InteractionHand hand) {
                me.lilyorb.pipeme.core.item.WrenchMenu.open(player,hand);
            }
            @Override public boolean mayManage(final net.minecraft.server.level.ServerPlayer player, final net.minecraft.core.BlockPos position) {
                return !(player.serverLevel().getBlockEntity(position) instanceof final WirelessPipeEntity wireless) || wireless.canManage(player);
            }
            @Override public net.minecraft.core.Direction face(final net.minecraft.world.item.context.UseOnContext context) {
                return PipeUpgrade.face(context);
            }
        });
        me.lilyorb.pipeme.core.PipeEvents.configure(new me.lilyorb.pipeme.core.PipeEvents.Wrench() {
            @Override public boolean wrench(final ItemStack stack) { return me.lilyorb.pipeme.core.item.WrenchSettings.wrench(stack); }
            @Override public boolean instant(final net.minecraft.world.entity.player.Player player, final ItemStack stack) { return me.lilyorb.pipeme.core.item.WrenchSettings.instant(player,stack); }
            @Override public net.minecraft.world.InteractionResult configure(final net.minecraft.world.item.context.UseOnContext context) {
                return PipeWrenchItem.configure(context);
            }
        });
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(me.lilyorb.pipeme.core.PipeEvents.class);
        me.lilyorb.pipeme.core.block.PipeBlock.configure(new me.lilyorb.pipeme.core.block.PipeBlock.Platform() {
            @Override public PipeBlock.Variant variant(final ItemStack stack) {
                return stack.getItem() instanceof me.lilyorb.pipeme.core.item.TierPipeItem ? me.lilyorb.pipeme.core.item.TierPipeItem.variant(stack) : PipeBlock.Variant.FUNCTIONAL;
            }
            @Override public ItemStack stack(final Item item, final PipeBlock.Variant variant) { return me.lilyorb.pipeme.core.item.TierPipeItem.stack(item,variant); }
            @Override public net.minecraft.world.level.block.entity.BlockEntity endpoint(final net.minecraft.core.BlockPos position, final net.minecraft.world.level.block.state.BlockState state) {
                return new me.lilyorb.pipeme.interop.ConduitEntity(position,state);
            }
            @Override public net.minecraft.world.level.block.entity.BlockEntity wirelessEntity(final net.minecraft.core.BlockPos position, final net.minecraft.world.level.block.state.BlockState state) {
                return new WirelessPipeEntity(position,state);
            }
            @Override public boolean passThrough(final ItemStack stack) {
                return me.lilyorb.pipeme.core.item.WrenchSettings.wrench(stack) || stack.getItem() instanceof PipeUpgrade;
            }
            @Override public boolean openSettings(final net.minecraft.server.level.ServerPlayer viewer, final net.minecraft.core.BlockPos position, final int face) {
                return me.lilyorb.pipeme.menu.PipeSettingsMenu.open(viewer,position,face);
            }
        });
        me.lilyorb.pipeme.core.network.PipeManager.configure(new me.lilyorb.pipeme.transport.PipeProtocol());
        me.lilyorb.pipeme.core.network.PipeSavedData.configure(new me.lilyorb.pipeme.core.network.PipeSavedData.Codec() {
            private final ResourceType[] kinds = ResourceType.values();
            @Override public me.lilyorb.pipeme.core.transport.ResourceKind[] kinds() { return this.kinds; }
            @Override public me.lilyorb.pipeme.core.transport.ResourceKind sharedKind() { return ResourceType.ITEM; }
            @Override public me.lilyorb.pipeme.core.transport.ResourceAdapter adapter(final me.lilyorb.pipeme.core.transport.ResourceKind kind) { return me.lilyorb.pipeme.transport.Adapters.get(kind); }
            @Override public int tier(final int id) { return PipeTier.fromId(id).ordinal(); }
            @Override public int upgradeTier(final ItemStack stack) {
                return stack.getItem() instanceof final PipeUpgrade upgrade ? upgrade.tier().ordinal() : -1;
            }
        });
        me.lilyorb.pipeme.core.network.PipeRuntime.configure(me.lilyorb.pipeme.core.network.PipeManager::get,
                new me.lilyorb.pipeme.core.network.PipeRuntime.RoutingSettings() {
                    @Override public int visualMicros() { return PipeConfig.VISUAL_MICROS.get(); }
                    @Override public int startupMicros() { return PipeConfig.VISUAL_STARTUP_MICROS.get(); }
                    @Override public int visualSteps() { return PipeConfig.VISUAL_STEPS.get(); }
                    @Override public boolean diagnostics() { return PipeConfig.DIAGNOSTICS.get(); }
                });
        final IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        CREATIVE_MODE_TABS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        MENUS.register(modEventBus);
        WirelessMenu.configure(WIRELESS_MENU::get);
        WirelessPackets.register(new net.minecraft.resources.ResourceLocation(MODID,"wireless"));
        me.lilyorb.pipeme.core.routing.VisualSync.register(new net.minecraft.resources.ResourceLocation(MODID,"visuals"),me.lilyorb.pipeme.core.routing.VisualRouting::watching);
        me.lilyorb.pipeme.menu.PipeSettingsPackets.register();
        if (ModList.get().isLoaded("ftbteams")) TeamAccess.configure(new TeamAccess.Teams() {
            @Override public java.util.UUID team(final net.minecraft.server.level.ServerPlayer player) { return me.lilyorb.pipeme.integration.FTBTeamAccess.team(player); }
            @Override public boolean member(final java.util.UUID team, final net.minecraft.server.level.ServerPlayer player) { return me.lilyorb.pipeme.integration.FTBTeamAccess.member(team,player); }
            @Override public boolean exists(final java.util.UUID team) { return me.lilyorb.pipeme.integration.FTBTeamAccess.exists(team); }
            @Override public String name(final java.util.UUID team) { return me.lilyorb.pipeme.integration.FTBTeamAccess.name(team); }
            @Override public void register() { me.lilyorb.pipeme.integration.FTBTeamAccess.register(); }
        });
        TeamAccess.register();
        CraftingHelper.register(new InfinityEnabledCondition());
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, PipeConfig.SPEC);
    }

    private static RegistryObject<WirelessPipeBlock> registerWireless(final String name, final ResourceType type, final MapColor color) {
        final RegistryObject<WirelessPipeBlock> block = BLOCKS.register(name, () -> new WirelessPipeBlock(type, BlockBehaviour.Properties.of()
                .mapColor(color).strength(1.5F,6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion()));
        ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    private static RegistryObject<PipeBlock> registerPipe(final String name, final ResourceType type, final MapColor color) {
        final RegistryObject<PipeBlock> pipe = BLOCKS.register(name, () -> new PipeBlock(type, BlockBehaviour.Properties.of()
                .mapColor(color)
                .strength(1.5F, 6.0F)
                .sound(SoundType.METAL)
                .requiresCorrectToolForDrops()
                .noOcclusion()));
        ITEMS.register(name, () -> new BlockItem(pipe.get(), new Item.Properties()));
        return pipe;
    }
}
