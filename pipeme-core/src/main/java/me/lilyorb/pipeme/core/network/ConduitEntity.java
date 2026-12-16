package me.lilyorb.pipeme.core.network;

import me.lilyorb.pipeme.core.CoreContent;
import me.lilyorb.pipeme.core.block.PipeBlock;
import me.lilyorb.pipeme.core.network.PipeManager;
import me.lilyorb.pipeme.core.network.PipeSavedData;
import me.lilyorb.pipeme.core.network.PipeState;
import me.lilyorb.pipeme.core.transport.Payload;
import me.lilyorb.pipeme.core.transport.ResourceAdapter;
import me.lilyorb.pipeme.core.transport.ResourceFilter;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import me.lilyorb.pipeme.core.transport.ResourcePort;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.Nullable;

public class ConduitEntity extends BlockEntity implements me.lilyorb.pipeme.core.network.PipeConduitAccess {
    private final Object[] peers = new Object[6];
    public Object peerIdentity(final BlockEntity peer, final Direction side) {
        if (peer != null) return peer;
        final int face = side.get3DDataValue();
        if (this.peers[face] == null) this.peers[face] = new Object();
        return this.peers[face];
    }
    private final ConduitBuffer[] buffers = new ConduitBuffer[6 * PipeManager.platform().kinds().length * 2];
    private final LazyOptional<?>[] handlers = new LazyOptional<?>[6 * PipeManager.platform().kinds().length];
    public ConduitEntity(final BlockPos position, final BlockState state) {
        this(CoreContent.CONDUIT_ENTITY.get(), position, state);
    }
    protected ConduitEntity(final BlockEntityType<?> type, final BlockPos position, final BlockState state) {
        super(type, position, state);
    }

