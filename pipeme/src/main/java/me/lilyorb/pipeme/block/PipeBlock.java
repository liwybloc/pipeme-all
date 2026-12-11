package me.lilyorb.pipeme.block;

import me.lilyorb.pipeme.network.PipeManager;
import me.lilyorb.pipeme.network.ResourceType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

public class PipeBlock extends Block implements net.minecraft.world.level.block.EntityBlock, net.minecraft.world.level.block.SimpleWaterloggedBlock {
    public enum Connection implements StringRepresentable {
        NONE, CONNECTED, PROVIDER, DESTINATION;
        @Override public @NotNull String getSerializedName() { return this.name().toLowerCase(java.util.Locale.ROOT); }
    }
    public enum Variant implements StringRepresentable {
        NORMAL, EPHEMERAL, FUNCTIONAL;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty WATERLOGGED = net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;
    public static final EnumProperty<Variant> VARIANT = EnumProperty.create("variant",Variant.class);
    public static boolean functional(final BlockState state) { return state.hasProperty(VARIANT) && state.getValue(VARIANT) == Variant.FUNCTIONAL; }
    public static final double CORE_MIN = 4, CORE_MAX = 12, HEAD_MIN = 2.5, HEAD_MAX = 13.5, HEAD_DEPTH = 3;
    @SuppressWarnings("unchecked")
    public static final EnumProperty<Connection>[] FACES = new EnumProperty[]{
            EnumProperty.create("down", Connection.class), EnumProperty.create("up", Connection.class),
            EnumProperty.create("north", Connection.class), EnumProperty.create("south", Connection.class),
            EnumProperty.create("west", Connection.class), EnumProperty.create("east", Connection.class)};
    private static final VoxelShape[] SHAPES = new VoxelShape[4096];
    private static final VoxelShape[] ENDS = new VoxelShape[64];
    private final ResourceType resourceType;
    private final me.lilyorb.pipeme.transport.PipeTier tier;

    static {
        final VoxelShape core = Block.box(4,4,4,12,12,12);
        final VoxelShape[] arms = {Block.box(4,0,4,12,4,12), Block.box(4,12,4,12,16,12),
                Block.box(4,4,0,12,12,4), Block.box(4,4,12,12,12,16),
                Block.box(0,4,4,4,12,12), Block.box(12,4,4,16,12,12)};
        final VoxelShape[] collars = {Block.box(2.5,0,2.5,13.5,3,13.5), Block.box(2.5,13,2.5,13.5,16,13.5),
                Block.box(2.5,2.5,0,13.5,13.5,3), Block.box(2.5,2.5,13,13.5,13.5,16),
                Block.box(0,2.5,2.5,3,13.5,13.5), Block.box(13,2.5,2.5,16,13.5,13.5)};
        for (int mask = 0; mask < 64; mask++) {
            VoxelShape shape = core;
            for (int face = 0; face < 6; face++) if ((mask & (1 << face)) != 0) shape = Shapes.or(shape, arms[face]);
            SHAPES[mask] = shape;
            VoxelShape ends = Shapes.empty();
            for (int face = 0; face < 6; face++) if ((mask & 1 << face) != 0) ends = Shapes.or(ends,collars[face]);
            ENDS[mask] = ends;
        }
    }

