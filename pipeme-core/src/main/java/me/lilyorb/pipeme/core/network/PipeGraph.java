package me.lilyorb.pipeme.core.network;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.IdentityHashMap;
import me.lilyorb.pipeme.core.transport.ResourceKind;

public final class PipeGraph {
    public interface Listener {
        default void moved(final int pipe, final Network from, final Network to) {
        }
        default void changed(final int pipe) {
        }
        default void topology(final Network network) {
        }
        default void visual(final Network network) {
        }
        default void removing(final int pipe, final Network network) {
        }
    }

    public static final class Destination {
        public final Object identity;
        public final IntArrayList ports = new IntArrayList();
        public int membership;
        public int cursor;
        public int channel;
        public int channelMembership;
        public Destination(final Object identity, final int membership) {
            this.identity = identity;
            this.membership = membership;
        }
    }

    public static final class Network {
        public final int id;
        public final ResourceKind type;
        public final int tier;
        public final ObjectArrayList<Destination>[] channelReceivers = new ObjectArrayList[8];
        public final IdentityHashMap<Object, Destination>[] channelIdentities = new IdentityHashMap[8];
        public final IntMembers members = new IntMembers();
        public final IntArrayList providers = new IntArrayList();
        public final IntArrayList destinations = new IntArrayList();
        public IdentityHashMap<Object, Destination> identities;
        public ObjectArrayList<Destination> receivers;
        public long topologyVersion;
        public long endpointVersion;
        public boolean dirty;
        public int visualHeads;
        public boolean visualPublished;

        private Network(final int id, final ResourceKind type, final int tier) {
            this.id = id;
            this.type = type;
            this.tier = tier;
        }
    }

    private final ResourceKind[] types;
    private final PositionIndex lookup = new PositionIndex();
    private final Int2ObjectOpenHashMap<Network> networks = new Int2ObjectOpenHashMap<>();
    private final IntMembers free = new IntMembers();
    private final Listener listener;
    private final Network[] adjacentNetworks = new Network[6];
    private static final class Page {
        private final long[] positions = new long[1024];
        private final int[] networkIds = new int[1024];
        private final int[] memberIndexes = new int[1024];
        private final int[] states = new int[1024];
        private final int[] adjacency = new int[1024 * 6];
        private final int[] visits = new int[1024];
        private final byte[] owners = new byte[1024];
        private final short[] types = new short[1024];
        private final byte[] tiers = new byte[1024];
        private Page() {
            Arrays.fill(this.adjacency, -1);
        }
    }
    private Page[] pages = new Page[16];
    private int pageCount;
    private final IntMembers[] searchMembers = new IntMembers[6];
    private int allocated;
    private int nextNetwork = 1;
    private int epoch;
    private Work work;
    public long nodesExamined;
    public long membersMoved;
    public long merges;
    public long splits;
    public long searches;
    public long endpointMigrations;

    private interface Work {
        boolean step();
        default boolean migration() {
            return false;
        }
    }

    public PipeGraph(final Listener listener, final ResourceKind... types) {
        if (types.length == 0 || types.length > 8)
            throw new IllegalArgumentException("The packed graph supports one to eight lanes");
        this.types = types.clone();
        for (int index = 0; index < types.length; index++) {
            if (types[index] == null || types[index].ordinal() != index)
                throw new IllegalArgumentException("Lane IDs must be dense and stable");
        }
        this.listener = listener;
        for (int i = 0; i < 6; i++)
            this.searchMembers[i] = new IntMembers();
    }

