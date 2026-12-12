package com.github.jarva.arsadditions.common.ritual;

import com.github.jarva.arsadditions.ArsAdditions;
import com.github.jarva.arsadditions.setup.config.ServerConfig;
import com.github.jarva.arsadditions.server.storage.ChunkLoadingData;
import com.hollingsworth.arsnouveau.api.ritual.AbstractRitual;
import com.hollingsworth.arsnouveau.common.block.tile.BrazierRelayTile;
import com.hollingsworth.arsnouveau.common.block.tile.RitualBrazierTile;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class RitualChunkLoading extends AbstractRitual {
    private RitualBrazierTile brazier;
    private BlockPos lastCheckedRelay;
    private UUID activatedPlayer;
    private int ticksSinceStart;

    @Override
    public void tryTick(RitualBrazierTile tickingTile) {
        if (brazier == null) brazier = tile;
        super.tryTick(tickingTile);
    }

    @Override
    protected void tick() {
        RitualBrazierTile origin = getBrazier();
        if (origin == null || !(origin.getLevel() instanceof ServerLevel level)) return;

        if (activatedPlayer == null) {
            Player nearby = getNearestPlayer(origin.getBlockPos());
            if (nearby == null) return;
            activatedPlayer = nearby.getUUID();
            origin.setChanged();
        }

        refreshTickets(origin);

        if (consumesSource() && ServerConfig.SERVER.chunkloading_repeat_cost.get()) {
            if (++ticksSinceStart >= ServerConfig.SERVER.chunkloading_cost_interval.get()) {
                ticksSinceStart = 0;
                setNeedsSource(true);
            } else {
                level.getChunkAt(origin.getBlockPos()).setUnsaved(true);
            }
        }
    }

    public int getRadius() {
        long radius = ServerConfig.SERVER.chunkloading_initial_radius.get();
        if (ServerConfig.SERVER.chunkloading_radius_incremental.get()) radius += getConsumedCount();
        return (int) Math.clamp(radius, 0, ChunkLoadingData.MAX_RADIUS);
    }

    public int getConsumedCount() {
        Optional<Item> configured = getConfiguredItem();
        if (configured.isEmpty()) {
            return 0;
        }
        long consumedCount = getConsumedItems().stream().filter(item -> item.is(configured.get())).count();

        return (int) Math.min(consumedCount, ServerConfig.SERVER.chunkloading_radius_increment_max.get());
    }

    @Override
    public boolean canConsumeItem(ItemStack stack) {
        if (getWorld() == null) return super.canConsumeItem(stack);
        if (!ServerConfig.SERVER.chunkloading_radius_incremental.get()) return super.canConsumeItem(stack);

        if (getRadius() >= ChunkLoadingData.MAX_RADIUS
                || getConsumedCount() >= ServerConfig.SERVER.chunkloading_radius_increment_max.get()) {
            return super.canConsumeItem(stack);
        }

        return getConfiguredItem().map(stack::is).orElse(false);
    }

    public Optional<Item> getConfiguredItem() {
        if (getWorld() == null) return Optional.empty();

        ResourceLocation item = ResourceLocation.tryParse(ServerConfig.SERVER.chunkloading_radius_increment_item.get());
        if (item == null) return Optional.empty();

        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, item);
        Optional<? extends Holder<Item>> optional = getWorld().holderLookup(Registries.ITEM).get(key);
        return optional.map(Holder::value);
    }

    @Override
    public boolean canStart(Player player) {
        Level world = getWorld();
        BlockPos blockPos = getPos();
        if (world == null || blockPos == null) return false;
        if (world.isClientSide) return true;

        Player starter = player != null ? player : getNearestPlayer(blockPos);
        return starter != null && ServerConfig.SERVER.chunkloading_player_limit.get()
                > ChunkLoadingData.countRituals(world.getServer(), starter.getUUID());
    }

    private @Nullable Player getNearestPlayer(BlockPos blockPos) {
        return getWorld().getNearestPlayer(blockPos.getX(), blockPos.getY(), blockPos.getZ(), 5, true);
    }

    @Override
    public void onStart(Player player) {
        brazier = tile;
        if (getWorld() instanceof ServerLevel) {
            Player starter = player != null ? player : getNearestPlayer(getPos());
            if (starter == null) return;
            activatedPlayer = starter.getUUID();
        }
        super.onStart(player);
        setNeedsSource(consumesSource());
        trackStarted(brazier);
    }

    @Override
    public void setNeedsSource(boolean needsSource) {
        super.setNeedsSource(needsSource);
        RitualBrazierTile origin = getBrazier();
        if (origin != null && origin.getLevel() instanceof ServerLevel) origin.setChanged();
    }

    @Override
    public void onStatusChanged(boolean isOff) {
        RitualBrazierTile origin = getBrazier();
        if (origin == null) return;
        origin.setChanged();
        if (isOff) releaseTickets(origin);
        else refreshTickets(origin);
    }

    @Override
    public void onDestroy() {
        onEnd();
    }

    @Override
    public void onEnd() {
        super.onEnd();
        unregister(getBrazier());
    }

    @Override
    public boolean consumesSource() {
        return ServerConfig.SERVER.chunkloading_has_cost.get();
    }

    @Override
    public int getSourceCost() {
        return ServerConfig.SERVER.chunkloading_cost.get();
    }

    @Override
    public String getLangName() {
        return "Arcane Permanence";
    }

    @Override
    public String getLangDescription() {
        return "The Ritual of Arcane Permanence force-loads surrounding chunks when provided with a constant stream of source.";
    }

    public static ResourceLocation RESOURCE_LOCATION = ArsAdditions.prefix("ritual_chunk_loading");
    @Override
    public ResourceLocation getRegistryName() {
        return RESOURCE_LOCATION;
    }

    private RitualBrazierTile getBrazier() {
        return brazier != null ? brazier : tile;
    }

    public @Nullable UUID getActivatedPlayer() {
        return activatedPlayer;
    }

    public void trackStarted(@Nullable RitualBrazierTile origin) {
        if (origin != null && origin.getLevel() instanceof ServerLevel level && activatedPlayer != null && isRunning()) {
            ChunkLoadingData.registerRitual(level, origin.getBlockPos(), activatedPlayer);
        }
    }

    private void refreshTickets(RitualBrazierTile origin) {
        if (!(origin.getLevel() instanceof ServerLevel level) || activatedPlayer == null || origin.isOff
                || !isRunning() || (consumesSource() && needsSourceNow())) return;

        trackStarted(origin);
        BlockPos position = origin.getBlockPos();
        if (!ChunkLoadingData.canLoadTickets(level, activatedPlayer)) {
            ChunkLoadingData.releaseTickets(level, position);
            return;
        }
        ChunkPos center = getFootprintCenter(level, origin);
        int radius = getRadius();
        if (!canRunAt(level, position, center, radius)) return;
        ChunkLoadingData.updateFootprint(level, position, activatedPlayer, center, radius);
    }

    private ChunkPos getFootprintCenter(ServerLevel level, RitualBrazierTile origin) {
        BlockPos relay = origin.relayPos;
        BlockPos position = origin.getBlockPos();
        boolean checkRelay = relay != null && (!relay.equals(lastCheckedRelay) || !ChunkLoadingData.hasActiveFootprint(level, position));
        lastCheckedRelay = relay;
        if (relay != null && (checkRelay ? level.getChunkAt(relay).getBlockEntity(relay) : level.getBlockEntity(relay)) instanceof BrazierRelayTile) {
            return new ChunkPos(relay);
        }
        return new ChunkPos(position);
    }

    private static boolean canRunAt(ServerLevel level, BlockPos brazier, ChunkPos center, int radius) {
        return ChunkLoadingData.isWithinFootprint(center, new ChunkPos(brazier), radius)
                || ChunkLoadingData.isBrazierTicking(level, brazier);
    }

    public void addRelayWarning(RitualBrazierTile origin, List<Component> tooltips) {
        if (origin.relayPos != null && !ChunkLoadingData.isWithinFootprint(
                new ChunkPos(origin.relayPos), new ChunkPos(origin.getBlockPos()), getRadius())) {
            tooltips.add(Component.translatable("tooltip.ars_additions.arcane_permanence.relay_out_of_range")
                    .withStyle(ChatFormatting.GOLD));
        }
    }

    public void restoreTickets(RitualBrazierTile origin) {
        if (!(origin.getLevel() instanceof ServerLevel level) || activatedPlayer == null || origin.isOff
                || !isRunning() || !ChunkLoadingData.canLoadTickets(level, activatedPlayer)) return;
        if (!canRunAt(level, origin.getBlockPos(), getFootprintCenter(level, origin), getRadius())) return;
        if (consumesSource() && ServerConfig.SERVER.chunkloading_repeat_cost.get()
                && ticksSinceStart >= ServerConfig.SERVER.chunkloading_cost_interval.get()) {
            ticksSinceStart = 0;
            setNeedsSource(true);
        }
        if (consumesSource() && needsSourceNow()) {
            BlockPos pos = origin.getBlockPos();
            int minX = (pos.getX() - 6) >> 4;
            int maxX = (pos.getX() + 6) >> 4;
            int minZ = (pos.getZ() - 6) >> 4;
            int maxZ = (pos.getZ() + 6) >> 4;
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) level.getChunk(x, z);
            }
            if (!origin.takeSource()) return;
        }
        refreshTickets(origin);
    }

    public static void releaseTickets(@Nullable RitualBrazierTile origin) {
        if (origin != null && origin.getLevel() instanceof ServerLevel level) {
            ChunkLoadingData.releaseTickets(level, origin.getBlockPos());
        }
    }

    public static void unregister(@Nullable RitualBrazierTile origin) {
        if (origin != null && origin.getLevel() instanceof ServerLevel level) {
            ChunkLoadingData.removeRitual(level, origin.getBlockPos());
        }
    }

    @Override
    public void write(HolderLookup.Provider provider, CompoundTag tag) {
        super.write(provider, tag);
        tag.putInt("ticksSinceStart", ticksSinceStart);
        if (activatedPlayer != null) {
            tag.putUUID("activatedPlayer", activatedPlayer);
        }
    }

    @Override
    public void read(HolderLookup.Provider provider, CompoundTag tag) {
        super.read(provider, tag);
        ticksSinceStart = tag.getInt("ticksSinceStart");
        if (tag.hasUUID("activatedPlayer")) {
            activatedPlayer = tag.getUUID("activatedPlayer");
        }
    }
}
