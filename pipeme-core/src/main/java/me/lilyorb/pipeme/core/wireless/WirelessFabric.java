package me.lilyorb.pipeme.core.wireless;

import java.util.*;
import me.lilyorb.pipeme.core.network.PipeGraph;
import me.lilyorb.pipeme.core.network.PipeNetworkAccess;
import me.lilyorb.pipeme.core.network.PipeRuntime;
import me.lilyorb.pipeme.core.routing.VisualRouting;
import me.lilyorb.pipeme.core.transport.Payload;
import me.lilyorb.pipeme.core.transport.ResourcePort;
import me.lilyorb.pipeme.core.transport.TransferEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

public final class WirelessFabric {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    public record Network(PipeNetworkAccess manager, PipeGraph.Network network) {}
    private static final Map<MinecraftServer, WirelessFabric> SERVERS = new IdentityHashMap<>();
    private final Set<WirelessBridge> bridges = new LinkedHashSet<>();
    private Map<Network, Domain> routes = Map.of();
    private long version;
    private long published = -1;
    private Build build;
    private final LinkedHashSet<Domain> policyWakes = new LinkedHashSet<>();
    private final Set<WirelessBridge> unindexedBridges = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<WirelessBridge> topologyWaitingBridges = Collections.newSetFromMap(new IdentityHashMap<>());
    private String lastBuildStatus = "idle";

