package me.lilyorb.pipeme.transport;

import me.lilyorb.pipeme.core.transport.Payload;
import me.lilyorb.pipeme.core.transport.ResourceAdapter;
import me.lilyorb.pipeme.core.transport.ResourcePort;
import me.lilyorb.pipeme.core.transport.ResourceFilter;

import me.lilyorb.pipeme.network.ResourceType;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.common.util.NonNullConsumer;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;

public final class ForgeAdapters {
    private ForgeAdapters() {
    }

    private abstract static class Adapter<H> implements ResourceAdapter {
        private final Capability<H> capability;
        private Adapter(final Capability<H> capability) {
            this.capability = capability;
        }
        protected abstract ResourcePort wrap(H handler, BlockEntity machine, LazyOptional<H> optional, ResourceFilter filter);

        @Override
        public ResourcePort open(final BlockEntity machine, final Direction side, final ResourceFilter filter, final Runnable invalidated) {
            final LazyOptional<H> optional = machine.getCapability(this.capability, side);
            final H handler = optional.orElse(null);
            if (handler == null) return null;
            final Port<H> port = (Port<H>) this.wrap(handler, machine, optional, filter);
            port.listener = ignored -> invalidated.run();
            optional.addListener(port.listener);
            return port;
        }
    }

    private abstract static class Port<H> implements ResourcePort {
        protected final H handler;
        private final BlockEntity machine;
        private final LazyOptional<H> optional;
        private NonNullConsumer<LazyOptional<H>> listener;
        protected final ResourceFilter filter;
        private Port(final H handler, final BlockEntity machine, final LazyOptional<H> optional, final ResourceFilter filter) {
            this.handler = handler;
            this.machine = machine;
            this.optional = optional;
            this.filter = filter;
        }
        @Override
        public void close() {
            if (this.listener != null) this.optional.removeListener(this.listener);
        }
        @Override
        public boolean valid() {
            return (this.machine == null || !this.machine.isRemoved()) && this.optional.isPresent();
        }
        @Override
        public Object handlerIdentity() {
            return this.handler;
        }
        @Override
        public Object identity() {
            return this.machine == null ? this.handler : this.machine;
        }
    }

