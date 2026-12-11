package me.lilyorb.pipeme.block;

import me.lilyorb.pipeme.item.PipeWrench;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import me.lilyorb.pipeme.item.PipeUpgrade;
import me.lilyorb.pipeme.network.ResourceType;
import me.lilyorb.pipeme.wireless.WirelessPipeEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;

public final class WirelessPipeBlock extends PipeBlock implements EntityBlock {
    private static final VoxelShape[] SHAPES = new VoxelShape[4096];
    static {
        final double min = CORE_MIN + 1, max = CORE_MAX - 1;
        final var core = Block.box(min,min,min,max,max,max);
        final VoxelShape[] arms = {
                Block.box(CORE_MIN,0,CORE_MIN,CORE_MAX,min,CORE_MAX),
                Block.box(CORE_MIN,max,CORE_MIN,CORE_MAX,16,CORE_MAX),
                Block.box(CORE_MIN,CORE_MIN,0,CORE_MAX,CORE_MAX,min),
                Block.box(CORE_MIN,CORE_MIN,max,CORE_MAX,CORE_MAX,16),
                Block.box(0,CORE_MIN,CORE_MIN,min,CORE_MAX,CORE_MAX),
                Block.box(max,CORE_MIN,CORE_MIN,16,CORE_MAX,CORE_MAX)};
        for (int mask = 0; mask < 64; mask++) {
            var shape = core;
            for (int face = 0; face < 6; face++) if ((mask & 1 << face) != 0) shape = Shapes.or(shape,arms[face]);
            SHAPES[mask] = shape;
        }
    }
    @Override public VoxelShape getShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        int connections = 0, ends = 0;
        for (int face = 0; face < 6; face++) {
            final Connection connection = state.getValue(FACES[face]);
            if (connection != Connection.NONE) connections |= 1 << face;
            if (connection == Connection.PROVIDER || connection == Connection.DESTINATION) ends |= 1 << face;
        }
        final int key = connections | ends << 6;
        if (SHAPES[key] == null) SHAPES[key] = Shapes.or(SHAPES[connections],machineEnds(ends));
        return SHAPES[key];
    }
    public WirelessPipeBlock(final ResourceType type, final Properties properties) { super(type, properties); }
    public WirelessPipeBlock(final me.lilyorb.pipeme.transport.PipeTier tier, final Properties properties) { super(tier, properties); }
    @Override public BlockEntity newBlockEntity(final BlockPos position, final BlockState state) { return new WirelessPipeEntity(position, state); }
    @Override public void setPlacedBy(final Level level, final BlockPos pos, final BlockState state, final LivingEntity placer, final ItemStack stack) {
        super.setPlacedBy(level,pos,state,placer,stack);
        if (placer instanceof final ServerPlayer player && level.getBlockEntity(pos) instanceof final WirelessPipeEntity entity) entity.claim(player);
    }
    @Override public InteractionResult use(final BlockState state, final Level level, final BlockPos pos, final Player player, final InteractionHand hand, final BlockHitResult hit) {
        final var item = player.getItemInHand(hand).getItem();
        if (me.lilyorb.pipeme.item.WrenchSettings.wrench(player.getItemInHand(hand)) || item instanceof PipeUpgrade) return InteractionResult.PASS;
        final var offset = hit.getLocation().subtract(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        if (Math.max(Math.abs(offset.x),Math.max(Math.abs(offset.y),Math.abs(offset.z))) > (CORE_MAX - CORE_MIN - 2) / 32.0 + 0.000001) {
            return super.use(state,level,pos,player,hand,hit);
        }
        if (player instanceof final ServerPlayer server && level.getBlockEntity(pos) instanceof final WirelessPipeEntity entity) {
            if (!entity.canManage(server)) { server.displayClientMessage(net.minecraft.network.chat.Component.literal("This wireless pipe belongs to another private scope."), true); return InteractionResult.FAIL; }
            try { entity.claim(server); }
            catch (final IllegalStateException unavailable) { server.displayClientMessage(net.minecraft.network.chat.Component.literal(unavailable.getMessage()), true); return InteractionResult.FAIL; }
            NetworkHooks.openScreen(server, entity, entity::writeMenu);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override public void onRemove(final BlockState state, final Level level, final BlockPos pos, final BlockState next, final boolean moving) {
        if (state.getBlock() != next.getBlock() && !level.isClientSide && level.getBlockEntity(pos) instanceof final WirelessPipeEntity entity) { entity.disconnect(); entity.dropUpgrade(); }
        super.onRemove(state, level, pos, next, moving);
    }
}
