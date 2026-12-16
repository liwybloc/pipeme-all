package me.lilyorb.pipeme.core.routing;

import java.util.LinkedHashMap;
import java.util.Map;
import me.lilyorb.pipeme.core.transport.Payload;
import me.lilyorb.pipeme.core.transport.ResourceAdapter;
import me.lilyorb.pipeme.core.transport.ResourceFilter;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import me.lilyorb.pipeme.core.transport.TransferMode;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

public final class RoutingChannels {
    public static final int WHITE = 1;
    public static final int ALL = 0xffff;
    public int extraction = WHITE;
    public int insertion = WHITE;
    private final Map<String, Integer> extractionRules = new LinkedHashMap<>();
    private final Map<String, Integer> insertionRules = new LinkedHashMap<>();

    public static final class Profile {
        public int resources;
        public ResourceFilter filter;
        public TransferMode mode;
        public boolean legacyRules = true;
        private Profile(int resources, ResourceFilter filter, TransferMode mode) {
            this.resources = resources;
            this.filter = filter;
            this.mode = mode;
        }
    }
    private Profile[] profiles;
    public Profile profile(boolean extracting, int color) {
        return profiles == null ? null : profiles[(extracting ? 0 : 16) + color];
    }
    public Profile editProfile(boolean extracting, int color, int resources, ResourceFilter filter, TransferMode mode) {
        if (color < 0 || color >= 16) throw new IllegalArgumentException("Invalid dye color");
        if (profiles == null) profiles = new Profile[32];
        int index = (extracting ? 0 : 16) + color;
        if (profiles[index] == null) profiles[index] = new Profile(resources, ResourceFilter.load(filter.save()), mode);
        return profiles[index];
    }
    public int resourceMask(boolean extracting, ResourceKind type, int fallback) {
        int mask = extracting ? extraction : insertion;
        if (profiles == null) return (fallback & 1 << type.ordinal()) != 0 ? mask : 0;
        int result = 0;
        for (int bits = mask; bits != 0; bits &= bits - 1) {
            int color = Integer.numberOfTrailingZeros(bits);
            Profile profile = profile(extracting, color);
            if (((profile == null ? fallback : profile.resources) & 1 << type.ordinal()) != 0) result |= 1 << color;
        }
        return result;
    }
    public int eligible(boolean extracting, Payload payload, ResourceAdapter adapter, int fallbackResources,
            ResourceFilter fallbackFilter, boolean filtersEnabled, boolean identityResource) {
        int mask = resourceMask(extracting, payload.type(), fallbackResources), result = 0;
        if (mask == 0) return 0;
        int legacy = -1;
        boolean legacyCalculated = false;
        final boolean identityFilter = filtersEnabled && identityResource;
        final String id = identityFilter ? adapter.resourceId(payload) : null;
        for (int bits = mask; bits != 0; bits &= bits - 1) {
            int color = Integer.numberOfTrailingZeros(bits);
            Profile profile = profile(extracting, color);
            if (profile == null || profile.legacyRules) {
                if (!legacyCalculated) {
                    legacy = channels(extracting, payload, adapter);
                    legacyCalculated = true;
                }
                if ((legacy & 1 << color) == 0) continue;
            }
            ResourceFilter filter = profile == null ? fallbackFilter : profile.filter;
            if (identityFilter) filter.enabled(true);
            if (!identityFilter
                    || filter.allows(
                            id, tag -> adapter.resourceTag(payload, tag), nbt -> adapter.matchesNbt(payload, nbt)))
                result |= 1 << color;
        }
        return result;
    }
    public static long resource(final int mask, final ResourceKind type) {
        return resource(mask, type, 0);
    }
    public static long resource(final int mask, final ResourceKind type, final int bank) {
        final int lane = type.ordinal() - bank * 4;
        if (lane < 0 || lane >= 4) return 0;
        return (mask & 0xffffL) << (lane * 16);
    }
    public static long resources(final int mask, final int resources) {
        return resources(mask, resources, 0);
    }
    public static long resources(final int mask, final int resources, final int bank) {
        long result = 0;
        for (int lane = 0; lane < 4; lane++)
            if ((resources & 1 << (lane + bank * 4)) != 0) result |= (mask & 0xffffL) << (lane * 16);
        return result;
    }
    public Map<String, Integer> rules(final boolean extracting) {
        return java.util.Collections.unmodifiableMap(extracting ? this.extractionRules : this.insertionRules);
    }
    public void assign(final boolean extracting, final String entry, final int mask) {
        if ((mask & ~ALL) != 0 || mask == 0) throw new IllegalArgumentException("Select at least one color");
        final Map<String, Integer> rules = extracting ? this.extractionRules : this.insertionRules;
        final String normalized = ResourceFilter.normalize(entry);
        if (!rules.containsKey(normalized) && rules.size() >= ResourceFilter.LIMIT)
            throw new IllegalArgumentException("At most 64 assignments");
        rules.put(normalized, mask);
    }
    public void remove(final boolean extracting, final String entry) {
        (extracting ? this.extractionRules : this.insertionRules).remove(ResourceFilter.normalize(entry));
    }
    public int channels(final boolean extracting, final Payload payload, final ResourceAdapter adapter) {
        final int configured = extracting ? this.extraction : this.insertion;
        final Map<String, Integer> rules = extracting ? this.extractionRules : this.insertionRules;
        if (rules.isEmpty()) return configured;
        final String id = adapter.resourceId(payload);
        int matches = 0;
        for (final var entry : rules.entrySet()) {
            final String rule = entry.getKey();
            if (rule.equals(id) || rule.startsWith("#") && adapter.resourceTag(payload, rule.substring(1)))
                matches |= entry.getValue();
        }
        return configured & matches;
    }
    public CompoundTag save() {
        final CompoundTag tag = new CompoundTag();
        tag.putInt("extraction", this.extraction);
        tag.putInt("insertion", this.insertion);
        this.saveRules(tag, "extractRules", this.extractionRules);
        this.saveRules(tag, "insertRules", this.insertionRules);
        if (profiles != null) {
            ListTag list = new ListTag();
            for (int i = 0; i < profiles.length; i++)
                if (profiles[i] != null) {
                    Profile p = profiles[i];
                    CompoundTag value = new CompoundTag();
                    value.putByte("index", (byte) i);
                    value.putByte("resources", (byte) p.resources);
                    value.put("filter", p.filter.save());
                    value.putByte("mode", (byte) p.mode.ordinal());
                    value.putBoolean("legacyRules", p.legacyRules);
                    list.add(value);
                }
            tag.put("profiles", list);
        }
        return tag;
    }
    private void saveRules(final CompoundTag tag, final String name, final Map<String, Integer> rules) {
        final ListTag list = new ListTag();
        for (final var entry : rules.entrySet()) {
            final CompoundTag value = new CompoundTag();
            value.putString("resource", entry.getKey());
            value.putInt("channels", entry.getValue());
            list.add(value);
        }
        tag.put(name, list);
    }
    public static RoutingChannels load(final CompoundTag tag) {
        final RoutingChannels result = new RoutingChannels();
        result.extraction = tag.contains("extraction") ? tag.getInt("extraction") & ALL : WHITE;
        result.insertion = tag.contains("insertion") ? tag.getInt("insertion") & ALL : WHITE;
        for (final boolean extracting : new boolean[] {true, false})
            for (final Tag raw : tag.getList(extracting ? "extractRules" : "insertRules", Tag.TAG_COMPOUND)) {
                final CompoundTag value = (CompoundTag) raw;
                try {
                    result.assign(extracting, value.getString("resource"), value.getInt("channels"));
                } catch (final IllegalArgumentException invalid) {
                }
            }
        for (Tag raw : tag.getList("profiles", Tag.TAG_COMPOUND)) {
            CompoundTag value = (CompoundTag) raw;
            int index = value.getByte("index");
            if (index < 0 || index >= 32) continue;
            Profile profile = result.editProfile(index < 16, index & 15, value.getByte("resources") & 255,
                    ResourceFilter.load(value.getCompound("filter")), TransferMode.fromId(value.getByte("mode")));
            profile.legacyRules = value.getBoolean("legacyRules");
        }
        return result;
    }
}
