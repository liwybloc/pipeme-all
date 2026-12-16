package me.lilyorb.pipeme.core.block;

import me.lilyorb.pipeme.core.transport.PipeRate;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import me.lilyorb.pipeme.core.wireless.WirelessMenuAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkHooks;

public class WirelessPipeBlock extends PipeBlock {
    public WirelessPipeBlock(final ResourceKind type, final PipeRate tier, final Properties properties) {
        super(type, tier, properties);
    }
    @Override
    protected boolean wireless() {
        return true;
    }
    @Override
    public VoxelShape getShape(
            final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        return WirelessPipeGeometry.shape(state);
    }
    @Override
    public BlockEntity newBlockEntity(final BlockPos position, final BlockState state) {
        return platform().wirelessEntity(position, state);
    }
    @Override
    public void setPlacedBy(final Level level, final BlockPos pos, final BlockState state, final LivingEntity placer,
            final ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof final ServerPlayer player
                && level.getBlockEntity(pos) instanceof final WirelessMenuAccess entity)
            entity.claim(player);
    }
    @Override
    public InteractionResult use(final BlockState state, final Level level, final BlockPos pos, final Player player,
            final InteractionHand hand, final BlockHitResult hit) {
        if (platform().passThrough(player.getItemInHand(hand))) return InteractionResult.PASS;
        if (player.isCrouching()) {
            if (player instanceof final ServerPlayer server) return this.openWirelessMenu(server, level, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        final var offset = hit.getLocation().subtract(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        if (Math.max(Math.abs(offset.x), Math.max(Math.abs(offset.y), Math.abs(offset.z)))
                > (CORE_MAX - CORE_MIN - 2) / 32.0 + 0.000001) {
            if (Math.max(Math.abs(offset.x), Math.max(Math.abs(offset.y), Math.abs(offset.z)))
                    <= (CORE_MAX - CORE_MIN) / 32.0 + 0.000001) {
                final int face = face(state, pos, hit.getLocation()).get3DDataValue();
                if (state.getValue(FACES[face]) == Connection.CONNECTED) {
                    if (player instanceof final ServerPlayer server)
                        return this.openSettings(server, pos, face) ? InteractionResult.SUCCESS
                                                                    : InteractionResult.PASS;
                    return InteractionResult.sidedSuccess(level.isClientSide);
                }
            }
            return super.use(state, level, pos, player, hand, hit);
        }
        if (player instanceof final ServerPlayer server) return this.openWirelessMenu(server, level, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    private InteractionResult openWirelessMenu(final ServerPlayer player, final Level level, final BlockPos position) {
        if (!(level.getBlockEntity(position) instanceof final WirelessMenuAccess entity)) return InteractionResult.PASS;
        if (!entity.canManage(player)) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                                                "This wireless pipe belongs to another private scope."),
                    true);
            return InteractionResult.FAIL;
        }
        try {
            entity.claim(player);
        } catch (final IllegalStateException unavailable) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal(unavailable.getMessage()), true);
            return InteractionResult.FAIL;
        }
        NetworkHooks.openScreen(player, (MenuProvider) entity.blockEntity(), entity::writeMenu);
        return InteractionResult.SUCCESS;
    }
    @Override
    public void onRemove(final BlockState state, final Level level, final BlockPos pos, final BlockState next,
            final boolean moving) {
        if (state.getBlock() != next.getBlock() && !level.isClientSide
                && level.getBlockEntity(pos) instanceof final WirelessMenuAccess entity) {
            entity.disconnect();
            entity.dropUpgrade();
        }
        super.onRemove(state, level, pos, next, moving);
    }
}
