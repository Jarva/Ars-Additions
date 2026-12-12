package com.github.jarva.arsadditions.server.storage;

import com.github.jarva.arsadditions.ArsAdditions;
import com.github.jarva.arsadditions.common.ritual.RitualChunkLoading;
import com.github.jarva.arsadditions.setup.config.ServerConfig;
import com.hollingsworth.arsnouveau.common.block.tile.BrazierRelayTile;
import com.hollingsworth.arsnouveau.common.block.tile.RitualBrazierTile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.common.world.chunk.TicketHelper;
import org.jetbrains.annotations.NotNull;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class ChunkLoadingData extends SavedData {
    private static final String VERSION_KEY = "version";
    private static final int CURRENT_VERSION = 3;
    private static final String RITUALS_KEY = "rituals";
    public static final int MAX_RADIUS = 4;
    private static final int MAX_TICKET_CHUNKS = 81;

    public static final TicketController TICKET_CONTROLLER = new TicketController(
            ArsAdditions.prefix("chunk_loading"), ChunkLoadingData::validateTickets
    );

    private record Footprint(ChunkPos center, int radius, Set<ChunkPos> chunks) {}

    private final Map<BlockPos, UUID> rituals = new HashMap<>();
    private final Map<BlockPos, Footprint> activeFootprints = new HashMap<>();
    private final Map<UUID, Set<ChunkPos>> legacyChunks = new HashMap<>();
    private int version = CURRENT_VERSION;

    public Set<UUID> getOwners() {
        Set<UUID> owners = new HashSet<>();
        activeFootprints.keySet().forEach(brazier -> owners.add(rituals.get(brazier)));
        return owners;
    }

    private Set<ChunkPos> get(UUID owner) {
        Set<ChunkPos> chunks = new HashSet<>();
        activeFootprints.forEach((brazier, footprint) -> {
            if (owner.equals(rituals.get(brazier))) chunks.addAll(footprint.chunks());
        });
        return chunks;
    }

    @Override
    public @NotNull CompoundTag save(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider provider) {
        tag.putInt(VERSION_KEY, version);
        ListTag entries = new ListTag();
        rituals.forEach((brazier, owner) -> {
            CompoundTag entry = new CompoundTag();
            entry.putLong("brazier", brazier.asLong());
            entry.putUUID("owner", owner);
            entries.add(entry);
        });
        tag.put(RITUALS_KEY, entries);
        return tag;
    }

    public static ChunkLoadingData load(CompoundTag tag, HolderLookup.@NotNull Provider provider) {
        ChunkLoadingData data = new ChunkLoadingData();
        data.version = tag.getInt(VERSION_KEY);
        for (Tag entry : tag.getList(RITUALS_KEY, Tag.TAG_COMPOUND)) {
            if (entry instanceof CompoundTag ritual && ritual.hasUUID("owner") && ritual.contains("brazier", Tag.TAG_LONG)) {
                data.rituals.put(BlockPos.of(ritual.getLong("brazier")), ritual.getUUID("owner"));
            }
        }
        if (data.version < 2) {
            for (String key : tag.getAllKeys()) {
                if (!tag.contains(key, Tag.TAG_LIST) || key.equals(RITUALS_KEY)) continue;
                UUID owner;
                try {
                    owner = UUID.fromString(key);
                } catch (IllegalArgumentException ignored) {
                    continue;
                }
                Set<ChunkPos> chunks = new HashSet<>();
                for (Tag entry : tag.getList(key, Tag.TAG_LONG)) {
                    if (entry instanceof LongTag chunk) chunks.add(new ChunkPos(chunk.getAsLong()));
                }
                data.legacyChunks.put(owner, chunks);
            }
        }
        return data;
    }

    public static ChunkLoadingData getData(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(ChunkLoadingData::new, ChunkLoadingData::load), "chunkloading_data");
    }

    public static Map<ResourceKey<Level>, Set<ChunkPos>> getChunks(MinecraftServer server, UUID uuid) {
        Map<ResourceKey<Level>, Set<ChunkPos>> chunks = new HashMap<>();
        for (ServerLevel level : server.getAllLevels()) {
            chunks.put(level.dimension(), getData(level).get(uuid));
        }
        return chunks;
    }

    public static long countRituals(MinecraftServer server, UUID owner) {
        long count = 0;
        for (ServerLevel level : server.getAllLevels()) {
            count += getData(level).rituals.values().stream().filter(owner::equals).count();
        }
        return count;
    }

    public static void registerRitual(ServerLevel level, BlockPos brazier, UUID owner) {
        ChunkLoadingData data = getData(level);
        if (!owner.equals(data.rituals.get(brazier))) {
            data.clearFootprint(level, brazier);
            data.rituals.put(brazier.immutable(), owner);
            data.setDirty();
        }
    }

    public static boolean canLoadTickets(ServerLevel level, UUID owner) {
        return !ServerConfig.SERVER.chunkloading_require_online.get() || level.getServer().getPlayerList().getPlayer(owner) != null;
    }

    public static boolean isWithinFootprint(ChunkPos center, ChunkPos chunk, int radius) {
        return Math.abs(center.x - chunk.x) <= radius && Math.abs(center.z - chunk.z) <= radius;
    }

    public static boolean isBrazierTicking(ServerLevel level, BlockPos brazier) {
        if (!level.getWorldBorder().isWithinBounds(brazier)) return false;
        ChunkPos pos = new ChunkPos(brazier);
        var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
        return chunk != null && chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING)
                && level.areEntitiesLoaded(pos.toLong());
    }

    public static boolean hasActiveFootprint(ServerLevel level, BlockPos brazier) {
        return getData(level).activeFootprints.containsKey(brazier);
    }

    public static void updateFootprint(ServerLevel level, BlockPos brazier, UUID owner, ChunkPos center, int radius) {
        ChunkLoadingData data = getData(level);
        long side = 2L * radius + 1;
        if (!canLoadTickets(level, owner) || radius < 0 || radius > MAX_RADIUS || side * side > MAX_TICKET_CHUNKS) {
            data.clearFootprint(level, brazier);
            return;
        }
        Footprint previous = data.activeFootprints.get(brazier);
        if (previous != null && previous.center().equals(center) && previous.radius() == radius) return;

        Set<ChunkPos> chunks = new HashSet<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                chunks.add(new ChunkPos(center.x + dx, center.z + dz));
            }
        }
        Set<ChunkPos> oldChunks = previous == null ? Set.of() : previous.chunks();
        data.activeFootprints.put(brazier.immutable(), new Footprint(center, radius, chunks));
        for (ChunkPos chunk : chunks) {
            if (!oldChunks.contains(chunk)) applyTicket(level, brazier, owner, chunk, true);
        }
        for (ChunkPos chunk : oldChunks) {
            if (!chunks.contains(chunk)) applyTicket(level, brazier, owner, chunk, false);
        }
    }

    public static void pauseInactiveBraziers(ServerLevel level) {
        ChunkLoadingData data = getData(level);
        var entries = data.activeFootprints.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            BlockPos brazier = entry.getKey();
            Footprint footprint = entry.getValue();
            if (!footprint.chunks().contains(new ChunkPos(brazier)) && !isBrazierTicking(level, brazier)) {
                entries.remove();
                data.removeTickets(level, brazier, footprint);
            }
        }
    }

    public static void releaseTickets(ServerLevel level, BlockPos brazier) {
        getData(level).clearFootprint(level, brazier);
    }

    public static void removeRitual(ServerLevel level, BlockPos brazier) {
        ChunkLoadingData data = getData(level);
        data.clearFootprint(level, brazier);
        if (data.rituals.remove(brazier) != null) data.setDirty();
    }

    private void clearFootprint(ServerLevel level, BlockPos brazier) {
        Footprint footprint = activeFootprints.remove(brazier);
        if (footprint != null) removeTickets(level, brazier, footprint);
    }

    private void removeTickets(ServerLevel level, BlockPos brazier, Footprint footprint) {
        UUID owner = rituals.get(brazier);
        for (ChunkPos chunk : footprint.chunks()) applyTicket(level, brazier, owner, chunk, false);
    }

    public static void loadChunks(MinecraftServer server, UUID owner, boolean shouldLoad) {
        for (ServerLevel level : server.getAllLevels()) {
            ChunkLoadingData data = getData(level);
            List<BlockPos> positions = data.rituals.entrySet().stream()
                    .filter(entry -> entry.getValue().equals(owner)).map(Map.Entry::getKey).toList();
            for (BlockPos brazier : positions) {
                if (shouldLoad) {
                    if (!data.activeFootprints.containsKey(brazier)) data.restoreRitual(level, brazier);
                } else {
                    data.clearFootprint(level, brazier);
                }
            }
        }
    }

    private void restoreRitual(ServerLevel level, BlockPos pos) {
        if (level.getChunkAt(pos).getBlockEntity(pos) instanceof RitualBrazierTile brazier
                && brazier.ritual instanceof RitualChunkLoading ritual && ritual.isRunning()
                && ritual.getActivatedPlayer() != null) {
            registerRitual(level, pos, ritual.getActivatedPlayer());
            ritual.restoreTickets(brazier);
        } else {
            removeRitual(level, pos);
        }
    }

    private static void applyTicket(ServerLevel level, BlockPos brazier, UUID owner, ChunkPos chunk, boolean shouldLoad) {
        if (TICKET_CONTROLLER.forceChunk(level, brazier, chunk.x, chunk.z, shouldLoad, true)
                && ServerConfig.SERVER.chunkloading_log_loading.get()) {
            ArsAdditions.LOGGER.info("[Chunk Loader] {} {} for {} (brazier at {})",
                    shouldLoad ? "Forceloading" : "Unloading", chunk, owner, brazier);
        }
    }

    public static void initializeLevel(ServerLevel level) {
        ChunkLoadingData data = getData(level);
        if (data.version < 2) data.migrateLegacyTickets(level);
        if (data.version < CURRENT_VERSION) {
            data.version = CURRENT_VERSION;
            data.setDirty();
        }
        if (!ServerConfig.SERVER.chunkloading_require_online.get()) {
            for (BlockPos pos : List.copyOf(data.rituals.keySet())) data.restoreRitual(level, pos);
        }
    }

    private void migrateLegacyTickets(ServerLevel level) {
        ArsAdditions.LOGGER.info("[Chunk Loader] Migrating legacy forced chunks for dimension {}", level.dimension().location());
        Set<ChunkPos> oldChunks = new HashSet<>();
        legacyChunks.values().forEach(oldChunks::addAll);
        Set<BlockPos> candidates = new HashSet<>();
        for (ChunkPos chunk : oldChunks) {
            var levelChunk = level.getChunk(chunk.x, chunk.z);
            for (BlockPos pos : levelChunk.getBlockEntitiesPos()) {
                if (levelChunk.getBlockEntity(pos) instanceof BrazierRelayTile relay && relay.brazierPos != null) {
                    candidates.add(relay.brazierPos);
                } else if (levelChunk.getBlockEntity(pos) instanceof RitualBrazierTile) {
                    candidates.add(pos);
                }
            }
        }
        for (BlockPos pos : candidates) {
            if (level.getChunkAt(pos).getBlockEntity(pos) instanceof RitualBrazierTile brazier
                    && brazier.ritual instanceof RitualChunkLoading ritual && ritual.isRunning()) {
                UUID owner = ritual.getActivatedPlayer();
                Set<ChunkPos> ownerChunks = legacyChunks.get(owner);
                if (ownerChunks != null && (ownerChunks.contains(new ChunkPos(pos))
                        || (brazier.relayPos != null && ownerChunks.contains(new ChunkPos(brazier.relayPos))))) {
                    registerRitual(level, pos, owner);
                }
            }
        }

        if (version == 0) {
            List<ChunkPos> preserved = oldChunks.stream().filter(chunk -> level.getForcedChunks().contains(chunk.toLong()))
                    .sorted(Comparator.comparingInt((ChunkPos chunk) -> chunk.x).thenComparingInt(chunk -> chunk.z)).toList();
            if (!preserved.isEmpty()) {
                ArsAdditions.LOGGER.warn("[Chunk Loader] Preserved {} ambiguous vanilla force-load flags in {}. "
                                + "Review them before using /forceload remove. Chunk coordinates: {}",
                        preserved.size(), level.dimension().location(), preserved);
            }
        }
        legacyChunks.clear();
    }

    private static void validateTickets(ServerLevel level, TicketHelper ticketHelper) {
        ticketHelper.getEntityTickets().keySet().forEach(ticketHelper::removeAllTickets);
        ticketHelper.getBlockTickets().keySet().forEach(ticketHelper::removeAllTickets);
    }
}