    private WirelessFabric() {
    }
    public static WirelessFabric get(final MinecraftServer server) {
        return SERVERS.computeIfAbsent(server, ignored -> new WirelessFabric());
    }
    public static void remove(final MinecraftServer server, final WirelessBridge bridge) {
        final WirelessFabric fabric = SERVERS.get(server);
        if (fabric != null) fabric.remove(bridge);
    }
    public static void invalidate(final MinecraftServer server) {
        final WirelessFabric fabric = SERVERS.get(server);
        if (fabric != null) fabric.version++;
    }
    public static void unload(final ServerLevel level) {
        final WirelessFabric fabric = SERVERS.get(level.getServer());
        if (fabric != null && fabric.bridges.removeIf(bridge -> {
                if (bridge.getLevel() != level) return false;
                fabric.unindexedBridges.remove(bridge);
                fabric.topologyWaitingBridges.remove(bridge);
                return true;
            }))
            fabric.version++;
    }
    public static void stop(final MinecraftServer server) {
        SERVERS.remove(server);
    }
    public static String diagnostics(final MinecraftServer server) {
        final WirelessFabric fabric = SERVERS.get(server);
        if (fabric == null) return "wireless bridges=0, routes=0, ready=false, status=not initialized";
        return "wireless bridges=" + fabric.bridges.size() + ", routes=" + fabric.routes.size() + ", ready="
                + (fabric.published == fabric.version) + ", status=" + fabric.lastBuildStatus + ", waitingTopology="
                + fabric.topologyWaitingBridges.size() + ", missingGraph=" + fabric.unindexedBridges.size();
    }
    public static List<String> locations(final MinecraftServer server, final WirelessBridge source) {
        final List<String> locations = new ArrayList<>();
        final WirelessFabric fabric = SERVERS.get(server);
        if (fabric == null || !(source instanceof final WirelessPipeEntity sourcePipe)) return locations;
        final ChannelKey channel = sourcePipe.channel();
        final int sourceTier = sourcePipe.tier().ordinal();
        for (final WirelessBridge bridge : fabric.bridges) {
            if (bridge == source || bridge.isRemoved() || !(bridge instanceof final WirelessPipeEntity pipe)
                    || !(pipe.getLevel() instanceof final ServerLevel level))
                continue;
            if (!channel.equals(pipe.channel())) continue;
            final BlockPos position = pipe.getBlockPos();
            String status;
            if (pipe.tier().ordinal() != sourceTier) {
                status = "different tier";
            } else if (!level.hasChunkAt(position)) {
                status = "chunk unavailable";
            } else if (!pipe.routeActive()) {
                status = "inactive channel or scope";
            } else {
                final PipeNetworkAccess manager = PipeRuntime.access(level);
                if (!manager.wirelessReady())
                    status = "waiting for pipe topology";
                else if (manager.wirelessNetwork(position) == null)
                    status = "missing from pipe graph";
                else if (fabric.published != fabric.version)
                    status = "wireless routes rebuilding";
                else
                    status = "ready";
            }
            locations.add("[" + status + "] " + level.dimension().location() + " " + position.toShortString());
        }
        locations.sort(String::compareTo);
        if (locations.size() > 128) return new ArrayList<>(locations.subList(0, 128));
        return locations;
    }
    public void add(final WirelessBridge bridge) {
        if (this.bridges.add(bridge)) this.version++;
    }
    public void remove(final WirelessBridge bridge) {
        if (!this.bridges.remove(bridge)) return;
        this.unindexedBridges.remove(bridge);
        this.topologyWaitingBridges.remove(bridge);
        this.version++;
        if (bridge.getLevel() instanceof final ServerLevel level)
            me.lilyorb.pipeme.core.routing.VisualRouting.invalidate(
                    level, PipeRuntime.access(level).wirelessNetwork(bridge.getBlockPos()));
    }
    public static TransferEngine.Destinations destinations(final MinecraftServer server,
            final PipeNetworkAccess manager, final PipeGraph.Network network, final TransferEngine.Destinations local) {
        return destinations(server, manager, network, local, network.type);
    }
    public static TransferEngine.Destinations destinations(final MinecraftServer server,
            final PipeNetworkAccess manager, final PipeGraph.Network network, final TransferEngine.Destinations local,
            final me.lilyorb.pipeme.core.transport.ResourceKind type) {
        final WirelessFabric fabric = SERVERS.get(server);
        if (fabric == null || fabric.published != fabric.version) return local;
        final Domain route = fabric.routes.get(new Network(manager, network));
        return route == null ? local : route.channels[type.ordinal()];
    }
    public static boolean valid(final TransferEngine.Destinations destinations) {
        return !(destinations instanceof Channel channel) || channel.domain.valid();
    }
    public static void tick(final MinecraftServer server) {
        final WirelessFabric fabric = SERVERS.get(server);
        if (fabric == null) return;
        final long deadline = System.nanoTime() + 500000L;
        int wakeQuota = 256;
        final Iterator<Domain> wakes = fabric.policyWakes.iterator();
        while (wakes.hasNext() && wakeQuota-- > 0 && System.nanoTime() < deadline) {
            final Domain domain = wakes.next();
            if (!domain.valid() || domain.wakeCursor == domain.networks.size()) {
                domain.wakeCursor = 0;
                wakes.remove();
                continue;
            }
            final Network network = domain.networks.get(domain.wakeCursor++);
            network.manager.wirelessWake(network.network);
        }
        if (fabric.published == fabric.version) return;
        if (fabric.build == null || fabric.build.stamp != fabric.version) {
            fabric.build = fabric.new Build();
            fabric.lastBuildStatus = "building";
        }
        int quota = 4096;
        while (quota-- > 0 && System.nanoTime() < deadline) {
            if (!fabric.build.step()) continue;
            fabric.routes = fabric.build.result;
            fabric.published = fabric.version;
            fabric.lastBuildStatus = "ready";
            fabric.build = null;
            return;
        }
    }

