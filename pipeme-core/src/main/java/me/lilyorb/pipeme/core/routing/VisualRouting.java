package me.lilyorb.pipeme.core.routing;

import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.*;
import me.lilyorb.pipeme.core.network.PipeGraph;
import me.lilyorb.pipeme.core.network.PipeNetworkAccess;
import me.lilyorb.pipeme.core.network.PipeRuntime;
import me.lilyorb.pipeme.core.routing.ArrowLayout;
import me.lilyorb.pipeme.core.routing.PrimitivePages;
import me.lilyorb.pipeme.core.routing.VisualGraph;
import me.lilyorb.pipeme.core.routing.VisualRouteSolver;
import me.lilyorb.pipeme.core.routing.VisualSync;
import me.lilyorb.pipeme.core.wireless.WirelessBridge;
import me.lilyorb.pipeme.core.wireless.WirelessFabric;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

public final class VisualRouting {
    private static final class IdentityIndex {
        private final Reference2IntOpenHashMap<Object>[] shards = new Reference2IntOpenHashMap[32];
        private int get(final Object key) {
            final var shard = this.shards[System.identityHashCode(key) & 31];
            return shard == null ? 0 : shard.getInt(key);
        }
        private void put(final Object key, final int value) {
            final int index = System.identityHashCode(key) & 31;
            if (this.shards[index] == null) this.shards[index] = new Reference2IntOpenHashMap<>();
            this.shards[index].put(key, value);
        }
    }
    public static final class Identities {
        private final IdentityIndex[] channels = new IdentityIndex[8];
        private final PrimitivePages.Ints parents = new PrimitivePages.Ints();
        public Identities() {
            this.parents.add(0);
            for (int i = 0; i < 8; i++)
                this.channels[i] = new IdentityIndex();
        }
        public int identity(final int resource, final Object machine, final Object handler) {
            final IdentityIndex map = this.channels[resource];
            int machineId = map.get(machine);
            final int handlerId = map.get(handler);
            if (machineId == 0) {
                machineId = this.parents.size();
                this.parents.add(machineId);
                map.put(machine, machineId);
            }
            if (handlerId == 0)
                map.put(handler, machineId);
            else {
                final int first = this.root(machineId), second = this.root(handlerId);
                if (first != second) this.parents.set(Math.max(first, second), Math.min(first, second));
            }
            return machineId;
        }
        public int root(final int id) {
            int current = id;
            while (this.parents.get(current) != current)
                current = this.parents.get(current);
            int node = id;
            while (this.parents.get(node) != node) {
                final int next = this.parents.get(node);
                this.parents.set(node, current);
                node = next;
            }
            return current;
        }
    }
    private static final Map<MinecraftServer, VisualRouting> SERVERS = new IdentityHashMap<>();
    private final MinecraftServer server;
    private final ObjectLinkedOpenHashSet<WirelessFabric.Network> dirty = new ObjectLinkedOpenHashSet<>();
    private final Map<PipeGraph.Network, Long> revisions = new WeakHashMap<>();
    private Job job;
    private long revision;
    private int burstUntil;
    public long completed, cancelled, lastNanos, maxStepNanos, calculatedVertices, peakWorkspaceBytes;
    private VisualRouting(final MinecraftServer server) {
        this.server = server;
        this.burstUntil = server.getTickCount() + 200;
    }
    public static void invalidate(final ServerLevel level, final PipeGraph.Network network) {
        if (network == null) return;
        final VisualRouting routing = SERVERS.computeIfAbsent(level.getServer(), VisualRouting::new);
        routing.revisions.put(network, ++routing.revision);
        routing.dirty.add(new WirelessFabric.Network(PipeRuntime.access(level), network));
        if (routing.job != null && routing.job.affected.get(network) != 0) routing.job.invalid = true;
    }
    public static void watching(final ServerLevel level) {
        final VisualRouting routing = SERVERS.get(level.getServer());
        if (routing != null && routing.burstUntil - level.getServer().getTickCount() < 200)
            routing.burstUntil = level.getServer().getTickCount() + 200;
    }
    public static void stop(final MinecraftServer server) {
        SERVERS.remove(server);
        VisualSync.stop(server);
    }
    public static void unload(final ServerLevel level) {
        final VisualRouting routing = SERVERS.get(level.getServer());
        if (routing != null) {
            routing.dirty.removeIf(network -> network.manager().level() == level);
            for (final PipeGraph.Network network : PipeRuntime.access(level).visualGraph().networks())
                routing.revisions.remove(network);
            if (routing.job != null
                    && routing.job.members.stream().anyMatch(network -> network.manager().level() == level))
                routing.job = null;
        }
        VisualSync.unload(level);
    }
    public static void tick(final MinecraftServer server) {
        final VisualRouting routing = SERVERS.get(server);
        final int micros = routing != null && routing.burstUntil - server.getTickCount() > 0
                ? Math.max(PipeRuntime.settings().visualMicros(), PipeRuntime.settings().startupMicros())
                : PipeRuntime.settings().visualMicros();
        if (routing != null) routing.process(System.nanoTime() + micros * 750L);
        VisualSync.tick(server, System.nanoTime() + micros * 250L);
    }
    public static long revision(final ServerLevel level, final PipeGraph.Network network) {
        final VisualRouting routing = SERVERS.get(level.getServer());
        return routing == null ? 0 : routing.revisions.getOrDefault(network, 0L);
    }
    public static String diagnostics(final MinecraftServer server) {
        final VisualRouting routing = SERVERS.get(server);
        return routing == null ? "visual jobs=0"
                               : "visual queued=" + routing.dirty.size() + ", working=" + (routing.job != null)
                        + ", calculated=" + routing.completed + ", cancelled=" + routing.cancelled + ", vertices="
                        + routing.calculatedVertices + ", workspaceEstimate=" + routing.peakWorkspaceBytes
                        + ", lastMicros=" + routing.lastNanos / 1000;
    }
    private void process(final long deadline) {
        final long start = System.nanoTime();
        int quota = PipeRuntime.settings().visualSteps();
        int deferred = this.dirty.size();
        while (quota-- > 0 && System.nanoTime() < deadline) {
            if (this.job == null) {
                if (this.dirty.isEmpty()) break;
                final WirelessFabric.Network seed = this.dirty.removeFirst();
                if (seed.network().members.isEmpty()) {
                    this.revisions.remove(seed.network());
                    continue;
                }
                if (!seed.manager().visualReady() || seed.network().dirty) {
                    this.dirty.add(seed);
                    if (--deferred <= 0) break;
                    continue;
                }
                if (seed.network().visualHeads == 0 && !seed.network().visualPublished
                        && WirelessFabric.visualNetworks(this.server, seed).size() == 1)
                    continue;
                this.job = new Job(seed);
            }
            if (!this.job.valid()) {
                if (!this.job.seed.network().members.isEmpty()) this.dirty.add(this.job.seed);
                this.job = null;
                this.cancelled++;
                continue;
            }
            if (this.job.phase == 4) {
                quota -= this.job.solver.advance(quota + 1, deadline) - 1;
                if (this.job.solver.done()) this.job.nextBank();
                continue;
            }
            final long stepStart = PipeRuntime.settings().diagnostics() ? System.nanoTime() : 0;
            if (this.job.step()) {
                if (PipeRuntime.settings().diagnostics())
                    this.peakWorkspaceBytes = Math.max(this.peakWorkspaceBytes,
                            this.job.solver == null ? this.job.graph.bytes() : this.job.solver.estimatedBytes());
                this.calculatedVertices += this.job.graph.size();
                this.completed++;

                this.job = null;
            }
            if (stepStart != 0) this.maxStepNanos = Math.max(this.maxStepNanos, System.nanoTime() - stepStart);
        }
        this.lastNanos = System.nanoTime() - start;
    }
    private record HubKey(Object channel, int tier) {}
    private final class Job {
        private final List<WirelessFabric.Network> members;
        private final WirelessFabric.Network seed;
        private final PrimitivePages.Ints produced = new PrimitivePages.Ints();
        private final IdentityIndex affected = new IdentityIndex();
        private boolean invalid;
        private final long startedRevision = revision;
        private final VisualGraph graph = new VisualGraph();
        private final Identities identities = new Identities();
        private final IdentityHashMap<PipeNetworkAccess, PrimitivePages.Ints> indices = new IdentityHashMap<>();
        private final List<ServerLevel> dimensions = new ArrayList<>();
        private final List<WirelessBridge> bridges;
        private final PrimitivePages.Ints nodeNetwork = new PrimitivePages.Ints();
        private final Map<HubKey, Integer> hubs = new HashMap<>();
        private int phase = -1, member, position, cursor, dimensionIndex;
        private VisualRouteSolver solver;
        private boolean secondBank;
        private final Map<Integer, int[]> lowArrows = new HashMap<>();
        private void publish(final int vertex, final int[] arrows, final int count) {
            if (count > 0) {
                this.produced.set(this.nodeNetwork.get(vertex), 1);
                this.members.get(this.nodeNetwork.get(vertex)).network().visualPublished = true;
            }
            final int merged = ArrowLayout.mergeInPlace(arrows, count);
            Arrays.sort(arrows, 0, merged);
            VisualSync.put(this.dimensions.get(this.graph.dimensions.get(vertex)), this.graph.positions.get(vertex),
                    arrows, merged);
        }
        private void nextBank() {
            if (this.graph.high && !this.secondBank) {
                this.secondBank = true;
                this.solver = new VisualRouteSolver(this.graph, (vertex, arrows, count) -> {
                    final int[] low = this.lowArrows.remove(vertex);
                    if (low == null)
                        this.publish(vertex, arrows, count);
                    else {
                        final int[] merged = Arrays.copyOf(low, low.length + count);
                        System.arraycopy(arrows, 0, merged, low.length, count);
                        this.publish(vertex, merged, merged.length);
                    }
                }, 1);
            } else {
                this.phase = 5;
                this.cursor = 0;
            }
        }
        private Job(final WirelessFabric.Network seed) {
            this.seed = seed;
            this.members = WirelessFabric.visualNetworks(server, seed);
            this.bridges = WirelessFabric.visualBridges(server, seed);
        }
        private boolean valid() {
            return !this.invalid;
        }
        private boolean step() {
            if (this.phase == -1) {
                if (this.member == this.members.size()) {
                    this.dimensions.sort(Comparator.comparing(level -> level.dimension().location().toString()));
                    this.phase = 0;
                    this.member = 0;
                    return false;
                }
                final WirelessFabric.Network network = this.members.get(this.member++);
                if (network.network().dirty || revisions.getOrDefault(network.network(), 0L) > this.startedRevision) {
                    this.invalid = true;
                    return false;
                }
                this.affected.put(network.network(), 1);
                this.indices.computeIfAbsent(network.manager(), ignored -> new PrimitivePages.Ints());
                if (!this.dimensions.contains(network.manager().level()))
                    this.dimensions.add(network.manager().level());
                return false;
            }
            if (this.phase < 2) {
                if (this.member == this.members.size()) {
                    this.phase++;
                    this.member = this.position = 0;
                    return false;
                }
                final WirelessFabric.Network network = this.members.get(this.member);
                if (this.position == network.network().members.size()) {
                    this.member++;
                    this.position = 0;
                    return false;
                }
                final int pipe = network.network().members.getInt(this.position++);
                if (this.position == 1) this.dimensionIndex = this.dimensions.indexOf(network.manager().level());
                final PipeGraph physical = network.manager().visualGraph();
                final PrimitivePages.Ints indices = this.indices.get(network.manager());
                if (this.phase == 0) {
                    final int vertex = this.graph.vertex(this.dimensionIndex, physical.position(pipe), true);
                    this.graph.functional(vertex, physical.functional(pipe));
                    indices.set(pipe, vertex + 1);
                    this.nodeNetwork.set(vertex, this.member);
                    network.manager().visualEndpoints(pipe, vertex, this.graph, this.identities);
                } else {
                    final int vertex = indices.get(pipe) - 1;
                    for (int face = 0; face < 6; face++) {
                        final int neighbor = physical.neighbor(pipe, face);
                        if (neighbor >= 0) {
                            final int other = indices.get(neighbor) - 1;
                            if (other >= 0) this.graph.edge(vertex, other, face);
                        }
                    }
                }
                return false;
            }
            if (this.phase == 2) {
                if (this.cursor == this.bridges.size()) {
                    this.phase = 3;
                    this.cursor = 0;
                    return false;
                }
                final WirelessBridge bridge = this.bridges.get(this.cursor++);
                if (bridge.isRemoved() || !(bridge.getLevel() instanceof final ServerLevel level)
                        || !bridge.routeActive())
                    return false;
                final PipeNetworkAccess manager = PipeRuntime.access(level);
                final PrimitivePages.Ints index = this.indices.get(manager);
                if (index == null) return false;
                final int pipe = manager.visualGraph().index(bridge.getBlockPos().asLong()),
                          vertex = pipe < 0 ? -1 : index.get(pipe) - 1;
                if (vertex < 0) return false;
                final HubKey key = new HubKey(bridge.channel(), manager.visualGraph().tier(pipe));
                Integer hub = this.hubs.get(key);
                final int dimension = this.dimensions.size() + this.graph.dimensions.get(vertex);
                final long position = this.graph.positions.get(vertex);
                if (hub == null) {
                    hub = this.graph.vertex(dimension, position, false);
                    this.hubs.put(key, hub);
                } else if (dimension < this.graph.dimensions.get(hub)
                        || dimension == this.graph.dimensions.get(hub)
                                && Long.compare(position, this.graph.positions.get(hub)) < 0) {
                    this.graph.dimensions.set(hub, dimension);
                    this.graph.positions.set(hub, position);
                }
                this.graph.connect(vertex, hub, 6, 6);
                return false;
            }
            if (this.phase == 3) {
                if (this.cursor < this.graph.terminalOwner.size()) {
                    this.graph.terminalOwner.set(
                            this.cursor, this.identities.root(this.graph.terminalOwner.get(this.cursor)));
                    this.cursor++;
                    return false;
                }
                this.solver = new VisualRouteSolver(this.graph, (vertex, arrows, count) -> {
                    if (this.graph.high) {
                        if (count > 0) this.lowArrows.put(vertex, Arrays.copyOf(arrows, count));
                    } else
                        this.publish(vertex, arrows, count);
                });
                this.phase = 4;
                return false;
            }
            if (this.cursor < this.members.size()) {
                final WirelessFabric.Network network = this.members.get(this.cursor);
                network.network().visualPublished = this.produced.get(this.cursor++) != 0;
                dirty.remove(network);
                return false;
            }
            return true;
        }
    }
}