    public PipeBlock(final ResourceType resourceType, final BlockBehaviour.Properties properties) {
        this(resourceType, null, properties);
    }
    public PipeBlock(final me.lilyorb.pipeme.transport.PipeTier tier, final BlockBehaviour.Properties properties) {
        this(ResourceType.ITEM, tier, properties);
    }
    protected PipeBlock(final ResourceType resourceType, final me.lilyorb.pipeme.transport.PipeTier tier, final BlockBehaviour.Properties properties) {
        super(properties);
        this.resourceType = resourceType;
        this.tier = tier;
        BlockState state = this.stateDefinition.any();
        for (final EnumProperty<Connection> face : FACES) state = state.setValue(face, Connection.NONE);
        // Missing variant in pre-v3 saved block states retains existing channel behaviour.
        this.registerDefaultState(state.setValue(VARIANT,Variant.FUNCTIONAL).setValue(WATERLOGGED,false));
    }
    @Override public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(final BlockPos position, final BlockState state) {
        for (final var face : FACES) {
            final Connection connection = state.getValue(face);
            if (connection == Connection.PROVIDER || connection == Connection.DESTINATION) return new me.lilyorb.pipeme.interop.ConduitEntity(position,state);
        }
        return null;
    }
    public boolean universal() { return this.tier != null; }
    public me.lilyorb.pipeme.transport.PipeTier tier() { return this.tier; }
    public int connectionTier() { return this.tier == null ? 0 : this.tier.ordinal() + 1; }
    public ResourceType resourceType() { return this.resourceType; }
    @Override protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACES); builder.add(VARIANT); builder.add(WATERLOGGED); }
    @Override public @NotNull VoxelShape getShape(final @NotNull BlockState state, final @NotNull BlockGetter level, final @NotNull BlockPos pos, final @NotNull CollisionContext context) {
        int mask = 0, ends = 0;
        for (int face = 0; face < 6; face++) {
            final Connection connection = state.getValue(FACES[face]);
            if (connection != Connection.NONE) mask |= 1 << face;
            if (connection == Connection.PROVIDER || connection == Connection.DESTINATION) ends |= 1 << face;
        }
        final int key = mask | ends << 6;
        VoxelShape shape = SHAPES[key];
        if (shape == null) { shape = Shapes.or(SHAPES[mask],ENDS[ends]); SHAPES[key] = shape; }
        return shape;
    }
    protected static VoxelShape machineEnds(final int mask) { return ENDS[mask]; }
    @Override public BlockState getStateForPlacement(final net.minecraft.world.item.context.BlockPlaceContext context) {
        return this.defaultBlockState().setValue(VARIANT,context.getItemInHand().getItem() instanceof me.lilyorb.pipeme.item.TierPipeItem
                ? me.lilyorb.pipeme.item.TierPipeItem.variant(context.getItemInHand()) : Variant.FUNCTIONAL)
                .setValue(WATERLOGGED,context.getLevel().getFluidState(context.getClickedPos()).getType() == net.minecraft.world.level.material.Fluids.WATER);
    }
    @Override public net.minecraft.world.level.material.FluidState getFluidState(final BlockState state) {
        return state.getValue(WATERLOGGED) ? net.minecraft.world.level.material.Fluids.WATER.getSource(false) : super.getFluidState(state);
    }
    @Override public BlockState updateShape(final BlockState state, final Direction direction, final BlockState adjacent, final net.minecraft.world.level.LevelAccessor level, final BlockPos position, final BlockPos adjacentPosition) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(position,net.minecraft.world.level.material.Fluids.WATER,net.minecraft.world.level.material.Fluids.WATER.getTickDelay(level));
        return super.updateShape(state,direction,adjacent,level,position,adjacentPosition);
    }
    @Override public VoxelShape getCollisionShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        return state.getValue(VARIANT) == Variant.EPHEMERAL ? Shapes.empty() : getShape(state,level,pos,context);
    }
    @Override public net.minecraft.world.item.ItemStack getCloneItemStack(final BlockGetter level, final BlockPos pos, final BlockState state) {
        return me.lilyorb.pipeme.item.TierPipeItem.stack(this.asItem(),state.getValue(VARIANT));
    }
    public static BlockState visual(final BlockState state, final int packed) {
        BlockState result = state;
        final int connections = (packed | packed >>> 6 | packed >>> 12) & 63;
        final int providers = packed >>> 6 & 63;
        final int destinations = packed >>> 12 & 63;
        for (int face = 0; face < 6; face++) {
            final Connection connection = (providers & 1 << face) != 0 ? Connection.PROVIDER
                    : (destinations & 1 << face) != 0 ? Connection.DESTINATION
                    : (connections & 1 << face) != 0 ? Connection.CONNECTED : Connection.NONE;
            result = result.setValue(FACES[face], connection);
        }
        return result;
    }
    public static Direction face(final BlockState state, final BlockPos position, final net.minecraft.world.phys.Vec3 hit) {
        final net.minecraft.world.phys.Vec3 local = hit.subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(position));
        Direction selected = null;
        double distance = -1;
        for (int face = 0; face < 6; face++) {
            final Connection connection = state.getValue(FACES[face]);
            if (connection != Connection.PROVIDER && connection != Connection.DESTINATION) continue;
            final int axis = face >>> 1;
            final double coordinate = axis == 0 ? local.y : axis == 1 ? local.z : local.x;
            final double first = axis == 0 ? local.x : local.y;
            final double second = axis == 1 ? local.x : local.z;
            if (first < HEAD_MIN / 16 - 0.000001 || first > HEAD_MAX / 16 + 0.000001 || second < HEAD_MIN / 16 - 0.000001 || second > HEAD_MAX / 16 + 0.000001) continue;
            if ((face & 1) == 0 ? coordinate > HEAD_DEPTH / 16 + 0.000001 : coordinate < 1 - HEAD_DEPTH / 16 - 0.000001) continue;
            final double score = Math.abs(coordinate - .5);
            if (score > distance) { selected = Direction.from3DDataValue(face); distance = score; }
        }
        return selected != null ? selected : Direction.getNearest((float) (local.x - .5),(float) (local.y - .5),(float) (local.z - .5));
    }
    @Override public net.minecraft.world.@NotNull InteractionResult use(final @NotNull BlockState state, final @NotNull Level level, final @NotNull BlockPos pos,
                                                                        final net.minecraft.world.entity.player.Player player, final net.minecraft.world.@NotNull InteractionHand hand, final net.minecraft.world.phys.@NotNull BlockHitResult hit) {
        if (!player.getItemInHand(hand).isEmpty()) return net.minecraft.world.InteractionResult.PASS;
        final net.minecraft.world.phys.Vec3 offset = hit.getLocation().subtract(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        if (Math.max(Math.abs(offset.x),Math.max(Math.abs(offset.y),Math.abs(offset.z))) <= 4.0 / 16.0 + 0.000001) return net.minecraft.world.InteractionResult.PASS;
        final int face = face(state,pos,hit.getLocation()).get3DDataValue();
        if (level instanceof final ServerLevel server && player instanceof final net.minecraft.server.level.ServerPlayer viewer) {
            return me.lilyorb.pipeme.menu.PipeSettingsMenu.open(viewer,pos,face) ? net.minecraft.world.InteractionResult.SUCCESS : net.minecraft.world.InteractionResult.PASS;
        }
        return state.getValue(FACES[face]) != Connection.NONE ? net.minecraft.world.InteractionResult.SUCCESS : net.minecraft.world.InteractionResult.PASS;
    }
    @Override public void setPlacedBy(final Level level, final BlockPos position, final BlockState state, final net.minecraft.world.entity.LivingEntity placer, final net.minecraft.world.item.ItemStack stack) {
        super.setPlacedBy(level,position,state,placer,stack);
        if (level instanceof final ServerLevel server) PipeManager.get(server).placed(position,placer);
    }
    @Override public void onPlace(final @NotNull BlockState state, final @NotNull Level level, final @NotNull BlockPos pos, final @NotNull BlockState old, final boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!(this instanceof WirelessPipeBlock)) {
            boolean endpoint = false;
            for (final var face : FACES) endpoint |= state.getValue(face) == Connection.PROVIDER || state.getValue(face) == Connection.DESTINATION;
            if (!endpoint && level.getBlockEntity(pos) instanceof me.lilyorb.pipeme.interop.ConduitEntity) level.removeBlockEntity(pos);
        }
        if (level instanceof final ServerLevel server) {
            if (state.getBlock() != old.getBlock()) PipeManager.get(server).queue(pos);
            else if (state.getValue(VARIANT) != old.getValue(VARIANT)) PipeManager.get(server).variantChanged(pos);
        }
    }
    @Override public void onRemove(final BlockState state, final @NotNull Level level, final @NotNull BlockPos pos, final BlockState next, final boolean moving) {
        if (state.getBlock() != next.getBlock() && level instanceof final ServerLevel server) PipeManager.get(server).removed(pos);
        super.onRemove(state, level, pos, next, moving);
    }
    @Override public void neighborChanged(final @NotNull BlockState state, final @NotNull Level level, final @NotNull BlockPos pos, final @NotNull Block block, final @NotNull BlockPos neighbor, final boolean moving) {
        if (level instanceof final ServerLevel server) PipeManager.get(server).neighbor(pos);
    }
    @Override public void onNeighborChange(final BlockState state, final net.minecraft.world.level.LevelReader level, final BlockPos pos, final BlockPos neighbor) {
        if (level instanceof final ServerLevel server) PipeManager.get(server).neighbor(pos);
    }
}
