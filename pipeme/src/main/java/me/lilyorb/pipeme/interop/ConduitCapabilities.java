package me.lilyorb.pipeme.interop;

import me.lilyorb.pipeme.core.network.ConduitBuffer;
import me.lilyorb.pipeme.network.ResourceType;
import me.lilyorb.pipeme.core.transport.Payload;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.fml.ModList;

public final class ConduitCapabilities {
    private ConduitCapabilities() {
    }
    public static ResourceType kind(final Capability<?> capability) {
        return capability == ForgeCapabilities.ITEM_HANDLER ? ResourceType.ITEM
                : capability == ForgeCapabilities.FLUID_HANDLER ? ResourceType.FLUID : capability == ForgeCapabilities.ENERGY ? ResourceType.ENERGY
                : ModList.get().isLoaded("mekanism") && ConduitGas.matches(capability) ? ResourceType.CHEMICAL : null;
    }
    public static Object handler(final ResourceType type, final ConduitBuffer buffer, final ConduitBuffer output) {
        return switch (type) {
            case ITEM -> items(buffer,output);
            case FLUID -> fluids(buffer,output);
            case ENERGY -> energy(buffer,output);
            case CHEMICAL -> ConduitGas.handler(buffer,output);
        };
    }
    private static Payload item(final ItemStack stack) {
        return stack.isEmpty() ? null : new Payload(ResourceType.ITEM,stack.copyWithCount(1),stack.getCount());
    }
    private static ItemStack stack(final Payload payload) {
        return payload == null ? ItemStack.EMPTY : ((ItemStack) payload.variant()).copyWithCount((int) payload.amount());
    }
    private static IItemHandler items(final ConduitBuffer buffer, final ConduitBuffer output) {
        return new IItemHandler() {
            @Override
            public int getSlots() {
                return 1;
            }
            @Override
            public ItemStack getStackInSlot(final int slot) {
                final Payload contents = output.contents();
                return slot == 0 && contents != null && output.allowsExternal(contents,false) ? stack(contents) : ItemStack.EMPTY;
            }
            @Override
            public ItemStack insertItem(final int slot, final ItemStack stack, final boolean simulate) {
                final Payload payload = item(stack);
                if (slot != 0 || payload == null || !buffer.allowsExternal(payload,true)) return stack;
                return stack.copyWithCount(stack.getCount() - (int) buffer.receive(payload,simulate));
            }
            @Override
            public ItemStack extractItem(final int slot, final int amount, final boolean simulate) {
                final Payload contents = output.contents();
                return slot != 0 || contents == null ? ItemStack.EMPTY : stack(output.export(contents,amount,simulate));
            }
            @Override
            public int getSlotLimit(final int slot) {
                return slot == 0 ? 64 : 0;
            }
            @Override
            public boolean isItemValid(final int slot, final ItemStack stack) {
                final Payload payload = item(stack);
                return slot == 0 && payload != null && buffer.allowsExternal(payload,true);
            }
        };
    }
    private static Payload fluid(final FluidStack stack) {
        return stack.isEmpty() ? null : new Payload(ResourceType.FLUID,stack.copy(),stack.getAmount());
    }
    private static FluidStack fluidStack(final Payload payload) {
        if (payload == null) return FluidStack.EMPTY;
        final FluidStack stack = ((FluidStack) payload.variant()).copy();
        stack.setAmount((int) Math.min(Integer.MAX_VALUE,payload.amount()));
        return stack;
    }
    private static IFluidHandler fluids(final ConduitBuffer buffer, final ConduitBuffer output) {
        return new IFluidHandler() {
            @Override
            public int getTanks() {
                return 1;
            }
            @Override
            public FluidStack getFluidInTank(final int tank) {
                final Payload contents = output.contents();
                return tank == 0 && contents != null && output.allowsExternal(contents,false) ? fluidStack(contents) : FluidStack.EMPTY;
            }
            @Override
            public int getTankCapacity(final int tank) {
                return tank == 0 ? Integer.MAX_VALUE : 0;
            }
            @Override
            public boolean isFluidValid(final int tank, final FluidStack stack) {
                final Payload payload = fluid(stack);
                return tank == 0 && payload != null && buffer.allowsExternal(payload,true);
            }
            @Override
            public int fill(final FluidStack stack, final FluidAction action) {
                final Payload payload = fluid(stack);
                return payload == null || !buffer.allowsExternal(payload,true) ? 0 : (int) buffer.receive(payload,action.simulate());
            }
            @Override
            public FluidStack drain(final FluidStack stack, final FluidAction action) {
                final Payload payload = fluid(stack);
                return payload == null ? FluidStack.EMPTY : fluidStack(output.export(payload,stack.getAmount(),action.simulate()));
            }
            @Override
            public FluidStack drain(final int maximum, final FluidAction action) {
                final Payload contents = output.contents();
                return contents == null ? FluidStack.EMPTY : fluidStack(output.export(contents,maximum,action.simulate()));
            }
        };
    }
    private static IEnergyStorage energy(final ConduitBuffer buffer, final ConduitBuffer output) {
        final Payload energy = new Payload(ResourceType.ENERGY,ResourceType.ENERGY,1);
        return new IEnergyStorage() {
            @Override
            public int receiveEnergy(final int maximum, final boolean simulate) {
                return maximum <= 0 || !this.canReceive() ? 0 : (int) buffer.receive(energy.withAmount(maximum),simulate);
            }
            @Override
            public int extractEnergy(final int maximum, final boolean simulate) {
                final Payload result = output.export(energy,maximum,simulate);
                return result == null ? 0 : (int) result.amount();
            }
            @Override
            public int getEnergyStored() {
                return this.canExtract() && output.contents() != null ? (int) Math.min(Integer.MAX_VALUE,output.contents().amount()) : 0;
            }
            @Override
            public int getMaxEnergyStored() {
                return Integer.MAX_VALUE;
            }
            @Override
            public boolean canExtract() {
                return output.permitsExternal(false);
            }
            @Override
            public boolean canReceive() {
                return buffer.permitsExternal(true);
            }
        };
    }
}
