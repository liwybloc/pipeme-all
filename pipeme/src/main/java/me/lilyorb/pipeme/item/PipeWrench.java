package me.lilyorb.pipeme.item;

import me.lilyorb.pipeme.block.PipeBlock;
import me.lilyorb.pipeme.network.PipeManager;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import org.jetbrains.annotations.NotNull;

public final class PipeWrench extends Item {
    public PipeWrench(final Properties properties) { super(properties); }

    @Override public net.minecraft.world.InteractionResultHolder<net.minecraft.world.item.ItemStack> use(final net.minecraft.world.level.Level level, final net.minecraft.world.entity.player.Player player, final net.minecraft.world.InteractionHand hand) {
        if (!player.isShiftKeyDown() || player.pick(player.getBlockReach(),1,false).getType() != net.minecraft.world.phys.HitResult.Type.MISS)
            return net.minecraft.world.InteractionResultHolder.pass(player.getItemInHand(hand));
        if (player instanceof final net.minecraft.server.level.ServerPlayer server) me.lilyorb.pipeme.menu.WrenchMenu.open(server,hand);
        return net.minecraft.world.InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
    }
    @Override public void appendHoverText(final net.minecraft.world.item.ItemStack stack, final net.minecraft.world.level.Level level, final java.util.List<Component> tooltip, final net.minecraft.world.item.TooltipFlag flags) {
        tooltip.add(Component.translatable("tooltip.pipeme.wrench.menu").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
    @Override public @NotNull InteractionResult useOn(final UseOnContext context) { return configure(context); }
    public static InteractionResult configure(final UseOnContext context) {
        if (!(context.getLevel().getBlockState(context.getClickedPos()).getBlock() instanceof PipeBlock)) return InteractionResult.PASS;
        if (context.getPlayer() == null || !context.getPlayer().mayBuild()) return InteractionResult.FAIL;
        if (context.getLevel() instanceof final ServerLevel server) {
            if (!server.mayInteract(context.getPlayer(),context.getClickedPos())) return InteractionResult.FAIL;
            if (server.getBlockEntity(context.getClickedPos()) instanceof final me.lilyorb.pipeme.wireless.WirelessPipeEntity wireless
                    && context.getPlayer() instanceof final net.minecraft.server.level.ServerPlayer player && !wireless.canManage(player)) return InteractionResult.FAIL;
            final Direction face = PipeUpgrade.face(context);
            final int mode = PipeManager.get(server).cycle(context.getClickedPos(), face.get3DDataValue());
            context.getPlayer().displayClientMessage(Component.translatable("message.pipeme.face", Component.translatable("face.pipeme." + face.getName()),
                    Component.translatable("mode.pipeme." + mode)), true);
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
}
