package me.lilyorb.pipeme.core.item;

import me.lilyorb.pipeme.core.block.PipeBlock;
import me.lilyorb.pipeme.core.network.PipeManager;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;

public class PipeWrenchItem extends Item {
    public interface Actions {
        void openMenu(ServerPlayer player, InteractionHand hand);
        boolean mayManage(ServerPlayer player, net.minecraft.core.BlockPos position);
        Direction face(UseOnContext context);
    }
    private static Actions actions;
    public static void configure(final Actions value) {
        if (actions != null) throw new IllegalStateException("Pipe wrench already configured");
        actions = Objects.requireNonNull(value);
    }
    public PipeWrenchItem(final Properties properties) { super(properties); }

    @Override public InteractionResultHolder<ItemStack> use(final Level level, final Player player, final InteractionHand hand) {
        if (!player.isShiftKeyDown() || player.pick(player.getBlockReach(),1,false).getType() != net.minecraft.world.phys.HitResult.Type.MISS)
            return InteractionResultHolder.pass(player.getItemInHand(hand));
        if (player instanceof final ServerPlayer server) actions.openMenu(server,hand);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
    }
    @Override public void appendHoverText(final ItemStack stack, final Level level, final List<Component> tooltip, final TooltipFlag flags) {
        tooltip.add(Component.translatable("tooltip.pipeme.wrench.menu").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
    @Override public @NotNull InteractionResult useOn(final UseOnContext context) { return configure(context); }
    public static InteractionResult configure(final UseOnContext context) {
        if (!(context.getLevel().getBlockState(context.getClickedPos()).getBlock() instanceof PipeBlock)) return InteractionResult.PASS;
        if (context.getPlayer() == null || !context.getPlayer().mayBuild()) return InteractionResult.FAIL;
        if (context.getLevel() instanceof final ServerLevel server) {
            if (!server.mayInteract(context.getPlayer(),context.getClickedPos())) return InteractionResult.FAIL;
            if (context.getPlayer() instanceof final ServerPlayer player && !actions.mayManage(player,context.getClickedPos())) return InteractionResult.FAIL;
            final Direction face = actions.face(context);
            final int mode = PipeManager.get(server).cycle(context.getClickedPos(), face.get3DDataValue());
            context.getPlayer().displayClientMessage(Component.translatable("message.pipeme.face", Component.translatable("face.pipeme." + face.getName()),
                    Component.translatable("mode.pipeme." + mode)), true);
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
}