    public int size() {
        return this.lookup.size();
    }
    public int index(final long pos) {
        return this.lookup.get(pos);
    }
    public long position(final int pipe) {
        return this.pages[pipe >>> 10].positions[pipe & 1023];
    }
    public int state(final int pipe) {
        return this.pages[pipe >>> 10].states[pipe & 1023];
    }
    public boolean functional(final int pipe) {
        return (this.state(pipe) & PipeState.NON_FUNCTIONAL) == 0;
    }
    public void functional(final int pipe, final boolean functional) {
        final int previous = this.state(pipe);
        final int next = functional ? previous & ~PipeState.NON_FUNCTIONAL : previous | PipeState.NON_FUNCTIONAL;
        if (previous == next) return;
        this.pages[pipe >>> 10].states[pipe & 1023] = next;
    }
    public int neighbor(final int pipe, final int face) {
        return this.pages[pipe >>> 10].adjacency[(pipe & 1023) * 6 + face];
    }
    public boolean needsRepair(final int pipe, final int face) {
        final long pos = this.position(pipe);
        final int other = PackedPosition.canStep(pos, face) ? this.index(PackedPosition.step(pos, face)) : -1;
        final boolean connect = other >= 0 && this.compatible(pipe, other)
                && PipeState.mode(this.state(pipe), face) != PipeState.DISCONNECTED
                && PipeState.mode(this.state(other), face ^ 1) != PipeState.DISCONNECTED;
        return this.neighbor(pipe, face) != (connect ? other : -1);
    }
    public Network network(final int pipe) {
        return this.networks.get(this.pages[pipe >>> 10].networkIds[pipe & 1023]);
    }
    public ResourceKind type(final int pipe) {
        return this.types[this.pages[pipe >>> 10].types[pipe & 1023] & 7];
    }
    public boolean wireless(final int pipe) {
        return (this.pages[pipe >>> 10].types[pipe & 1023] & 4096) != 0;
    }
    public int resources(final int pipe) {
        return this.pages[pipe >>> 10].types[pipe & 1023] >>> 3 & 255;
    }
    public boolean strictResources(final int pipe) {
        return (this.pages[pipe >>> 10].types[pipe & 1023] & 2048) != 0;
    }
    private boolean compatible(final int first, final int second) {
        return this.tier(first) == this.tier(second) && this.type(first) == this.type(second)
                && !(this.wireless(first) && this.wireless(second))
                && (this.resources(first) & this.resources(second)) != 0
                && (!this.strictResources(first) && !this.strictResources(second)
                        || this.resources(first) == this.resources(second));
    }
    public int tier(final int pipe) {
        return this.pages[pipe >>> 10].tiers[pipe & 1023];
    }
    public Collection<Network> networks() {
        return this.networks.values();
    }
    public boolean pending() {
        return this.work != null;
    }
    public long estimatedArrayBytes() {
        return (long) this.pageCount * 1024 * (8 + 4 * 4 + 6 * 4 + 4);
    }

    public long estimatedStorageBytes() {
        long bytes = this.estimatedArrayBytes() + this.free.allocatedBytes();
        for (final IntMembers list : this.searchMembers)
            bytes += list.allocatedBytes();
        for (final Network network : this.networks.values())
            bytes += network.members.allocatedBytes();
        return bytes + this.lookup.estimatedBytes();
    }

    public void endpoints(final int pipe, final int providers, final int destinations) {
        final int before = this.state(pipe) & 0x3ffc0;
        final boolean after = (providers | destinations) != 0;
        if (before != (((providers & 63) << 6) | ((destinations & 63) << 12))) this.listener.visual(this.network(pipe));
        if ((before != 0) != after) this.network(pipe).visualHeads += after ? 1 : -1;
        this.pages[pipe >>> 10].states[pipe & 1023] = (this.pages[pipe >>> 10].states[pipe & 1023] & ~0x3ffc0)
                | ((providers & 63) << 6) | ((destinations & 63) << 12);
        this.listener.changed(pipe);
    }

    private void requireClean() {
        if (this.pending())
            throw new IllegalStateException("Finish deferred topology before applying the next mutation");
    }

    private Network create(final ResourceKind type, final int tier) {
        final Network network = new Network(this.nextNetwork++, type, tier);
        this.networks.put(network.id, network);
        return network;
    }

