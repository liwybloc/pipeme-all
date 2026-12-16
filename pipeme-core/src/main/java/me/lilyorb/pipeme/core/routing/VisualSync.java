package me.lilyorb.pipeme.core.routing;

import it.unimi.dsi.fastutil.longs.*;
import it.unimi.dsi.fastutil.shorts.*;
import java.util.*;
import me.lilyorb.pipeme.core.PipeCore;
import me.lilyorb.pipeme.core.client.VisualClient;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

@Mod.EventBusSubscriber(modid = PipeCore.MODID)
public final class VisualSync {
    private static SimpleChannel channel;
    private static java.util.function.Consumer<ServerLevel> watching = level -> {
    };
    public record Packet(ResourceLocation dimension, long section, long revision, boolean replace, short[] positions,
            int[][] states) {
        public int estimatedBytes() {
            int bytes = 40;
            for (final int[] state : this.states)
                bytes += 4 + state.length * 4;
            return bytes;
        }
    }
    private static final class Section {
        private final Short2ObjectOpenHashMap<int[]> states = new Short2ObjectOpenHashMap<>();
        private final ShortLinkedOpenHashSet dirty = new ShortLinkedOpenHashSet();
        private long revision;
    }
    private static final class Watch {
        private final ServerPlayer player;
        private final ServerLevel level;
        private final ChunkPos chunk;
        private int y, cursor;
        private short[] positions;
        private long revision;
        private Watch(final ServerPlayer player, final ServerLevel level, final ChunkPos chunk) {
            this.player = player;
            this.level = level;
            this.chunk = chunk;
            this.y = level.getMinSection();
        }
    }
    private static final class Store {
        private final ServerLevel level;
        private final Long2ObjectOpenHashMap<Section> sections = new Long2ObjectOpenHashMap<>();
        private final LongLinkedOpenHashSet dirty = new LongLinkedOpenHashSet();
        private final List<Watch> watches = new ArrayList<>();
        private long revision;
        private long publication;
        private final VisualStatePool pool = new VisualStatePool();
        private Store(final ServerLevel level) {
            this.level = level;
        }
    }
    private static final Map<ServerLevel, Store> STORES = new IdentityHashMap<>();
    public static long packets, packetBytes, changedPositions;
    private VisualSync() {
    }
    public static void register(
            final ResourceLocation name, final java.util.function.Consumer<ServerLevel> onWatching) {
        if (channel != null) throw new IllegalStateException("Visual transport already registered");
        channel = NetworkRegistry.newSimpleChannel(name, () -> "2", "2" ::equals, "2" ::equals);
        watching = java.util.Objects.requireNonNull(onWatching);
        channel.messageBuilder(Packet.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(VisualSync::write)
                .decoder(VisualSync::read)
                .consumerMainThread((packet, context) -> {
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                            ()
                                    -> ()
                                            -> me.lilyorb.pipeme.core.client.VisualClient.receive(
                                                    packet, context.get().getNetworkManager()));
                    context.get().setPacketHandled(true);
                })
                .add();
    }
    public static void write(final Packet packet, final FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(packet.dimension);
        buffer.writeLong(packet.section);
        buffer.writeLong(packet.revision);
        buffer.writeBoolean(packet.replace);
        buffer.writeVarInt(packet.positions.length);
        final IdentityHashMap<int[], Integer> palette = new IdentityHashMap<>();
        for (final int[] state : packet.states)
            if (!palette.containsKey(state)) palette.put(state, palette.size());
        final int[][] values = new int[palette.size()][];
        for (final var entry : palette.entrySet())
            values[entry.getValue()] = entry.getKey();
        buffer.writeVarInt(values.length);
        for (final int[] state : values) {
            buffer.writeVarInt(state.length);
            for (final int arrow : state)
                buffer.writeInt(arrow);
        }
        for (int i = 0; i < packet.positions.length; i++) {
            buffer.writeShort(packet.positions[i]);
            buffer.writeVarInt(palette.get(packet.states[i]));
        }
    }
    public static Packet read(final FriendlyByteBuf buffer) {
        final ResourceLocation dimension = buffer.readResourceLocation();
        final long section = buffer.readLong(), revision = buffer.readLong();
        final boolean replace = buffer.readBoolean();
        final int count = buffer.readVarInt(), colors = buffer.readVarInt();
        if (count < 0 || count > 256 || colors < 0 || colors > count || revision < 0)
            throw new IllegalArgumentException("Invalid visual packet");
        final int[][] palette = new int[colors][];
        int total = 0;
        for (int i = 0; i < colors; i++) {
            final int size = buffer.readVarInt();
            if (size < 0 || size > 1024 || (total += size) > 16000)
                throw new IllegalArgumentException("Invalid visual state length");
            palette[i] = new int[size];
            for (int j = 0; j < size; j++) {
                palette[i][j] = buffer.readInt();
                if (!VisualArrow.valid(palette[i][j])) throw new IllegalArgumentException("Invalid arrow state");
            }
        }
        final short[] positions = new short[count];
        final int[][] states = new int[count][];
        for (int i = 0; i < count; i++) {
            positions[i] = buffer.readShort();
            if ((positions[i] & 65535) >= 4096) throw new IllegalArgumentException("Invalid local position");
            final int index = buffer.readVarInt();
            if (index < 0 || index >= palette.length) throw new IllegalArgumentException("Invalid state palette index");
            states[i] = palette[index];
        }
        return new Packet(dimension, section, revision, replace, positions, states);
    }
    public static short local(final long position) {
        return (short) (((BlockPos.getX(position) & 15) << 8) | ((BlockPos.getZ(position) & 15) << 4)
                | (BlockPos.getY(position) & 15));
    }
    public static void put(final ServerLevel level, final long position, final int[] arrows) {
        put(level, position, arrows, arrows.length);
    }
    public static void put(final ServerLevel level, final long position, final int[] arrows, final int count) {
        final Store store = STORES.computeIfAbsent(level, Store::new);
        final long key = SectionPos.asLong(
                BlockPos.getX(position) >> 4, BlockPos.getY(position) >> 4, BlockPos.getZ(position) >> 4);
        Section section = store.sections.get(key);
        final short local = local(position);
        if (section == null) {
            if (count == 0) return;
            section = new Section();
            store.sections.put(key, section);
        }
        final int[] old = section.states.get(local);
        if (Arrays.equals(
                    old == null ? VisualRouteSolver.EMPTY : old, 0, old == null ? 0 : old.length, arrows, 0, count))
            return;
        final boolean changed = !VisualArrow.sameGeometry(
                old == null ? VisualRouteSolver.EMPTY : old, old == null ? 0 : old.length, arrows, count);
        if (count == 0)
            section.states.remove(local);
        else
            section.states.put(local, store.pool.intern(arrows, count));
        if (!changed) return;
        section.revision = ++store.revision;
        section.dirty.add(local);
        store.dirty.add(key);
        changedPositions++;
    }
    public static void heads(final ServerLevel level, final long position, final int[] heads, final int count) {
        final Store store = STORES.get(level);
        final long key = SectionPos.asLong(
                BlockPos.getX(position) >> 4, BlockPos.getY(position) >> 4, BlockPos.getZ(position) >> 4);
        final Section section = store == null ? null : store.sections.get(key);
        final int[] previous = section == null ? null : section.states.get(local(position));
        if (previous == null) {
            if (count != 0) put(level, position, heads, count);
            return;
        }
        int routes = 0;
        for (final int arrow : previous)
            if (!VisualArrow.head(arrow)) routes++;
        boolean same = previous.length - routes == count;
        if (same)
            for (int i = 0; i < count; i++)
                if (previous[routes + i] != heads[i]) {
                    same = false;
                    break;
                }
        if (same) return;
        final int[] combined = new int[routes + count];
        int index = 0;
        for (final int arrow : previous)
            if (!VisualArrow.head(arrow)) combined[index++] = arrow;
        System.arraycopy(heads, 0, combined, index, count);
        put(level, position, combined);
    }
    public static int[] state(final ServerLevel level, final BlockPos position) {
        final Store store = STORES.get(level);
        if (store == null) return VisualRouteSolver.EMPTY;
        final Section section = store.sections.get(SectionPos.asLong(position));
        if (section == null) return VisualRouteSolver.EMPTY;
        final int[] result = section.states.get(local(position.asLong()));
        return result == null ? VisualRouteSolver.EMPTY : result.clone();
    }
    public static void remove(final ServerLevel level, final BlockPos position) {
        put(level, position.asLong(), VisualRouteSolver.EMPTY);
    }
    public static void unload(final ServerLevel level) {
        STORES.remove(level);
    }
    public static void unload(final ServerLevel level, final ChunkPos chunk) {
        final Store store = STORES.get(level);
        if (store == null) return;
        for (int y = level.getMinSection(); y < level.getMaxSection(); y++) {
            final long section = SectionPos.asLong(chunk.x, y, chunk.z);
            store.sections.remove(section);
            store.dirty.remove(section);
        }
    }
    public static void stop(final MinecraftServer server) {
        STORES.keySet().removeIf(level -> level.getServer() == server);
    }
    @SubscribeEvent
    public static void watch(final ChunkWatchEvent.Watch event) {
        if (channel == null) return;
        watching.accept(event.getLevel());
        final Store store = STORES.computeIfAbsent(event.getLevel(), Store::new);
        store.watches.removeIf(watch -> watch.player == event.getPlayer() && watch.chunk.equals(event.getPos()));
        store.watches.add(new Watch(event.getPlayer(), event.getLevel(), event.getPos()));
    }
    @SubscribeEvent
    public static void unwatch(final ChunkWatchEvent.UnWatch event) {
        final Store store = STORES.get(event.getLevel());
        if (store != null)
            store.watches.removeIf(watch -> watch.player == event.getPlayer() && watch.chunk.equals(event.getPos()));
    }
    private static void send(final Packet packet, final ServerPlayer player) {
        channel.send(PacketDistributor.PLAYER.with(() -> player), packet);
        packets++;
        packetBytes += packet.estimatedBytes();
    }
    public static void tick(final MinecraftServer server, final long deadline) {
        for (final Store store : STORES.values()) {
            if (store.level.getServer() != server) continue;
            int quota = 32;
            final Iterator<Watch> watches = store.watches.iterator();
            while (watches.hasNext() && quota-- > 0 && System.nanoTime() < deadline) {
                final Watch watch = watches.next();
                if (watch.player.isRemoved() || watch.player.level() != store.level) {
                    watches.remove();
                    continue;
                }
                if (watch.y >= store.level.getMaxSection()) {
                    watches.remove();
                    continue;
                }
                while (watch.y < store.level.getMaxSection()
                        && !store.sections.containsKey(SectionPos.asLong(watch.chunk.x, watch.y, watch.chunk.z))) {
                    watch.y++;
                    watch.positions = null;
                }
                if (watch.y >= store.level.getMaxSection()) {
                    watches.remove();
                    continue;
                }
                final long key = SectionPos.asLong(watch.chunk.x, watch.y, watch.chunk.z);
                final Section section = store.sections.get(key);
                final boolean first = watch.positions == null;
                if (first) {
                    watch.positions = section == null ? new short[0] : section.states.keySet().toShortArray();
                    watch.cursor = 0;
                    watch.revision = section == null ? store.revision : section.revision;
                }
                final int start = watch.cursor;
                int bytes = 0;
                while (watch.cursor < watch.positions.length && watch.cursor - start < 256) {
                    final int[] state = section == null ? null : section.states.get(watch.positions[watch.cursor]);
                    final int size = 4 + (state == null ? 0 : state.length * 4);
                    if (bytes + size > 60000 && watch.cursor > start) break;
                    bytes += size;
                    watch.cursor++;
                }
                final short[] positions = Arrays.copyOfRange(watch.positions, start, watch.cursor);
                final int[][] states = new int[positions.length][];
                for (int i = 0; i < states.length; i++) {
                    final int[] state = section == null ? null : section.states.get(positions[i]);
                    states[i] = state == null ? VisualRouteSolver.EMPTY : state;
                }
                send(new Packet(store.level.dimension().location(), key, ++store.publication, first, positions, states),
                        watch.player);
                if (watch.cursor == watch.positions.length) {
                    if (section == null || watch.revision == section.revision) watch.y++;
                    watch.positions = null;
                }
            }
            while (!store.dirty.isEmpty() && quota-- > 0 && System.nanoTime() < deadline) {
                final long key = store.dirty.firstLong();
                final Section section = store.sections.get(key);
                if (section == null) {
                    store.dirty.removeFirstLong();
                    continue;
                }
                final ShortArrayList positions = new ShortArrayList();
                final List<int[]> states = new ArrayList<>();
                int bytes = 0;
                while (!section.dirty.isEmpty() && positions.size() < 256) {
                    final short local = section.dirty.firstShort();
                    final int[] state = section.states.get(local);
                    final int[] value = state == null ? VisualRouteSolver.EMPTY : state;
                    if (bytes + value.length * 4 + 4 > 60000 && !positions.isEmpty()) break;
                    section.dirty.removeFirstShort();
                    positions.add(local);
                    states.add(value);
                    bytes += value.length * 4 + 4;
                }
                final Packet packet = new Packet(store.level.dimension().location(), key, ++store.publication, false,
                        positions.toShortArray(), states.toArray(new int[0][]));
                final ChunkPos chunk = new ChunkPos(SectionPos.x(key), SectionPos.z(key));
                for (final ServerPlayer player : store.level.getChunkSource().chunkMap.getPlayers(chunk, false))
                    send(packet, player);
                if (section.dirty.isEmpty()) {
                    store.dirty.removeFirstLong();
                    if (section.states.isEmpty()) store.sections.remove(key);
                }
            }
        }
    }
}
