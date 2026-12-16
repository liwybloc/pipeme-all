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
    default boolean filterable(ResourceKind kind) {
        return true;
    }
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
    default boolean resourceAvailable(int ordinal) {
        return ordinal >= 0 && ordinal < kinds().length;
    }
    boolean resourceExists(String id);
    default int availableResources() {
        int mask = 0;
        for (ResourceKind kind : kinds())
            if (resourceAvailable(kind.ordinal())) mask |= 1 << kind.ordinal();
        return mask;
    }
    default java.util.List<ResourceKind> displayKinds() {
        return java.util.List.of(kinds());
    }
    default boolean immediate(PipeRate rate) {
        return false;
    }
    default ItemStack resourceIcon(String id) {
        return ItemStack.EMPTY;
    }
    default String ingredientId(Object ingredient) {
        return null;
    }
    default ResourceKind capabilityKind(net.minecraftforge.common.capabilities.Capability<?> capability) {
        return null;
    }
    default Object capabilityHandler(ResourceKind kind, ConduitBuffer input, ConduitBuffer output) {
        throw new UnsupportedOperationException();
    }
    default long conduitCapacity(ResourceKind kind) {
        return Long.MAX_VALUE;
    }
    default long conduitCapacity(me.lilyorb.pipeme.core.transport.Payload payload) {
        return conduitCapacity(payload.type());
    }
    default boolean deferImmediateStorage(final Object storage) {
        return false;
    }
}
