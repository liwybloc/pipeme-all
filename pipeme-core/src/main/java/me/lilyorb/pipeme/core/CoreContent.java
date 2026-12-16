package me.lilyorb.pipeme.core;

import me.lilyorb.pipeme.core.PipeConfig;
import me.lilyorb.pipeme.core.block.PipeBlock;
import me.lilyorb.pipeme.core.block.WirelessPipeBlock;
import me.lilyorb.pipeme.core.crafting.InfinityEnabledCondition;
import me.lilyorb.pipeme.core.item.PipeUpgrade;
import me.lilyorb.pipeme.core.item.PipeWrenchItem;
import me.lilyorb.pipeme.core.network.PipePlatform;
import me.lilyorb.pipeme.core.routing.VisualRouting;
import me.lilyorb.pipeme.core.routing.VisualSync;
import me.lilyorb.pipeme.core.transport.PipeRate;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import me.lilyorb.pipeme.core.wireless.*;
import me.lilyorb.pipeme.core.wireless.TeamAccess;
import me.lilyorb.pipeme.core.wireless.WirelessMenu;
import me.lilyorb.pipeme.core.wireless.WirelessPackets;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.common.crafting.CraftingHelper;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class CoreContent {
    public static final String MODID = "pipeme";

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MODID);
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, MODID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    private static final java.util.List<RegistryObject<PipeBlock>> LEGACY_PIPES = new java.util.ArrayList<>();
    private static final java.util.List<RegistryObject<WirelessPipeBlock>> LEGACY_WIRELESS =
            new java.util.ArrayList<>();
    public static final java.util.Map<PipeRate, RegistryObject<PipeBlock>> TIER_PIPES = new java.util.LinkedHashMap<>();
    public static final java.util.Map<PipeRate, RegistryObject<WirelessPipeBlock>> TIER_WIRELESS =
            new java.util.LinkedHashMap<>();
    public static final java.util.Map<PipeRate, RegistryObject<Item>> UPGRADES = new java.util.LinkedHashMap<>();
    private static PipePlatform protocol;
    private static PipeRate base;
    private CoreContent() {
    }
    private static void registerTiers(final PipePlatform platform, final java.util.List<? extends PipeRate> tiers) {
        base = tiers.get(0);
        for (final PipeRate tier : tiers) {
            final String name = tier.ordinal() == 0 ? "pipe" : tier.id() + "_pipe";
            final RegistryObject<PipeBlock> pipe =
                    BLOCKS.register(name, () -> new PipeBlock(platform.sharedKind(), tier, pipeProperties()));
            TIER_PIPES.put(tier, pipe);
            ITEMS.register(name, () -> new me.lilyorb.pipeme.core.item.TierPipeItem(pipe.get(), tier));
            final String wirelessName = "wireless_" + name;
            final RegistryObject<WirelessPipeBlock> wireless = BLOCKS.register(
                    wirelessName, () -> new WirelessPipeBlock(platform.sharedKind(), tier, pipeProperties()));
            TIER_WIRELESS.put(tier, wireless);
            ITEMS.register(wirelessName, () -> new me.lilyorb.pipeme.core.item.TierPipeItem(wireless.get(), tier));
            if (tier.ordinal() != 0)
                UPGRADES.put(tier, ITEMS.register(tier.id() + "_upgrade", () -> new PipeUpgrade(tier)));
        }
    }
    private static BlockBehaviour.Properties pipeProperties() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(1.5F, 6.0F)
                .sound(SoundType.METAL)
                .requiresCorrectToolForDrops()
                .noOcclusion();
    }
    public static final RegistryObject<BlockEntityType<me.lilyorb.pipeme.core.network.ConduitEntity>> CONDUIT_ENTITY =
            BLOCK_ENTITIES.register("conduit_port", () -> {
                final java.util.List<Block> blocks = new java.util.ArrayList<>();
                LEGACY_PIPES.forEach(block -> blocks.add(block.get()));
                TIER_PIPES.values().forEach(block -> blocks.add(block.get()));
                return BlockEntityType.Builder
                        .of(me.lilyorb.pipeme.core.network.ConduitEntity::new, blocks.toArray(new Block[0]))
                        .build(null);
            });

    public static final RegistryObject<BlockEntityType<WirelessPipeEntity>> WIRELESS_ENTITY =
            BLOCK_ENTITIES.register("wireless_pipe", () -> {
                final java.util.List<Block> blocks = new java.util.ArrayList<>();
                LEGACY_WIRELESS.forEach(block -> blocks.add(block.get()));
                TIER_WIRELESS.values().forEach(block -> blocks.add(block.get()));
                return BlockEntityType.Builder.of(WirelessPipeEntity::new, blocks.toArray(new Block[0])).build(null);
            });
    public static final RegistryObject<MenuType<me.lilyorb.pipeme.core.item.WrenchMenu>> WRENCH_MENU =
            MENUS.register("wrench_me", () -> IForgeMenuType.create(me.lilyorb.pipeme.core.item.WrenchMenu::client));
    public static final RegistryObject<MenuType<me.lilyorb.pipeme.core.menu.PipeSettingsMenu>> PIPE_SETTINGS_MENU =
            MENUS.register(
                    "pipe_settings", () -> IForgeMenuType.create(me.lilyorb.pipeme.core.menu.PipeSettingsMenu::client));
    public static final RegistryObject<MenuType<WirelessMenu>> WIRELESS_MENU =
            MENUS.register("wireless_pipe", () -> IForgeMenuType.create(WirelessMenu::client));

    public static final RegistryObject<Item> PIPE_WRENCH =
            ITEMS.register("pipe_wrench", () -> new PipeWrenchItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<CreativeModeTab> PIPE_TAB = CREATIVE_MODE_TABS.register("pipes",
            ()
                    -> CreativeModeTab.builder()
                            .title(Component.translatable("itemGroup.pipeme.pipes"))
                            .icon(() -> TIER_PIPES.get(base).get().asItem().getDefaultInstance())
                            .displayItems((parameters, output) -> {
                                output.accept(PIPE_WRENCH.get());
                                TIER_PIPES.forEach((tier, pipe) -> {
                                    if (!tier.infinite() || PipeConfig.INFINITY.get()) output.accept(pipe.get());
                                    if (tier.ordinal() == 0) {
                                        output.accept(me.lilyorb.pipeme.core.item.TierPipeItem.stack(
                                                pipe.get().asItem(), PipeBlock.Variant.EPHEMERAL));
                                        output.accept(me.lilyorb.pipeme.core.item.TierPipeItem.stack(
                                                pipe.get().asItem(), PipeBlock.Variant.FUNCTIONAL));
                                    }
                                });
                                TIER_WIRELESS.forEach((tier, pipe) -> {
                                    if (!tier.infinite() || PipeConfig.INFINITY.get()) output.accept(pipe.get());
                                });
                                UPGRADES.forEach((tier, item) -> {
                                    if (!tier.infinite() || PipeConfig.INFINITY.get()) output.accept(item.get());
                                });
                            })
                            .build());

    public static void install(
            final PipePlatform platform, final java.util.List<? extends PipeRate> tiers, final IEventBus modEventBus) {
        if (protocol != null) throw new IllegalStateException("Pipe implementation already installed");
        if (tiers.isEmpty()) throw new IllegalArgumentException("At least one tier is required");
        final ResourceKind[] kinds = platform.kinds();
        if (kinds.length == 0 || kinds.length > 8)
            throw new IllegalArgumentException("One to eight resource kinds are supported");
        for (int i = 0; i < kinds.length; i++)
            if (kinds[i] == null || kinds[i].ordinal() != i)
                throw new IllegalArgumentException("Resource ordinals must be contiguous");
        if (platform.sharedKind() != kinds[0]) throw new IllegalArgumentException("Shared lane must be ordinal zero");
        for (int i = 0; i < tiers.size(); i++)
            if (tiers.get(i).ordinal() != i) throw new IllegalArgumentException("Tier ordinals must be contiguous");
        protocol = platform;
        registerTiers(platform, tiers);
        me.lilyorb.pipeme.core.PipeCore.configureMenus(PIPE_SETTINGS_MENU, WRENCH_MENU, WIRELESS_MENU);
        PipeUpgrade.configure(platform::kinds, kind -> platform.resourceAvailable(kind.ordinal()));
        me.lilyorb.pipeme.core.item.WrenchMenu.configure(WRENCH_MENU);
        me.lilyorb.pipeme.core.item.PipeWrenchItem.configure(new me.lilyorb.pipeme.core.item.PipeWrenchItem.Actions() {
            @Override
            public void openMenu(final net.minecraft.server.level.ServerPlayer player,
                    final net.minecraft.world.InteractionHand hand) {
                me.lilyorb.pipeme.core.item.WrenchMenu.open(player, hand);
            }
            @Override
            public boolean mayManage(
                    final net.minecraft.server.level.ServerPlayer player, final net.minecraft.core.BlockPos position) {
                return !(player.serverLevel().getBlockEntity(position) instanceof final WirelessPipeEntity wireless)
                        || wireless.canManage(player);
            }
            @Override
            public net.minecraft.core.Direction face(final net.minecraft.world.item.context.UseOnContext context) {
                return PipeUpgrade.face(context);
            }
        });
        me.lilyorb.pipeme.core.PipeEvents.configure(new me.lilyorb.pipeme.core.PipeEvents.Wrench() {
            @Override
            public boolean wrench(final ItemStack stack) {
                return me.lilyorb.pipeme.core.item.WrenchSettings.wrench(stack);
            }
            @Override
            public boolean instant(final net.minecraft.world.entity.player.Player player, final ItemStack stack) {
                return me.lilyorb.pipeme.core.item.WrenchSettings.instant(player, stack);
            }
            @Override
            public net.minecraft.world.InteractionResult configure(
                    final net.minecraft.world.item.context.UseOnContext context) {
                return PipeWrenchItem.configure(context);
            }
        });
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(me.lilyorb.pipeme.core.PipeEvents.class);
        me.lilyorb.pipeme.core.block.PipeBlock.configure(new me.lilyorb.pipeme.core.block.PipeBlock.Platform() {
            @Override
            public PipeBlock.Variant variant(final ItemStack stack) {
                return stack.getItem() instanceof me.lilyorb.pipeme.core.item.TierPipeItem
                        ? me.lilyorb.pipeme.core.item.TierPipeItem.variant(stack)
                        : PipeBlock.Variant.FUNCTIONAL;
            }
            @Override
            public ItemStack stack(final Item item, final PipeBlock.Variant variant) {
                return me.lilyorb.pipeme.core.item.TierPipeItem.stack(item, variant);
            }
            @Override
            public net.minecraft.world.level.block.entity.BlockEntity endpoint(
                    final net.minecraft.core.BlockPos position,
                    final net.minecraft.world.level.block.state.BlockState state) {
                return new me.lilyorb.pipeme.core.network.ConduitEntity(position, state);
            }
            @Override
            public net.minecraft.world.level.block.entity.BlockEntity wirelessEntity(
                    final net.minecraft.core.BlockPos position,
                    final net.minecraft.world.level.block.state.BlockState state) {
                return new WirelessPipeEntity(position, state);
            }
            @Override
            public boolean passThrough(final ItemStack stack) {
                return me.lilyorb.pipeme.core.item.WrenchSettings.wrench(stack)
                        || stack.getItem() instanceof PipeUpgrade;
            }
            @Override
            public boolean openSettings(final net.minecraft.server.level.ServerPlayer viewer,
                    final net.minecraft.core.BlockPos position, final int face) {
                return me.lilyorb.pipeme.core.menu.PipeSettingsMenu.open(viewer, position, face);
            }
        });
        me.lilyorb.pipeme.core.network.PipeManager.configure(platform);
        me.lilyorb.pipeme.core.network.PipeSavedData.configure(
                new me.lilyorb.pipeme.core.network.PipeSavedData.Codec() {
                    @Override
                    public me.lilyorb.pipeme.core.transport.ResourceKind[] kinds() {
                        return platform.kinds();
                    }
                    @Override
                    public me.lilyorb.pipeme.core.transport.ResourceKind sharedKind() {
                        return platform.sharedKind();
                    }
                    @Override
                    public me.lilyorb.pipeme.core.transport.ResourceAdapter adapter(
                            final me.lilyorb.pipeme.core.transport.ResourceKind kind) {
                        return platform.adapter(kind);
                    }
                    @Override
                    public int tier(final int id) {
                        return platform.rate(id).ordinal();
                    }
                    @Override
                    public int upgradeTier(final ItemStack stack) {
                        return stack.getItem() instanceof final PipeUpgrade upgrade ? upgrade.tier().ordinal() : -1;
                    }
                });
        me.lilyorb.pipeme.core.network.PipeRuntime.configure(me.lilyorb.pipeme.core.network.PipeManager::get,
                new me.lilyorb.pipeme.core.network.PipeRuntime.RoutingSettings() {
                    @Override
                    public int visualMicros() {
                        return PipeConfig.VISUAL_MICROS.get();
                    }
                    @Override
                    public int startupMicros() {
                        return PipeConfig.VISUAL_STARTUP_MICROS.get();
                    }
                    @Override
                    public int visualSteps() {
                        return PipeConfig.VISUAL_STEPS.get();
                    }
                    @Override
                    public boolean diagnostics() {
                        return PipeConfig.DIAGNOSTICS.get();
                    }
                });
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        CREATIVE_MODE_TABS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        MENUS.register(modEventBus);
        WirelessMenu.configure(WIRELESS_MENU::get);
        WirelessPackets.register(new net.minecraft.resources.ResourceLocation(MODID, "wireless"));
        me.lilyorb.pipeme.core.routing.VisualSync.register(
                new net.minecraft.resources.ResourceLocation(MODID, "visuals"),
                me.lilyorb.pipeme.core.routing.VisualRouting::watching);
        me.lilyorb.pipeme.core.menu.PipeSettingsPackets.register();
        TeamAccess.register();
        CraftingHelper.register(new InfinityEnabledCondition());
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, PipeConfig.SPEC);
    }

    public static RegistryObject<WirelessPipeBlock> registerWireless(
            final String name, final ResourceKind type, final MapColor color) {
        final RegistryObject<WirelessPipeBlock> block = BLOCKS.register(name,
                ()
                        -> new WirelessPipeBlock(type, null,
                                BlockBehaviour.Properties.of()
                                        .mapColor(color)
                                        .strength(1.5F, 6.0F)
                                        .sound(SoundType.METAL)
                                        .requiresCorrectToolForDrops()
                                        .noOcclusion()));
        ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        LEGACY_WIRELESS.add(block);
        return block;
    }

    public static RegistryObject<PipeBlock> registerPipe(
            final String name, final ResourceKind type, final MapColor color) {
        final RegistryObject<PipeBlock> pipe = BLOCKS.register(name,
                ()
                        -> new PipeBlock(type, null,
                                BlockBehaviour.Properties.of()
                                        .mapColor(color)
                                        .strength(1.5F, 6.0F)
                                        .sound(SoundType.METAL)
                                        .requiresCorrectToolForDrops()
                                        .noOcclusion()));
        ITEMS.register(name, () -> new BlockItem(pipe.get(), new Item.Properties()));
        LEGACY_PIPES.add(pipe);
        return pipe;
    }
}
