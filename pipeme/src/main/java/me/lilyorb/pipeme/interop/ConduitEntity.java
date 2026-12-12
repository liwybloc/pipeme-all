package me.lilyorb.pipeme.interop;

import me.lilyorb.pipeme.PipeMe;
import me.lilyorb.pipeme.core.block.PipeBlock;
import me.lilyorb.pipeme.core.network.PipeManager;
import me.lilyorb.pipeme.core.network.PipeSavedData;
import me.lilyorb.pipeme.core.network.PipeState;
import me.lilyorb.pipeme.network.ResourceType;
import me.lilyorb.pipeme.core.transport.Payload;
import me.lilyorb.pipeme.core.transport.ResourceAdapter;
import me.lilyorb.pipeme.transport.Adapters;
import me.lilyorb.pipeme.core.transport.ResourceFilter;
import me.lilyorb.pipeme.core.transport.ResourcePort;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

public class ConduitEntity extends BlockEntity implements me.lilyorb.pipeme.core.network.PipeConduitAccess {
    private final Object[] peers = new Object[6];
    public Object peerIdentity(final BlockEntity peer, final Direction side) {
        if (peer != null) return peer;
        final int face = side.get3DDataValue();
        if (this.peers[face] == null) this.peers[face] = new Object();
        return this.peers[face];
    }
    private final ConduitBuffer[] buffers = new ConduitBuffer[48];
    private final LazyOptional<?>[] handlers = new LazyOptional<?>[24];
    public ConduitEntity(final BlockPos position, final BlockState state) { this(PipeMe.CONDUIT_ENTITY.get(),position,state); }
    protected ConduitEntity(final BlockEntityType<?> type, final BlockPos position, final BlockState state) { super(type,position,state); }