    private int roles(final Direction side, final ResourceKind type) {
        if (!(this.level instanceof final ServerLevel server) || !server.getServer().isSameThread() || this.isRemoved())
            return 0;
        final PipeBlock pipe = (PipeBlock) this.getBlockState().getBlock();
        if (!pipe.universal() && pipe.resourceType() != type) return 0;
        final var settings = PipeSavedData.get(server);
        if (!settings.conduitsAllowed(this.worldPosition.asLong())
                || (settings.resources(this.worldPosition.asLong()) & 1 << type.ordinal()) == 0)
            return 0;
        final var face = settings.face(this.worldPosition.asLong(), side.get3DDataValue(), false);
        final int mode = settings.configuration(this.worldPosition.asLong()) >>> (side.get3DDataValue() * 2) & 3;
        if (mode == PipeState.DISCONNECTED) return 0;
        final boolean extraction = face == null || face.colorMask(true, type) != 0;
        final boolean insertion = face == null || face.colorMask(false, type) != 0;
        return (PipeState.extracts(mode) && extraction ? 1 : 0) | (PipeState.inserts(mode) && insertion ? 2 : 0);
    }
    private boolean configured(final Direction side, final ResourceKind type) {
        return this.roles(side, type) != 0;
    }
    boolean allowsRole(final Direction side, final ResourceKind type, final boolean incoming) {
        return (this.roles(side, type) & (incoming ? 1 : 2)) != 0;
    }
    boolean connected(final Direction side, final ResourceKind type) {
        if (!this.configured(side, type)) return false;
        final ServerLevel server = (ServerLevel) this.level;
        final BlockPos adjacent = this.worldPosition.relative(side);
        final var chunk = server.getChunkSource().getChunkNow(adjacent.getX() >> 4, adjacent.getZ() >> 4);
        return chunk != null && PipeManager.platform().conduitSupports(chunk.getBlockState(adjacent), type);
    }
    public boolean owns(final int face, final ResourceKind type, final ConduitBuffer buffer, final boolean incoming) {
        return !this.isRemoved()
                && this.buffers[(face * PipeManager.platform().kinds().length + type.ordinal()) * 2
                           + (incoming ? 0 : 1)]
                == buffer;
    }
    public ConduitBuffer buffer(final Direction side, final ResourceKind type, final boolean incoming) {
        if (!this.configured(side, type) || PipeManager.platform().adapter(type) == null) return null;
        final int key = (side.get3DDataValue() * PipeManager.platform().kinds().length + type.ordinal()) * 2
                + (incoming ? 0 : 1);
        if (this.buffers[key] == null)
            this.buffers[key] = new ConduitBuffer(
                    this, (ServerLevel) this.level, this.worldPosition, side.get3DDataValue(), type, incoming);
        return this.buffers[key];
    }
    @Override
    public ResourcePort port(
            final BlockEntity peer, final Direction side, final ResourceKind type, final ResourceFilter filter) {
        if (!this.connected(side, type)) return null;
        final ConduitBuffer buffer = this.buffer(side, type, true);
        final ConduitBuffer output = this.buffer(side, type, false);
        if (output != null) output.signal(buffer);
        if (buffer == null) return null;
        final ResourceAdapter adapter = PipeManager.platform().adapter(type);
        final Object identity = this.peerIdentity(peer, side);
        return new ResourcePort() {
            @Override
            public boolean valid() {
                return !isRemoved() && (peer == null || !peer.isRemoved()) && connected(side, type) && buffer.valid();
            }
            @Override
            public Object identity() {
                return identity;
            }
            @Override
            public Object handlerIdentity() {
                return buffer;
            }
            @Override
            public int slots() {
                return 1;
            }
            @Override
            public Payload sample(final int slot, final long maximum) {
                return buffer.sample(slot, maximum);
            }
            @Override
            public Payload extract(final int slot, final Payload resource, final long maximum, final boolean simulate) {
                return buffer.extract(slot, resource, maximum, simulate);
            }
            @Override
            public long insert(final Payload resource, final boolean simulate) {
                return output.insert(resource, simulate);
            }
            @Override
            public boolean allows(final Payload resource) {
                return filter.allows(adapter.resourceId(resource),
                        tag -> adapter.resourceTag(resource, tag), nbt -> adapter.matchesNbt(resource, nbt));
            }
        };
    }
    @Override
    public <T> LazyOptional<T> getCapability(final Capability<T> capability, final @Nullable Direction side) {
        if (side == null) return super.getCapability(capability, side);
        final ResourceKind type = PipeManager.platform().capabilityKind(capability);
        if (type == null || !this.configured(side, type)) return super.getCapability(capability, side);
        final BlockPos adjacent = this.worldPosition.relative(side);
        final var chunk =
                ((ServerLevel) this.level).getChunkSource().getChunkNow(adjacent.getX() >> 4, adjacent.getZ() >> 4);

        if (chunk != null && !PipeManager.platform().conduitSupports(chunk.getBlockState(adjacent), type))
            return super.getCapability(capability, side);
        final int key = side.get3DDataValue() * PipeManager.platform().kinds().length + type.ordinal();
        final ConduitBuffer buffer = this.buffer(side, type, true);
        final ConduitBuffer output = this.buffer(side, type, false);
        if (output != null) output.signal(buffer);
        if (buffer == null || output == null) return super.getCapability(capability, side);
        if (this.handlers[key] == null)
            this.handlers[key] = LazyOptional.of(() -> PipeManager.platform().capabilityHandler(type, buffer, output));
        return this.handlers[key].cast();
    }
    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof final ServerLevel server) {
            PipeManager.get(server).neighbor(this.worldPosition);
            for (final Direction side : Direction.values()) {
                final BlockPos adjacent = this.worldPosition.relative(side);
                if (server.getChunkSource().getChunkNow(adjacent.getX() >> 4, adjacent.getZ() >> 4) != null)
                    server.neighborChanged(adjacent, this.getBlockState().getBlock(), this.worldPosition);
            }
        }
    }
    @Override
    public void onChunkUnloaded() {
        this.invalidateCaps();
        super.onChunkUnloaded();
    }
    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        for (int key = 0; key < this.handlers.length; key++) {
            if (this.handlers[key] != null) this.handlers[key].invalidate();
            this.handlers[key] = null;
        }
    }
}
