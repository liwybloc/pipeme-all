package me.lilyorb.pipeme.core.network;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Objects;
import me.lilyorb.pipeme.core.network.PackedPosition;
import me.lilyorb.pipeme.core.network.PipeState;
import me.lilyorb.pipeme.core.transport.ResourceAdapter;
import me.lilyorb.pipeme.core.transport.ResourceFilter;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

public final class PipeSavedData extends SavedData {
    public interface Codec {
        ResourceKind[] kinds();
        ResourceKind sharedKind();
        ResourceAdapter adapter(ResourceKind kind);
        int tier(int id);
        int upgradeTier(ItemStack stack);
    }
    private static Codec codec;
    public static void configure(final Codec value) {
        if (codec != null) throw new IllegalStateException("Pipe saved data already configured");
        codec = Objects.requireNonNull(value);
    }
    private static Codec codec() {
        return Objects.requireNonNull(codec, "Pipe saved data is not configured");
    }
    public static final int DEFAULT_PLACEMENT = 2047;
    public static final int OTHER_MODS = 256;
    public static final int OTHER_CONFIGURED = 512;
    public static final class Face {
        public ResourceFilter filter = new ResourceFilter();
        public ResourceFilter insertionFilter = new ResourceFilter();
        public int resources = 255;
        public int insertionResources = 255;
        public int linkMode = PipeState.BOTH;
        public int linkExtractionChannels = 65535;
        public int linkInsertionChannels = 65535;
        public boolean linkConfigured;
        public ResourceFilter filter(final boolean extracting) {
            return extracting ? this.filter : this.insertionFilter;
        }
        public int resources(final boolean extracting) {
            return extracting ? this.resources : this.insertionResources;
        }
        public void resources(final boolean extracting, final int value) {
            if (extracting)
                this.resources = value & 255;
            else
                this.insertionResources = value & 255;
        }
        public me.lilyorb.pipeme.core.routing.RoutingChannels routing;
        public long insertionWindow = Long.MIN_VALUE;
        public long insertionSpent;
        public int heldChannels = 1;
        public me.lilyorb.pipeme.core.routing.RoutingChannels routing() {
            if (this.routing == null) this.routing = new me.lilyorb.pipeme.core.routing.RoutingChannels();
            return this.routing;
        }
        public int extractionChannels() {
            return this.routing == null ? 1 : this.routing.extraction;
        }
        public int insertionChannels() {
            return this.routing == null ? 1 : this.routing.insertion;
        }
        public int colorMask(boolean extracting, ResourceKind type) {
            return routing == null ? ((resources(extracting) & 1 << type.ordinal()) != 0 ? 1 : 0)
                                   : routing.resourceMask(extracting, type, resources(extracting));
        }
        public boolean resourceEnabled(ResourceKind type) {
            return (colorMask(true, type) | colorMask(false, type)) != 0;
        }
        private Face[] channels;
        public CompoundTag recovery;
        public CompoundTag bridge;
        public CompoundTag bridgeOutput;
        public me.lilyorb.pipeme.core.transport.Payload bridgeInputLive;
        public me.lilyorb.pipeme.core.transport.Payload bridgeOutputLive;
        public int bridgeChannels = 65535;
        public long conduitWindow = Long.MIN_VALUE;
        public long conduitSpent;
        public ResourceKind type;
        public long window = Long.MIN_VALUE;
        public long remaining;
        public long allowance;
        public long spent;
        public int tier;
        public net.minecraft.world.item.ItemStack upgrade = net.minecraft.world.item.ItemStack.EMPTY;
        public me.lilyorb.pipeme.core.transport.TransferMode mode =
                me.lilyorb.pipeme.core.transport.TransferMode.ROUND_ROBIN;
        public int sourceCursor;
        public int destinationCursor;
        public long settingsVersion;
    }

    private final Long2IntOpenHashMap placements = new Long2IntOpenHashMap();
    private final Long2IntOpenHashMap configurations = new Long2IntOpenHashMap();
    private final ListTag unknownPorts = new ListTag();
    private final Long2ObjectOpenHashMap<Face[]> faces = new Long2ObjectOpenHashMap<>();