    private int allocate() {
        if (!this.free.isEmpty()) return this.free.removeInt(this.free.size() - 1);
        final int page = this.allocated >>> 10;
        if (page == this.pages.length) this.pages = Arrays.copyOf(this.pages, this.pages.length * 2);
        if (this.pages[page] == null) {
            this.pages[page] = new Page();
            this.pageCount++;
        }
        return this.allocated++;
    }

    private void attach(final int pipe, final Network network) {
        this.pages[pipe >>> 10].networkIds[pipe & 1023] = network.id;
        this.pages[pipe >>> 10].memberIndexes[pipe & 1023] = network.members.size();
        network.members.add(pipe);
    }

    private void detach(final int pipe, final Network network) {
        final int slot = this.pages[pipe >>> 10].memberIndexes[pipe & 1023];
        final int last = network.members.removeInt(network.members.size() - 1);
        if (slot < network.members.size()) {
            network.members.set(slot, last);
            this.pages[last >>> 10].memberIndexes[last & 1023] = slot;
        }
    }

    private void move(final int pipe, final Network from, final Network to) {
        if (from.visualHeads != 0 && (this.state(pipe) & 0x3ffc0) != 0) {
            from.visualHeads--;
            to.visualHeads++;
        }
        if (from.visualPublished && !to.visualPublished) to.visualPublished = true;
        this.detach(pipe, from);
        this.attach(pipe, to);
        this.listener.moved(pipe, from, to);
        this.membersMoved++;
    }

    public int add(final long pos, final ResourceKind type, final int configuration) {
        return this.add(pos, type, configuration, 0);
    }
    public int add(final long pos, final ResourceKind type, final int configuration, final int tier) {
        return this.add(pos, type, configuration, tier, false);
    }
    public int add(
            final long pos, final ResourceKind type, final int configuration, final int tier, final boolean wireless) {
        return this.add(pos, type, configuration, tier, wireless,
                tier == 0 ? 1 << type.ordinal() : (1 << this.types.length) - 1, false);
    }
    public int add(final long pos, final ResourceKind type, final int configuration, final int tier,
            final boolean wireless, final int resources, final boolean strict) {
        if (type == null || type.ordinal() < 0 || type.ordinal() >= this.types.length
                || this.types[type.ordinal()] != type)
            throw new IllegalArgumentException("Unregistered graph lane");
        if ((resources & ~255) != 0) throw new IllegalArgumentException("Invalid pipe resource mask");
        this.requireClean();
        if (this.lookup.containsKey(pos)) return this.lookup.get(pos);
        final int pipe = this.allocate();
        this.pages[pipe >>> 10].positions[pipe & 1023] = pos;
        this.pages[pipe >>> 10].types[pipe & 1023] =
                (short) (type.ordinal() | resources << 3 | (strict ? 2048 : 0) | (wireless ? 4096 : 0));
        this.pages[pipe >>> 10].tiers[pipe & 1023] = (byte) tier;
        this.pages[pipe >>> 10].states[pipe & 1023] = (configuration & 4095) << 18;
        this.pages[pipe >>> 10].visits[pipe & 1023] = 0;
        final Network[] adjacent = this.adjacentNetworks;
        int count = 0;
        Network largest = null;
        for (int face = 0; face < 6; face++) {
            if (!PackedPosition.canStep(pos, face)
                    || PipeState.mode(this.pages[pipe >>> 10].states[pipe & 1023], face) == PipeState.DISCONNECTED)
                continue;
            final int other = this.lookup.get(PackedPosition.step(pos, face));
            if (other < 0 || !this.compatible(pipe, other)
                    || PipeState.mode(this.pages[other >>> 10].states[other & 1023], face ^ 1)
                            == PipeState.DISCONNECTED)
                continue;
            this.link(pipe, other, face);
            final Network network = this.network(other);
            boolean found = false;
            for (int i = 0; i < count; i++)
                found |= adjacent[i] == network;
            if (found) continue;
            adjacent[count++] = network;
            if (largest == null || network.members.size() > largest.members.size()) largest = network;
        }
        if (largest == null) largest = this.create(type, tier);
        this.attach(pipe, largest);
        this.lookup.put(pos, pipe);
        largest.topologyVersion++;
        this.listener.topology(largest);
        this.listener.changed(pipe);
        if (count > 1)
            this.work = new Merge(largest, adjacent, count);
        else
            Arrays.fill(adjacent, null);
        return pipe;
    }

