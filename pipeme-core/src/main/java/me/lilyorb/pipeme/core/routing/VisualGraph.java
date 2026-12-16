package me.lilyorb.pipeme.core.routing;

public final class VisualGraph {
    public final PrimitivePages.Longs positions = new PrimitivePages.Longs();
    public final PrimitivePages.Ints dimensions = new PrimitivePages.Ints();
    public final PrimitivePages.Ints physical = new PrimitivePages.Ints();
    public final PrimitivePages.Ints edges = new PrimitivePages.Ints();
    public final PrimitivePages.Ints target = new PrimitivePages.Ints();
    public final PrimitivePages.Ints next = new PrimitivePages.Ints();
    public final PrimitivePages.Ints arms = new PrimitivePages.Ints();
    public final PrimitivePages.Ints terminals = new PrimitivePages.Ints();
    public final PrimitivePages.Ints terminalNext = new PrimitivePages.Ints();
    public final PrimitivePages.Ints terminalOwner = new PrimitivePages.Ints();
    public final PrimitivePages.Ints terminalFace = new PrimitivePages.Ints();
    public final PrimitivePages.Longs providers = new PrimitivePages.Longs();
    public final PrimitivePages.Longs destinations = new PrimitivePages.Longs();
    public final PrimitivePages.Longs providersHigh = new PrimitivePages.Longs(),
                                      destinationsHigh = new PrimitivePages.Longs();
    public boolean high;
    public final PrimitivePages.Ints headProvider = new PrimitivePages.Ints();
    public final PrimitivePages.Ints headDestination = new PrimitivePages.Ints();
    public final PrimitivePages.Ints headRoles = new PrimitivePages.Ints();
    public final PrimitivePages.Ints linkExtraction = new PrimitivePages.Ints(),
                                     linkInsertion = new PrimitivePages.Ints();
    public int size() {
        return this.positions.size();
    }
    public int vertex(final int dimension, final long position, final boolean physical) {
        final int node = this.positions.add(position);
        this.dimensions.set(node, dimension);
        this.physical.set(node, physical ? 1 : 0);
        return node;
    }

    public void functional(final int node, final boolean value) {
        if (!value) this.physical.set(node, this.physical.get(node) | 2);
    }
    public int visibleArrow(final int node, final int arrow) {
        final int flags = this.physical.get(node);
        if ((flags & 2) != 0 || !VisualArrow.head(arrow) && (flags & (4 << VisualArrow.arm(arrow))) != 0)
            return arrow & ~0xffff;
        if (VisualArrow.head(arrow)) return arrow;
        final int index = node * 6 + VisualArrow.arm(arrow);
        final int mask = VisualArrow.outward(arrow) ? this.linkInsertion.get(index) : this.linkExtraction.get(index);
        return mask == 0 ? arrow : (arrow & ~0xffff) | (VisualArrow.channels(arrow) & (mask - 1));
    }
    public void link(final int node, final int face, final int extraction, final int insertion) {
        final int index = node * 6 + face;
        this.linkExtraction.set(index, (extraction & 65535) + 1);
        this.linkInsertion.set(index, (insertion & 65535) + 1);
    }
    public void edge(final int from, final int to, final int arm) {
        if (arm < 6 && ((this.physical.get(from) | this.physical.get(to)) & 2) != 0)
            this.physical.set(from, this.physical.get(from) | (4 << arm));
        final int edge = this.target.add(to);
        this.next.add(this.edges.get(from));
        this.arms.add(arm);
        this.edges.set(from, edge + 1);
    }
    public void connect(final int from, final int to, final int arm, final int opposite) {
        this.edge(from, to, arm);
        this.edge(to, from, opposite);
    }
    public void terminal(
            final int node, final int face, final int owner, final long providers, final long destinations) {
        this.terminal(node, face, owner, 0, providers, destinations);
    }
    public void terminal(final int node, final int face, final int owner, final int bank, final long providers,
            final long destinations) {
        if (owner <= 0) throw new IllegalArgumentException("Invalid storage identity");
        final int terminal = this.terminalOwner.add(owner);
        this.terminalNext.add(this.terminals.get(node));
        this.terminalFace.add(face);
        this.providers.add(bank == 0 ? providers : 0);
        this.destinations.add(bank == 0 ? destinations : 0);
        if (bank != 0) {
            this.high = true;
            this.providersHigh.set(terminal, providers);
            this.destinationsHigh.set(terminal, destinations);
        }
        this.terminals.set(node, terminal + 1);
    }
    public void head(final int node, final int face, final int provider, final int destination, final int roles) {
        this.head(node, face, provider, destination, roles, 15, 15);
    }
    public void head(final int node, final int face, final int provider, final int destination, final int roles,
            final int extractionResources, final int insertionResources) {
        final int index = node * 6 + face;
        this.headProvider.set(index, provider);
        this.headDestination.set(index, destination);
        this.headRoles.set(index, roles | (extractionResources & 255) << 2 | (insertionResources & 255) << 10);
    }
    public long bytes() {
        return this.positions.bytes() + this.dimensions.bytes() + this.physical.bytes() + this.edges.bytes()
                + this.target.bytes() + this.next.bytes() + this.arms.bytes() + this.terminals.bytes()
                + this.terminalNext.bytes() + this.terminalOwner.bytes() + this.terminalFace.bytes()
                + this.providers.bytes() + this.destinations.bytes() + this.providersHigh.bytes()
                + this.destinationsHigh.bytes() + this.headProvider.bytes() + this.headDestination.bytes()
                + this.headRoles.bytes() + this.linkExtraction.bytes() + this.linkInsertion.bytes();
    }
}