    public static PipeSavedData get(final ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(PipeSavedData::load, PipeSavedData::new, "pipeme");
    }
    public int placement(final long pos) {
        return this.placements.getOrDefault(pos, DEFAULT_PLACEMENT);
    }
    public int resources(final long pos) {
        return this.placement(pos) & 255;
    }
    public boolean conduitsAllowed(final long pos) {
        return (this.placement(pos) & OTHER_MODS) != 0;
    }
    public boolean strictResources(final long pos) {
        return (this.placement(pos) & OTHER_CONFIGURED) == 0;
    }
    public void placement(final long pos, final int settings) {
        this.placements.put(pos, settings & DEFAULT_PLACEMENT);
        final Face[] faces = this.faces.get(pos);
        if (faces != null)
            for (final Face face : faces)
                if (face != null) {
                    face.resources = settings & 255;
                    face.insertionResources = settings & 255;
                }
        this.setDirty();
    }
    public boolean expandResources(final long pos, final int resources) {
        if (!this.placements.containsKey(pos)) return false;
        final int previous = this.placement(pos), expanded = previous | (resources & 255);
        if (expanded == previous) return false;
        this.placements.put(pos, expanded);
        this.setDirty();
        return true;
    }
    public int configuration(final long pos) {
        return this.configurations.get(pos);
    }
    public void configure(final long pos, final int configuration) {
        if (configuration == 0)
            this.configurations.remove(pos);
        else
            this.configurations.put(pos, configuration & 4095);
        this.setDirty();
    }
    public void removePipe(final long pos) {
        this.configurations.remove(pos);
        this.placements.remove(pos);
        final Face[] values = this.faces.get(pos);
        boolean recovery = false;
        if (values != null) {
            for (int face = 0; face < 6; face++) {
                if (values[face] != null && hasRecovery(values[face]))
                    recovery = true;
                else
                    values[face] = null;
            }
            if (!recovery) this.faces.remove(pos);
        }
        this.setDirty();
    }

    private static boolean hasRecovery(final Face face) {
        if (face.recovery != null || face.bridge != null || face.bridgeOutput != null || face.bridgeInputLive != null
                || face.bridgeOutputLive != null)
            return true;
        if (face.channels != null)
            for (final Face channel : face.channels)
                if (channel != null
                        && (channel.recovery != null || channel.bridge != null || channel.bridgeOutput != null
                                || channel.bridgeInputLive != null || channel.bridgeOutputLive != null))
                    return true;
        return false;
    }

    public Face face(final long pos, final int direction, final boolean create) {
        Face[] values = this.faces.get(pos);
        if (values == null) {
            if (!create) return null;
            values = new Face[6];
            this.faces.put(pos, values);
        }
        if (values[direction] == null && create) {
            values[direction] = new Face();
            values[direction].resources = this.resources(pos);
            values[direction].insertionResources = this.resources(pos);
        }
        return values[direction];
    }

    public Face channel(final long pos, final int direction, final ResourceKind type, final boolean create) {
        final Face face = this.face(pos, direction, create);
        if (face == null || type == codec().sharedKind()) return face;
        final int index = type.ordinal();
        if (face.channels == null) {
            if (!create) return null;
            face.channels = new Face[codec().kinds().length];
        }
        if (face.channels[index] == null && create) face.channels[index] = new Face();
        return face.channels[index];
    }

    public String recoverySummary() {
        final StringBuilder result = new StringBuilder();
        int count = 0;
        for (final var entry : this.faces.long2ObjectEntrySet())
            for (int direction = 0; direction < 6; direction++) {
                final Face base = entry.getValue()[direction];
                if (base == null) continue;
                for (int channel = 0; channel < codec().kinds().length; channel++) {
                    final Face face = channel == 0 ? base : base.channels == null ? null : base.channels[channel];
                    if (face == null
                            || face.recovery == null && face.bridge == null && face.bridgeOutput == null
                                    && face.bridgeInputLive == null && face.bridgeOutputLive == null)
                        continue;
                    if (count++ < 16)
                        result.append(" [")
                                .append(PackedPosition.x(entry.getLongKey()))
                                .append(',')
                                .append(PackedPosition.y(entry.getLongKey()))
                                .append(',')
                                .append(PackedPosition.z(entry.getLongKey()))
                                .append(" face=")
                                .append(direction)
                                .append(" type=")
                                .append(face.type)
                                .append(']');
                }
            }
        return "Saved recovery buffers=" + count + result;
    }

