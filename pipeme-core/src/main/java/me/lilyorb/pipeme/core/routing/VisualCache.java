package me.lilyorb.pipeme.core.routing;

import it.unimi.dsi.fastutil.longs.*;
import it.unimi.dsi.fastutil.shorts.*;
import java.util.Arrays;
import net.minecraft.core.SectionPos;

public final class VisualCache {
    private record Section(long revision, Short2ObjectMap<int[]> states) {}
    private final VisualStatePool pool = new VisualStatePool();
    private static final Long2ObjectMap<Section>[] EMPTY = empty();
    private volatile Long2ObjectMap<Section>[] sections = EMPTY;
    private static Long2ObjectMap<Section>[] empty() {
        final Long2ObjectMap<Section>[] pages = new Long2ObjectMap[64];
        Arrays.fill(pages, Long2ObjectMaps.emptyMap());
        return pages;
    }
    private static int page(final long section) {
        return (int) it.unimi.dsi.fastutil.HashCommon.mix(section) & 63;
    }
    public int[] get(final long section, final short position) {
        final Section value = this.sections[page(section)].get(section);
        if (value == null) return VisualRouteSolver.EMPTY;
        final int[] state = value.states.get(position);
        return state == null ? VisualRouteSolver.EMPTY : state;
    }
    public synchronized boolean apply(final VisualSync.Packet packet) {
        final int page = page(packet.section());
        final Section old = this.sections[page].get(packet.section());
        if (old != null && packet.revision() <= old.revision) return false;
        final Short2ObjectOpenHashMap<int[]> states = packet.replace() || old == null
                ? new Short2ObjectOpenHashMap<>()
                : new Short2ObjectOpenHashMap<>(old.states);
        for (int i = 0; i < packet.positions().length; i++) {
            final int[] state = packet.states()[i];
            if (state.length == 0)
                states.remove(packet.positions()[i]);
            else
                states.put(packet.positions()[i], this.pool.intern(state, state.length));
        }
        boolean changed = old == null ? !states.isEmpty() : old.states.size() != states.size();
        if (!changed && old != null)
            for (final var entry : states.short2ObjectEntrySet())
                if (!geometry(old.states.get(entry.getShortKey()), entry.getValue())) {
                    changed = true;
                    break;
                }
        final Long2ObjectMap<Section>[] publication = this.sections.clone();
        final Long2ObjectOpenHashMap<Section> changedPage = new Long2ObjectOpenHashMap<>(publication[page]);
        changedPage.put(packet.section(), new Section(packet.revision(), Short2ObjectMaps.unmodifiable(states)));
        publication[page] = Long2ObjectMaps.unmodifiable(changedPage);
        this.sections = publication;
        return changed;
    }
    private static boolean geometry(final int[] first, final int[] second) {
        return first != null && VisualArrow.sameGeometry(first, first.length, second, second.length);
    }
    public synchronized void removeSection(final long section) {
        final int page = page(section);
        if (!this.sections[page].containsKey(section)) return;
        final Long2ObjectMap<Section>[] publication = this.sections.clone();
        final Long2ObjectOpenHashMap<Section> changed = new Long2ObjectOpenHashMap<>(publication[page]);
        changed.remove(section);
        publication[page] = Long2ObjectMaps.unmodifiable(changed);
        this.sections = publication;
    }
    public synchronized void unload(final int chunkX, final int chunkZ) {
        final Long2ObjectMap<Section>[] publication = this.sections.clone();
        for (int page = 0; page < publication.length; page++) {
            boolean found = false;
            for (final long section : publication[page].keySet())
                if (SectionPos.x(section) == chunkX && SectionPos.z(section) == chunkZ) {
                    found = true;
                    break;
                }
            if (!found) continue;
            final Long2ObjectOpenHashMap<Section> changed = new Long2ObjectOpenHashMap<>(publication[page]);
            changed.keySet().removeIf(key -> SectionPos.x(key) == chunkX && SectionPos.z(key) == chunkZ);
            publication[page] = Long2ObjectMaps.unmodifiable(changed);
        }
        this.sections = publication;
    }
    public synchronized void clear() {
        if (this.sections == EMPTY) return;
        this.sections = EMPTY;
        this.pool.clear();
    }
    public int sections() {
        int count = 0;
        for (final var page : this.sections)
            count += page.size();
        return count;
    }
}
