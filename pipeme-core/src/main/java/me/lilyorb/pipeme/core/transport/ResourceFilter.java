package me.lilyorb.pipeme.core.transport;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;

public final class ResourceFilter {
    public static final int LIMIT = 64;
    public static final int MAX_ENTRY_LENGTH = 8192;
    private final Set<String> entries = new LinkedHashSet<>();
    private final Map<String, CompoundTag> itemTags = new HashMap<>();
    private boolean deny = true;
    private boolean enabled = true;
    private boolean matchNbt;

    public boolean allows(final String id, final java.util.function.Predicate<String> tagMatcher) {
        return this.allows(id, tagMatcher, tag -> false);
    }

    public boolean allows(final String id, final java.util.function.Predicate<String> tagMatcher,
            final java.util.function.Predicate<CompoundTag> nbtMatcher) {
        if (!this.enabled) return true;
        boolean found = false;
        for (final String entry : this.entries) {
            if (entry.startsWith("#")) {
                if (tagMatcher.test(entry.substring(1))) {
                    found = true;
                    break;
                }
            } else if (entryId(entry).equals(id)
                    && (!this.matchNbt || nbtMatcher.test(this.itemTags.getOrDefault(entry, new CompoundTag())))) {
                found = true;
                break;
            }
        }
        return this.deny != found;
    }

    public boolean deny() {
        return this.deny;
    }

    public void deny(final boolean deny) {
        this.deny = deny;
    }

    public void enabled(final boolean enabled) {
        this.enabled = enabled;
    }

    public boolean matchNbt() {
        return this.matchNbt;
    }

    public void matchNbt(final boolean matchNbt) {
        this.matchNbt = matchNbt;
    }

    public List<String> entries() {
        return List.copyOf(this.entries);
    }

    public static String normalize(final String entry) {
        if (entry == null || entry.length() > MAX_ENTRY_LENGTH)
            throw new IllegalArgumentException("Filter entry is too long");
        final String trimmed = entry.strip();
        final int separator = trimmed.indexOf('|');
        if (separator < 0) return normalizeId(trimmed);

        final String id = normalizeId(trimmed.substring(0, separator));
        if (id.startsWith("#")) throw new IllegalArgumentException("NBT filters require an item ID");
        try {
            final byte[] bytes = Base64.getUrlDecoder().decode(trimmed.substring(separator + 1));
            if (bytes.length > 4096) throw new IllegalArgumentException("Item NBT is too large");
            TagParser.parseTag(new String(bytes, StandardCharsets.UTF_8));
            return id + "|" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        } catch (final IllegalArgumentException | com.mojang.brigadier.exceptions.CommandSyntaxException invalid) {
            throw new IllegalArgumentException("Invalid item NBT filter", invalid);
        }
    }

    private static String normalizeId(final String entry) {
        final boolean tag = entry.startsWith("#");
        final ResourceLocation id = ResourceLocation.tryParse(tag ? entry.substring(1) : entry);
        if (id == null) throw new IllegalArgumentException("Use a resource ID or #tag");
        return (tag ? "#" : "") + id;
    }

    public static String itemEntry(final String id, final CompoundTag nbt) {
        final String normalized = normalizeId(id);
        if (normalized.startsWith("#")) throw new IllegalArgumentException("Expected an item ID");
        final String encoded =
                Base64.getUrlEncoder().withoutPadding().encodeToString(nbt.toString().getBytes(StandardCharsets.UTF_8));
        return normalize(normalized + "|" + encoded);
    }

    public static String entryId(final String entry) {
        final int separator = entry.indexOf('|');
        return separator < 0 ? entry : entry.substring(0, separator);
    }

    public boolean add(final String entry) {
        final String normalized = normalize(entry);
        if (this.entries.contains(normalized)) return false;
        if (this.entries.size() >= LIMIT) throw new IllegalArgumentException("A filter may contain at most 64 entries");
        this.entries.add(normalized);
        if (normalized.indexOf('|') >= 0) {
            final byte[] bytes = Base64.getUrlDecoder().decode(normalized.substring(normalized.indexOf('|') + 1));
            try {
                this.itemTags.put(normalized, TagParser.parseTag(new String(bytes, StandardCharsets.UTF_8)));
            } catch (final com.mojang.brigadier.exceptions.CommandSyntaxException impossible) {
                throw new IllegalArgumentException("Invalid item NBT filter", impossible);
            }
        }
        return true;
    }

    public boolean remove(final String entry) {
        final String normalized = normalize(entry);
        this.itemTags.remove(normalized);
        return this.entries.remove(normalized);
    }

    public void set(final String entry, final boolean deny) {
        final String normalized = entry.isEmpty() ? "" : normalize(entry);
        this.entries.clear();
        this.itemTags.clear();
        if (!normalized.isEmpty()) this.add(normalized);
        this.deny = normalized.isEmpty() || deny;
    }

    public CompoundTag save() {
        final CompoundTag tag = new CompoundTag();
        final ListTag entries = new ListTag();
        for (final String entry : this.entries)
            entries.add(StringTag.valueOf(entry));
        tag.put("entries", entries);
        tag.putBoolean("deny", this.deny);
        tag.putBoolean("matchNbt", this.matchNbt);
        tag.putInt("version", 3);
        return tag;
    }

    public static ResourceFilter load(final CompoundTag tag) {
        final ResourceFilter filter = new ResourceFilter();
        for (final Tag entry : tag.getList("entries", Tag.TAG_STRING)) {
            if (filter.entries.size() >= LIMIT) break;
            try {
                filter.add(entry.getAsString());
            } catch (final IllegalArgumentException invalid) {
            }
        }
        filter.deny = tag.getBoolean("deny");
        filter.matchNbt = tag.getBoolean("matchNbt");
        if (tag.getInt("version") < 2 && filter.entries.isEmpty()) filter.deny = true;
        return filter;
    }
}