    private void link(final int a, final int b, final int face) {
        this.pages[a >>> 10].adjacency[(a & 1023) * 6 + face] = b;
        this.pages[b >>> 10].adjacency[(b & 1023) * 6 + (face ^ 1)] = a;
        this.pages[a >>> 10].states[a & 1023] |= 1 << face;
        this.pages[b >>> 10].states[b & 1023] |= 1 << (face ^ 1);
        this.listener.changed(b);
    }

    private void unlink(final int a, final int b, final int face) {
        this.pages[a >>> 10].adjacency[(a & 1023) * 6 + face] = -1;
        this.pages[b >>> 10].adjacency[(b & 1023) * 6 + (face ^ 1)] = -1;
        this.pages[a >>> 10].states[a & 1023] &= ~(1 << face);
        this.pages[b >>> 10].states[b & 1023] &= ~(1 << (face ^ 1));
        this.listener.changed(b);
    }

    public void remove(final long pos) {
        this.requireClean();
        final int pipe = this.lookup.remove(pos);
        if (pipe < 0) return;
        final Network network = this.network(pipe);
        this.listener.removing(pipe, network);
        final int[] seeds = new int[6];
        int count = 0;
        for (int face = 0; face < 6; face++) {
            final int other = this.neighbor(pipe, face);
            if (other < 0) continue;
            seeds[count++] = other;
            this.unlink(pipe, other, face);
        }
        if ((this.state(pipe) & 0x3ffc0) != 0) network.visualHeads--;
        this.detach(pipe, network);
        this.pages[pipe >>> 10].states[pipe & 1023] = 0;
        this.pages[pipe >>> 10].networkIds[pipe & 1023] = 0;
        this.free.add(pipe);
        network.topologyVersion++;
        this.listener.topology(network);
        if (network.members.isEmpty())
            this.networks.remove(network.id);
        else if (count > 1)
            this.work = new Search(network, seeds, count);
    }

    public void configure(final int pipe, final int face, final int mode) {
        this.requireClean();
        this.pages[pipe >>> 10].states[pipe & 1023] =
                PipeState.configure(this.pages[pipe >>> 10].states[pipe & 1023], face, mode);
        final long pos = this.pages[pipe >>> 10].positions[pipe & 1023];
        final int other = PackedPosition.canStep(pos, face) ? this.index(PackedPosition.step(pos, face)) : -1;
        final int linkedPeer = this.neighbor(pipe, face);
        final boolean linked = linkedPeer >= 0;
        final boolean connect = other >= 0 && this.compatible(pipe, other) && mode != PipeState.DISCONNECTED
                && PipeState.mode(this.pages[other >>> 10].states[other & 1023], face ^ 1) != PipeState.DISCONNECTED;
        final Network a = this.network(pipe);
        a.topologyVersion++;
        this.listener.topology(a);
        if (linked && (!connect || linkedPeer != other)) {
            this.unlink(pipe, linkedPeer, face);
            this.work = new Search(a, new int[] {pipe, linkedPeer}, 2);
        } else if (!linked && connect) {
            this.link(pipe, other, face);
            final Network b = this.network(other);
            if (a != b) this.work = new Merge(a.members.size() >= b.members.size() ? a : b, new Network[] {a, b}, 2);
        }
        this.listener.changed(pipe);
    }

    public int advance(final int quota, final long deadline) {
        return this.advance(quota, quota, deadline);
    }

