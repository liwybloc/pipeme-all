package me.lilyorb.pipeme.transport;

import me.lilyorb.pipeme.core.PipeConfig;
import me.lilyorb.pipeme.PipeMe;
import me.lilyorb.pipeme.core.network.PipePlatform;
import me.lilyorb.pipeme.core.transport.PipeRate;
import me.lilyorb.pipeme.core.transport.ResourceAdapter;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import me.lilyorb.pipeme.interop.ConduitTypes;
import me.lilyorb.pipeme.core.item.PipeUpgrade;
import me.lilyorb.pipeme.core.item.WrenchSettings;
import me.lilyorb.pipeme.network.ResourceType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class PipeProtocol implements PipePlatform {
    private static final ResourceType[] TYPES = ResourceType.values();
    @Override public ResourceKind[] kinds() { return TYPES; }
    @Override public ResourceKind sharedKind() { return ResourceType.ITEM; }
    @Override public ResourceKind energyKind() { return ResourceType.ENERGY; }
    @Override public ResourceAdapter adapter(final ResourceKind kind) { return Adapters.get(kind); }
    @Override public PipeRate rate(final int tier) { return PipeTier.fromId(tier); }
    @Override public PipeRate enabled(final PipeRate rate) { return ((PipeTier) rate).enabled(PipeConfig.INFINITY.get()); }
    @Override public int ironTier() { return PipeTier.IRON.ordinal(); }
    @Override public int diamondTier() { return PipeTier.DIAMOND.ordinal(); }
    @Override public int upgradeTier(final ItemStack stack) { return stack.getItem() instanceof final PipeUpgrade upgrade ? upgrade.tier().ordinal() : -1; }
    @Override public ItemStack upgradeStack(final int tier) { return PipeMe.UPGRADES.get(PipeTier.fromId(tier)).get().getDefaultInstance(); }
    @Override public ItemStack wrench(final Player player) { return WrenchSettings.find(player); }
    @Override public boolean wireless(final Block block) { return block instanceof me.lilyorb.pipeme.block.WirelessPipeBlock; }
    @Override public boolean conduit(final BlockState state) { return ConduitTypes.any(state); }
    @Override public boolean conduitSupports(final BlockState state, final ResourceKind kind) { return ConduitTypes.supports(state,(ResourceType) kind); }
    @Override public int conduitResources(final BlockState state) { return ConduitTypes.resources(state); }
    @Override public boolean resourceExists(final String id) {
        final net.minecraft.resources.ResourceLocation location = net.minecraft.resources.ResourceLocation.tryParse(id);
        return location != null && (net.minecraftforge.registries.ForgeRegistries.ITEMS.containsKey(location)
                || net.minecraftforge.registries.ForgeRegistries.FLUIDS.containsKey(location) || Adapters.chemicalExists(id));
    }
    @Override public boolean deferImmediateStorage(final Object storage) {
        // The Activator writes the same result to its buffer twice during one operation.
        return storage.getClass().getName().equals("me.desht.modularrouters.container.handler.BufferHandler");
    }
}