    public static List<Network> visualNetworks(final MinecraftServer server, final Network seed) {
        final WirelessFabric fabric = SERVERS.get(server);
        if (fabric == null || fabric.published != fabric.version) return List.of(seed);
        final Domain domain = fabric.routes.get(seed);
        return domain == null ? List.of(seed) : domain.networkView;
    }
    public static List<WirelessBridge> visualBridges(final MinecraftServer server, final Network seed) {
        final WirelessFabric fabric = SERVERS.get(server);
        if (fabric == null || fabric.published != fabric.version) return List.of();
        final Domain domain = fabric.routes.get(seed);
        return domain == null ? List.of() : domain.bridgeView;
    }
    public static long visualVersion(final MinecraftServer server) {
        final WirelessFabric fabric = SERVERS.get(server);
        return fabric == null ? 0 : fabric.version;
    }
    public static void policyChanged(
            final MinecraftServer server, final PipeNetworkAccess manager, final PipeGraph.Network network) {
        final WirelessFabric fabric = SERVERS.get(server);
        if (fabric == null) return;
        final Domain domain = fabric.routes.get(new Network(manager, network));
        if (domain != null && domain.valid()) {
            domain.policyVersion++;
            domain.gates.clear();
            domain.wakeCursor = 0;
            fabric.policyWakes.add(domain);
        }
    }
    private final class Domain {
        private final long stamp;
        private long policyVersion;
        private int wakeCursor;
        private final List<Network> networks = new ArrayList<>();
        private final List<WirelessBridge> bridges = new ArrayList<>();
        private final List<Network> networkView = Collections.unmodifiableList(this.networks);
        private final List<WirelessBridge> bridgeView = Collections.unmodifiableList(this.bridges);
        private final Channel[] channels = new Channel[8];
        private final Map<Network, int[]> gates = new HashMap<>();
        private Domain(final long stamp) {
            this.stamp = stamp;
            for (int i = 0; i < 8; i++)
                this.channels[i] = new Channel(this);
        }
        private boolean valid() {
            return this.stamp == version;
        }
        private int gate(final Network network, final boolean extracting,
                final me.lilyorb.pipeme.core.transport.ResourceKind type) {
            final int[] values = this.gates.computeIfAbsent(network, ignored -> {
                final int[] masks = new int[16];
                Arrays.fill(masks, -1);
                return masks;
            });
            final int index = type.ordinal() * 2 + (extracting ? 0 : 1);
            if (values[index] < 0) values[index] = network.manager.wirelessChannels(network.network, extracting, type);
            return values[index];
        }
    }
    private final class Channel implements TransferEngine.Destinations {
        private final Domain domain;
        private final List<Receiver> receivers = new ArrayList<>();
        private Channel(final Domain domain) {
            this.domain = domain;
        }
        @Override
        public long version() {
            return this.domain.policyVersion;
        }
        @Override
        public int size() {
            return this.domain.valid() ? this.receivers.size() : 0;
        }
        @Override
        public ResourcePort get(final int index) {
            if (!this.domain.valid()) return null;
            final Receiver receiver = this.receivers.get(index);
            final Access access = receiver.ports.get(Math.floorMod(receiver.cursor++, receiver.ports.size()));
            return access.network.manager.wirelessPort(access.destination);
        }
        @Override
        public ResourcePort get(final int index, final ResourcePort source,
                final me.lilyorb.pipeme.core.transport.Payload payload, final int channels) {
            if (!this.domain.valid()) return null;
            final Receiver receiver = this.receivers.get(index);
            Network origin = null;
            for (final Network network : this.domain.networks)
                if (network.network == source.networkIdentity()) {
                    origin = network;
                    break;
                }
            for (int attempt = 0; attempt < receiver.ports.size(); attempt++) {
                final Access access = receiver.ports.get(Math.floorMod(receiver.cursor++, receiver.ports.size()));
                int allowed = channels;
                if (origin != null && origin.network != access.network.network) {
                    allowed &= this.domain.gate(origin, true, payload.type());
                    allowed &= this.domain.gate(access.network, false, payload.type());
                    if (allowed == 0) continue;
                }
                final ResourcePort port =
                        access.network.manager.wirelessPort(access.destination, source, payload, allowed);
                if (port != null) return port;
            }
            return null;
        }
    }
    private record Access(Network network, PipeGraph.Destination destination) {}
    private static final class Receiver {
        private final List<Access> ports = new ArrayList<>();
        private int cursor;
    }
    private record RouteKey(Object channel, int tier) {}
    private static final class Node {
        private final Network network;
        private final Set<RouteKey> channels = new LinkedHashSet<>();
        private final List<WirelessBridge> bridges = new ArrayList<>();
        private Node(final Network network) {
            this.network = network;
        }
    }

