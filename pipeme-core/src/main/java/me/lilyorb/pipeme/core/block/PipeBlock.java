package me.lilyorb.pipeme.core.block;

import java.util.Objects;
import me.lilyorb.pipeme.core.network.PipeBlockAccess;
import me.lilyorb.pipeme.core.network.PipeConduitAccess;
import me.lilyorb.pipeme.core.transport.PipeRate;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

public class PipeBlock extends BasePipeBlock implements PipeBlockAccess, net.minecraft.world.level.block.EntityBlock {
    public interface Platform {
        Variant variant(ItemStack stack);
        ItemStack stack(Item item, Variant variant);
        BlockEntity endpoint(BlockPos position, BlockState state);
        BlockEntity wirelessEntity(BlockPos position, BlockState state);
        boolean passThrough(ItemStack stack);
        boolean openSettings(ServerPlayer viewer, BlockPos position, int face);
    }
    private static Platform platform;
    protected static Platform platform() {
        return platform;
    }
    public static void configure(final Platform value) {
        if (platform != null) throw new IllegalStateException("Pipe block already configured");
        platform = Objects.requireNonNull(value);
    }

    private final ResourceKind resourceType;
    private final PipeRate tier;
    public PipeBlock(final ResourceKind resourceType, final PipeRate tier, final BlockBehaviour.Properties properties) {
        super(properties);
        this.resourceType = Objects.requireNonNull(resourceType);
        this.tier = tier;
    }
    @Override
    public boolean universal() {
        return this.tier != null;
    }
    @Override
    public PipeRate tier() {
        return this.tier;
    }
    @Override
    public int connectionTier() {
        return this.tier == null ? 0 : this.tier.ordinal() + 1;
    }
    @Override
    public ResourceKind resourceType() {
        return this.resourceType;
    }
    protected boolean wireless() {
        return false;
    }
    @Override
    public BlockEntity newBlockEntity(final BlockPos position, final BlockState state) {
        for (final var face : FACES) {
            final Connection connection = state.getValue(face);
            if (connection == Connection.PROVIDER || connection == Connection.DESTINATION)
                return platform.endpoint(position, state);
        }
        return null;
    }
    @Override
    public BlockState getStateForPlacement(final BlockPlaceContext context) {
        return this.defaultBlockState()
                .setValue(VARIANT, platform.variant(context.getItemInHand()))
                .setValue(WATERLOGGED,
                        context.getLevel().getFluidState(context.getClickedPos()).getType()
                                == net.minecraft.world.level.material.Fluids.WATER);
    }
    @Override
    public ItemStack getCloneItemStack(final BlockGetter level, final BlockPos pos, final BlockState state) {
        return platform.stack(this.asItem(), state.getValue(VARIANT));
    }
    @Override
    protected boolean openSettings(final ServerPlayer viewer, final BlockPos position, final int face) {
        return platform.openSettings(viewer, position, face);
    }
    @Override
    public void onPlace(final @NotNull BlockState state, final @NotNull Level level, final @NotNull BlockPos pos,
            final @NotNull BlockState old, final boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (this.wireless()) return;
        boolean endpoint = false;
        for (final var face : FACES)
            endpoint |= state.getValue(face) == Connection.PROVIDER || state.getValue(face) == Connection.DESTINATION;
        if (!endpoint && level.getBlockEntity(pos) instanceof PipeConduitAccess) level.removeBlockEntity(pos);
    }
}
