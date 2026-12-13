package me.lilyorb.pipeme.integration;

import me.lilyorb.pipeme.core.transport.Payload;
import me.lilyorb.pipeme.core.transport.ResourceAdapter;
import me.lilyorb.pipeme.core.transport.ResourcePort;
import me.lilyorb.pipeme.core.transport.ResourceFilter;

import me.lilyorb.pipeme.network.ResourceType;
import me.lilyorb.pipeme.transport.*;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.gas.GasStack;
import mekanism.api.chemical.gas.IGasHandler;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.common.util.NonNullConsumer;

import java.util.Objects;

public final class MekanismAdapter implements ResourceAdapter {
    private static final Capability<IGasHandler> GAS = CapabilityManager.get(new CapabilityToken<>() { });

    @Override public String resourceId(final Payload payload) { return ((GasStack) payload.variant()).getTypeRegistryName().toString(); }
    @Override public boolean resourceTag(final Payload payload, final String tag) { return Objects.requireNonNull(MekanismAPI.gasRegistry().tags()).getTag(TagKey.create(MekanismAPI.GAS_REGISTRY_NAME,new ResourceLocation(tag))).contains(((GasStack) payload.variant()).getType()); }

    @SuppressWarnings({"ConstantValue", "DataFlowIssue"})
    @Override
    public ResourcePort open(final BlockEntity machine, final Direction side, final ResourceFilter filter, final Runnable invalidated) {
        final LazyOptional<IGasHandler> optional = machine.getCapability(GAS, side);
        final IGasHandler handler = optional.orElse(null);
        if(handler == null) return null;
        final NonNullConsumer<LazyOptional<IGasHandler>> listener = ignored -> invalidated.run();
        optional.addListener(listener);
        return new ResourcePort() {
            @Override public void close() { optional.removeListener(listener); }
            @Override public boolean valid() { return !machine.isRemoved() && optional.isPresent(); }
            @Override public Object handlerIdentity() { return handler; }
            @Override public Object identity() { return machine; }
            @Override public int slots() { return handler.getTanks(); }
            @Override public Payload sample(final int slot, final long maximum) { return gas(handler.getChemicalInTank(slot), maximum); }
            @Override public Payload extract(final int slot, final Payload resource, final long maximum, final boolean simulate) {
                if (!(resource.variant() instanceof final GasStack expected) || !handler.getChemicalInTank(slot).isTypeEqual(expected)) return null;
                return gas(handler.extractChemical(slot, maximum, simulate ? Action.SIMULATE : Action.EXECUTE), Long.MAX_VALUE);
            }
            @Override public long insert(final Payload resource, final boolean simulate) {
                if (!(resource.variant() instanceof final GasStack variant)) return 0;
                final GasStack remaining = handler.insertChemical(new GasStack(variant, resource.amount()), simulate ? Action.SIMULATE : Action.EXECUTE);
                return resource.amount() - remaining.getAmount();
            }
            @Override public boolean allows(final Payload resource) {
                if (!(resource.variant() instanceof final GasStack variant)) return false;
                return filter.allows(variant.getTypeRegistryName().toString(), id -> Objects.requireNonNull(MekanismAPI.gasRegistry().tags())
                        .getTag(TagKey.create(MekanismAPI.GAS_REGISTRY_NAME, new ResourceLocation(id))).contains(variant.getType()));
            }
        };
    }

    public static String ingredientId(final Object ingredient) {
        return ingredient instanceof final GasStack stack && !stack.isEmpty() ? stack.getTypeRegistryName().toString() : null;
    }

    public static boolean exists(final String id) { return MekanismAPI.gasRegistry().containsKey(new ResourceLocation(id)); }

    private static Payload gas(final GasStack stack, final long maximum) {
        return stack.isEmpty() ? null : new Payload(ResourceType.CHEMICAL, new GasStack(stack, 1), Math.min(maximum, stack.getAmount()));
    }
    @Override public boolean same(final Payload a, final Payload b) {
        return a.variant() instanceof GasStack x && b.variant() instanceof GasStack y && x.isTypeEqual(y);
    }
    @Override public CompoundTag save(final Payload resource) {
        return new GasStack((GasStack) resource.variant(), resource.amount()).write(new CompoundTag());
    }
    @Override public Payload load(final CompoundTag tag) {
        return gas(GasStack.readFromNBT(tag), Long.MAX_VALUE);
    }
}