    private final class Build {
        private final long stamp = version;
        private final Iterator<WirelessBridge> entities = bridges.iterator();
        private final Map<Network, Node> nodes = new LinkedHashMap<>();
        private final Map<RouteKey, Set<Node>> channels = new HashMap<>();
        private final Map<Network, Domain> result = new HashMap<>();
        private final Set<Node> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        private final Set<RouteKey> visitedChannels = new HashSet<>();
        private final ArrayDeque<Node> queue = new ArrayDeque<>();
        private final List<Node> component = new ArrayList<>();
        private final IdentityHashMap<Object, Receiver[]> identities = new IdentityHashMap<>();
        private Iterator<Node> seeds;
        private Iterator<RouteKey> nodeChannels;
        private Iterator<Node> peers;
        private Node current;
        private Domain domain;
        private int destination;
        private int publishing;
        private boolean step() {
            if (this.seeds == null) {
                if (this.entities.hasNext()) {
                    final WirelessBridge bridge = this.entities.next();
                    if (bridge.isRemoved() || !(bridge.getLevel() instanceof final ServerLevel level)
                            || !level.hasChunkAt(bridge.getBlockPos()) || !bridge.routeActive())
                        return false;
                    final PipeNetworkAccess manager = PipeRuntime.access(level);
                    if (!manager.wirelessReady()) {
                        WirelessFabric.this.topologyWaitingBridges.add(bridge);
                        return false;
                    }
                    WirelessFabric.this.topologyWaitingBridges.remove(bridge);
                    final PipeGraph.Network physical = manager.wirelessNetwork(bridge.getBlockPos());
                    if (physical == null) {
                        if (WirelessFabric.this.unindexedBridges.add(bridge)) {
                            LOGGER.warn("Wireless pipe at {} in {} is missing from the pipe graph; skipping it while "
                                        + "building wireless routes",
                                    bridge.getBlockPos(), level.dimension().location());
                        }
                        return false;
                    }
                    WirelessFabric.this.unindexedBridges.remove(bridge);
                    final Network network = new Network(manager, physical);
                    final Node node = this.nodes.computeIfAbsent(network, Node::new);
                    final RouteKey key = new RouteKey(bridge.channel(), physical.tier);
                    node.channels.add(key);
                    node.bridges.add(bridge);
                    this.channels.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(node);
                    return false;
                }
                this.seeds = this.nodes.values().iterator();
                return false;
            }
            if (this.domain == null) {
                if (!this.seeds.hasNext()) return true;
                final Node seed = this.seeds.next();
                if (!this.visited.add(seed)) return false;
                this.domain = new Domain(this.stamp);
                this.component.clear();
                this.identities.clear();
                this.publishing = 0;
                this.queue.add(seed);
                this.component.add(seed);
                return false;
            }
            if (this.current != null) {
                if (this.peers != null && this.peers.hasNext()) {
                    final Node peer = this.peers.next();
                    if (this.visited.add(peer)) {
                        this.queue.add(peer);
                        this.component.add(peer);
                    }
                    return false;
                }
                if (this.nodeChannels.hasNext()) {
                    final RouteKey key = this.nodeChannels.next();
                    if (this.visitedChannels.add(key)) this.peers = this.channels.get(key).iterator();
                    return false;
                }
                final var receivers = this.current.network.network.receivers;
                if (receivers != null && this.destination < receivers.size()) {
                    final PipeGraph.Destination group = receivers.get(this.destination++);
                    Receiver[] channels = this.identities.get(group.identity);
                    if (channels == null) {
                        channels = new Receiver[8];
                        this.identities.put(group.identity, channels);
                    }
                    Receiver receiver = channels[group.channel];
                    if (receiver == null) {
                        receiver = new Receiver();
                        channels[group.channel] = receiver;
                        this.domain.channels[group.channel].receivers.add(receiver);
                    }
                    receiver.ports.add(new Access(this.current.network, group));
                    return false;
                }
                this.current = null;
                return false;
            }
            if (!this.queue.isEmpty()) {
                this.current = this.queue.removeFirst();
                this.nodeChannels = this.current.channels.iterator();
                this.peers = null;
                this.destination = 0;
                return false;
            }
            if (this.publishing < this.component.size()) {
                final Node node = this.component.get(this.publishing++);
                this.result.put(node.network, this.domain);
                this.domain.networks.add(node.network);
                this.domain.bridges.addAll(node.bridges);
                me.lilyorb.pipeme.core.routing.VisualRouting.invalidate(
                        node.network.manager.level(), node.network.network);
                node.network.manager.wirelessWake(node.network.network);
                return false;
            }
            this.domain = null;
            return false;
        }
    }
}
