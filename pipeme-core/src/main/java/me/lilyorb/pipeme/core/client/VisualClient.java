package me.lilyorb.pipeme.core.client;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import me.lilyorb.pipeme.core.PipeCore;
import me.lilyorb.pipeme.core.routing.VisualCache;
import me.lilyorb.pipeme.core.routing.VisualSync;
import net.minecraft.client.Minecraft;
import net.minecraft.core.SectionPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = PipeCore.MODID, value = Dist.CLIENT)
public final class VisualClient {
    public static final VisualCache CACHE = new VisualCache();
    private static final LongOpenHashSet DIRTY = new LongOpenHashSet();
    private static final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap PENDING =
            new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
    private static long ticks;
    public static long rebuilds;
    private VisualClient() {
    }
    public static void receive(final VisualSync.Packet packet, final net.minecraft.network.Connection connection) {
        if (Minecraft.getInstance().getConnection() == null
                || Minecraft.getInstance().getConnection().getConnection() != connection)
            return;
        final var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        if (!level.hasChunk(SectionPos.x(packet.section()), SectionPos.z(packet.section()))) {
            if (!PENDING.containsKey(packet.section()) && PENDING.size() >= 2048) return;
            PENDING.put(packet.section(), ticks + 200);
            CACHE.apply(packet);
        } else if (CACHE.apply(packet))
            DIRTY.add(packet.section());
    }
    @SubscribeEvent
    public static void tick(final TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        final var minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            CACHE.clear();
            DIRTY.clear();
            PENDING.clear();
            return;
        }
        ticks++;
        final var pending = PENDING.long2LongEntrySet().iterator();
        while (pending.hasNext()) {
            final var entry = pending.next();
            final long section = entry.getLongKey();
            if (minecraft.level.hasChunk(SectionPos.x(section), SectionPos.z(section))) {
                DIRTY.add(section);
                pending.remove();
            } else if (ticks >= entry.getLongValue()) {
                CACHE.removeSection(section);
                pending.remove();
            }
        }
        final var iterator = DIRTY.iterator();
        while (iterator.hasNext()) {
            final long section = iterator.nextLong();
            minecraft.levelRenderer.setSectionDirty(
                    SectionPos.x(section), SectionPos.y(section), SectionPos.z(section));
            rebuilds++;
        }
        DIRTY.clear();
    }
    @SubscribeEvent
    public static void chunkUnloaded(final ChunkEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            final int x = event.getChunk().getPos().x, z = event.getChunk().getPos().z;
            CACHE.unload(x, z);
            PENDING.keySet().removeIf(key -> SectionPos.x(key) == x && SectionPos.z(key) == z);
        }
    }
    @SubscribeEvent
    public static void levelUnloaded(final LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            CACHE.clear();
            DIRTY.clear();
            PENDING.clear();
            PipeModel.clearAll();
        }
    }
}