    private int roles(final Direction side, final ResourceType type) {
        if (!(this.level instanceof final ServerLevel server) || !server.getServer().isSameThread() || this.isRemoved()) return 0;
        final PipeBlock pipe = (PipeBlock) this.getBlockState().getBlock();
        if (!pipe.universal() && pipe.resourceType() != type) return 0;
        final var settings = PipeSavedData.get(server);
        if (!settings.conduitsAllowed(this.worldPosition.asLong()) || (settings.resources(this.worldPosition.asLong()) & 1 << type.ordinal()) == 0) return 0;
        final var face = settings.face(this.worldPosition.asLong(),side.get3DDataValue(),false);
        final int mode = settings.configuration(this.worldPosition.asLong()) >>> (side.get3DDataValue() * 2) & 3;
        if (mode == PipeState.DISCONNECTED) return 0;
        final boolean functional = PipeBlock.functional(this.getBlockState());
        final boolean extraction = face == null || (functional ? face.colorMask(true,type) != 0 : (face.resources & 1 << type.ordinal()) != 0);
        final boolean insertion = face == null || (functional ? face.colorMask(false,type) != 0 : (face.resources & 1 << type.ordinal()) != 0);
        return (PipeState.extracts(mode) && extraction ? 1 : 0) | (PipeState.inserts(mode) && insertion ? 2 : 0);
    }
    private boolean configured(final Direction side, final ResourceType type) { return this.roles(side,type) != 0; }
    boolean allowsRole(final Direction side, final ResourceType type, final boolean incoming) { return (this.roles(side,type) & (incoming ? 1 : 2)) != 0; }
    boolean connected(final Direction side, final ResourceType type) {
        if (!this.configured(side,type)) return false;
        final ServerLevel server = (ServerLevel) this.level;
        final BlockPos adjacent = this.worldPosition.relative(side);
        final var chunk = server.getChunkSource().getChunkNow(adjacent.getX() >> 4,adjacent.getZ() >> 4);
        return chunk != null && ConduitTypes.supports(chunk.getBlockState(adjacent),type);
    }
    public boolean owns(final int face, final ResourceType type, final ConduitBuffer buffer, final boolean incoming) { return !this.isRemoved() && this.buffers[(face * 4 + type.ordinal()) * 2 + (incoming ? 0 : 1)] == buffer; }
    public ConduitBuffer buffer(final Direction side, final ResourceType type, final boolean incoming) {
        if (!this.configured(side,type) || Adapters.get(type) == null) return null;
        final int key = (side.get3DDataValue() * 4 + type.ordinal()) * 2 + (incoming ? 0 : 1);
        if (this.buffers[key] == null) this.buffers[key] = new ConduitBuffer(this,(ServerLevel) this.level,this.worldPosition,side.get3DDataValue(),type,incoming);
        return this.buffers[key];
    }
    @Override public ResourcePort port(final BlockEntity peer, final Direction side, final me.lilyorb.pipeme.core.transport.ResourceKind kind, final ResourceFilter filter) {
        return this.port(peer,side,(ResourceType) kind,filter);
    }
    public ResourcePort port(final BlockEntity peer, final Direction side, final ResourceType type, final ResourceFilter filter) {
        if (!this.connected(side,type)) return null;
        final ConduitBuffer buffer = this.buffer(side,type,true);
        final ConduitBuffer output = this.buffer(side,type,false);
        if (output != null) output.signal(buffer);
        if (buffer == null) return null;
        final ResourceAdapter adapter = Adapters.get(type);
        final Object identity = this.peerIdentity(peer,side);
        return new ResourcePort() {
            @Override public boolean valid() { return !isRemoved() && (peer == null || !peer.isRemoved()) && connected(side,type) && buffer.valid(); }
            @Override public Object identity() { return identity; }
            @Override public Object handlerIdentity() { return buffer; }
            @Override public int slots() { return 1; }
            @Override public Payload sample(final int slot, final long maximum) { return buffer.sample(slot,maximum); }
            @Override public Payload extract(final int slot, final Payload resource, final long maximum, final boolean simulate) { return buffer.extract(slot,resource,maximum,simulate); }
            @Override public long insert(final Payload resource, final boolean simulate) { return output.insert(resource,simulate); }
            @Override public boolean allows(final Payload resource) { return filter.allows(adapter.resourceId(resource),tag -> adapter.resourceTag(resource,tag)); }
        };
    }
    @Override public <T> LazyOptional<T> getCapability(final Capability<T> capability, final @Nullable Direction side) {
        if (side == null) return super.getCapability(capability,side);
        final ResourceType type = capability == ForgeCapabilities.ITEM_HANDLER ? ResourceType.ITEM
                : capability == ForgeCapabilities.FLUID_HANDLER ? ResourceType.FLUID : capability == ForgeCapabilities.ENERGY ? ResourceType.ENERGY
                : ModList.get().isLoaded("mekanism") && ConduitGas.matches(capability) ? ResourceType.CHEMICAL : null;
        if (type == null || !this.configured(side,type)) return super.getCapability(capability,side);
        final BlockPos adjacent = this.worldPosition.relative(side);
        final var chunk = ((ServerLevel) this.level).getChunkSource().getChunkNow(adjacent.getX() >> 4,adjacent.getZ() >> 4);
        // Discovery must remain stable while adjacent chunks and runtime endpoints reconstruct.
        if (chunk != null && !ConduitTypes.supports(chunk.getBlockState(adjacent),type)) return super.getCapability(capability,side);
        final int key = side.get3DDataValue() * 4 + type.ordinal();
        final ConduitBuffer buffer = this.buffer(side,type,true);
        final ConduitBuffer output = this.buffer(side,type,false);
        if (output != null) output.signal(buffer);
        if (this.handlers[key] == null) this.handlers[key] = LazyOptional.of(() -> {
            return switch (type) {
                case ITEM -> items(buffer,output);
                case FLUID -> fluids(buffer,output);
                case ENERGY -> energy(buffer,output);
                case CHEMICAL -> ConduitGas.handler(buffer,output);
            };
        });
        return this.handlers[key].cast();
    }
    private static Payload item(final ItemStack stack) { return stack.isEmpty() ? null : new Payload(ResourceType.ITEM,stack.copyWithCount(1),stack.getCount()); }
    private static ItemStack stack(final Payload payload) { return payload == null ? ItemStack.EMPTY : ((ItemStack) payload.variant()).copyWithCount((int) payload.amount()); }
    private static IItemHandler items(final ConduitBuffer buffer, final ConduitBuffer output) {
        return new IItemHandler() {
            @Override public int getSlots() { return 1; }
            @Override public ItemStack getStackInSlot(final int slot) { final Payload contents = output.contents(); return slot == 0 && contents != null && output.allowsExternal(contents,false) ? stack(contents) : ItemStack.EMPTY; }
            @Override public ItemStack insertItem(final int slot, final ItemStack stack, final boolean simulate) {
                final Payload payload = item(stack);
                if (slot != 0 || payload == null || !buffer.allowsExternal(payload,true)) return stack;
                return stack.copyWithCount(stack.getCount() - (int) buffer.receive(payload,simulate));
            }
            @Override public ItemStack extractItem(final int slot, final int amount, final boolean simulate) {
                final Payload contents = output.contents();
                return slot != 0 || contents == null ? ItemStack.EMPTY : stack(output.export(contents,amount,simulate));
            }
            @Override public int getSlotLimit(final int slot) { return slot == 0 ? 64 : 0; }
            @Override public boolean isItemValid(final int slot, final ItemStack stack) { final Payload payload = item(stack); return slot == 0 && payload != null && buffer.allowsExternal(payload,true); }
        };
    }
    private static Payload fluid(final FluidStack stack) { return stack.isEmpty() ? null : new Payload(ResourceType.FLUID,stack.copy(),stack.getAmount()); }
    private static FluidStack fluidStack(final Payload payload) { if (payload == null) return FluidStack.EMPTY; final FluidStack stack = ((FluidStack) payload.variant()).copy(); stack.setAmount((int) payload.amount()); return stack; }
    private static IFluidHandler fluids(final ConduitBuffer buffer, final ConduitBuffer output) {
        return new IFluidHandler() {
            @Override public int getTanks() { return 1; }
            @Override public FluidStack getFluidInTank(final int tank) { final Payload contents = output.contents(); return tank == 0 && contents != null && output.allowsExternal(contents,false) ? fluidStack(contents) : FluidStack.EMPTY; }
            @Override public int getTankCapacity(final int tank) { return tank == 0 ? Integer.MAX_VALUE : 0; }
            @Override public boolean isFluidValid(final int tank, final FluidStack stack) { final Payload payload = fluid(stack); return tank == 0 && payload != null && buffer.allowsExternal(payload,true); }
            @Override public int fill(final FluidStack stack, final FluidAction action) { final Payload payload = fluid(stack); return payload == null || !buffer.allowsExternal(payload,true) ? 0 : (int) buffer.receive(payload,action.simulate()); }
            @Override public FluidStack drain(final FluidStack stack, final FluidAction action) { final Payload payload = fluid(stack); return payload == null ? FluidStack.EMPTY : fluidStack(output.export(payload,stack.getAmount(),action.simulate())); }
            @Override public FluidStack drain(final int maximum, final FluidAction action) { final Payload contents = output.contents(); return contents == null ? FluidStack.EMPTY : fluidStack(output.export(contents,maximum,action.simulate())); }
        };
    }
    private static IEnergyStorage energy(final ConduitBuffer buffer, final ConduitBuffer output) {
        final Payload energy = new Payload(ResourceType.ENERGY,ResourceType.ENERGY,1);
        return new IEnergyStorage() {
            @Override public int receiveEnergy(final int maximum, final boolean simulate) { return maximum <= 0 || !this.canReceive() ? 0 : (int) buffer.receive(energy.withAmount(maximum),simulate); }
            @Override public int extractEnergy(final int maximum, final boolean simulate) { final Payload result = output.export(energy,maximum,simulate); return result == null ? 0 : (int) result.amount(); }
            @Override public int getEnergyStored() { return this.canExtract() && output.contents() != null ? (int) output.contents().amount() : 0; }
            @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
            @Override public boolean canExtract() { return output.permitsExternal(false); }
            @Override public boolean canReceive() { return buffer.permitsExternal(true); }
        };
    }
    @Override public void onLoad() {
        super.onLoad();
        if (this.level instanceof final ServerLevel server) {
            PipeManager.get(server).neighbor(this.worldPosition);
            for (final Direction side : Direction.values()) {
                final BlockPos adjacent = this.worldPosition.relative(side);
                if (server.getChunkSource().getChunkNow(adjacent.getX() >> 4,adjacent.getZ() >> 4) != null)
                    server.neighborChanged(adjacent,this.getBlockState().getBlock(),this.worldPosition);
            }
        }
    }
    @Override public void onChunkUnloaded() { this.invalidateCaps(); super.onChunkUnloaded(); }
    @Override public void invalidateCaps() {
        super.invalidateCaps();
        for (int key = 0; key < this.handlers.length; key++) { if (this.handlers[key] != null) this.handlers[key].invalidate(); this.handlers[key] = null; }
    }
}
