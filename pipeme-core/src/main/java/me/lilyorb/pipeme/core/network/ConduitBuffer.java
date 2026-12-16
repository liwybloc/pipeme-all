package me.lilyorb.pipeme.core.network;

import me.lilyorb.pipeme.core.network.PipeManager;
import me.lilyorb.pipeme.core.network.PipeSavedData;
import me.lilyorb.pipeme.core.transport.Payload;
import me.lilyorb.pipeme.core.transport.ResourceAdapter;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import me.lilyorb.pipeme.core.transport.ResourcePort;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

public final class ConduitBuffer implements ResourcePort, me.lilyorb.pipeme.core.network.PipeConduitPort {
    private final ConduitEntity owner;
    private final ServerLevel level;
    private final BlockPos position;
    private final int face;
    private final ResourceKind type;
    private final ResourceAdapter adapter;
    private final boolean incoming;
    private Object signal = this;
    private final PipeSavedData.Face saved;
    private Payload contents;
    private boolean blocked;
    private boolean exporting;

    public ConduitBuffer(final ConduitEntity owner, final ServerLevel level, final BlockPos position, final int face,
            final ResourceKind type, final boolean incoming) {
        this.owner = owner;
        this.incoming = incoming;
        this.level = level;
        this.position = position;
        this.face = face;
        this.type = type;
        this.adapter = PipeManager.platform().adapter(type);
        this.saved = PipeSavedData.get(level).channel(position.asLong(), face, type, true);
        this.contents = incoming ? this.saved.bridgeInputLive : this.saved.bridgeOutputLive;
        final var stored = incoming ? this.saved.bridge : this.saved.bridgeOutput;
        if (this.contents == null && stored != null) {
            try {
                this.contents = this.adapter.load(stored);
            } catch (final RuntimeException failure) {
                this.blocked = true;
            }
            this.blocked |= this.contents == null;
        }
        this.blocked |= this.contents != null && this.contents.type() != this.type;
    }
    public void signal(final Object signal) {
        this.signal = signal;
    }
    public int channels() {
        return this.contents == null ? 65535 : this.saved.bridgeChannels;
    }
    public long receive(final Payload resource, final boolean simulate) {
        if (!this.incoming || !this.allowsExternal(resource, true)) return 0;
        final int channels = PipeManager.get(this.level).conduitChannels(this.position, this.face, this.type, resource);
        if (channels == 0 || this.contents != null && channels != this.saved.bridgeChannels) return 0;
        if (!simulate) this.saved.bridgeChannels = channels;
        return this.insert(resource, simulate);
    }
    public long capacity() {
        return PipeManager.platform().conduitCapacity(this.type);
    }
    public Payload contents() {
        return this.blocked ? null : this.contents;
    }
    public boolean permitsExternal(final boolean inserting) {
        return this.owner.allowsRole(net.minecraft.core.Direction.from3DDataValue(this.face), this.type, inserting);
    }
    public boolean allowsExternal(final Payload resource, final boolean inserting) {
        return this.valid()
                && PipeManager.get(this.level).conduitAllows(this.position, this.face, this.type, resource, inserting);
    }
    public Payload export(final Payload resource, final long maximum, final boolean simulate) {
        if (this.exporting || maximum <= 0 || !this.allowsExternal(resource, false)) return null;
        final var tier = PipeManager.get(this.level).tier(this.position, this.face);
        final long now = this.level.getGameTime();
        final boolean expired = this.saved.conduitWindow == Long.MIN_VALUE || this.saved.conduitWindow > now
                || now - this.saved.conduitWindow >= tier.interval(this.type);
        final long available =
                tier.amount(this.type) - Math.min(tier.amount(this.type), expired ? 0 : this.saved.conduitSpent);
        if (simulate) return this.extract(0, resource, Math.min(maximum, available), true);
        this.exporting = true;
        try {
            final Payload result = this.extract(0, resource, Math.min(maximum, available), false);
            if (result != null) {
                if (expired) {
                    this.saved.conduitWindow = now;
                    this.saved.conduitSpent = 0;
                }
                this.saved.conduitSpent += result.amount();
                PipeSavedData.get(this.level).setDirty();
            }
            return result;
        } finally {
            this.exporting = false;
        }
    }
    private void changed() {
        if (this.incoming) {
            this.saved.bridgeInputLive = this.contents;
            this.saved.bridge = null;
        } else {
            this.saved.bridgeOutputLive = this.contents;
            this.saved.bridgeOutput = null;
        }
        PipeSavedData.get(this.level).setDirty();
        PipeManager.storageChanged(this.signal);
    }
    @Override
    public boolean valid() {
        if (!this.level.getServer().isSameThread()) return false;
        final var chunk = this.level.getChunkSource().getChunkNow(this.position.getX() >> 4, this.position.getZ() >> 4);
        return !this.blocked && chunk != null
                && chunk.getBlockEntity(
                           this.position, net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.CHECK)
                           instanceof final ConduitEntity owner
                && owner == this.owner && owner.owns(this.face, this.type, this, this.incoming)
                && owner.connected(net.minecraft.core.Direction.from3DDataValue(this.face), this.type);
    }
    @Override
    public Object identity() {
        return this;
    }
    @Override
    public int slots() {
        return 1;
    }
    @Override
    public Payload sample(final int slot, final long maximum) {
        return this.contents == null ? null : this.contents.withAmount(Math.min(maximum, this.contents.amount()));
    }
    @Override
    public Payload extract(final int slot, final Payload resource, final long maximum, final boolean simulate) {
        if (this.contents == null || !this.adapter.same(this.contents, resource)) return null;
        final long amount = Math.min(this.contents.amount(), maximum);
        if (amount <= 0) return null;
        final Payload result = this.contents.withAmount(amount);
        if (!simulate) {
            final long remaining = this.contents.amount() - amount;
            this.contents = remaining == 0 ? null : this.contents.withAmount(remaining);
            this.changed();
        }
        return result;
    }
    @Override
    public long insert(final Payload resource, final boolean simulate) {
        if (this.blocked || resource.amount() <= 0 || resource.type() != this.type
                || this.contents != null && !this.adapter.same(this.contents, resource))
            return 0;
        final long stored = this.contents == null ? 0 : this.contents.amount();
        final long capacity = PipeManager.platform().conduitCapacity(resource);
        final long accepted = Math.max(0, Math.min(capacity - stored, resource.amount()));
        if (accepted > 0 && !simulate) {
            this.contents = resource.withAmount(stored + accepted);
            this.changed();
        }
        return accepted;
    }
}