    public int advance(final int searchQuota, final int migrationQuota, final long deadline) {
        int searched = 0;
        int migrated = 0;
        while (this.work != null && (searched + migrated == 0 || System.nanoTime() < deadline)) {
            if (this.work.migration()) {
                if (migrated >= migrationQuota) break;
                migrated++;
            } else {
                if (searched >= searchQuota) break;
                searched++;
            }
            if (this.work.step()) this.work = null;
        }
        return searched + migrated;
    }

    public void finish() {
        while (this.pending())
            this.advance(Integer.MAX_VALUE, Long.MAX_VALUE);
    }

    private final class Merge implements Work {
        private final Network target;
        private final Network[] sources;
        private final int count;
        private int cursor;

        private Merge(final Network target, final Network[] sources, final int count) {
            this.target = target;
            this.sources = sources;
            this.count = count;
            for (int i = 0; i < count; i++) {
                sources[i].dirty = true;
                listener.topology(sources[i]);
            }
            target.dirty = true;
        }

        @Override
        public boolean migration() {
            return true;
        }
        @Override
        public boolean step() {
            while (this.cursor < this.count) {
                final Network source = this.sources[this.cursor];
                if (source == this.target || source.members.isEmpty()) {
                    if (source != this.target) {
                        networks.remove(source.id);
                        merges++;
                    }
                    this.cursor++;
                    continue;
                }
                move(source.members.getInt(source.members.size() - 1), source, this.target);
                return false;
            }
            Arrays.fill(this.sources, null);
            this.target.dirty = false;
            this.target.topologyVersion++;
            listener.topology(this.target);
            return true;
        }
    }

    private final class Search implements Work {
        private final Network original;
        private final IntMembers[] members;
        private final int[] head;
        private final int[] parent;
        private final int[] processed;
        private final int[] previous;
        private final boolean[] active;
        private final boolean[] complete;
        private final Network[] targets;
        private final int count;
        private int stamp;
        private boolean chain = true;
        private boolean migrating;
        private int migrationGroup;
        private int migrationIndex;

        private Search(final Network original, final int[] seeds, final int count) {
            this.original = original;
            this.count = count;
            this.members = searchMembers;
            this.head = new int[count];
            this.parent = new int[count];
            this.processed = new int[count];
            this.previous = new int[count];
            this.active = new boolean[count];
            this.complete = new boolean[count];
            this.targets = new Network[count];
            original.dirty = true;
            searches++;
            this.newEpoch();
            for (int i = 0; i < count; i++) {
                this.members[i].clear();
                this.members[i].add(seeds[i]);
                this.parent[i] = i;
                this.previous[i] = -1;
                this.active[i] = true;
                pages[(seeds[i]) >>> 10].visits[(seeds[i]) & 1023] = this.stamp;
                pages[(seeds[i]) >>> 10].owners[(seeds[i]) & 1023] = (byte) i;
                if (Integer.bitCount(pages[(seeds[i]) >>> 10].states[(seeds[i]) & 1023] & 63) > 1) this.chain = false;
            }
        }

        private void newEpoch() {
            if (++epoch == 0) {
                for (final Page page : pages)
                    if (page != null) Arrays.fill(page.visits, 0);
                epoch = 1;
            }
            this.stamp = epoch;
        }

        private int root(final int group) {
            int current = group;
            while (this.parent[current] != current)
                current = this.parent[current];
            return current;
        }

        private void fallback() {
            this.chain = false;
            this.newEpoch();
            for (int i = 0; i < this.count; i++) {
                final int seed = this.members[i].getInt(0);
                this.members[i].clear();
                this.members[i].add(seed);
                this.head[i] = 0;
                this.processed[i] = 0;
                this.complete[i] = false;
                this.active[i] = true;
                pages[seed >>> 10].visits[seed & 1023] = this.stamp;
                pages[seed >>> 10].owners[seed & 1023] = (byte) i;
            }
        }

