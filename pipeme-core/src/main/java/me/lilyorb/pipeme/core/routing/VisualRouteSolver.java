package me.lilyorb.pipeme.core.routing;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.Arrays;
import me.lilyorb.pipeme.core.network.IntMembers;

public final class VisualRouteSolver {
    public interface Output {
        void accept(int vertex, int[] borrowedArrows, int count);
    }
    public static final int[] EMPTY = new int[0];
    private final VisualGraph graph;
    private final Output output;
    private final int bank;
    private final PrimitivePages.Longs providers, destinations;
    private final PrimitivePages.Ints parent = new PrimitivePages.Ints();
    private final PrimitivePages.Ints parentArm = new PrimitivePages.Ints();
    private final PrimitivePages.Ints child = new PrimitivePages.Ints();
    private final PrimitivePages.Ints lastChild = new PrimitivePages.Ints();
    private final PrimitivePages.Ints sibling = new PrimitivePages.Ints();
    private final PrimitivePages.Ints previous = new PrimitivePages.Ints();
    private final PrimitivePages.Ints subP = new PrimitivePages.Ints(), subD = new PrimitivePages.Ints();
    private final PrimitivePages.Ints outP = new PrimitivePages.Ints(), outD = new PrimitivePages.Ints();
    private final PrimitivePages.Ints[] workspace = {this.subP, this.subD, this.outP, this.outD};
    private final IntMembers order = new IntMembers(), compactOrder = new IntMembers();
    private final PrimitivePages.Ints depth = new PrimitivePages.Ints(), live = new PrimitivePages.Ints(),
                                      anchor = new PrimitivePages.Ints(), ancestor = new PrimitivePages.Ints(),
                                      rowIndex = new PrimitivePages.Ints();
    private final PrimitivePages.Ints compactChild = new PrimitivePages.Ints(), compactLast = new PrimitivePages.Ints(),
                                      compactSibling = new PrimitivePages.Ints(),
                                      compactPrevious = new PrimitivePages.Ints(), length = new PrimitivePages.Ints();
    private final PrimitivePages.Longs cutForward = new PrimitivePages.Longs(),
                                       cutBackward = new PrimitivePages.Longs();
    private final PrimitivePages.Ints patternHead = new PrimitivePages.Ints(), patternNext = new PrimitivePages.Ints(),
                                      patternSlot = new PrimitivePages.Ints();
    private final PrimitivePages.Longs patternMask = new PrimitivePages.Longs();
    private final int[] patternTable = new int[128];
    private int rows;
    private final long[] equivalent = new long[64], slotMasks = new long[64];
    private int equivalences = 1;
    private long activeMask;
    private final PrimitivePages.Ints groupHead = new PrimitivePages.Ints(), groupNext = new PrimitivePages.Ints(),
                                      groupLayout = new PrimitivePages.Ints();
    private final PrimitivePages.Longs groupMask = new PrimitivePages.Longs();
    private final int[] active = new int[64], slots = new int[64];
    private final int[] globalP = new int[64], globalD = new int[64];
    private final int[] prefixP = new int[64], prefixD = new int[64], suffixP = new int[64], suffixD = new int[64];
    private final int[] branches = new int[64], branchArms = new int[64];
    private final IntArrayList arrows = new IntArrayList();
    private int count, phase, cursor, node = -1, edge, root = -1, rootScan, childCursor, part, clearPage;
    private boolean distances;
    private int branchCount, branchA, branchB, liveCount, activeChildren, onlyChild;
    public long steps;
    public long nodes;