    @Override
    public CompoundTag save(final CompoundTag tag) {
        tag.putInt("version", 9);
        final long[] placementPositions = new long[this.placements.size()];
        final int[] placementSettings = new int[placementPositions.length];
        int placement = 0;
        for (final var entry : this.placements.long2IntEntrySet()) {
            placementPositions[placement] = entry.getLongKey();
            placementSettings[placement++] = entry.getIntValue();
        }
        tag.putLongArray("placementPositions", placementPositions);
        tag.putIntArray("placementSettings", placementSettings);
        final ListTag configurations = new ListTag();
        for (final var entry : this.configurations.long2IntEntrySet()) {
            final CompoundTag value = new CompoundTag();
            value.putLong("position", entry.getLongKey());
            value.putInt("faces", entry.getIntValue());
            configurations.add(value);
        }
        tag.put("configurations", configurations);
        final ListTag faces = new ListTag();
        for (final var entry : this.faces.long2ObjectEntrySet())
            for (int direction = 0; direction < 6; direction++) {
                final Face base = entry.getValue()[direction];
                if (base == null) continue;
                for (int channel = 0; channel < codec().kinds().length; channel++) {
                    final Face face = channel == 0 ? base : base.channels == null ? null : base.channels[channel];
                    if (face == null) continue;
                    final CompoundTag value = new CompoundTag();
                    value.putLong("position", entry.getLongKey());
                    value.putByte("direction", (byte) direction);
                    value.putByte("channel", (byte) channel);
                    value.putByte("resources", (byte) face.resources);
                    value.putByte("insertionResources", (byte) face.insertionResources);
                    value.putByte("linkMode", (byte) face.linkMode);
                    value.putShort("linkExtractionChannels", (short) face.linkExtractionChannels);
                    value.putShort("linkInsertionChannels", (short) face.linkInsertionChannels);
                    value.putBoolean("linkConfigured", face.linkConfigured);
                    if (channel == 0 && face.routing != null) value.put("routing", face.routing.save());
                    value.putLong("insertionWindow", face.insertionWindow);
                    value.putLong("insertionSpent", face.insertionSpent);
                    value.putInt("heldChannels", face.heldChannels);
                    value.putLong("conduitWindow", face.conduitWindow);
                    value.putLong("conduitSpent", face.conduitSpent);
                    value.put("filter", face.filter.save());
                    value.put("insertionFilter", face.insertionFilter.save());
                    value.putLong("window", face.window);
                    value.putLong("remaining", face.remaining);
                    value.putLong("allowance", face.allowance);
                    value.putLong("spent", face.spent);
                    value.putByte("tier", (byte) face.tier);
                    if (!face.upgrade.isEmpty()) value.put("upgrade", face.upgrade.save(new CompoundTag()));
                    value.putByte("transferMode", (byte) face.mode.ordinal());
                    value.putInt("sourceCursor", face.sourceCursor);
                    value.putInt("destinationCursor", face.destinationCursor);
                    if (face.type != null) value.putString("type", face.type.toString());
                    if (face.recovery != null) value.put("recovery", face.recovery.copy());
                    if (face.bridgeInputLive != null)
                        value.put("bridge", codec().adapter(face.bridgeInputLive.type()).save(face.bridgeInputLive));
                    else if (face.bridge != null)
                        value.put("bridge", face.bridge.copy());
                    if (face.bridgeOutputLive != null)
                        value.put("bridgeOutput",
                                codec().adapter(face.bridgeOutputLive.type()).save(face.bridgeOutputLive));
                    else if (face.bridgeOutput != null)
                        value.put("bridgeOutput", face.bridgeOutput.copy());
                    value.putInt("bridgeChannels", face.bridgeChannels);
                    faces.add(value);
                }
            }
        for (final Tag unknown : this.unknownPorts)
            faces.add(unknown.copy());
        tag.put("ports", faces);
        return tag;
    }

