package me.lilyorb.pipeme.extended;

import me.lilyorb.pipeme.core.transport.Payload;
import me.lilyorb.pipeme.core.transport.ResourceAdapter;
import me.lilyorb.pipeme.core.transport.ResourceFilter;
import me.lilyorb.pipeme.core.transport.ResourcePort;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.common.util.NonNullConsumer;

final class ScalarAdapter implements ResourceAdapter {
    private final ExtendedKind kind;
    private final NativeStorage.Binding[] bindings;

    ScalarAdapter(final ExtendedKind kind, final NativeStorage.Binding... bindings) {
        this.kind = kind;
        this.bindings = bindings.clone();
    }

    boolean available() {
        for (final var binding : bindings)
            if (binding.available()) return true;
        return false;
    }
    @Override
    public String resourceId(final Payload payload) {
        return "pipeme_extended:" + kind.id();
    }
    @Override
    public CompoundTag save(final Payload payload) {
        final CompoundTag tag = new CompoundTag();
        tag.putString("variant", (String) payload.variant());
        tag.putLong("quantity", payload.amount());
        return tag;
    }

    @Override
    public Payload load(final CompoundTag tag) {
        final String variant = tag.getString("variant");
        final long amount = tag.getLong("quantity");
        if (amount <= 0) return null;
        for (final var binding : bindings)
            if (binding.variant().equals(variant)) return new Payload(kind, variant, amount);
        return null;
    }

    @Override
    public ResourcePort open(
            final BlockEntity machine, final Direction side, final ResourceFilter filter, final Runnable invalidated) {
        if (machine == null || machine.isRemoved()) return null;
        for (final var binding : bindings) {
            final NativeStorage.Access access = binding.open(machine, side);
            if (access != null) return new Port(machine, access, invalidated);
        }
        return null;
    }
    private final class Port implements ResourcePort {
        private final BlockEntity machine;
        private final NativeStorage.Access access;
        private final NonNullConsumer<LazyOptional<Object>> listener;
        private boolean closed;
        Port(final BlockEntity machine, final NativeStorage.Access access, final Runnable invalidated) {
            this.machine = machine;
            this.access = access;
            this.listener = ignored -> invalidated.run();
            if (access.optional() != null) access.optional().addListener(this.listener);
        }
        @Override
        public boolean valid() {
            return !closed && !machine.isRemoved() && machine.getLevel() != null
                    && (access.optional() == null || access.optional().isPresent());
        }
        @Override
        public void close() {
            closed = true;
            if (access.optional() != null) access.optional().removeListener(listener);
        }
        @Override
        public Object identity() {
            return machine;
        }
        @Override
        public Object handlerIdentity() {
            return access.handler();
        }
        @Override
        public int slots() {
            return 1;
        }
        @Override
        public boolean allows(final Payload resource) {
            return resource.type() == kind && access.variant().equals(resource.variant());
        }
        private Payload payload(long amount) {
            return amount > 0 ? new Payload(kind, access.variant(), amount) : null;
        }
        @Override
        public Payload sample(final int slot, final long maximum) {
            return slot != 0 || !valid() ? null : payload(Math.min(maximum, access.available()));
        }
        @Override
        public Payload extract(final int slot, final Payload resource, final long maximum, final boolean simulate) {
            if (slot != 0 || !valid() || !allows(resource)) return null;
            final long amount = Math.min(Math.min(maximum, resource.amount()), access.available());
            if (amount <= 0) return null;
            return payload(simulate ? amount : access.remove(amount));
        }
        @Override
        public long insert(final Payload resource, final boolean simulate) {
            if (!valid() || !allows(resource)) return 0;
            final long amount = Math.min(resource.amount(), access.room());
            return amount <= 0 ? 0 : simulate ? amount : access.add(amount);
        }
    }
}
