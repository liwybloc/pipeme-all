package me.lilyorb.pipeme.core.transport;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class ResourceFilter {
    public static final int LIMIT = 64;
    private final Set<String> entries = new LinkedHashSet<>();
    private boolean deny = true;
    private boolean enabled = true;

    public boolean allows(final String id, final java.util.function.Predicate<String> tagMatcher) {
        if (!this.enabled) return true;
        boolean found = this.entries.contains(id);
        if (!found) for (final String entry : this.entries) {
            if (entry.startsWith("#") && tagMatcher.test(entry.substring(1))) { found = true; break; }
        }
        return this.deny != found;
    }
    public boolean deny() { return this.deny; }
    public void deny(final boolean deny) { this.deny = deny; }
    public void enabled(final boolean enabled) { this.enabled = enabled; }
    public List<String> entries() { return List.copyOf(this.entries); }
    public static String normalize(final String entry) {
        if (entry == null || entry.length() > 256) throw new IllegalArgumentException("Filter ID is too long");
        final String trimmed = entry.strip();
        final boolean tag = trimmed.startsWith("#");
        final ResourceLocation id = ResourceLocation.tryParse(tag ? trimmed.substring(1) : trimmed);
        if (id == null) throw new IllegalArgumentException("Use a resource ID or #tag");
        return (tag ? "#" : "") + id;
    }
    public boolean add(final String entry) {
        final String normalized = normalize(entry);
        if (this.entries.contains(normalized)) return false;
        if (this.entries.size() >= LIMIT) throw new IllegalArgumentException("A filter may contain at most 64 entries");
        return this.entries.add(normalized);
    }
    public boolean remove(final String entry) { return this.entries.remove(normalize(entry)); }
    public void set(final String entry, final boolean deny) {
        final String normalized = entry.isEmpty() ? "" : normalize(entry);
        this.entries.clear();
        if (!normalized.isEmpty()) this.entries.add(normalized);
        this.deny = normalized.isEmpty() || deny;
    }
    public CompoundTag save() {
        final CompoundTag tag = new CompoundTag();
        final ListTag entries = new ListTag();
        for (final String entry : this.entries) entries.add(StringTag.valueOf(entry));
        tag.put("entries", entries);
        tag.putBoolean("deny", this.deny);
        tag.putInt("version", 2);
        return tag;
    }
    public static ResourceFilter load(final CompoundTag tag) {
        final ResourceFilter filter = new ResourceFilter();
        for (final Tag entry : tag.getList("entries", Tag.TAG_STRING)) {
            if (filter.entries.size() >= LIMIT) break;
            try { filter.add(entry.getAsString()); } catch (final IllegalArgumentException invalid) { }
        }
        filter.deny = tag.getBoolean("deny");
        if (tag.getInt("version") < 2 && filter.entries.isEmpty()) filter.deny = true;
        return filter;
    }
}