    public static final ResourceAdapter ITEMS = new Adapter<IItemHandler>(ForgeCapabilities.ITEM_HANDLER) {
        @Override
        public String resourceId(final Payload payload) {
            return net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(((ItemStack) payload.variant()).getItem()).toString();
        }
        @Override
        public boolean resourceTag(final Payload payload, final String tag) {
            return ((ItemStack) payload.variant()).is(TagKey.create(Registries.ITEM,new ResourceLocation(tag)));
        }
        @Override
        public boolean matchesNbt(final Payload payload, final CompoundTag nbt) {
            final CompoundTag itemNbt = ((ItemStack) payload.variant()).getTag();
            return itemNbt == null ? nbt.isEmpty() : itemNbt.equals(nbt);
        }
        @Override
        protected ResourcePort wrap(final IItemHandler handler, final BlockEntity machine, final LazyOptional<IItemHandler> optional, final ResourceFilter filter) {
            return new Port<IItemHandler>(handler, machine, optional, filter) {
                private int insertionCursor;
                @Override
                public int slots() {
                    return this.handler.getSlots();
                }
                @Override
                public Payload sample(final int slot, final long maximum) {
                    return item(this.handler.getStackInSlot(slot), maximum);
                }
                @Override
                public Payload extract(final int slot, final Payload resource, final long maximum, final boolean simulate) {
                    if (!(resource.variant() instanceof final ItemStack expected)) return null;
                    final ItemStack stack = this.handler.getStackInSlot(slot);
                    if (!ItemStack.isSameItemSameTags(stack, expected)) return null;
                    return item(this.handler.extractItem(slot, limit(maximum), simulate), Long.MAX_VALUE);
                }
                @Override
                public long insert(final Payload resource, final boolean simulate) {
                    if (!(resource.variant() instanceof final ItemStack variant)) return 0;
                    ItemStack remaining = variant.copyWithCount(limit(resource.amount()));
                    final int requested = remaining.getCount();

                    final int slots = this.handler.getSlots();
                    int scanned = 0;
                    for (; scanned < Math.min(slots, 64) && !remaining.isEmpty(); scanned++) {
                        final int slot = Math.floorMod(this.insertionCursor + scanned, slots);
                        remaining = this.handler.insertItem(slot, remaining, simulate);
                    }
                    if (!simulate || remaining.getCount() == requested) this.insertionCursor += scanned;
                    return requested - remaining.getCount();
                }
                @Override
                public boolean allows(final Payload resource) {
                    if (!(resource.variant() instanceof final ItemStack stack)) return false;
                    return this.filter.allows(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem()).toString(),
                            id -> stack.is(TagKey.create(Registries.ITEM, new ResourceLocation(id))),
                            nbt -> stack.getTag() == null ? nbt.isEmpty() : stack.getTag().equals(nbt));
                }
            };
        }
        @Override
        public boolean same(final Payload a, final Payload b) {
            return a.variant() instanceof ItemStack x && b.variant() instanceof ItemStack y && ItemStack.isSameItemSameTags(x, y);
        }
        @Override
        public CompoundTag save(final Payload resource) {
            final CompoundTag tag = ((ItemStack) resource.variant()).copyWithCount(1).save(new CompoundTag());
            tag.putLong("quantity", resource.amount());
            return tag;
        }
        @Override
        public Payload load(final CompoundTag tag) {
            final Payload variant = item(ItemStack.of(tag), Long.MAX_VALUE);
            return variant == null || tag.getLong("quantity") <= 0 ? null : variant.withAmount(tag.getLong("quantity"));
        }
    };

    public static final ResourceAdapter FLUIDS = new Adapter<IFluidHandler>(ForgeCapabilities.FLUID_HANDLER) {
        @Override
        public String resourceId(final Payload payload) {
            return net.minecraftforge.registries.ForgeRegistries.FLUIDS.getKey(((FluidStack) payload.variant()).getFluid()).toString();
        }
        @Override
        public boolean resourceTag(final Payload payload, final String tag) {
            return ((FluidStack) payload.variant()).getFluid().is(TagKey.create(Registries.FLUID,new ResourceLocation(tag)));
        }
        @Override
        public Object[] signals(final BlockEntity machine, final Direction side, final Object handler) {
            return net.minecraftforge.fml.ModList.get().isLoaded("mekanism")
                    ? me.lilyorb.pipeme.integration.MekanismFluidSignals.sources(machine,side,handler) : ResourceAdapter.NO_SIGNALS;
        }
        @Override
        protected ResourcePort wrap(final IFluidHandler handler, final BlockEntity machine, final LazyOptional<IFluidHandler> optional, final ResourceFilter filter) {
            return new Port<IFluidHandler>(handler, machine, optional, filter) {
                @Override
                public int slots() {
                    return this.handler.getTanks();
                }
                @Override
                public Payload sample(final int slot, final long maximum) {
                    return fluid(this.handler.getFluidInTank(slot), maximum);
                }
                @Override
                public Payload extract(final int slot, final Payload resource, final long maximum, final boolean simulate) {
                    if (!(resource.variant() instanceof final FluidStack variant)) return null;
                    final FluidStack request = variant.copy();
                    request.setAmount(limit(maximum));
                    return fluid(this.handler.drain(request, simulate ? IFluidHandler.FluidAction.SIMULATE : IFluidHandler.FluidAction.EXECUTE), Long.MAX_VALUE);
                }
                @Override
                public long insert(final Payload resource, final boolean simulate) {
                    if (!(resource.variant() instanceof final FluidStack variant)) return 0;
                    final FluidStack request = variant.copy();
                    request.setAmount(limit(resource.amount()));
                    return this.handler.fill(request, simulate ? IFluidHandler.FluidAction.SIMULATE : IFluidHandler.FluidAction.EXECUTE);
                }
                @Override
                public boolean allows(final Payload resource) {
                    if (!(resource.variant() instanceof final FluidStack stack)) return false;
                    return this.filter.allows(net.minecraftforge.registries.ForgeRegistries.FLUIDS.getKey(stack.getFluid()).toString(),
                            id -> stack.getFluid().is(TagKey.create(Registries.FLUID, new ResourceLocation(id))));
                }
            };
        }
        @Override
        public boolean same(final Payload a, final Payload b) {
            return a.variant() instanceof FluidStack x && b.variant() instanceof FluidStack y && x.isFluidEqual(y);
        }
        @Override
        public CompoundTag save(final Payload resource) {
            final FluidStack stack = ((FluidStack) resource.variant()).copy();
            stack.setAmount(limit(resource.amount()));
            final CompoundTag tag = stack.writeToNBT(new CompoundTag());
            tag.putLong("quantity",resource.amount());
            return tag;
        }
        @Override
        public Payload load(final CompoundTag tag) {
            final Payload resource = fluid(FluidStack.loadFluidStackFromNBT(tag), Long.MAX_VALUE);
            if (resource == null) return null;
            if (!tag.contains("quantity")) return resource;
            final long quantity = tag.getLong("quantity");
            return quantity > 0 ? resource.withAmount(quantity) : null;
        }
    };

    public static final ResourceAdapter ENERGY = new Adapter<IEnergyStorage>(ForgeCapabilities.ENERGY) {
        @Override
        public String resourceId(final Payload payload) {
            return "minecraft:energy";
        }
        @Override
        protected ResourcePort wrap(final IEnergyStorage handler, final BlockEntity machine, final LazyOptional<IEnergyStorage> optional, final ResourceFilter filter) {
            return new Port<IEnergyStorage>(handler, machine, optional, filter) {
                @Override
                public boolean canInsert() {
                    return this.handler.canReceive();
                }
                @Override
                public boolean canExtract() {
                    return this.handler.canExtract();
                }
                @Override
                public int slots() {
                    return 1;
                }
                @Override
                public Payload sample(final int slot, final long maximum) {
                    return this.handler.canExtract() ? energy(Math.min(maximum, this.handler.getEnergyStored())) : null;
                }
                @Override
                public Payload extract(final int slot, final Payload resource, final long maximum, final boolean simulate) {
                    return this.handler.canExtract() ? energy(this.handler.extractEnergy(limit(maximum), simulate)) : null;
                }
                @Override
                public long insert(final Payload resource, final boolean simulate) {
                    return resource.type() == ResourceType.ENERGY && this.handler.canReceive() ? this.handler.receiveEnergy(limit(resource.amount()), simulate) : 0;
                }
            };
        }
        @Override
        public CompoundTag save(final Payload resource) {
            final CompoundTag tag = new CompoundTag();
            tag.putLong("amount", resource.amount());
            return tag;
        }
        @Override
        public Payload load(final CompoundTag tag) {
            return energy(tag.getLong("amount"));
        }
    };

    public static ResourcePort items(final IItemHandler handler, final ResourceFilter filter) {
        return ((Adapter<IItemHandler>) ITEMS).wrap(handler, null, LazyOptional.of(() -> handler), filter);
    }
    public static ResourcePort fluids(final IFluidHandler handler, final ResourceFilter filter) {
        return ((Adapter<IFluidHandler>) FLUIDS).wrap(handler, null, LazyOptional.of(() -> handler), filter);
    }
    public static ResourcePort energy(final IEnergyStorage handler) {
        return ((Adapter<IEnergyStorage>) ENERGY).wrap(handler, null, LazyOptional.of(() -> handler), new ResourceFilter());
    }

    private static int limit(final long amount) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, amount));
    }
    private static Payload item(final ItemStack stack, final long maximum) {
        if (stack.isEmpty()) return null;
        return new Payload(ResourceType.ITEM, stack.copyWithCount(1), Math.min(maximum, stack.getCount()));
    }
    private static Payload fluid(final FluidStack stack, final long maximum) {
        if (stack.isEmpty()) return null;
        final FluidStack variant = stack.copy();
        variant.setAmount(1);
        return new Payload(ResourceType.FLUID, variant, Math.min(maximum, stack.getAmount()));
    }
    private static Payload energy(final long amount) {
        return amount <= 0 ? null : new Payload(ResourceType.ENERGY, ResourceType.ENERGY, amount);
    }
}