    public static PipeSavedData load(final CompoundTag tag) {
        final PipeSavedData data = new PipeSavedData();
        for (final Tag raw : tag.getList("pipeSettings", Tag.TAG_COMPOUND)) {
            final CompoundTag value = (CompoundTag) raw;
            data.placements.put(value.getLong("position"),
                    me.lilyorb.pipeme.core.item.WrenchState.migrate(value.getInt("settings")));
        }
        final long[] positions = tag.getLongArray("placementPositions");
        final int[] settings;
        if (tag.getInt("version") >= 7)
            settings = tag.getIntArray("placementSettings");
        else {
            final byte[] old = tag.getByteArray("placementSettings");
            settings = new int[old.length];
            for (int i = 0; i < old.length; i++)
                settings[i] = me.lilyorb.pipeme.core.item.WrenchState.migrate(old[i] & 255);
        }
        for (int index = 0; index < positions.length; index++)
            data.placements.put(positions[index], index < settings.length ? settings[index] & DEFAULT_PLACEMENT : 0);
        for (final Tag raw : tag.getList("configurations", Tag.TAG_COMPOUND)) {
            final CompoundTag value = (CompoundTag) raw;
            int state = value.getInt("faces") & 4095;
            for (int face = 0; face < 6; face++)
                if (tag.getInt("version") < 3 && ((state >>> (face * 2)) & 3) == 3) state &= ~(3 << (face * 2));
            if (state != 0) data.configurations.put(value.getLong("position"), state);
        }
        for (final Tag raw : tag.getList("ports", Tag.TAG_COMPOUND)) {
            final CompoundTag value = (CompoundTag) raw;
            final int direction = value.getByte("direction");
            if (direction < 0 || direction >= 6) continue;
            final int channel = value.getByte("channel");
            if (channel < 0 || channel >= codec().kinds().length) {
                data.unknownPorts.add(value.copy());
                continue;
            }
            final Face face = data.channel(value.getLong("position"), direction, codec().kinds()[channel], true);
            face.conduitWindow = value.contains("conduitWindow") ? value.getLong("conduitWindow") : Long.MIN_VALUE;
            face.conduitSpent = Math.max(0, value.getLong("conduitSpent"));
            face.bridgeChannels = value.contains("bridgeChannels") ? value.getInt("bridgeChannels") & 65535 : 65535;
            if (value.contains("bridgeOutput", Tag.TAG_COMPOUND))
                face.bridgeOutput = value.getCompound("bridgeOutput").copy();
            if (value.contains("bridge", Tag.TAG_COMPOUND)) face.bridge = value.getCompound("bridge").copy();
            face.resources = value.contains("resources") ? value.getByte("resources") & 255 : 15;
            face.insertionResources =
                    value.contains("insertionResources") ? value.getByte("insertionResources") & 255 : face.resources;
            face.linkMode = value.contains("linkMode") ? value.getByte("linkMode") & 3 : PipeState.BOTH;
            face.linkExtractionChannels =
                    value.contains("linkExtractionChannels") ? value.getShort("linkExtractionChannels") & 65535 : 65535;
            face.linkInsertionChannels =
                    value.contains("linkInsertionChannels") ? value.getShort("linkInsertionChannels") & 65535 : 65535;
            face.linkConfigured = value.getBoolean("linkConfigured");
            face.filter = ResourceFilter.load(value.getCompound("filter"));
            face.insertionFilter = value.contains("insertionFilter", Tag.TAG_COMPOUND)
                    ? ResourceFilter.load(value.getCompound("insertionFilter"))
                    : ResourceFilter.load(face.filter.save());
            if (channel == 0 && value.contains("routing", Tag.TAG_COMPOUND))
                face.routing = me.lilyorb.pipeme.core.routing.RoutingChannels.load(value.getCompound("routing"));
            face.insertionWindow =
                    value.contains("insertionWindow") ? value.getLong("insertionWindow") : Long.MIN_VALUE;
            face.insertionSpent = Math.max(0, value.getLong("insertionSpent"));
            face.heldChannels = value.contains("heldChannels") ? value.getInt("heldChannels") & 65535 : 1;
            face.window = value.getLong("window");
            face.remaining = Math.max(0, value.getLong("remaining"));
            face.allowance = Math.max(0, value.getLong("allowance"));
            face.spent = value.contains("spent") ? Math.max(0, value.getLong("spent"))
                                                 : Math.max(0, face.allowance - face.remaining);
            if (tag.getInt("version") < 3
                    && (data.configuration(value.getLong("position")) >>> (direction * 2) & 3) == PipeState.AUTO) {
                face.insertionWindow = face.window;
                face.insertionSpent = face.spent;
            }
            face.tier = codec().tier(value.getByte("tier"));
            if (value.contains("upgrade", Tag.TAG_COMPOUND)) {
                final net.minecraft.world.item.ItemStack stack =
                        net.minecraft.world.item.ItemStack.of(value.getCompound("upgrade"));
                if (codec().upgradeTier(stack) == face.tier) face.upgrade = stack.copyWithCount(1);
            }
            face.mode = me.lilyorb.pipeme.core.transport.TransferMode.fromId(value.getByte("transferMode"));
            face.sourceCursor = value.getInt("sourceCursor");
            face.destinationCursor = value.getInt("destinationCursor");
            face.type = java.util.Arrays.stream(codec().kinds())
                                .filter(kind -> kind.toString().equals(value.getString("type")))
                                .findFirst()
                                .orElse(null);
            if (value.contains("recovery", Tag.TAG_COMPOUND)) face.recovery = value.getCompound("recovery").copy();
        }
        return data;
    }
}
