package me.lilyorb.pipeme.core;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import me.lilyorb.pipeme.core.block.PipeBlock;
import me.lilyorb.pipeme.core.item.PipeWrenchItem;
import me.lilyorb.pipeme.core.item.WrenchMenu;
import me.lilyorb.pipeme.core.network.PipeManager;
import me.lilyorb.pipeme.core.network.PipeSavedData;
import me.lilyorb.pipeme.core.routing.VisualRouting;
import me.lilyorb.pipeme.core.routing.VisualSync;
import me.lilyorb.pipeme.core.wireless.WirelessFabric;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public final class PipeEvents {
    public interface Wrench {
        boolean wrench(net.minecraft.world.item.ItemStack stack);
        boolean instant(net.minecraft.world.entity.player.Player player, net.minecraft.world.item.ItemStack stack);
        net.minecraft.world.InteractionResult configure(net.minecraft.world.item.context.UseOnContext context);
    }
    private static Wrench wrench;
    public static void configure(final Wrench value) {
        if (wrench != null) throw new IllegalStateException("Pipe events already configured");
        wrench = java.util.Objects.requireNonNull(value);
    }
    private PipeEvents() {
    }

    @SubscribeEvent
    public static void interact(
            final net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (event.getUseBlock() != net.minecraftforge.eventbus.api.Event.Result.DENY
                && event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND
                && event.getEntity().getMainHandItem().isEmpty()
                && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof PipeBlock) {
            event.setUseBlock(net.minecraftforge.eventbus.api.Event.Result.ALLOW);
        }
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void wrenchMenu(
            final net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getUseBlock() == net.minecraftforge.eventbus.api.Event.Result.DENY
                || event.getUseItem() == net.minecraftforge.eventbus.api.Event.Result.DENY
                || !event.getEntity().isShiftKeyDown() || !(event.getItemStack().getItem() instanceof PipeWrenchItem)
                || PipeWrenchItem.isPipe(event.getLevel().getBlockState(event.getPos())))
            return;
        if (event.getEntity() instanceof final net.minecraft.server.level.ServerPlayer player)
            WrenchMenu.open(player, event.getHand());
        event.setCancellationResult(net.minecraft.world.InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void wrench(final net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (event.getUseBlock() == net.minecraftforge.eventbus.api.Event.Result.DENY
                || event.getUseItem() == net.minecraftforge.eventbus.api.Event.Result.DENY
                || !(event.getLevel().getBlockState(event.getPos()).getBlock() instanceof PipeBlock)
                || !wrench.wrench(event.getItemStack()))
            return;
        final var context = new net.minecraft.world.item.context.UseOnContext(
                event.getEntity(), event.getHand(), event.getHitVec());
        final var result = wrench.configure(context);
        if (result != net.minecraft.world.InteractionResult.PASS) {
            event.setCancellationResult(result);
            event.setCanceled(true);
        }
    }
    @SubscribeEvent
    public static void breakSpeed(final net.minecraftforge.event.entity.player.PlayerEvent.BreakSpeed event) {
        final var player = event.getEntity();
        if (event.getState().getBlock() instanceof PipeBlock && wrench.instant(player, player.getMainHandItem()))
            event.setNewSpeed(1000000);
    }
    @SubscribeEvent
    public static void harvest(final net.minecraftforge.event.entity.player.PlayerEvent.HarvestCheck event) {
        if (event.getTargetBlock().getBlock() instanceof PipeBlock
                && wrench.wrench(event.getEntity().getMainHandItem()))
            event.setCanHarvest(true);
    }

    @SubscribeEvent
    public static void wirelessTick(final TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            me.lilyorb.pipeme.core.wireless.WirelessFabric.tick(event.getServer());
            me.lilyorb.pipeme.core.routing.VisualRouting.tick(event.getServer());
        }
    }
    @SubscribeEvent
    public static void tick(final TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof final ServerLevel level)
            PipeManager.get(level).tick();
    }
    @SubscribeEvent
    public static void load(final ChunkEvent.Load event) {
        if (event.getLevel() instanceof final ServerLevel level && event.getChunk() instanceof final LevelChunk chunk) {
            level.getServer().execute(() -> {
                final LevelChunk current = level.getChunkSource().getChunkNow(chunk.getPos().x, chunk.getPos().z);
                if (current == null || current == chunk) PipeManager.get(level).load(chunk);
            });
        }
    }
    @SubscribeEvent
    public static void chunkUnloaded(final ChunkEvent.Unload event) {
        if (event.getLevel() instanceof final ServerLevel level) {
            final var chunk = event.getChunk();
            final var pos = chunk.getPos();
            level.getServer().execute(() -> {
                final LevelChunk current = level.getChunkSource().getChunkNow(pos.x, pos.z);
                if (current == null || current == chunk) PipeManager.get(level).unload(pos);
            });
        }
    }
    @SubscribeEvent
    public static void levelUnloaded(final LevelEvent.Unload event) {
        if (event.getLevel() instanceof final ServerLevel level) {
            me.lilyorb.pipeme.core.wireless.WirelessFabric.unload(level);
            me.lilyorb.pipeme.core.routing.VisualRouting.unload(level);
            PipeManager.unload(level);
        }
    }
    @SubscribeEvent
    public static void stopped(final ServerStoppedEvent event) {
        me.lilyorb.pipeme.core.routing.VisualRouting.stop(event.getServer());
        PipeManager.shutdown();
        me.lilyorb.pipeme.core.wireless.WirelessFabric.stop(event.getServer());
    }

    @SubscribeEvent
    public static void commands(final RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("pipeme")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("stats").executes(context -> {
                            context.getSource().sendSuccess(
                                    ()
                                            -> Component.literal(
                                                    PipeManager.get(context.getSource().getLevel()).diagnostics() + "; "
                                                    + WirelessFabric.diagnostics(context.getSource().getServer()) + "; "
                                                    + me.lilyorb.pipeme.core.routing.VisualRouting.diagnostics(
                                                            context.getSource().getServer())
                                                    + "; visualPackets="
                                                    + me.lilyorb.pipeme.core.routing.VisualSync.packets),
                                    false);
                            return 1;
                        }))
                        .then(Commands.literal("stress").executes(context -> {
                            final boolean enabled = PipeManager.stressEnabled(!PipeManager.stressEnabled());
                            context.getSource().sendSuccess(()
                                                                    -> Component.literal("Pipe stress timing "
                                                                            + (enabled ? "enabled" : "disabled") + "."),
                                    false);
                            if (enabled) {
                                for (final ServerLevel level : context.getSource().getServer().getAllLevels())
                                    PipeManager.get(level).resetStressDiagnostics();
                            } else {
                                for (final ServerLevel level : context.getSource().getServer().getAllLevels()) {
                                    context.getSource().sendSuccess(
                                            () -> Component.literal(PipeManager.get(level).stressDiagnostics()), false);
                                }
                            }
                            return 1;
                        }))
                        .then(Commands.literal("recovery").executes(context -> {
                            context.getSource().sendSuccess(
                                    ()
                                            -> Component.literal(me.lilyorb.pipeme.core.network.PipeSavedData
                                                            .get(context.getSource().getLevel())
                                                            .recoverySummary()),
                                    false);
                            return 1;
                        }))
                        .then(Commands.literal("validate").executes(context -> {
                            try {
                                PipeManager.get(context.getSource().getLevel()).validate();
                                context.getSource().sendSuccess(
                                        ()
                                                -> Component.literal("Pipe topology and endpoint invariants passed."),
                                        false);
                                return 1;
                            } catch (final IllegalStateException failure) {
                                context.getSource().sendFailure(Component.literal(failure.getMessage()));
                                return 0;
                            }
                        }))
                        .then(Commands.literal("filter").then(Commands.argument("position", BlockPosArgument.blockPos())
                                        .then(Commands.argument("face", StringArgumentType.word())
                                                        .then(Commands.argument("deny", BoolArgumentType.bool())
                                                                        .then(Commands.argument("entry",
                                                                                              StringArgumentType
                                                                                                      .greedyString())
                                                                                        .executes(context -> {
                                                                                            final var position =
                                                                                                    BlockPosArgument.getLoadedBlockPos(
                                                                                                            context,
                                                                                                            "position");
                                                                                            final Direction face =
                                                                                                    Direction.byName(
                                                                                                            StringArgumentType
                                                                                                                    .getString(
                                                                                                                            context,
                                                                                                                            "face"));
                                                                                            final ServerLevel level =
                                                                                                    context.getSource()
                                                                                                            .getLevel();
                                                                                            final String entry =
                                                                                                    StringArgumentType.getString(
                                                                                                            context,
                                                                                                            "entry");
                                                                                            if (face == null
                                                                                                    || !(level.getBlockState(
                                                                                                                      position)
                                                                                                                    .getBlock()
                                                                                                                    instanceof PipeBlock)
                                                                                                    || (!entry.equals(
                                                                                                                "clear")
                                                                                                            && net.minecraft.resources
                                                                                                                            .ResourceLocation
                                                                                                                            .tryParse(
                                                                                                                                    entry.startsWith(
                                                                                                                                            "#")
                                                                                                                                            ? entry.substring(
                                                                                                                                                      1)
                                                                                                                                            : entry)
                                                                                                                    == null)) {
                                                                                                context.getSource().sendFailure(
                                                                                                        Component.literal(
                                                                                                                "Use a "
                                                                                                                + "pipe"
                                                                                                                + " pos"
                                                                                                                + "itio"
                                                                                                                + "n, "
                                                                                                                + "face"
                                                                                                                + " nam"
                                                                                                                + "e "
                                                                                                                + "and "
                                                                                                                + "reso"
                                                                                                                + "urce"
                                                                                                                + " ID,"
                                                                                                                + " #"
                                                                                                                + "tag,"
                                                                                                                + " or "
                                                                                                                + "clea"
                                                                                                                + "r"
                                                                                                                + "."));
                                                                                                return 0;
                                                                                            }
                                                                                            PipeManager.get(level).filter(
                                                                                                    position,
                                                                                                    face.get3DDataValue(),
                                                                                                    entry.equals(
                                                                                                            "clear")
                                                                                                            ? ""
                                                                                                            : entry,
                                                                                                    BoolArgumentType.getBool(
                                                                                                            context,
                                                                                                            "deny"));
                                                                                            context.getSource().sendSuccess(
                                                                                                    ()
                                                                                                            -> Component.literal(
                                                                                                                    "Pi"
                                                                                                                    + "pe face filter updated."),
                                                                                                    false);
                                                                                            return 1;
                                                                                        })))))));
    }
}
