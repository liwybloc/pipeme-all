package me.lilyorb.pipeme.transport;

import me.lilyorb.pipeme.core.PipeConfig;
import me.lilyorb.pipeme.core.CoreContent;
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
    @Override
    public ResourceKind[] kinds() {
        return me.lilyorb.pipeme.core.transport.ResourceExtensions.append(TYPES);
    }
    @Override
    public ResourceKind sharedKind() {
        return ResourceType.ITEM;
    }
    @Override
    public boolean filterable(final ResourceKind kind) {
        return kind instanceof ResourceType && kind != ResourceType.ENERGY;
    }
    @Override
    public ResourceAdapter adapter(final ResourceKind kind) {
        if (kind instanceof ResourceType) return Adapters.get(kind);
        final var entry = me.lilyorb.pipeme.core.transport.ResourceExtensions.get(kind.ordinal());
        return entry != null && entry.available().getAsBoolean() ? entry.adapter() : null;
    }
    @Override
    public PipeRate rate(final int tier) {
        return PipeTier.fromId(tier);
    }
    @Override
    public PipeRate enabled(final PipeRate rate) {
        return ((PipeTier) rate).enabled(PipeConfig.INFINITY.get());
    }
    @Override
    public int ironTier() {
        return PipeTier.IRON.ordinal();
    }
    @Override
    public int diamondTier() {
        return PipeTier.DIAMOND.ordinal();
    }
    @Override
    public int upgradeTier(final ItemStack stack) {
        return stack.getItem() instanceof final PipeUpgrade upgrade ? upgrade.tier().ordinal() : -1;
    }
    @Override
    public ItemStack upgradeStack(final int tier) {
        return CoreContent.UPGRADES.get(PipeTier.fromId(tier)).get().getDefaultInstance();
    }
    @Override
    public ItemStack wrench(final Player player) {
        return WrenchSettings.find(player);
    }
    @Override
    public boolean wireless(final Block block) {
        return block instanceof me.lilyorb.pipeme.core.block.WirelessPipeBlock;
    }
    @Override
    public boolean conduit(final BlockState state) {
        return ConduitTypes.any(state);
    }
    @Override
    public boolean conduitSupports(final BlockState state, final ResourceKind kind) {
        return kind instanceof ResourceType type && ConduitTypes.supports(state,type);
    }
    @Override
    public int conduitResources(final BlockState state) {
        return ConduitTypes.resources(state);
    }
    @Override
    public boolean resourceAvailable(int ordinal) {
        return ordinal >= TYPES.length ? me.lilyorb.pipeme.core.transport.ResourceExtensions.available(ordinal) : ordinal >= 0 && (ordinal != ResourceType.CHEMICAL.ordinal() || net.minecraftforge.fml.ModList.get().isLoaded("mekanism"));
    }
    @Override
    public java.util.List<ResourceKind> displayKinds() {
        final var result = new java.util.ArrayList<ResourceKind>(java.util.List.of(ResourceType.ITEM,ResourceType.FLUID,ResourceType.ENERGY,ResourceType.CHEMICAL));
        for (final var kind : kinds()) if (!(kind instanceof ResourceType)) result.add(kind);
        return java.util.List.copyOf(result);
    }
    @Override
    public boolean immediate(final PipeRate rate) {
        return rate.infinite();
    }
    @Override
    public ItemStack resourceIcon(final String id) {
        final var location = net.minecraft.resources.ResourceLocation.tryParse(id);
        if (location == null) return ItemStack.EMPTY;
        if (net.minecraftforge.registries.ForgeRegistries.ITEMS.containsKey(location)) return net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(location).getDefaultInstance();
        return net.minecraftforge.registries.ForgeRegistries.FLUIDS.containsKey(location) ? net.minecraftforge.registries.ForgeRegistries.FLUIDS.getValue(location).getBucket().getDefaultInstance() : ItemStack.EMPTY;
    }
    @Override
    public String ingredientId(final Object ingredient) {
        if (ingredient instanceof final ItemStack stack && !stack.isEmpty()) return net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem()).toString();
        if (ingredient instanceof final net.minecraftforge.fluids.FluidStack stack && !stack.isEmpty()) return net.minecraftforge.registries.ForgeRegistries.FLUIDS.getKey(stack.getFluid()).toString();
        return net.minecraftforge.fml.ModList.get().isLoaded("mekanism") ? me.lilyorb.pipeme.integration.MekanismAdapter.ingredientId(ingredient) : null;
    }
    @Override
    public boolean resourceExists(final String id) {
        final net.minecraft.resources.ResourceLocation location = net.minecraft.resources.ResourceLocation.tryParse(id);
        return "minecraft:energy".equals(id) || location != null && (net.minecraftforge.registries.ForgeRegistries.ITEMS.containsKey(location)
                || net.minecraftforge.registries.ForgeRegistries.FLUIDS.containsKey(location) || Adapters.chemicalExists(id));
    }
    @Override
    public ResourceKind capabilityKind(final net.minecraftforge.common.capabilities.Capability<?> capability) {
        return me.lilyorb.pipeme.interop.ConduitCapabilities.kind(capability);
    }
    @Override
    public Object capabilityHandler(final ResourceKind kind, final me.lilyorb.pipeme.core.network.ConduitBuffer input, final me.lilyorb.pipeme.core.network.ConduitBuffer output) {
        return me.lilyorb.pipeme.interop.ConduitCapabilities.handler((ResourceType) kind,input,output);
    }
    @Override
    public long conduitCapacity(final ResourceKind kind) {
        return kind == ResourceType.ITEM ? 64 : Long.MAX_VALUE;
    }
    @Override
    public long conduitCapacity(final me.lilyorb.pipeme.core.transport.Payload payload) {
        return payload.type() == ResourceType.ITEM ? Math.min(64,((ItemStack) payload.variant()).getMaxStackSize()) : conduitCapacity(payload.type());
    }
    @Override
    public boolean deferImmediateStorage(final Object storage) {

        return storage.getClass().getName().equals("me.desht.modularrouters.container.handler.BufferHandler");
    }
}
