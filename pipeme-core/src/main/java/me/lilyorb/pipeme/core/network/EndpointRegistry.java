package me.lilyorb.pipeme.core.network;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import me.lilyorb.pipeme.core.transport.TimingWheel;

public final class EndpointRegistry<P extends EndpointRegistry.Port> {
    public static class Port extends TimingWheel.Task {
        public final int key;
        public final Object identity;
        public final boolean provider;
        public final boolean destination;
        public final int channel;
        public PipeGraph.Network network;
        private int providerMembership;
        private int destinationMembership;
        private int portMembership;
        private PipeGraph.Destination group;

        public Port(final int key, final Object identity, final boolean provider) {
            this(key, identity, provider, 0);
        }
        public Port(final int key, final Object identity, final boolean provider, final int channel) {
            this(key, identity, provider, !provider, channel);
        }
        public Port(final int key, final Object identity, final boolean provider, final boolean destination,
                final int channel) {
            this.key = key;
            this.destination = destination;
            this.channel = channel;
            this.identity = identity;
            this.provider = provider;
        }
    }

    private final int portsPerPipe;
    public EndpointRegistry() {
        this(6);
    }
    public EndpointRegistry(final int portsPerPipe) {
        this.portsPerPipe = portsPerPipe;
    }
    public long migrations;
    private final Int2ObjectOpenHashMap<P> ports = new Int2ObjectOpenHashMap<>();
    public P get(final int key) {
        return this.ports.get(key);
    }
    public Collection<P> values() {
        return this.ports.values();
    }
    public boolean isEmpty() {
        return this.ports.isEmpty();
    }
    public void clear() {
        this.ports.clear();
    }

    public void add(final P port, final PipeGraph.Network network) {
        if (this.ports.putIfAbsent(port.key, port) != null) throw new IllegalStateException("Duplicate physical port");
        this.attach(port, network);
    }
    public P remove(final int key) {
        final P port = this.ports.get(key);
        if (port == null) return null;
        this.detach(port, port.network);
        this.ports.remove(key);
        port.valid = false;
        return port;
    }
    public void movePipe(final int pipe, final PipeGraph.Network from, final PipeGraph.Network to) {
        if (this.ports.isEmpty()) return;
        for (int face = 0; face < this.portsPerPipe; face++) {
            final P port = this.ports.get(pipe * this.portsPerPipe + face);
            if (port == null) continue;
            this.detach(port, from);
            this.attach(port, to);
            this.migrations++;
        }
    }
    private void attach(final Port port, final PipeGraph.Network network) {
        port.network = network;
        if (port.provider) {
            port.providerMembership = network.providers.size();
            network.providers.add(port.key);
        }
        if (port.destination) {
            port.destinationMembership = network.destinations.size();
            network.destinations.add(port.key);
            if (network.identities == null) {
                network.identities = new IdentityHashMap<>();
                network.receivers = new ObjectArrayList<>();
            }
            if (network.channelIdentities[port.channel] == null) {
                network.channelIdentities[port.channel] =
                        port.channel == 0 ? network.identities : new IdentityHashMap<>();
                network.channelReceivers[port.channel] = new ObjectArrayList<>();
            }
            final IdentityHashMap<Object, PipeGraph.Destination> identities = network.channelIdentities[port.channel];
            PipeGraph.Destination destination = identities.get(port.identity);
            if (destination == null) {
                destination = new PipeGraph.Destination(port.identity, network.receivers.size());
                identities.put(port.identity, destination);
                destination.channel = port.channel;
                destination.channelMembership = network.channelReceivers[port.channel].size();
                network.channelReceivers[port.channel].add(destination);
                network.receivers.add(destination);
            }
            port.group = destination;
            port.portMembership = destination.ports.size();
            destination.ports.add(port.key);
        }
        network.endpointVersion++;
    }
    private void detach(final Port port, final PipeGraph.Network network) {
        if (port.provider) this.removeMember(network.providers, port.providerMembership, true);
        if (port.destination) {
            this.removeMember(network.destinations, port.destinationMembership, false);
            final PipeGraph.Destination destination = port.group;
            final int lastPort = destination.ports.removeInt(destination.ports.size() - 1);
            if (port.portMembership < destination.ports.size()) {
                destination.ports.set(port.portMembership, lastPort);
                ((Port) this.ports.get(lastPort)).portMembership = port.portMembership;
            }
            if (destination.ports.isEmpty()) {
                network.channelIdentities[port.channel].remove(destination.identity);
                final ObjectArrayList<PipeGraph.Destination> channel = network.channelReceivers[port.channel];
                final PipeGraph.Destination lastChannel = channel.remove(channel.size() - 1);
                if (destination.channelMembership < channel.size()) {
                    channel.set(destination.channelMembership, lastChannel);
                    lastChannel.channelMembership = destination.channelMembership;
                }
                final PipeGraph.Destination lastDestination = network.receivers.remove(network.receivers.size() - 1);
                if (destination.membership < network.receivers.size()) {
                    network.receivers.set(destination.membership, lastDestination);
                    lastDestination.membership = destination.membership;
                }
            }
        }
        network.endpointVersion++;
    }
    private void removeMember(final IntArrayList list, final int membership, final boolean provider) {
        final int last = list.removeInt(list.size() - 1);
        if (membership >= list.size()) return;
        list.set(membership, last);
        final Port moved = this.ports.get(last);
        if (provider)
            moved.providerMembership = membership;
        else
            moved.destinationMembership = membership;
    }
    public void validate(final PipeGraph graph) {
        final it.unimi.dsi.fastutil.ints.IntOpenHashSet seen = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();
        for (final PipeGraph.Network network : graph.networks()) {
            for (int role = 0; role < 2; role++) {
                final IntArrayList list = role == 0 ? network.providers : network.destinations;
                for (int i = 0; i < list.size(); i++) {
                    final Port port = this.ports.get(list.getInt(i));
                    if (port == null || !port.valid || port.network != network
                            || (role == 0 ? !port.provider || port.providerMembership != i
                                          : !port.destination || port.destinationMembership != i)
                            || graph.network(port.key / this.portsPerPipe) != network)
                        throw new IllegalStateException("Invalid physical endpoint");
                    seen.add(port.key);
                }
            }
            int destinations = 0;
            if (network.receivers != null)
                for (int i = 0; i < network.receivers.size(); i++) {
                    final PipeGraph.Destination group = network.receivers.get(i);
                    if (group.membership != i || group.ports.isEmpty()
                            || network.channelIdentities[group.channel].get(group.identity) != group)
                        throw new IllegalStateException("Invalid logical destination");
                    for (int index = 0; index < group.ports.size(); index++) {
                        final Port port = this.ports.get(group.ports.getInt(index));
                        if (port == null || port.group != group || port.portMembership != index
                                || port.identity != group.identity)
                            throw new IllegalStateException("Invalid port reference count");
                        destinations++;
                    }
                }
            if (destinations != network.destinations.size())
                throw new IllegalStateException("Destination physical port count mismatch");
        }
        if (seen.size() != this.ports.size()) throw new IllegalStateException("Orphaned physical port");
    }
}
