package me.lilyorb.pipeme.integration;

import mekanism.api.Action;
import mekanism.api.math.FloatingLong;
import mekanism.api.energy.IStrictEnergyHandler;
import me.lilyorb.pipeme.core.transport.Payload;
import me.lilyorb.pipeme.core.transport.ResourceAdapter;
import me.lilyorb.pipeme.core.transport.ResourceFilter;
import me.lilyorb.pipeme.core.transport.ResourcePort;
import me.lilyorb.pipeme.network.ResourceType;
import me.lilyorb.pipeme.transport.ForgeAdapters;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.common.util.NonNullConsumer;

public final class MekanismEnergyAdapter implements ResourceAdapter {
    private static final Capability<IStrictEnergyHandler> STRICT_ENERGY = CapabilityManager.get(new CapabilityToken<>() { });
    private final ResourceAdapter forge = ForgeAdapters.ENERGY;

    @Override
    public ResourcePort open(final BlockEntity machine, final Direction side, final ResourceFilter filter, final Runnable invalidated) {
        final LazyOptional<IStrictEnergyHandler> optional = machine.getCapability(STRICT_ENERGY, side);
        final IStrictEnergyHandler handler = optional.orElse(null);
        if (handler == null) return this.forge.open(machine, side, filter, invalidated);
        final NonNullConsumer<LazyOptional<IStrictEnergyHandler>> listener = ignored -> invalidated.run();
        optional.addListener(listener);
        return new ResourcePort() {
            @Override
            public void close() {
                optional.removeListener(listener);
            }

            @Override
            public boolean valid() {
                return !machine.isRemoved() && optional.isPresent();
            }

            @Override
            public Object handlerIdentity() {
                return handler;
            }

            @Override
            public Object identity() {
                return machine;
            }

            @Override
            public int slots() {
                return handler.getEnergyContainerCount();
            }

            @Override
            public Payload sample(final int slot, final long maximum) {
                if (maximum <= 0 || slot < 0 || slot >= this.slots()) return null;
                final long stored = Math.min(maximum, handler.getEnergy(slot).floor().longValue());
                return stored > 0 ? energy(stored) : null;
            }

            @Override
            public Payload extract(final int slot, final Payload resource, final long maximum, final boolean simulate) {
                if (resource.type() != ResourceType.ENERGY || maximum <= 0 || slot < 0 || slot >= this.slots()) return null;
                final FloatingLong extracted = handler.extractEnergy(slot, FloatingLong.create(maximum), action(simulate));
                final long amount = Math.min(maximum, extracted.floor().longValue());
                return amount > 0 ? energy(amount) : null;
            }

            @Override
            public long insert(final Payload resource, final boolean simulate) {
                if (resource.type() != ResourceType.ENERGY || resource.amount() <= 0) return 0;
                final FloatingLong requested = FloatingLong.create(resource.amount());
                final FloatingLong remainder = handler.insertEnergy(requested, action(simulate));
                return Math.max(0, Math.min(resource.amount(), requested.subtract(remainder).floor().longValue()));
            }

            @Override
            public boolean allows(final Payload resource) {
                return resource.type() == ResourceType.ENERGY;
            }
        };
    }

    @Override
    public String resourceId(final Payload resource) {
        return this.forge.resourceId(resource);
    }

    @Override
    public boolean resourceTag(final Payload resource, final String tag) {
        return this.forge.resourceTag(resource, tag);
    }

    @Override
    public boolean matchesNbt(final Payload resource, final CompoundTag nbt) {
        return this.forge.matchesNbt(resource, nbt);
    }

    @Override
    public CompoundTag save(final Payload resource) {
        return this.forge.save(resource);
    }

    @Override
    public Payload load(final CompoundTag tag) {
        return this.forge.load(tag);
    }

    private static Action action(final boolean simulate) {
        return simulate ? Action.SIMULATE : Action.EXECUTE;
    }

    private static Payload energy(final long amount) {
        return amount <= 0 ? null : new Payload(ResourceType.ENERGY, ResourceType.ENERGY, amount);
    }
}