    public VisualRouteSolver(final VisualGraph graph, final Output output) {
        this(graph, output, 0);
    }
    public VisualRouteSolver(final VisualGraph graph, final Output output, final int bank) {
        this.graph = graph;
        this.output = output;
        this.bank = bank;
        this.providers = bank == 0 ? graph.providers : graph.providersHigh;
        this.destinations = bank == 0 ? graph.destinations : graph.destinationsHigh;
        Arrays.fill(this.slots, -1);
        this.equivalent[0] = -1L;
    }
    public boolean done() {
        return this.phase == 9;
    }
    public int advance(final int quota, final long deadline) {
        int work = 0;
        while (!this.done() && work < quota && System.nanoTime() < deadline) {
            this.step();
            work++;
            this.steps++;
        }
        return work;
    }
    public void finish() {
        while (!this.done())
            this.advance(100000, Long.MAX_VALUE);
    }
    private static int owner(final int a, final int b) {
        return a == 0 ? b : b == 0 || a == b ? a : -1;
    }
    private static boolean compatible(final int a, final int b) {
        return a != 0 && b != 0 && (a == -1 || b == -1 || a != b);
    }
    private static int min(final int a, final int b) {
        return a == 0 ? b : b == 0 ? a : Math.min(a, b);
    }
    private int merge(final int a, final int b) {
        return this.distances ? min(a, b) : owner(a, b);
    }
    private int stepDistance(final int distance, final int length) {
        return this.distances && distance != 0 ? distance + length : distance;
    }
    private int cell(final int vertex, final int slot) {
        return Math.addExact(Math.multiplyExact(this.rowIndex.get(vertex) - 1, this.count), slot);
    }

