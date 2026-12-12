package me.lilyorb.pipeme.core.network;

import me.lilyorb.pipeme.core.transport.PipeRate;
import me.lilyorb.pipeme.core.transport.ResourceAdapter;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public interface PipePlatform {
    ResourceKind[] kinds();
    ResourceKind sharedKind();
    ResourceKind energyKind();
    ResourceAdapter adapter(ResourceKind kind);
    PipeRate rate(int tier);
    PipeRate enabled(PipeRate rate);
    int ironTier();
    int diamondTier();
    int upgradeTier(ItemStack stack);
    ItemStack upgradeStack(int tier);
    ItemStack wrench(Player player);
    boolean wireless(Block block);
    boolean conduit(BlockState state);
    boolean conduitSupports(BlockState state, ResourceKind kind);
    int conduitResources(BlockState state);
    boolean resourceExists(String id);
    default boolean deferImmediateStorage(final Object storage) { return false; }
}