        @Override
        public boolean migration() {
            return this.migrating;
        }
        @Override
        public boolean step() {
            if (this.migrating) return this.migrate();
            int group = -1;
            int remaining = 0;
            for (int i = 0; i < this.count; i++) {
                if (!this.active[i]) continue;
                remaining++;
                if (group < 0 || this.processed[i] < this.processed[group]) group = i;
            }
            if (remaining <= 1) {
                this.migrating = true;
                return false;
            }
            int queue = group;
            if (!this.chain) {
                for (int i = 0; i < this.count; i++) {
                    if (this.root(i) == group && this.head[i] < this.members[i].size()) {
                        queue = i;
                        break;
                    }
                }
            }
            final IntMembers list = this.members[queue];
            final int pipe = list.getInt(this.head[queue]++);
            this.processed[group]++;
            nodesExamined++;
            if (this.chain) {
                final int degree = Integer.bitCount(pages[pipe >>> 10].states[pipe & 1023] & 63);
                if (degree > 2) {
                    this.fallback();
                    return false;
                }
                int next = -1;
                int mask = pages[pipe >>> 10].states[pipe & 1023] & 63;
                while (mask != 0) {
                    final int face = Integer.numberOfTrailingZeros(mask);
                    mask &= mask - 1;
                    final int other = neighbor(pipe, face);
                    if (other != this.previous[group]) next = other;
                }
                if (next >= 0) {
                    if (pages[next >>> 10].visits[next & 1023] == this.stamp) {
                        this.fallback();
                        return false;
                    }
                    pages[next >>> 10].visits[next & 1023] = this.stamp;
                    pages[next >>> 10].owners[next & 1023] = (byte) group;
                    this.previous[group] = pipe;
                    list.add(next);
                }
            } else {
                int mask = pages[pipe >>> 10].states[pipe & 1023] & 63;
                while (mask != 0) {
                    final int face = Integer.numberOfTrailingZeros(mask);
                    mask &= mask - 1;
                    final int other = neighbor(pipe, face);
                    if (pages[other >>> 10].visits[other & 1023] != this.stamp) {
                        pages[other >>> 10].visits[other & 1023] = this.stamp;
                        pages[other >>> 10].owners[other & 1023] = (byte) group;
                        this.members[group].add(other);
                    } else {
                        final int owner = this.root(pages[other >>> 10].owners[other & 1023]);
                        group = this.root(group);
                        if (owner != group) group = this.union(group, owner);
                    }
                }
            }
            group = this.root(group);
            boolean exhausted = true;
            for (int i = 0; i < this.count; i++) {
                if (this.root(i) == group && this.head[i] < this.members[i].size()) exhausted = false;
            }
            if (exhausted) {
                this.active[group] = false;
                this.complete[group] = true;
            }
            return false;
        }

        private int union(final int a, final int b) {
            this.parent[b] = a;
            this.active[b] = false;
            this.processed[a] += this.processed[b];
            return a;
        }

        private boolean migrate() {
            while (this.migrationGroup < this.count) {
                final int group = this.migrationGroup;
                final int root = this.root(group);
                if (!this.complete[root] || this.migrationIndex == this.members[group].size()) {
                    this.migrationGroup++;
                    this.migrationIndex = 0;
                    continue;
                }
                if (this.targets[root] == null) {
                    this.targets[root] = create(this.original.type, this.original.tier);
                    this.targets[root].dirty = true;
                    int capacity = 0;
                    for (int i = 0; i < this.count; i++)
                        if (this.root(i) == root) capacity += this.members[i].size();
                    this.targets[root].members.ensureCapacity(capacity);
                    splits++;
                }
                move(this.members[group].getInt(this.migrationIndex++), this.original, this.targets[root]);
                return false;
            }
            this.original.dirty = false;
            this.original.topologyVersion++;
            listener.topology(this.original);
            for (final Network target : this.targets)
                if (target != null) {
                    target.dirty = false;
                    listener.topology(target);
                }
            return true;
        }
    }
}