    private void step() {
        if (this.phase == 0) {
            if (this.cursor < this.graph.size()) {
                final int vertex = this.cursor++;
                if (this.root < 0 || this.graph.dimensions.get(vertex) < this.graph.dimensions.get(this.root)
                        || this.graph.dimensions.get(vertex) == this.graph.dimensions.get(this.root)
                                && Long.compare(this.graph.positions.get(vertex), this.graph.positions.get(this.root))
                                        < 0)
                    this.root = vertex;
                return;
            }
            this.phase = 1;
            this.cursor = 0;
            if (this.root >= 0) {
                this.parent.set(this.root, -1);
                this.order.add(this.root);
            }
            return;
        }
        if (this.phase == 1) {
            if (this.node < 0) {
                if (this.cursor == this.order.size()) {
                    if (this.rootScan < this.graph.size() && this.parent.get(this.rootScan) != 0) {
                        this.rootScan++;
                        return;
                    }
                    if (this.rootScan < this.graph.size()) {
                        this.parent.set(this.rootScan, -1);
                        this.order.add(this.rootScan++);
                    } else {
                        this.phase = 2;
                        this.cursor = 0;
                        return;
                    }
                }
                this.node = this.order.getInt(this.cursor++);
                this.edge = this.graph.edges.get(this.node);
                this.nodes++;
            }
            if (this.edge == 0) {
                this.node = -1;
                return;
            }
            final int index = this.edge - 1, target = this.graph.target.get(index);
            this.edge = this.graph.next.get(index);
            final boolean discovered = this.parent.get(target) != 0;
            if (discovered) {
                final int old = this.parent.get(target) - 1;
                if (old < 0 || this.depth.get(target) != this.depth.get(this.node) + 1 || !this.before(this.node, old))
                    return;
                final int previous = this.previous.get(target), next = this.sibling.get(target);
                if (previous == 0)
                    this.child.set(old, next);
                else
                    this.sibling.set(previous - 1, next);
                if (next == 0)
                    this.lastChild.set(old, previous);
                else
                    this.previous.set(next - 1, previous);
                this.sibling.set(target, 0);
            }
            this.parent.set(target, this.node + 1);
            this.depth.set(target, this.depth.get(this.node) + 1);
            this.parentArm.set(target, this.graph.arms.get(index));
            this.previous.set(target, this.lastChild.get(this.node));
            if (this.lastChild.get(this.node) == 0)
                this.child.set(this.node, target + 1);
            else
                this.sibling.set(this.lastChild.get(this.node) - 1, target + 1);
            this.lastChild.set(this.node, target + 1);
            if (!discovered) this.order.add(target);
            return;
        }
        if (this.phase == 2) {
            if (this.cursor < this.graph.terminalOwner.size()) {
                final int t = this.cursor++, id = this.graph.terminalOwner.get(t);
                this.refine(this.providers.get(t));
                this.refine(this.destinations.get(t));
                long mask = this.providers.get(t);
                while (mask != 0) {
                    final int bit = Long.numberOfTrailingZeros(mask);
                    mask &= mask - 1;
                    this.globalP[bit] = owner(this.globalP[bit], id);
                }
                mask = this.destinations.get(t);
                while (mask != 0) {
                    final int bit = Long.numberOfTrailingZeros(mask);
                    mask &= mask - 1;
                    this.globalD[bit] = owner(this.globalD[bit], id);
                }
                return;
            }
            for (int group = 0; group < this.equivalences; group++) {
                final long bits = this.equivalent[group];
                final int bit = Long.numberOfTrailingZeros(bits);
                if (!compatible(this.globalP[bit], this.globalD[bit])) continue;
                for (long pending = bits; pending != 0; pending &= pending - 1)
                    this.slots[Long.numberOfTrailingZeros(pending)] = this.count;
                this.slotMasks[this.count] = bits;
                this.active[this.count++] = bit;
                this.activeMask |= bits;
            }
            this.phase = this.count == 0 ? 8 : 13;
            this.cursor = this.count == 0 ? 0 : this.order.size() - 1;
            this.node = -1;
            return;
        }
        if (this.phase == 3) {
            if (this.cursor >= this.compactOrder.size()) {
                this.phase = 4;
                this.cursor = this.compactOrder.size() - 1;
                this.node = -1;
                return;
            }
            final int vertex = this.compactOrder.getInt(this.cursor++);
            for (int t = this.graph.terminals.get(vertex); t != 0; t = this.graph.terminalNext.get(t - 1)) {
                final int id = this.distances ? 1 : this.graph.terminalOwner.get(t - 1);
                this.seed(vertex, this.providers.get(t - 1), id, this.subP);
                this.seed(vertex, this.destinations.get(t - 1), id, this.subD);
            }
            return;
        }
        if (this.phase == 4) {
            if (this.node < 0) {
                if (this.cursor < 0) {
                    this.phase = 5;
                    this.cursor = 0;
                    return;
                }
                this.node = this.compactOrder.getInt(this.cursor--);
                this.childCursor = this.compactChild.get(this.node);
            }
            if (this.childCursor == 0) {
                this.node = -1;
                return;
            }
            final int child = this.childCursor - 1;
            this.childCursor = this.compactSibling.get(child);
            for (int slot = 0; slot < this.count; slot++) {
                final int current = this.cell(this.node, slot), other = this.cell(child, slot);
                this.subP.set(current,
                        this.merge(this.subP.get(current),
                                this.stepDistance(this.subP.get(other), this.length.get(child))));
                this.subD.set(current,
                        this.merge(this.subD.get(current),
                                this.stepDistance(this.subD.get(other), this.length.get(child))));
            }
            return;
        }
        if (this.phase == 5) {
            if (this.node < 0) {
                if (this.cursor == this.compactOrder.size()) {
                    this.phase = this.distances ? 10 : 11;
                    this.cursor = 0;
                    return;
                }
                this.node = this.compactOrder.getInt(this.cursor++);
                this.childCursor = this.compactChild.get(this.node);
                this.part = 0;
                for (int slot = 0; slot < this.count; slot++) {
                    this.prefixP[slot] = this.outP.get(this.cell(this.node, slot));
                    this.prefixD[slot] = this.outD.get(this.cell(this.node, slot));
                    this.suffixP[slot] = this.suffixD[slot] = 0;
                }
                for (int t = this.graph.terminals.get(this.node); t != 0; t = this.graph.terminalNext.get(t - 1)) {
                    for (int slot = 0; slot < this.count; slot++) {
                        final long bit = 1L << this.active[slot];
                        final int id = this.distances ? 1 : this.graph.terminalOwner.get(t - 1);
                        if ((this.providers.get(t - 1) & bit) != 0)
                            this.prefixP[slot] = this.merge(this.prefixP[slot], id);
                        if ((this.destinations.get(t - 1) & bit) != 0)
                            this.prefixD[slot] = this.merge(this.prefixD[slot], id);
                    }
                }
            }
            if (this.childCursor == 0) {
                if (this.part == 0) {
                    this.part = 1;
                    this.childCursor = this.compactLast.get(this.node);
                } else
                    this.node = -1;
                return;
            }
            final int child = this.childCursor - 1;
            this.childCursor = this.part == 0 ? this.compactSibling.get(child) : this.compactPrevious.get(child);
            for (int slot = 0; slot < this.count; slot++) {
                final int index = this.cell(child, slot);
                if (this.part == 0) {
                    this.outP.set(index, this.prefixP[slot]);
                    this.outD.set(index, this.prefixD[slot]);
                    this.prefixP[slot] = this.merge(
                            this.prefixP[slot], this.stepDistance(this.subP.get(index), this.length.get(child)));
                    this.prefixD[slot] = this.merge(
                            this.prefixD[slot], this.stepDistance(this.subD.get(index), this.length.get(child)));
                } else {
                    this.outP.set(index,
                            this.stepDistance(
                                    this.merge(this.outP.get(index), this.suffixP[slot]), this.length.get(child)));
                    this.outD.set(index,
                            this.stepDistance(
                                    this.merge(this.outD.get(index), this.suffixD[slot]), this.length.get(child)));
                    this.suffixP[slot] = this.merge(
                            this.suffixP[slot], this.stepDistance(this.subP.get(index), this.length.get(child)));
                    this.suffixD[slot] = this.merge(
                            this.suffixD[slot], this.stepDistance(this.subD.get(index), this.length.get(child)));
                }
            }
            return;
        }
        if (this.phase == 6) {
            if (this.node < 0) {
                if (this.cursor >= this.graph.size()) {
                    this.phase = 7;
                    this.cursor = 0;
                    this.part = 0;
                    this.clearPage = 0;
                    return;
                }
                final int vertex = this.cursor++;
                if (this.graph.physical.get(vertex) == 0 || this.anchor.get(vertex) == 0) return;
                if (this.rowIndex.get(vertex) == 0) {
                    final int below = this.anchor.get(vertex) - 1;
                    int c = this.child.get(vertex);
                    while (c != 0 && this.anchor.get(c - 1) == 0)
                        c = this.sibling.get(c - 1);
                    if (c == 0) return;
                    final int inwardArm = this.oppositeArm(vertex), outwardArm = this.parentArm.get(c - 1);
                    final long forward = this.cutForward.get(below), backward = this.cutBackward.get(below);
                    if (forward != 0) {
                        if (outwardArm < 6) this.group(vertex, outwardArm, true, inwardArm, forward);
                        if (inwardArm < 6) this.group(vertex, inwardArm, false, outwardArm, forward);
                    }
                    if (backward != 0) {
                        if (inwardArm < 6) this.group(vertex, inwardArm, true, outwardArm, backward);
                        if (outwardArm < 6) this.group(vertex, outwardArm, false, inwardArm, backward);
                    }
                    return;
                }
                this.node = vertex;
                this.branchCount = this.branchA = this.branchB = 0;
                if (this.parent.get(vertex) > 0) {
                    this.branches[this.branchCount] = -vertex - 1;
                    this.branchArms[this.branchCount++] = this.oppositeArm(vertex);
                }
                for (int c = this.child.get(vertex); c != 0; c = this.sibling.get(c - 1)) {
                    if (this.anchor.get(c - 1) == 0) continue;
                    this.branches[this.branchCount] = c;
                    this.branchArms[this.branchCount++] = this.parentArm.get(c - 1);
                }
                for (int t = this.graph.terminals.get(vertex); t != 0; t = this.graph.terminalNext.get(t - 1)) {
                    this.branches[this.branchCount] = Integer.MIN_VALUE + t;
                    this.branchArms[this.branchCount++] = 8 + this.graph.terminalFace.get(t - 1);
                }
            }
            if (this.branchA == this.branchCount) {
                this.node = -1;
                return;
            }
            final int a = this.branchA, b = this.branchB++, arm = this.branchArms[a];
            if (this.branchB == this.branchCount) {
                this.branchA++;
                this.branchB = 0;
            }
            if (a == b || arm < 0 || arm >= 6 || this.branches[a] <= Integer.MIN_VALUE / 2) return;
            long outward = 0, inward = 0;
            for (int slot = 0; slot < this.count; slot++) {
                if (compatible(this.branch(this.branches[b], slot, true), this.branch(this.branches[a], slot, false)))
                    outward |= this.slotMasks[slot];
                if (compatible(this.branch(this.branches[a], slot, true), this.branch(this.branches[b], slot, false)))
                    inward |= this.slotMasks[slot];
            }
            final int branch = Math.min(7, this.branchArms[b] >= 8 ? this.branchArms[b] - 8 : this.branchArms[b]);
            if (outward != 0) this.group(this.node, arm, true, branch, outward);
            if (inward != 0) this.group(this.node, arm, false, branch, inward);
            return;
        }
        if (this.phase == 7) {
            final PrimitivePages.Ints[] pages = this.workspace;
            if (this.part >= 4) {
                this.distances = true;
                this.phase = 3;
                this.cursor = 0;
                this.node = -1;
                return;
            }
            if (this.clearPage < pages[this.part].pageCount())
                pages[this.part].clearPage(this.clearPage++);
            else {
                this.part++;
                this.clearPage = 0;
            }
            return;
        }
        if (this.phase == 8) {
            if (this.cursor == this.graph.size()) {
                this.phase = 9;
                return;
            }
            final int vertex = this.cursor++;
            if (this.graph.physical.get(vertex) == 0) return;
            this.arrows.clear();
            for (int face = 0; this.bank == 0 && face < 6; face++) {
                final int roles = this.graph.headRoles.get(vertex * 6 + face);
                if ((roles & 1) != 0)
                    this.arrows.add(VisualArrow.pack(face, false, false, this.graph.headProvider.get(vertex * 6 + face),
                            roles >>> 2 & 255, face, true));
                if ((roles & 2) != 0)
                    this.arrows.add(VisualArrow.pack(face, true, true,
                            this.graph.headDestination.get(vertex * 6 + face), roles >>> 10 & 255, face, true));
            }
            final long orangeMask = this.orangeAt(vertex);
            for (int g = this.groupHead.get(vertex); g != 0; g = this.groupNext.get(g - 1)) {
                final long mask = this.groupMask.get(g - 1);
                final int layout = this.groupLayout.get(g - 1);
                for (int resource = 0; resource < 4; resource++) {
                    final int orange = (int) ((mask & orangeMask) >>> (resource * 16)) & 65535;
                    final int blue = (int) ((mask & ~orangeMask) >>> (resource * 16)) & 65535;
                    if (orange != 0) this.addArrow(layout, orange, 1 << (resource + this.bank * 4), false);
                    if (blue != 0) this.addArrow(layout, blue, 1 << (resource + this.bank * 4), true);
                }
            }
            final int[] visible = this.arrows.elements();
            for (int i = 0; i < this.arrows.size(); i++)
                visible[i] = this.graph.visibleArrow(vertex, visible[i]);
            Arrays.sort(visible, 0, this.arrows.size());
            this.output.accept(vertex, this.arrows.elements(), this.arrows.size());
        }
        if (this.phase == 13) {
            if (this.node < 0) {
                if (this.cursor < 0) {
                    this.phase = 14;
                    this.cursor = 0;
                    return;
                }
                this.node = this.order.getInt(this.cursor--);
                this.childCursor = this.child.get(this.node);
                this.liveCount = this.activeChildren = this.onlyChild = 0;
            }
            if (this.childCursor != 0) {
                final int child = this.childCursor;
                this.childCursor = this.sibling.get(child - 1);
                final int count = this.live.get(child - 1);
                this.liveCount += count;
                if (count > 0) {
                    this.activeChildren++;
                    this.onlyChild = child;
                }
                return;
            }
            final int vertex = this.node;
            this.node = -1;
            boolean terminal = false;
            for (int t = this.graph.terminals.get(vertex); t != 0; t = this.graph.terminalNext.get(t - 1))
                if (((this.providers.get(t - 1) | this.destinations.get(t - 1)) & this.activeMask) != 0) {
                    terminal = true;
                    break;
                }
            if (terminal) this.liveCount++;
            this.live.set(vertex, this.liveCount);
            if (this.liveCount == 0) return;
            if (terminal || this.activeChildren != 1 || this.parent.get(vertex) < 0) {
                this.rowIndex.set(vertex, ++this.rows);
                this.anchor.set(vertex, vertex + 1);
            } else
                this.anchor.set(vertex, this.anchor.get(this.onlyChild - 1));
            return;
        }
        if (this.phase == 14) {
            if (this.cursor == this.order.size()) {
                this.phase = 3;
                this.cursor = 0;
                return;
            }
            final int vertex = this.order.getInt(this.cursor++), parent = this.parent.get(vertex) - 1;
            final int above = parent < 0 ? 0 : this.ancestor.get(parent);
            this.ancestor.set(vertex, this.rowIndex.get(vertex) != 0 ? vertex + 1 : above);
            if (this.rowIndex.get(vertex) == 0) return;
            this.compactOrder.add(vertex);
            if (above == 0) return;
            final int ancestor = above - 1;
            this.length.set(vertex, this.depth.get(vertex) - this.depth.get(ancestor));
            this.compactPrevious.set(vertex, this.compactLast.get(ancestor));
            if (this.compactLast.get(ancestor) == 0)
                this.compactChild.set(ancestor, vertex + 1);
            else
                this.compactSibling.set(this.compactLast.get(ancestor) - 1, vertex + 1);
            this.compactLast.set(ancestor, vertex + 1);
            return;
        }
        if (this.phase == 11) {
            if (this.cursor == this.compactOrder.size()) {
                this.phase = 6;
                this.cursor = 0;
                return;
            }
            final int vertex = this.compactOrder.getInt(this.cursor++);
            long forward = 0, backward = 0;
            for (int slot = 0; slot < this.count; slot++) {
                final int index = this.cell(vertex, slot);
                if (compatible(this.outP.get(index), this.subD.get(index))) forward |= this.slotMasks[slot];
                if (compatible(this.subP.get(index), this.outD.get(index))) backward |= this.slotMasks[slot];
            }
            this.cutForward.set(vertex, forward);
            this.cutBackward.set(vertex, backward);
            return;
        }
        if (this.phase == 10) {
            if (this.cursor == this.compactOrder.size()) {
                this.phase = 8;
                this.cursor = 0;
                return;
            }
            final int vertex = this.compactOrder.getInt(this.cursor++);
            Arrays.fill(this.patternTable, 0);
            for (int slot = 0; slot < this.count; slot++) {
                final int index = this.cell(vertex, slot);
                int hash = this.subP.get(index);
                hash = hash * 31 + this.subD.get(index);
                hash = hash * 31 + this.outP.get(index);
                hash = hash * 31 + this.outD.get(index);
                hash &= 127;
                while (this.patternTable[hash] != 0) {
                    final int other = this.cell(vertex, this.patternSlot.get(this.patternTable[hash] - 1));
                    if (this.subP.get(other) == this.subP.get(index) && this.subD.get(other) == this.subD.get(index)
                            && this.outP.get(other) == this.outP.get(index)
                            && this.outD.get(other) == this.outD.get(index))
                        break;
                    hash = (hash + 1) & 127;
                }
                int group = this.patternTable[hash] - 1;
                if (group < 0) {
                    group = this.patternMask.add(0);
                    this.patternSlot.add(slot);
                    this.patternNext.add(this.patternHead.get(vertex));
                    this.patternHead.set(vertex, group + 1);
                    this.patternTable[hash] = group + 1;
                }
                this.patternMask.set(group, this.patternMask.get(group) | this.slotMasks[slot]);
            }
            return;
        }
    }
    private void refine(final long mask) {
        for (int group = 0; group < this.equivalences; group++) {
            final long bits = this.equivalent[group], included = bits & mask;
            if (included == 0 || included == bits) continue;
            this.equivalent[group] = included;
            this.equivalent[this.equivalences++] = bits & ~mask;
        }
    }
    private boolean before(final int first, final int second) {
        final int dimension = Integer.compare(this.graph.dimensions.get(first), this.graph.dimensions.get(second));
        return dimension < 0
                || dimension == 0
                && Long.compare(this.graph.positions.get(first), this.graph.positions.get(second)) < 0;
    }
    private long orangeAt(final int vertex) {
        final int below = this.anchor.get(vertex) - 1;
        if (below < 0) return 0;
        final int offset = this.depth.get(below) - this.depth.get(vertex);
        long result = 0;
        for (int group = this.patternHead.get(below); group != 0; group = this.patternNext.get(group - 1)) {
            final int index = this.cell(below, this.patternSlot.get(group - 1));
            final int pBelow = this.subP.get(index), pAbove = this.outP.get(index), dBelow = this.subD.get(index),
                      dAbove = this.outD.get(index);
            final int p = min(pBelow == 0 ? 0 : pBelow + offset, pAbove == 0 ? 0 : pAbove - offset);
            final int d = min(dBelow == 0 ? 0 : dBelow + offset, dAbove == 0 ? 0 : dAbove - offset);
            if (p <= d) result |= this.patternMask.get(group - 1);
        }
        return result;
    }
    private void seed(final int vertex, long mask, final int id, final PrimitivePages.Ints values) {
        while (mask != 0) {
            final int bit = Long.numberOfTrailingZeros(mask), slot = this.slots[bit];
            if (slot < 0) {
                mask &= mask - 1;
                continue;
            }
            mask &= ~this.slotMasks[slot];
            final int index = this.cell(vertex, slot);
            values.set(index, this.merge(values.get(index), id));
        }
    }
    private int oppositeArm(final int vertex) {
        final int arm = this.parentArm.get(vertex);
        return arm < 6 ? arm ^ 1 : arm;
    }
    private int branch(final int branch, final int slot, final boolean provider) {
        if (branch <= Integer.MIN_VALUE / 2) {
            final int terminal = branch - Integer.MIN_VALUE - 1;
            final long mask = provider ? this.providers.get(terminal) : this.destinations.get(terminal);
            return (mask & 1L << this.active[slot]) == 0 ? 0 : this.graph.terminalOwner.get(terminal);
        }
        final int vertex = branch < 0 ? -branch - 1 : branch - 1;
        final int below = this.anchor.get(vertex) - 1;
        if (below < 0) return 0;
        return (branch < 0         ? provider ? this.outP : this.outD
                        : provider ? this.subP
                                   : this.subD)
                .get(this.cell(below, slot));
    }
    private void group(final int vertex, final int arm, final boolean outward, final int branch, final long mask) {
        final int group = this.groupMask.add(mask);
        this.groupLayout.add(arm | (outward ? 8 : 0) | branch << 4);
        this.groupNext.add(this.groupHead.get(vertex));
        this.groupHead.set(vertex, group + 1);
    }
    private void addArrow(final int layout, final int channels, final int resources, final boolean insertion) {
        final int arrow =
                VisualArrow.pack(layout & 7, (layout & 8) != 0, insertion, channels, resources, layout >>> 4, false);

        for (int i = 0; i < this.arrows.size(); i++) {
            final int existing = this.arrows.getInt(i);
            if ((existing & ~VisualArrow.RESOURCE_BITS) == (arrow & ~VisualArrow.RESOURCE_BITS)) {
                this.arrows.set(i, existing | resources << VisualArrow.RESOURCE_SHIFT);
                return;
            }
        }
        this.arrows.add(arrow);
    }
    public long estimatedBytes() {
        return this.graph.bytes() + this.parent.bytes() + this.parentArm.bytes() + this.child.bytes()
                + this.lastChild.bytes() + this.sibling.bytes() + this.previous.bytes() + this.subP.bytes()
                + this.subD.bytes() + this.outP.bytes() + this.outD.bytes() + this.order.allocatedBytes()
                + this.groupHead.bytes() + this.groupNext.bytes() + this.groupLayout.bytes() + this.groupMask.bytes()
                + this.compactOrder.allocatedBytes() + this.depth.bytes() + this.live.bytes() + this.anchor.bytes()
                + this.ancestor.bytes() + this.rowIndex.bytes() + this.compactChild.bytes() + this.compactLast.bytes()
                + this.compactSibling.bytes() + this.compactPrevious.bytes() + this.length.bytes()
                + this.cutForward.bytes() + this.cutBackward.bytes() + this.patternHead.bytes()
                + this.patternNext.bytes() + this.patternSlot.bytes() + this.patternMask.bytes();
    }
}
