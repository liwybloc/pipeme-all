package me.lilyorb.pipeme.core.network;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.*;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import me.lilyorb.pipeme.core.PipeConfig;
import me.lilyorb.pipeme.core.block.BasePipeBlock;
import me.lilyorb.pipeme.core.item.WrenchState;
import me.lilyorb.pipeme.core.network.EndpointRegistry;
import me.lilyorb.pipeme.core.network.PackedPosition;
import me.lilyorb.pipeme.core.network.PipeGraph;
import me.lilyorb.pipeme.core.network.PipeSavedData;
import me.lilyorb.pipeme.core.network.PipeState;
import me.lilyorb.pipeme.core.routing.VisualArrow;
import me.lilyorb.pipeme.core.routing.VisualGraph;
import me.lilyorb.pipeme.core.routing.VisualRouting;
import me.lilyorb.pipeme.core.routing.VisualSync;
import me.lilyorb.pipeme.core.transport.Payload;
import me.lilyorb.pipeme.core.transport.PipeRate;
import me.lilyorb.pipeme.core.transport.ResourceAdapter;
import me.lilyorb.pipeme.core.transport.ResourceFilter;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import me.lilyorb.pipeme.core.transport.ResourcePort;
import me.lilyorb.pipeme.core.transport.TimingWheel;
import me.lilyorb.pipeme.core.transport.TransferEngine;
import me.lilyorb.pipeme.core.transport.TransferMode;
import me.lilyorb.pipeme.core.wireless.WirelessFabric;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class PipeManager implements PipeGraph.Listener, me.lilyorb.pipeme.core.network.PipeNetworkAccess {
    private static final Map<ServerLevel, PipeManager> LEVELS = new IdentityHashMap<>();
    private static volatile PipeManager[] managers = new PipeManager[0];
    private static volatile boolean stressEnabled;
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final ResourceFilter UNFILTERED = new ResourceFilter();
    private static final Direction[] DIRECTIONS = Direction.values();
    private static PipePlatform platform;
    private final ResourceKind[] TYPES = platform.kinds();
    public static void configure(final PipePlatform value) {
        if (platform != null) throw new IllegalStateException("Pipe platform already configured");
        platform = java.util.Objects.requireNonNull(value);
    }
    public static PipePlatform platform() {
        return platform;
    }
    public static boolean stressEnabled() {
        return stressEnabled;
    }
    public static boolean stressEnabled(final boolean enabled) {
        stressEnabled = enabled;
        return stressEnabled;
    }
    private static long elapsed(final long started) {
        return Math.max(0, System.nanoTime() - started);
    }
    private final ServerLevel level;
    private final PipeSavedData data;
    private final PipeGraph graph = new PipeGraph(this, TYPES);
    private final EndpointRegistry<Endpoint> endpoints = new EndpointRegistry<>(48);
    private final Int2ObjectOpenHashMap<Probe> probes = new Int2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<LongOpenHashSet> chunks = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectLinkedOpenHashMap<ChunkScan> scans = new Long2ObjectLinkedOpenHashMap<>();
    private final Long2LongLinkedOpenHashMap unloadedChunks = new Long2LongLinkedOpenHashMap();
    private final LongLinkedOpenHashSet mutations = new LongLinkedOpenHashSet();
    private final LongLinkedOpenHashSet refresh = new LongLinkedOpenHashSet();
    private final LongLinkedOpenHashSet visuals = new LongLinkedOpenHashSet();
    private final int[] headVisuals = new int[12];
    private final ConcurrentLinkedQueue<Long> invalidated = new ConcurrentLinkedQueue<>();
    private final TimingWheel<Endpoint> scheduler = new TimingWheel<>();
    private final TimingWheel<Probe> retry = new TimingWheel<>();
    private final TransferEngine transfers = new TransferEngine();
    private record LinkPolicy(long topology, long endpoints, boolean active) {}
    private final Map<PipeGraph.Network, LinkPolicy> linkPolicies = new java.util.WeakHashMap<>();
    private final it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<Wake> wakes =
            new it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<>();
    private final IdentityHashMap<Object, ObjectArrayList<Endpoint>> storagePorts = new IdentityHashMap<>();
    private final ConcurrentLinkedQueue<Object> storageNotices = new ConcurrentLinkedQueue<>();
    private final ObjectLinkedOpenHashSet<Endpoint> eager = new ObjectLinkedOpenHashSet<>();
    private boolean notifying;
    private boolean ticking;
    private long notificationTick = Long.MIN_VALUE;
    private long notificationNanos;
    private boolean transferring;
    private long transferDeadline;
    private long successful;
    private long failed;
    private long failedCapabilities;
    private long quantity;
    private long lastNanos;
    private long stressPlacementNanos, stressBreakingNanos, stressConnectionsNanos, stressTransfersNanos,
            stressTicksNanos;
    private long stressPlacements, stressBreakings, stressConnections, stressTransfers, stressTicks;
    private final Long2LongOpenHashMap stressBreakStarts = new Long2LongOpenHashMap();
    private final Long2LongOpenHashMap stressPlaceStarts = new Long2LongOpenHashMap();

    private PipeManager(final ServerLevel level) {
        this.level = level;
        this.data = PipeSavedData.get(level);
    }
    public static synchronized PipeManager get(final ServerLevel level) {
        PipeManager manager = LEVELS.get(level);
        if (manager == null) {
            manager = new PipeManager(level);
            LEVELS.put(level, manager);
            managers = LEVELS.values().toArray(new PipeManager[0]);
        }
        return manager;
    }
    public static synchronized void unload(final ServerLevel level) {
        final PipeManager manager = LEVELS.remove(level);
        managers = LEVELS.values().toArray(new PipeManager[0]);
        if (manager != null) {
            manager.close();
            WirelessFabric.invalidate(level.getServer());
        }
    }
    public static synchronized void shutdown() {
        managers = new PipeManager[0];
        for (final PipeManager manager : LEVELS.values())
            manager.close();
        LEVELS.clear();
    }
    private void close() {
        for (final Endpoint endpoint : this.endpoints.values()) {
            endpoint.persist();
            this.scheduler.cancel(endpoint);
            endpoint.port.close();
        }
        this.endpoints.clear();
        synchronized (this.storagePorts) {
            this.storagePorts.clear();
        }
        this.eager.clear();
        this.storageNotices.clear();
        for (final Probe probe : this.probes.values())
            this.retry.cancel(probe);
        this.probes.clear();
    }

    public void queue(final BlockPos pos) {
        this.mutations.add(pos.asLong());
        WirelessFabric.invalidate(this.level.getServer());
    }
    public void neighbor(final BlockPos pos) {
        final int pipe = this.graph.index(pos.asLong());
        if (pipe < 0) {
            this.queue(pos);
            return;
        }
        for (int face = 0; face < 6; face++)
            if (this.graph.needsRepair(pipe, face)) {
                this.mutations.add(pos.asLong());
                return;
            }
        this.refresh.add(pos.asLong());
    }

    public ItemStack upgradeStack(final BlockPos position, final int face) {
        final PipeSavedData.Face saved = this.data.face(position.asLong(), face, false);
        if (saved == null || saved.tier == 0) return ItemStack.EMPTY;
        if (!saved.upgrade.isEmpty()) return saved.upgrade.copyWithCount(1);
        return platform.upgradeStack(saved.tier);
    }

    public void upgradeStack(final BlockPos position, final int face, final ItemStack stack) {
        if (!stack.isEmpty() && !(platform.upgradeTier(stack) >= 0))
            throw new IllegalArgumentException("Expected a pipe upgrade");
        final int pipe = this.graph.index(position.asLong());
        final Endpoint endpoint =
                pipe < 0 ? null : this.endpoints.get(pipe * 48 + face * 8 + this.graph.type(pipe).ordinal());
        if (endpoint != null) endpoint.persist();
        final PipeSavedData.Face saved = this.data.face(position.asLong(), face, true);
        saved.tier = stack.isEmpty() ? 0 : platform.upgradeTier(stack);
        saved.upgrade = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        this.data.setDirty();
        this.refresh.add(position.asLong());
        this.nudge(position);
    }

    public PipeRate upgrade(final BlockPos position, final int face, final PipeRate tier) {
        final PipeSavedData.Face saved = this.data.face(position.asLong(), face, true);
        final PipeRate old = platform.rate(saved.tier);
        if (old != tier)
            this.upgradeStack(
                    position, face, tier == platform.rate(0) ? ItemStack.EMPTY : platform.upgradeStack(tier.ordinal()));
        return old;
    }

    public void nudge(final BlockPos position) {
        final int pipe = this.graph.index(position.asLong());
        if (pipe < 0) return;
        for (int slot = 0; slot < 48; slot++) {
            final Endpoint endpoint = this.endpoints.get(pipe * 48 + slot);
            if (endpoint == null || !endpoint.provider) continue;
            this.scheduler.wake(endpoint, this.level.getGameTime() + 1);
            if (platform.immediate(endpoint.tier())) this.eager.add(endpoint);
        }
        if (!this.ticking) this.drainNotifications();
    }

    public static void refund(final Player player, final PipeRate tier) {
        if (tier == platform.rate(0)) return;
        final ItemStack stack = platform.upgradeStack(tier.ordinal());
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    public static void storageChanged(final Object storage) {
        if (storage instanceof final BlockEntity machine) {
            if (!(machine.getLevel() instanceof final ServerLevel server)) return;
            for (final PipeManager manager : managers)
                if (manager.level == server) {
                    manager.notice(storage);
                    break;
                }
            return;
        }
        for (final PipeManager manager : managers)
            manager.notice(storage);
    }

    private void notice(final Object storage) {
        if (!this.level.getServer().isSameThread()) {
            synchronized (this.storagePorts) {
                if (this.storagePorts.containsKey(storage)) this.storageNotices.add(storage);
            }
            return;
        }
        final ObjectArrayList<Endpoint> ports = this.storagePorts.get(storage);
        if (ports == null) return;
        for (int i = 0; i < ports.size(); i++) {
            final Endpoint endpoint = ports.get(i);
            endpoint.rejected = null;
            if (endpoint.provider && !endpoint.work.busy) {
                if (platform.immediate(endpoint.tier())) this.eager.add(endpoint);
                this.scheduler.wake(endpoint, this.level.getGameTime() + 1);
            }
            if (endpoint.destination && !this.transferring) this.wake(endpoint.network);
        }
        if (!this.ticking && !platform.deferImmediateStorage(storage)) this.drainNotifications();
    }

    private void index(final Endpoint endpoint, final Object storage) {
        synchronized (this.storagePorts) {
            if (storage != null)
                this.storagePorts.computeIfAbsent(storage, ignored -> new ObjectArrayList<>()).add(endpoint);
        }
    }
    private void unindex(final Endpoint endpoint, final Object storage) {
        synchronized (this.storagePorts) {
            final ObjectArrayList<Endpoint> ports = this.storagePorts.get(storage);
            if (ports == null) return;
            ports.remove(endpoint);
            if (ports.isEmpty()) this.storagePorts.remove(storage);
        }
    }

    private void drainNotifications() {
        if (this.notifying || this.transferring || (this.eager.isEmpty() && this.wakes.isEmpty())
                || this.graph.pending() || !this.mutations.isEmpty() || !this.scans.isEmpty()
                || !this.invalidated.isEmpty())
            return;
        final long now = this.level.getGameTime();
        if (this.notificationTick != now) {
            this.notificationTick = now;
            this.notificationNanos = 0;
        }
        final long available = PipeConfig.BUDGET_MICROS.get() * 500L - this.notificationNanos;
        if (available <= 0) return;
        final long started = System.nanoTime();
        final long previous = this.transferDeadline;
        this.transferDeadline = started + available;
        this.notifying = true;
        try {
            this.wakeProviders(this.transferDeadline);
            int quota = PipeConfig.PROVIDERS.get();
            while (!this.eager.isEmpty() && quota-- > 0 && System.nanoTime() < this.transferDeadline) {
                final Endpoint endpoint = this.eager.removeFirst();
                if (endpoint.valid && platform.immediate(endpoint.tier())) this.transfer(endpoint);
            }
        } finally {
            this.notificationNanos += System.nanoTime() - started;
            this.transferDeadline = previous;
            this.notifying = false;
        }
    }

    public int cycle(final BlockPos position, final int face) {
        final long pos = position.asLong();
        final int config = this.data.configuration(pos);
        final int mode = (config >>> (face * 2)) & 3;
        final BlockPos adjacent = position.relative(DIRECTIONS[face]);
        final boolean pipe =
                this.loaded(adjacent) && this.level.getBlockState(adjacent).getBlock() instanceof PipeBlockAccess;
        final int next =
                pipe ? (mode == PipeState.DISCONNECTED ? PipeState.AUTO : PipeState.DISCONNECTED) : switch (mode) {
                    case PipeState.AUTO -> PipeState.PROVIDER;
                    case PipeState.PROVIDER -> PipeState.BOTH;
                    case PipeState.BOTH -> PipeState.DISCONNECTED;
                    default -> PipeState.AUTO;
                };
        this.data.configure(pos, (config & ~(3 << (face * 2))) | next << (face * 2));
        this.queue(position);
        return next;
    }

    public void filter(final BlockPos position, final int face, final String entry, final boolean deny) {
        final PipeSavedData.Face settings = this.data.face(position.asLong(), face, true);
        settings.filter.set(entry, deny);
        settings.insertionFilter.set(entry, deny);
        this.settingsChanged(position, face);
    }

    public PipeRate tier(final BlockPos position, final int face) {
        if (this.level.getBlockState(position).getBlock() instanceof final PipeBlockAccess block && block.universal())
            return platform.enabled(block.tier());
        if (this.level.getBlockEntity(position) instanceof final PipeWirelessAccess wireless) return wireless.tier();
        final PipeSavedData.Face saved = this.data.face(position.asLong(), face, false);
        return platform.enabled(platform.rate(saved == null ? 0 : saved.tier));
    }

    public void role(final BlockPos position, final int face, final int mode) {
        if (mode < 0 || mode > 3) throw new IllegalArgumentException("Invalid face role");
        final int configuration = this.data.configuration(position.asLong());
        this.data.configure(position.asLong(), (configuration & ~(3 << (face * 2))) | mode << (face * 2));
        this.queue(position);
    }
    public void placed(final BlockPos position, final net.minecraft.world.entity.LivingEntity placer) {
        final boolean measure = stressEnabled;
        final long started = measure ? System.nanoTime() : 0;
        if (measure) this.stressPlaceStarts.put(position.asLong(), started);
        if (!(placer instanceof final Player player)) return;
        final ItemStack wrench = platform.wrench(player);
        if (!wrench.isEmpty()) {
            this.data.placement(position.asLong(), WrenchState.read(wrench));
            this.queue(position);
        }
    }
    public void placementCompleted(final BlockPos position) {
        final long started = this.stressPlaceStarts.remove(position.asLong());
        if (started != 0) {
            final long duration = elapsed(started);
            this.stressPlacementNanos += duration;
            this.stressPlacements++;
            this.logStress("placed pipe at " + position, duration);
        }
    }
    public void variantChanged(final BlockPos position) {
        final int pipe = this.graph.index(position.asLong());
        if (pipe >= 0) me.lilyorb.pipeme.core.routing.VisualRouting.invalidate(this.level, this.graph.network(pipe));
        this.queue(position);
    }

    private static int colorMask(final PipeSavedData.Face settings, final boolean functional, final boolean extracting,
            final ResourceKind type) {
        return functional                                                     ? settings.colorMask(extracting, type)
                : (settings.resources(extracting) & 1 << type.ordinal()) != 0 ? 1
                                                                              : 0;
    }
    public void routingChanged(final BlockPos position, final int face) {
        final var settings = this.data.face(position.asLong(), face, false);
        int resources = 0;
        if (settings != null)
            for (final ResourceKind type : TYPES)
                if (settings.resourceEnabled(type)) resources |= 1 << type.ordinal();
        if (this.data.expandResources(position.asLong(), resources)) this.queue(position);
        this.settingsChanged(position, face);
        final int pipe = this.graph.index(position.asLong());
        if (pipe >= 0) me.lilyorb.pipeme.core.routing.VisualRouting.invalidate(this.level, this.graph.network(pipe));
    }
    public void settingsChanged(final BlockPos position, final int face) {
        this.data.face(position.asLong(), face, true).settingsVersion++;
        this.data.setDirty();
        final int pipe = this.graph.index(position.asLong());
        if (pipe >= 0)
            for (int type = 0; type < 8; type++) {
                final Endpoint endpoint = this.endpoints.get(pipe * 48 + face * 8 + type);
                if (endpoint != null) endpoint.work.selection.reset();
            }
        this.refresh.add(position.asLong());
        if (pipe >= 0) {
            this.graph.network(pipe).endpointVersion++;
            this.wake(this.graph.network(pipe));
            WirelessFabric.policyChanged(this.level.getServer(), this, this.graph.network(pipe));
        }
        this.nudge(position);
    }

    public void removed(final BlockPos position) {
        final boolean measure = stressEnabled;
        final long started = measure ? System.nanoTime() : 0;
        if (measure) this.stressBreakStarts.put(position.asLong(), started);
        me.lilyorb.pipeme.core.routing.VisualSync.remove(this.level, position);
        for (int face = 0; face < 6; face++) {
            final PipeSavedData.Face saved = this.data.face(position.asLong(), face, false);
            if (saved == null) continue;
            saved.filter.set("", true);
            saved.insertionFilter.set("", true);
            saved.mode = TransferMode.ROUND_ROBIN;
            saved.settingsVersion++;
            if (saved.tier == 0) continue;
            final PipeRate tier = platform.rate(saved.tier);
            if (tier != platform.rate(0)) Block.popResource(this.level, position, this.upgradeStack(position, face));
            saved.tier = 0;
            saved.upgrade = ItemStack.EMPTY;
        }
        this.data.configure(position.asLong(), 0);
        this.queue(position);
    }
    public void removalCompleted(final BlockPos position) {
        final long started = this.stressBreakStarts.remove(position.asLong());
        if (started != 0) {
            final long duration = elapsed(started);
            this.stressBreakingNanos += duration;
            this.stressBreakings++;
            this.logStress("broke pipe at " + position, duration);
        }
    }
    public void resetStressDiagnostics() {
        this.stressPlacementNanos = 0;
        this.stressBreakingNanos = 0;
        this.stressConnectionsNanos = 0;
        this.stressTransfersNanos = 0;
        this.stressTicksNanos = 0;
        this.stressPlacements = 0;
        this.stressBreakings = 0;
        this.stressConnections = 0;
        this.stressTransfers = 0;
        this.stressTicks = 0;
        this.stressPlaceStarts.clear();
        this.stressBreakStarts.clear();
    }

    private boolean loaded(final BlockPos pos) {
        return !this.unloadedChunks.containsKey(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4))
                && this.level.hasChunkAt(pos);
    }

    public void load(final LevelChunk chunk) {
        WirelessFabric.invalidate(this.level.getServer());
        final long position = chunk.getPos().toLong();
        this.unloadedChunks.remove(position);
        final ChunkScan scan = this.scans.get(position);
        if (scan == null || scan.chunk != chunk) this.scans.put(position, new ChunkScan(chunk));

        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                final LongOpenHashSet positions =
                        this.chunks.get(ChunkPos.asLong(chunk.getPos().x + dx, chunk.getPos().z + dz));
                if (positions != null) this.refresh.addAll(positions);
            }
    }

    public void unload(final ChunkPos chunk) {
        me.lilyorb.pipeme.core.routing.VisualSync.unload(this.level, chunk);
        WirelessFabric.invalidate(this.level.getServer());
        this.unloadedChunks.putAndMoveToLast(chunk.toLong(), this.level.getGameTime() + 2);
        this.scans.remove(chunk.toLong());
        final LongOpenHashSet positions = this.chunks.get(chunk.toLong());
        if (positions != null) this.mutations.addAll(positions);
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                final LongOpenHashSet neighbors = this.chunks.get(ChunkPos.asLong(chunk.x + dx, chunk.z + dz));
                if (neighbors != null) this.refresh.addAll(neighbors);
            }
    }

    @Override
    public void visual(final PipeGraph.Network network) {
        me.lilyorb.pipeme.core.routing.VisualRouting.invalidate(this.level, network);
    }
    @Override
    public void topology(final PipeGraph.Network network) {
        me.lilyorb.pipeme.core.routing.VisualRouting.invalidate(this.level, network);
    }
    @Override
    public void changed(final int pipe) {
        this.visuals.add(this.graph.position(pipe));
    }

    @Override
    public void moved(final int pipe, final PipeGraph.Network from, final PipeGraph.Network to) {
        final long version = from.endpointVersion;
        this.endpoints.movePipe(pipe, from, to);
        if (version != from.endpointVersion) {
            this.wake(from);
            this.wake(to);
        }
    }

    private void removeEndpoint(final int key) {
        final Endpoint endpoint = this.endpoints.get(key);
        if (endpoint != null) {
            endpoint.persist();
            this.scheduler.cancel(endpoint);
            endpoint.port.close();
            for (final Object signal : endpoint.signals)
                if (signal != endpoint.identity() && signal != endpoint.handlerIdentity())
                    this.unindex(endpoint, signal);
            this.unindex(endpoint, endpoint.identity());
            if (endpoint.handlerIdentity() != endpoint.identity()) this.unindex(endpoint, endpoint.handlerIdentity());
            this.eager.remove(endpoint);
            final PipeGraph.Network network = endpoint.network;
            this.endpoints.remove(key);
            me.lilyorb.pipeme.core.routing.VisualRouting.invalidate(this.level, network);
            WirelessFabric.invalidate(this.level.getServer());
            this.wake(network);
        }
        final Probe probe = this.probes.remove(key);
        if (probe != null) this.retry.cancel(probe);
    }

    private void reconcile(final long packed) {
        final boolean measure = stressEnabled;
        final long started = measure ? System.nanoTime() : 0;
        final BlockPos pos = BlockPos.of(packed);
        try {
            int pipe = this.graph.index(packed);
            final BlockState state = this.loaded(pos) ? this.level.getBlockState(pos) : null;
            final PipeBlockAccess block =
                    state != null && state.getBlock() instanceof final PipeBlockAccess value ? value : null;
            final int resources = block == null ? 0
                                                : this.data.resources(packed) & platform.availableResources()
                            & (block.universal() ? 255 : 1 << block.resourceType().ordinal());
            if (pipe >= 0
                    && (block == null
                            || (block.resourceType() != this.graph.type(pipe)
                                    || block.connectionTier() != this.graph.tier(pipe)
                                    || resources != this.graph.resources(pipe)
                                    || this.data.strictResources(packed) != this.graph.strictResources(pipe)
                                    || (platform.wireless((Block) block)) != this.graph.wireless(pipe)))) {
                for (int slot = 0; slot < 48; slot++)
                    this.removeEndpoint(pipe * 48 + slot);
                final long chunk = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
                final LongOpenHashSet positions = this.chunks.get(chunk);
                if (positions != null) {
                    positions.remove(packed);
                    if (positions.isEmpty()) this.chunks.remove(chunk);
                }
                this.graph.remove(packed);
                for (int face = 0; face < 6; face++)
                    if (PackedPosition.canStep(packed, face)) {
                        final long adjacent = PackedPosition.step(packed, face);
                        if (this.graph.index(adjacent) >= 0) this.refresh.add(adjacent);
                    }
                pipe = -1;
                if (this.graph.pending() && block != null) {
                    this.mutations.add(packed);
                    return;
                }
            }
            if (block == null) {
                if (this.loaded(pos)) this.data.removePipe(packed);
                return;
            }
            if (pipe < 0) {
                pipe = this.graph.add(packed, block.resourceType(), this.data.configuration(packed),
                        block.connectionTier(), platform.wireless((Block) block), resources,
                        this.data.strictResources(packed));
                this.chunks
                        .computeIfAbsent(
                                ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4), ignored -> new LongOpenHashSet())
                        .add(packed);
            } else {
                final int config = this.data.configuration(packed);
                for (int face = 0; face < 6; face++) {
                    final int mode = (config >>> (face * 2)) & 3;
                    if (PipeState.mode(this.graph.state(pipe), face) == mode) continue;
                    for (int type = 0; type < 8; type++)
                        this.removeEndpoint(pipe * 48 + face * 8 + type);
                    this.graph.configure(pipe, face, mode);
                    if (this.graph.pending()) {
                        this.mutations.add(packed);
                        break;
                    }
                }
                if (!this.graph.pending())
                    for (int face = 0; face < 6; face++)
                        if (this.graph.needsRepair(pipe, face)) {
                            this.graph.configure(pipe, face, PipeState.mode(this.graph.state(pipe), face));
                            if (this.graph.pending()) {
                                this.mutations.add(packed);
                                break;
                            }
                        }
            }
            final boolean functional = BasePipeBlock.functional(state);
            if (this.graph.functional(pipe) != functional) {
                this.graph.functional(pipe, functional);
                me.lilyorb.pipeme.core.routing.VisualRouting.invalidate(this.level, this.graph.network(pipe));
            }
            this.refresh.add(packed);
            for (int face = 0; face < 6; face++)
                if (PackedPosition.canStep(packed, face)) {
                    final long neighbor = PackedPosition.step(packed, face);
                    if (this.graph.index(neighbor) >= 0) this.refresh.add(neighbor);
                }
        } finally {
            if (measure) {
                final long duration = elapsed(started);
                this.stressConnectionsNanos += duration;
                this.stressConnections++;
                this.logStress("reconciled pipe at " + pos, duration);
            }
        }
    }

    private void refresh(final long packed) {
        final int pipe = this.graph.index(packed);
        if (pipe < 0) return;
        for (int face = 0; face < 6; face++)
            if (this.graph.needsRepair(pipe, face)) {
                this.mutations.add(packed);
                return;
            }
        final BlockPos pos = BlockPos.of(packed);
        if (!this.loaded(pos)) return;
        final PipeBlockAccess block = (PipeBlockAccess) this.level.getBlockState(pos).getBlock();
        final boolean functional = BasePipeBlock.functional(this.level.getBlockState(pos));
        int providers = 0;
        int destinations = 0;
        for (int face = 0; face < 6; face++) {
            final int mode = PipeState.mode(this.graph.state(pipe), face);
            final BlockPos external = pos.relative(DIRECTIONS[face]);
            final boolean externalFace = mode != PipeState.DISCONNECTED && this.graph.neighbor(pipe, face) < 0
                    && this.loaded(external)
                    && !(this.level.getBlockState(external).getBlock() instanceof PipeBlockAccess);
            final boolean forbiddenConduit = externalFace && !this.data.conduitsAllowed(packed)
                    && platform.conduit(this.level.getBlockState(external));
            final BlockEntity machine = externalFace && !forbiddenConduit ? this.level.getBlockEntity(external) : null;
            final boolean externalConduit =
                    externalFace && !forbiddenConduit && platform.conduit(this.level.getBlockState(external));
            final PipeSavedData.Face settings = this.data.face(packed, face, machine != null || externalConduit);
            final PipeConduitAccess conduit =
                    this.level.getBlockEntity(pos) instanceof final PipeConduitAccess entity ? entity : null;
            for (final ResourceKind type : TYPES) {
                final int key = pipe * 48 + face * 8 + type.ordinal();
                final ResourceAdapter adapter = platform.adapter(type);
                final boolean extract = settings != null && PipeState.extracts(mode)
                        && colorMask(settings, functional, true, type) != 0;
                final boolean insert = settings != null && PipeState.inserts(mode)
                        && colorMask(settings, functional, false, type) != 0;
                final boolean conduitFace = conduit != null && externalConduit
                        && platform.conduitSupports(this.level.getBlockState(external), type);
                if (machine == null && !conduitFace || !platform.resourceAvailable(type.ordinal()) || adapter == null
                        || (!block.universal() && block.resourceType() != type) || (!extract && !insert)) {
                    this.removeEndpoint(key);
                    continue;
                }
                PipeSavedData.Face saved = block.universal() ? this.data.channel(packed, face, type, false) : settings;
                final ResourceFilter filter = UNFILTERED;
                final Endpoint existing = this.endpoints.get(key);
                final PipeWirelessAccess wireless =
                        this.level.getBlockEntity(pos) instanceof final PipeWirelessAccess bridge ? bridge : null;
                if (existing != null && existing.functional == functional
                        && existing.identity()
                                == (conduitFace ? conduit.peerIdentity(machine, DIRECTIONS[face]) : machine)
                        && (existing.handlerIdentity() instanceof PipeConduitPort) == conduitFace
                        && existing.provider
                                == (extract && (existing.port.canExtract() || saved != null && saved.recovery != null))
                        && existing.destination == (insert && existing.port.canInsert()) && existing.saved == saved
                        && existing.wireless == wireless && existing.port.valid()
                        && (existing.provider ? existing.port.canExtract() || saved != null && saved.recovery != null
                                              : existing.port.canInsert())) {
                    existing.refreshSignals(machine, DIRECTIONS[face ^ 1]);
                    if (existing.provider) providers |= 1 << face;
                    if (existing.destination) destinations |= 1 << face;
                    continue;
                }
                this.removeEndpoint(key);
                final ResourcePort port = conduitFace
                        ? conduit.port(machine, DIRECTIONS[face], type, filter)
                        : adapter.open(machine, DIRECTIONS[face ^ 1], filter, () -> this.invalidated.add(packed));
                if (port == null
                        || (!insert || !port.canInsert())
                                && (!extract || !port.canExtract() && (saved == null || saved.recovery == null))) {
                    if (port != null) port.close();
                    this.failedCapabilities++;
                    final Probe probe = new Probe(packed, key);
                    this.probes.put(key, probe);
                    this.retry.schedule(probe, this.level.getGameTime() + PipeConfig.RETRY.get());
                    continue;
                }
                if (saved == null) saved = this.data.channel(packed, face, type, true);
                final Endpoint endpoint =
                        new Endpoint(pipe, face, type, port, extract && (port.canExtract() || saved.recovery != null),
                                insert && port.canInsert(), adapter, saved, settings, block, functional);
                this.endpoints.add(endpoint, this.graph.network(pipe));
                me.lilyorb.pipeme.core.routing.VisualRouting.invalidate(this.level, endpoint.network);
                WirelessFabric.invalidate(this.level.getServer());
                endpoint.refreshSignals(machine, DIRECTIONS[face ^ 1]);
                this.index(endpoint, endpoint.identity());
                if (endpoint.handlerIdentity() != endpoint.identity()) this.index(endpoint, endpoint.handlerIdentity());
                this.wake(endpoint.network);
                if (endpoint.provider) {
                    providers |= 1 << face;
                    this.scheduler.schedule(endpoint, this.level.getGameTime() + 1);
                }
                if (endpoint.destination) destinations |= 1 << face;
            }
        }

        for (int face = 0; face < 6; face++) {
            final int mode = PipeState.mode(this.graph.state(pipe), face);
            final BlockPos external = pos.relative(DIRECTIONS[face]);
            if (mode == PipeState.DISCONNECTED || !this.loaded(external)
                    || this.level.getBlockState(external).getBlock() instanceof PipeBlockAccess
                    || this.level.getBlockEntity(external) == null
                            && !platform.conduit(this.level.getBlockState(external)))
                continue;
            if (platform.conduit(this.level.getBlockState(external))
                    && (!this.data.conduitsAllowed(packed)
                            || (platform.conduitResources(this.level.getBlockState(external))
                                       & this.data.resources(packed))
                                    == 0))
                continue;
            if (!block.universal()
                    && !platform.conduitSupports(this.level.getBlockState(external), block.resourceType()))
                continue;
            if (PipeState.extracts(mode)) providers |= 1 << face;
            if (PipeState.inserts(mode)) destinations |= 1 << face;
        }
        this.graph.endpoints(pipe, providers, destinations);
        int headCount = 0;
        for (int face = 0; face < 6; face++) {
            if (((providers | destinations) & 1 << face) == 0) continue;
            final PipeSavedData.Face settings = this.data.face(packed, face, false);
            if ((providers & 1 << face) != 0)
                this.headVisuals[headCount++] = me.lilyorb.pipeme.core.routing.VisualArrow.pack(face, false, false,
                        !functional                ? 0
                                : settings == null ? 1
                                                   : settings.extractionChannels(),
                        this.visualResources(pipe, face, true), face, true);
            if ((destinations & 1 << face) != 0)
                this.headVisuals[headCount++] = me.lilyorb.pipeme.core.routing.VisualArrow.pack(face, true, true,
                        !functional                ? 0
                                : settings == null ? 1
                                                   : settings.insertionChannels(),
                        this.visualResources(pipe, face, false), face, true);
        }
        me.lilyorb.pipeme.core.routing.VisualSync.heads(this.level, packed, this.headVisuals, headCount);
        if (headCount != 0) this.graph.network(pipe).visualPublished = true;
    }

    private void wake(final PipeGraph.Network network) {
        final Wake pending = this.wakes.get(network.id);
        if (pending == null)
            this.wakes.put(network.id, new Wake(network));
        else if (pending.cursor > 0)
            pending.again = true;
    }

    public void tick() {
        final boolean measureStress = stressEnabled;
        final long stressTickStarted = measureStress ? System.nanoTime() : 0;
        this.ticking = true;
        final long started = System.nanoTime();
        if (this.notificationTick != this.level.getGameTime()) {
            this.notificationTick = this.level.getGameTime();
            this.notificationNanos = 0;
        }
        final long budget = Math.max(0, PipeConfig.BUDGET_MICROS.get() * 1000L - this.notificationNanos);
        for (int i = 0; i < PipeConfig.ENDPOINTS.get(); i++) {
            final Object storage = this.storageNotices.poll();
            if (storage == null) break;
            this.notice(storage);
        }
        final long topologyDeadline = started + budget / 2;
        final long deadline = started + budget;
        this.transferDeadline = started + budget * 7 / 8;
        for (int i = 0; i < PipeConfig.ENDPOINTS.get(); i++) {
            final Long packed = this.invalidated.poll();
            if (packed == null) break;
            this.refresh.add(packed.longValue());
        }
        int expiry = PipeConfig.ENDPOINTS.get();
        while (!this.unloadedChunks.isEmpty() && expiry-- > 0 && System.nanoTime() < topologyDeadline) {
            final long chunk = this.unloadedChunks.firstLongKey();
            if (this.unloadedChunks.get(chunk) > this.level.getGameTime()) break;
            this.unloadedChunks.removeFirstLong();

            if (this.chunks.containsKey(chunk))
                this.unloadedChunks.putAndMoveToLast(chunk, this.level.getGameTime() + 2);
        }
        int topology = PipeConfig.TOPOLOGY.get();
        while (topology > 0 && System.nanoTime() < topologyDeadline) {
            if (this.graph.pending()) {
                final boolean measure = stressEnabled;
                final long topologyStarted = measure ? System.nanoTime() : 0;
                try {
                    topology -= this.graph.advance(
                            topology, Math.min(topology, PipeConfig.MIGRATIONS.get()), topologyDeadline);
                } finally {
                    if (measure) {
                        final long duration = elapsed(topologyStarted);
                        this.stressConnectionsNanos += duration;
                        this.stressConnections++;
                        this.logStress("advanced graph topology", duration);
                    }
                }
            } else if (!this.mutations.isEmpty()) {
                this.reconcile(this.mutations.removeFirstLong());
                topology--;
            } else if (!this.scans.isEmpty()) {
                final ChunkScan scan = this.scans.get(this.scans.firstLongKey());
                if (scan.step()) this.scans.removeFirst();
                topology--;
            } else
                break;
        }
        final long now = this.level.getGameTime();
        this.retry.run(now, PipeConfig.ENDPOINTS.get(), deadline, probe -> {
            this.probes.remove(probe.key, probe);
            this.refresh.add(probe.position);
        });
        if (!this.graph.pending() && this.mutations.isEmpty() && this.scans.isEmpty()) {
            int checks = PipeConfig.ENDPOINTS.get();
            while (!this.refresh.isEmpty() && checks-- > 0 && System.nanoTime() < started + budget * 3 / 4)
                this.refresh(this.refresh.removeFirstLong());
            this.wakeProviders(deadline);
            if (this.refresh.isEmpty())
                this.scheduler.run(now, PipeConfig.PROVIDERS.get(), this.transferDeadline, this::transfer);
            else
                this.scheduler.run(now, 0, this.transferDeadline, this::transfer);
        } else
            this.scheduler.run(now, 0, this.transferDeadline, this::transfer);
        int visuals = Math.min(PipeConfig.ENDPOINTS.get(), this.visuals.size());
        while (!this.visuals.isEmpty() && visuals-- > 0 && System.nanoTime() < deadline)
            this.visual(this.visuals.removeFirstLong());
        if (PipeConfig.DIAGNOSTICS.get()) this.lastNanos = System.nanoTime() - started + this.notificationNanos;
        this.ticking = false;

        this.drainNotifications();
        if (measureStress) {
            this.stressTicksNanos += elapsed(stressTickStarted);
            this.stressTicks++;
        }
    }

    private void visual(final long packed) {
        final int pipe = this.graph.index(packed);
        if (pipe < 0) return;

        final boolean pending = this.refresh.contains(packed);
        final BlockPos pos = BlockPos.of(packed);
        if (!this.loaded(pos)) return;
        final BlockState state = this.level.getBlockState(pos);
        if (!(state.getBlock() instanceof PipeBlockAccess)) return;
        int masks = this.graph.state(pipe);
        if (pending) {
            masks &= 63;
            for (int face = 0; face < 6; face++) {
                final BasePipeBlock.Connection connection = state.getValue(BasePipeBlock.FACES[face]);
                if (connection == BasePipeBlock.Connection.PROVIDER)
                    masks |= 1 << (6 + face);
                else if (connection == BasePipeBlock.Connection.DESTINATION)
                    masks |= 1 << (12 + face);
            }
        }
        final BlockState visual = BasePipeBlock.visual(state, masks);
        if (visual != state) this.level.setBlock(pos, visual, 2);
        if (pending) this.visuals.add(packed);
    }

    private void transfer(final Endpoint endpoint) {
        final boolean measure = stressEnabled;
        final long started = measure ? System.nanoTime() : 0;
        boolean counted = false;
        try {
            if (endpoint.colorMask(true) == 0 && endpoint.work.held == null) {
                endpoint.state = ProviderState.WAITING_FOR_TOPOLOGY;
                return;
            }
            if (endpoint.blockedRecovery) {
                endpoint.state = ProviderState.DISABLED;
                return;
            }
            if (!endpoint.valid()) {
                this.refresh.add(endpoint.position);
                this.scheduler.schedule(endpoint, this.level.getGameTime() + PipeConfig.RETRY.get());
                return;
            }
            final TransferEngine.Destinations destinations = WirelessFabric.destinations(
                    this.level.getServer(), this, endpoint.network, endpoint, endpoint.type);
            if (destinations.size() == 0) {
                endpoint.state = ProviderState.WAITING_FOR_TOPOLOGY;
                return;
            }
            if (this.transferring) return;
            this.transferring = true;
            final long now = this.level.getGameTime();
            try {
                final PipeRate tier = endpoint.tier();
                final long allowance = tier.amount(endpoint.type);
                endpoint.work.immediate = platform.immediate(tier);
                endpoint.work.mode = tier.ordinal() >= platform.ironTier() && endpoint.settings != null
                        ? endpoint.settings.mode
                        : me.lilyorb.pipeme.core.transport.TransferMode.ROUND_ROBIN;
                long moved = 0;
                int idleScans = 0;
                final int scanLimit = Math.max(1, (int) ((endpoint.slots() + 7L) / 8));
                final long settingsVersion = endpoint.settings == null ? 0 : endpoint.settings.settingsVersion;
                final java.util.function.BooleanSupplier connected = ()
                        -> endpoint.connected() && WirelessFabric.valid(destinations)
                        && (endpoint.settings == null || endpoint.settings.settingsVersion == settingsVersion);
                while (connected.getAsBoolean()) {
                    final long amount = this.transfers.transfer(
                            endpoint.work, destinations, now, tier.interval(endpoint.type), allowance, 16, connected);
                    moved += amount;
                    if (endpoint.work.remaining == 0) break;
                    if (amount > 0)
                        idleScans = 0;
                    else if (++idleScans >= scanLimit)
                        break;
                }
                endpoint.persist();
                final boolean deferred = endpoint.work.held != null || !connected.getAsBoolean();
                if (moved > 0) {
                    this.successful++;
                    this.quantity = this.quantity > Long.MAX_VALUE - moved ? Long.MAX_VALUE : this.quantity + moved;
                    endpoint.backoff = 1;
                    endpoint.state = ProviderState.ACTIVE;
                } else if (deferred) {
                    endpoint.state = ProviderState.DEFERRED;
                    endpoint.backoff = 1;
                } else {
                    endpoint.state = ProviderState.BACKOFF;
                    this.failed++;
                    endpoint.backoff = Math.min(PipeConfig.RETRY.get(), endpoint.backoff * 2);
                }
                final long next = endpoint.work.remaining == 0
                        ? Math.max(now + 1, endpoint.work.window + tier.interval(endpoint.type))
                        : now + (platform.immediate(tier) || moved > 0 || deferred ? 1 : endpoint.backoff);
                this.scheduler.schedule(endpoint, next);
            } finally {
                this.transferring = false;
                if (measure) {
                    this.stressTransfersNanos += elapsed(started);
                    this.stressTransfers++;
                    counted = true;
                }
            }
        } finally {
            if (measure && !counted) {
                this.stressTransfersNanos += elapsed(started);
                this.stressTransfers++;
            }
        }
    }

    public int conduitChannels(
            final BlockPos position, final int face, final ResourceKind type, final Payload payload) {
        final int pipe = this.graph.index(position.asLong());
        final Endpoint endpoint = pipe < 0 ? null : this.endpoints.get(pipe * 48 + face * 8 + type.ordinal());
        return endpoint == null ? 0 : endpoint.eligible(true, payload);
    }

    public boolean conduitAllows(final BlockPos position, final int face, final ResourceKind type,
            final Payload payload, final boolean incoming) {
        if (!this.level.getServer().isSameThread() || this.graph.pending()
                || this.mutations.contains(position.asLong()))
            return false;
        final int pipe = this.graph.index(position.asLong());
        if (pipe < 0) return false;
        final Endpoint endpoint = this.endpoints.get(pipe * 48 + face * 8 + type.ordinal());
        if (endpoint == null || endpoint.network.dirty || !endpoint.valid()) return false;
        final int mode = this.data.configuration(position.asLong()) >>> (face * 2) & 3;
        return incoming ? PipeState.extracts(mode) && endpoint.extractionChannels(payload) != 0
                        : PipeState.inserts(mode) && endpoint.insertionChannels(payload) != 0;
    }

    private int visualResources(final int pipe, final int face, final boolean extraction) {
        int resources = 0;
        for (final ResourceKind type : TYPES) {
            final Endpoint endpoint = this.endpoints.get(pipe * 48 + face * 8 + type.ordinal());
            if (endpoint != null && (extraction ? endpoint.provider : endpoint.destination))
                resources |= 1 << type.ordinal();
        }
        return resources;
    }

    public PipeGraph visualGraph() {
        return this.graph;
    }
    public ServerLevel level() {
        return this.level;
    }
    public void visualEndpoints(final int pipe, final int vertex,
            final me.lilyorb.pipeme.core.routing.VisualGraph target,
            final me.lilyorb.pipeme.core.routing.VisualRouting.Identities identities) {
        if (this.graph.wireless(pipe))
            for (int face = 0; face < 6; face++) {
                if (this.graph.neighbor(pipe, face) < 0) continue;
                final PipeSavedData.Face settings = this.data.face(this.graph.position(pipe), face, false);
                if (settings != null)
                    target.link(vertex, face,
                            PipeState.extracts(settings.linkMode) ? settings.linkExtractionChannels : 0,
                            PipeState.inserts(settings.linkMode) ? settings.linkInsertionChannels : 0);
            }
        if ((this.graph.state(pipe) & 0x3ffc0) == 0) return;
        final long position = this.graph.position(pipe);
        final boolean functional = this.graph.functional(pipe);
        for (int face = 0; face < 6; face++) {
            final PipeSavedData.Face settings = this.data.face(position, face, false);
            final int state = this.graph.state(pipe);
            final int roles = ((state & 1 << (6 + face)) != 0 ? 1 : 0) | ((state & 1 << (12 + face)) != 0 ? 2 : 0);
            if (roles != 0 && settings != null)
                target.head(vertex, face, functional ? settings.extractionChannels() : 0,
                        functional ? settings.insertionChannels() : 0, roles, this.visualResources(pipe, face, true),
                        this.visualResources(pipe, face, false));
            for (final ResourceKind type : TYPES) {
                final Endpoint endpoint = this.endpoints.get(pipe * 48 + face * 8 + type.ordinal());
                if (endpoint == null || !endpoint.valid()) continue;
                final int identity =
                        identities.identity(type.ordinal(), endpoint.identity(), endpoint.handlerIdentity());
                target.terminal(vertex, face, identity, type.ordinal() / 4,
                        endpoint.provider ? me.lilyorb.pipeme.core.routing.RoutingChannels.resource(
                                                    endpoint.colorMask(true), type, type.ordinal() / 4)
                                          : 0,
                        endpoint.destination ? me.lilyorb.pipeme.core.routing.RoutingChannels.resource(
                                                       endpoint.colorMask(false), type, type.ordinal() / 4)
                                             : 0);
            }
        }
    }
    public boolean visualReady() {
        return this.wirelessReady() && this.refresh.isEmpty() && this.invalidated.isEmpty();
    }
    public boolean wirelessReady() {
        return !this.graph.pending() && this.mutations.isEmpty() && this.scans.isEmpty();
    }
    public PipeGraph.Network wirelessNetwork(final BlockPos pos) {
        final int pipe = this.graph.index(pos.asLong());
        return pipe < 0 ? null : this.graph.network(pipe);
    }
    public int wirelessChannels(final PipeGraph.Network network, final boolean extracting, final ResourceKind type) {
        int channels = 0;
        boolean linked = false;
        for (int member = 0; member < network.members.size(); member++) {
            final int pipe = network.members.getInt(member);
            if (!this.graph.wireless(pipe)) continue;
            final long position = this.graph.position(pipe);
            for (int face = 0; face < 6; face++) {
                if (this.graph.neighbor(pipe, face) < 0) continue;
                linked = true;
                final PipeSavedData.Face settings = this.data.face(position, face, false);
                if (settings == null) return 65535;
                final int role = settings.linkMode;
                if (extracting ? !PipeState.extracts(role) : !PipeState.inserts(role)) continue;
                if ((settings.resources(extracting) & 1 << type.ordinal()) == 0) continue;
                channels |= extracting ? settings.linkExtractionChannels : settings.linkInsertionChannels;
            }
        }
        return linked ? channels : 65535;
    }
    private boolean hasLinkPolicy(final PipeGraph.Network network) {
        final LinkPolicy cached = this.linkPolicies.get(network);
        if (cached != null && cached.topology == network.topologyVersion && cached.endpoints == network.endpointVersion)
            return cached.active;
        boolean active = false;
        for (int member = 0; member < network.members.size() && !active; member++) {
            final int pipe = network.members.getInt(member);
            if (!this.graph.wireless(pipe)) continue;
            final long position = this.graph.position(pipe);
            for (int face = 0; face < 6; face++) {
                if (this.graph.neighbor(pipe, face) < 0) continue;
                final PipeSavedData.Face settings = this.data.face(position, face, false);
                if (settings != null && settings.linkConfigured) {
                    active = true;
                    break;
                }
            }
        }
        this.linkPolicies.put(network, new LinkPolicy(network.topologyVersion, network.endpointVersion, active));
        return active;
    }
    private int localChannels(final int source, final int destination, final ResourceKind type, final int requested) {
        if (requested == 0) return 0;
        final PipeGraph.Network network = this.graph.network(source);
        if (network != this.graph.network(destination)) return 0;
        if (!this.hasLinkPolicy(network)) return requested;
        final it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap visited =
                new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();
        final java.util.ArrayDeque<Long> pending = new java.util.ArrayDeque<>();
        pending.add(((long) requested << 32) | (source & 0xffffffffL));
        while (!pending.isEmpty()) {
            final long step = pending.removeFirst();
            final int pipe = (int) step, channels = (int) (step >>> 32) & ~visited.get(pipe);
            if (channels == 0) continue;
            visited.put(pipe, visited.get(pipe) | channels);
            if (pipe == destination) return channels;
            for (int face = 0; face < 6; face++) {
                final int next = this.graph.neighbor(pipe, face);
                if (next < 0) continue;
                int allowed = channels;
                if (this.graph.wireless(pipe)) allowed &= this.linkChannels(pipe, face, false, type);
                if (this.graph.wireless(next)) allowed &= this.linkChannels(next, face ^ 1, true, type);
                if ((allowed & ~visited.get(next)) != 0) pending.add(((long) allowed << 32) | (next & 0xffffffffL));
            }
        }
        return 0;
    }
    private int linkChannels(final int pipe, final int face, final boolean extracting, final ResourceKind type) {
        final PipeSavedData.Face settings = this.data.face(this.graph.position(pipe), face, false);
        if (settings == null) return 65535;
        if (extracting ? !PipeState.extracts(settings.linkMode) : !PipeState.inserts(settings.linkMode)) return 0;
        if ((settings.resources(extracting) & 1 << type.ordinal()) == 0) return 0;
        return extracting ? settings.linkExtractionChannels : settings.linkInsertionChannels;
    }
    public ResourcePort wirelessPort(final PipeGraph.Destination destination) {
        if (destination.ports.isEmpty()) return null;
        return this.endpoints.get(
                destination.ports.getInt(Math.floorMod(destination.cursor++, destination.ports.size())));
    }
    public ResourcePort wirelessPort(final PipeGraph.Destination destination, final ResourcePort source,
            final Payload payload, final int channels) {
        for (int attempt = 0; attempt < destination.ports.size(); attempt++) {
            final Endpoint endpoint = this.endpoints.get(
                    destination.ports.getInt(Math.floorMod(destination.cursor++, destination.ports.size())));
            if (endpoint != null && endpoint.valid() && source.canRouteTo(endpoint, payload, channels)) return endpoint;
        }
        return null;
    }
    public void wirelessWake(final PipeGraph.Network network) {
        this.wake(network);
    }

    public String diagnostics() {
        int providers = 0;
        int destinations = 0;
        for (final PipeGraph.Network network : this.graph.networks()) {
            providers += network.providers.size();
            destinations += network.destinations.size();
        }
        int waiting = 0, disabled = 0, held = 0, deferred = 0;
        for (final Endpoint endpoint : this.endpoints.values()) {
            if (endpoint.state == ProviderState.WAITING_FOR_TOPOLOGY) waiting++;
            if (endpoint.state == ProviderState.DISABLED) disabled++;
            if (endpoint.work.held != null) held++;
            if (endpoint.state == ProviderState.DEFERRED) deferred++;
        }
        return "pipes=" + this.graph.size() + ", networks=" + this.graph.networks().size() + ", providers=" + providers
                + ", destination ports=" + destinations + ", pending=" + this.mutations.size() + "/"
                + this.graph.pending() + ", pendingChunkScans=" + this.scans.size()
                + ", searches=" + this.graph.searches + ", visited=" + this.graph.nodesExamined + ", migrated="
                + this.graph.membersMoved + ", merges=" + this.graph.merges + ", splits=" + this.graph.splits
                + ", successful=" + this.successful + ", waiting=" + waiting + ", disabled=" + disabled
                + ", buffers=" + held + ", deferred=" + deferred + ", failedCapabilities=" + this.failedCapabilities
                + ", failed=" + this.failed + ", quantity=" + this.quantity + ", lastMicros=" + this.lastNanos / 1000
                + ", primitiveArrayBytes=" + this.graph.estimatedArrayBytes();
    }

    public String stressDiagnostics() {
        return "placement=" + timing(this.stressPlacements, this.stressPlacementNanos)
                + ", break=" + timing(this.stressBreakings, this.stressBreakingNanos)
                + ", connectionWork=" + timing(this.stressConnections, this.stressConnectionsNanos)
                + ", transfer=" + timing(this.stressTransfers, this.stressTransfersNanos)
                + ", tick=" + timing(this.stressTicks, this.stressTicksNanos);
    }
    private static String timing(final long count, final long nanos) {
        return count + " ops / "
                + String.format(java.util.Locale.ROOT, "%.3f ms avg, %.3f ms total",
                        count == 0 ? 0 : nanos / (double) count / 1_000_000.0, nanos / 1_000_000.0);
    }
    private void logStress(final String operation, final long nanos) {
        LOGGER.info("[Pipe Me stress] {} in {}: {} us", operation, this.level.dimension().location(), nanos / 1_000);
    }

    public void validate() {
        if (this.graph.pending() || !this.mutations.isEmpty())
            throw new IllegalStateException("Topology reconciliation pending");
        this.endpoints.validate(this.graph);
        for (final PipeGraph.Network network : this.graph.networks()) {
            if (network.dirty) throw new IllegalStateException("Dirty network");
            for (int i = 0; i < network.members.size(); i++) {
                final int pipe = network.members.getInt(i);
                if (this.graph.network(pipe) != network || this.graph.index(this.graph.position(pipe)) != pipe
                        || this.graph.tier(pipe) != network.tier)
                    throw new IllegalStateException("Invalid member");
                for (int face = 0; face < 6; face++) {
                    final int other = this.graph.neighbor(pipe, face);
                    if (other >= 0
                            && (this.graph.neighbor(other, face ^ 1) != pipe || this.graph.network(other) != network))
                        throw new IllegalStateException("Invalid adjacency");
                    for (int type = 0; type < 8; type++) {
                        final Endpoint endpoint = this.endpoints.get(pipe * 48 + face * 8 + type);
                        if (endpoint != null
                                && (endpoint.network != network || !endpoint.valid || endpoint.channel != type))
                            throw new IllegalStateException("Invalid endpoint");
                    }
                }
            }
        }
    }

    private final class ChunkScan {
        private final LevelChunk chunk;
        private int section;
        private int cell;
        private ChunkScan(final LevelChunk chunk) {
            this.chunk = chunk;
        }
        private boolean step() {
            final LevelChunkSection[] sections = this.chunk.getSections();
            if (this.section >= sections.length || unloadedChunks.containsKey(this.chunk.getPos().toLong()))
                return true;
            final LevelChunkSection blocks = sections[this.section];
            if (this.cell == 0
                    && (blocks == null || !blocks.maybeHas(state -> state.getBlock() instanceof PipeBlockAccess))) {
                this.section++;
                return false;
            }
            final int end = Math.min(4096, this.cell + 64);
            final int originX = this.chunk.getPos().getMinBlockX(), originZ = this.chunk.getPos().getMinBlockZ();
            final int originY = this.chunk.getSectionYFromSectionIndex(this.section) << 4;
            while (this.cell < end) {
                final int cell = this.cell++, x = cell & 15, z = cell >>> 4 & 15, y = cell >>> 8;
                if (blocks.getBlockState(x, y, z).getBlock() instanceof PipeBlockAccess)
                    mutations.add(BlockPos.asLong(originX + x, originY + y, originZ + z));
            }
            if (this.cell == 4096) {
                this.cell = 0;
                this.section++;
            }
            return false;
        }
    }

    private enum ProviderState { ACTIVE, DEFERRED, BACKOFF, WAITING_FOR_TOPOLOGY, DISABLED }
    private static final class Wake {
        private final PipeGraph.Network network;
        private int cursor;
        private boolean again;
        private Wake(final PipeGraph.Network network) {
            this.network = network;
        }
    }
    private void wakeProviders(final long deadline) {
        int quota = PipeConfig.WAKES.get();
        while (!this.wakes.isEmpty() && quota-- > 0 && System.nanoTime() < deadline) {
            final Wake wake = this.wakes.get(this.wakes.firstIntKey());
            final PipeGraph.Network network = wake.network;
            if (network.members.isEmpty()) {
                this.wakes.removeFirst();
                continue;
            }
            if (wake.cursor >= network.providers.size()) {
                if (wake.again) {
                    wake.cursor = 0;
                    wake.again = false;
                } else
                    this.wakes.removeFirst();
                continue;
            }
            final Endpoint endpoint = this.endpoints.get(network.providers.getInt(wake.cursor++));
            if (endpoint != null && endpoint.state != ProviderState.DISABLED) {
                endpoint.state = ProviderState.ACTIVE;
                this.scheduler.wake(endpoint, this.level.getGameTime() + 1);
                if (platform.immediate(endpoint.tier())) this.eager.add(endpoint);
            }
        }
    }

    private static final class Probe extends TimingWheel.Task {
        private final long position;
        private final int key;
        private Probe(final long position, final int key) {
            this.position = position;
            this.key = key;
        }
    }

    private final class Endpoint extends EndpointRegistry.Port implements ResourcePort, TransferEngine.Destinations {
        private final int pipe;
        private final long position;
        private final BlockPos pipePosition;
        private final BlockPos machinePosition;
        private final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension =
                level.dimension();
        private final ResourcePort port;
        private final PipeWirelessAccess wireless;
        private final ResourceAdapter adapter;
        private final PipeSavedData.Face saved;
        private final PipeSavedData.Face settings;
        private final ResourceKind type;
        private final PipeRate blockTier;
        private final boolean functional;
        private final TransferEngine.Provider work = new TransferEngine.Provider();
        private Object[] signals = ResourceAdapter.NO_SIGNALS;
        private boolean blockedRecovery;
        private int backoff = 1;
        private ProviderState state = ProviderState.ACTIVE;
        private Payload rejected;
        private long rejectUntil;

        private Endpoint(final int pipe, final int face, final ResourceKind type, final ResourcePort port,
                final boolean provider, final boolean destination, final ResourceAdapter adapter,
                final PipeSavedData.Face saved, final PipeSavedData.Face settings, final PipeBlockAccess block,
                final boolean functional) {
            super(pipe * 48 + face * 8 + type.ordinal(), port.identity(), provider, destination, type.ordinal());
            this.type = type;
            this.settings = settings;
            this.blockTier = block.tier();
            this.functional = functional;
            this.pipe = pipe;
            this.position = graph.position(pipe);
            this.pipePosition = BlockPos.of(this.position);
            this.wireless =
                    level.getBlockEntity(this.pipePosition) instanceof final PipeWirelessAccess bridge ? bridge : null;
            this.machinePosition = this.pipePosition.relative(DIRECTIONS[face]);
            this.port = port;
            this.adapter = adapter;
            this.saved = saved;
            this.work.port = this;
            if (saved != null) {
                this.work.window = saved.window <= level.getGameTime() ? saved.window : Long.MIN_VALUE;
                this.work.allowance = saved.allowance > 0 ? saved.allowance : this.tier().amount(this.type);
                this.work.remaining = Math.min(saved.remaining, this.work.allowance);
                this.work.spent = saved.spent;
                this.work.heldChannels = saved.heldChannels;
                this.work.sourceCursor = saved.sourceCursor;
                this.work.destinationCursor = saved.destinationCursor;
                if (saved.recovery != null && saved.type == this.type) {
                    try {
                        this.work.held = adapter.load(saved.recovery);
                    } catch (final RuntimeException failure) {
                        LOGGER.error("Preserving unreadable pipe recovery data at {} face {}", this.pipePosition, face,
                                failure);
                    }
                }
                this.blockedRecovery = saved.recovery != null && (saved.type != this.type || this.work.held == null);
                this.work.origin = port.identity();
                this.work.originAccess = port.handlerIdentity();
                this.work.changed = this::persist;
            }
        }
        private void refreshSignals(final BlockEntity machine, final Direction side) {
            final Object[] current = this.adapter.signals(machine, side, this.port.handlerIdentity());
            boolean same = current.length == this.signals.length;
            for (int i = 0; same && i < current.length; i++)
                same = current[i] == this.signals[i];
            if (same) return;
            for (final Object signal : this.signals)
                if (signal != this.identity() && signal != this.handlerIdentity()) unindex(this, signal);
            this.signals = current;
            for (final Object signal : this.signals)
                if (signal != null && signal != this.identity() && signal != this.handlerIdentity())
                    index(this, signal);
        }
        private PipeRate tier() {
            if (this.blockTier != null) return platform.enabled(this.blockTier);
            if (this.wireless != null) return this.wireless.tier();
            return platform.enabled(platform.rate(this.saved == null ? 0 : this.saved.tier));
        }
        private void persist() {
            if (this.saved == null) return;
            final boolean change = this.saved.window != this.work.window || this.saved.remaining != this.work.remaining
                    || this.saved.spent != this.work.spent || this.work.held != null || this.saved.recovery != null;
            this.saved.window = this.work.window;
            this.saved.remaining = this.work.remaining;
            this.saved.allowance = this.work.allowance;
            this.saved.spent = this.work.spent;
            this.saved.heldChannels = this.work.heldChannels;
            this.saved.sourceCursor = this.work.sourceCursor;
            this.saved.destinationCursor = this.work.destinationCursor;

            if (!this.blockedRecovery && (this.saved.recovery == null || this.saved.type == this.type)) {
                this.saved.recovery = this.work.held == null ? null : this.adapter.save(this.work.held);
                this.saved.type = this.type;
            }
            if (change) data.setDirty();
        }
        private boolean connected() {
            return System.nanoTime() < transferDeadline && !this.blockedRecovery && this.valid() && !graph.pending()
                    && mutations.isEmpty() && scans.isEmpty() && invalidated.isEmpty() && !this.network.dirty
                    && graph.index(this.position) == this.pipe && graph.network(this.pipe) == this.network;
        }
        @Override
        public boolean valid() {
            return this.valid
                    && ((this.provider && this.colorMask(true) != 0)
                            || (this.destination && this.colorMask(false) != 0))
                    && loaded(this.pipePosition) && loaded(this.machinePosition) && this.port.valid();
        }
        private int colorMask(final boolean extracting) {
            return PipeManager.colorMask(this.settings, this.functional, extracting, this.type);
        }
        private boolean filtersEnabled() {
            return this.blockTier != null || this.type != platform.sharedKind()
                    || this.tier().ordinal() >= platform.diamondTier();
        }
        private int eligible(final boolean extracting, final Payload payload) {
            if (payload.type() != this.type || (extracting ? !this.provider : !this.destination)) return 0;
            if (this.functional && this.settings.routing != null)
                return this.port.allows(payload)
                        ? this.settings.routing.eligible(extracting, payload, this.adapter,
                                  this.settings.resources(extracting), this.settings.filter(extracting),
                                  this.filtersEnabled(), platform.filterable(payload.type()))
                        : 0;
            if (this.colorMask(extracting) == 0) return 0;
            if (!this.port.allows(payload)) return 0;
            if (!this.filtersEnabled() || !platform.filterable(payload.type())) return 1;
            final ResourceFilter filter = this.settings.filter(extracting);
            filter.enabled(true);
            return filter.allows(this.adapter.resourceId(payload),
                           tag -> this.adapter.resourceTag(payload, tag), nbt -> this.adapter.matchesNbt(payload, nbt))
                    ? 1
                    : 0;
        }
        @Override
        public int extractionChannels(final Payload payload) {
            return this.eligible(true, payload)
                    & (this.port.handlerIdentity() instanceof final PipeConduitPort buffer ? buffer.channels() : 65535);
        }
        @Override
        public int insertionChannels(final Payload payload) {
            return this.eligible(false, payload);
        }
        @Override
        public TransferMode channelMode(final Payload payload, final int channels, final TransferMode fallback) {
            if (!this.functional || this.settings.routing == null || this.tier().ordinal() < platform.ironTier()
                    || channels == 0)
                return fallback;
            final var profile = this.settings.routing.profile(true, Integer.numberOfTrailingZeros(channels));
            return profile == null ? fallback : profile.mode;
        }
        @Override
        public boolean canRouteTo(final ResourcePort target, final Payload payload, final int channels) {
            if (this.identity() == target.identity() || this.handlerIdentity() == target.handlerIdentity())
                return false;
            final int shared = channels & target.insertionChannels(payload);
            if (shared == 0) return false;
            if (target instanceof final Endpoint endpoint && endpoint.network == this.network)
                return localChannels(this.pipe, endpoint.pipe, payload.type(), shared) != 0;
            return true;
        }
        @Override
        public Object handlerIdentity() {
            return this.port.handlerIdentity();
        }
        @Override
        public Object networkIdentity() {
            return this.network;
        }
        @Override
        public Object identity() {
            return this.port.identity();
        }
        @Override
        public int slots() {
            return this.port.slots();
        }
        @Override
        public Payload sample(final int slot, final long maximum) {
            return this.valid() ? this.port.sample(slot, maximum) : null;
        }
        @Override
        public Payload extract(final int slot, final Payload resource, final long maximum, final boolean simulate) {
            return this.valid() ? this.port.extract(slot, resource, maximum, simulate) : null;
        }
        @Override
        public boolean allows(final Payload resource) {
            return (this.extractionChannels(resource) | this.insertionChannels(resource)) != 0;
        }
        @Override
        public double distanceTo(final ResourcePort destination) {
            if (!(destination instanceof final PipeManager.Endpoint endpoint)) return Double.POSITIVE_INFINITY;
            return this.dimension == endpoint.dimension ? this.machinePosition.distSqr(endpoint.machinePosition)
                                                        : Double.POSITIVE_INFINITY;
        }
        @Override
        public Object revision() {
            return this.network;
        }
        @Override
        public long version() {
            return this.network.topologyVersion + this.network.endpointVersion;
        }
        @Override
        public long insert(final Payload resource, final boolean simulate) {
            return this.insert(resource, simulate, false);
        }
        @Override
        public long insert(final Payload resource, final boolean simulate, final boolean immediate) {
            if (!this.destination || !this.valid()) {
                refresh.add(this.position);
                return 0;
            }
            final long now = level.getGameTime();
            if (!immediate && this.rejected != null && this.rejectUntil > now
                    && this.adapter.same(this.rejected, resource))
                return 0;
            if (this.insertionChannels(resource) == 0 || this.network.dirty) return 0;
            if (this.blockTier == null) return this.port.insert(resource, simulate);
            final PipeRate tier = this.tier();
            if (this.saved.insertionWindow == Long.MIN_VALUE || now < this.saved.insertionWindow
                    || now - this.saved.insertionWindow >= tier.interval(this.type)) {
                this.saved.insertionWindow = now;
                this.saved.insertionSpent = 0;
            }
            final long available = Math.max(0, tier.amount(this.type) - this.saved.insertionSpent);
            if (available == 0) return 0;
            final long amount = this.port.insert(resource.withAmount(Math.min(resource.amount(), available)), simulate);
            if (!simulate && amount > 0) {
                this.saved.insertionSpent += amount;
                data.setDirty();
            }
            if (amount == 0) {
                this.rejected = resource;
                this.rejectUntil = now + 4;
            } else
                this.rejected = null;
            return amount;
        }
        @Override
        public int size() {
            return this.network.channelReceivers[this.channel] == null
                    ? 0
                    : this.network.channelReceivers[this.channel].size();
        }
        @Override
        public ResourcePort get(final int index) {
            final PipeGraph.Destination destination = this.network.channelReceivers[this.channel].get(index);
            return endpoints.get(
                    destination.ports.getInt(Math.floorMod(destination.cursor++, destination.ports.size())));
        }
        @Override
        public ResourcePort get(final int index, final ResourcePort source, final Payload payload, final int channels) {
            return wirelessPort(this.network.channelReceivers[this.channel].get(index), source, payload, channels);
        }
    }
}
