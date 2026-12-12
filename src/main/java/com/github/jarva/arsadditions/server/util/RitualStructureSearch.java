package com.github.jarva.arsadditions.server.util;

import com.github.jarva.arsadditions.common.recipe.LocateStructureRecipe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;

public final class RitualStructureSearch {
    private RitualStructureSearch() {}

    public static AsyncLocator.LocateTask<Boolean> locate(ServerLevel level, HolderSet<Structure> targets, BlockPos origin,
                                                         int radius, boolean skipKnown, BooleanSupplier active,
                                                         BiPredicate<BlockPos, Holder<Structure>> accept) {
        var server = level.getServer();
        var source = level.getChunkSource();
        var generator = source.getGenerator();
        var state = source.getGeneratorState();
        Map<StructurePlacement, List<Holder<Structure>>> placements = new LinkedHashMap<>();
        if (level.structureManager().shouldGenerateStructures()) {
            for (var target : targets) {
                for (var placement : state.getPlacementsForStructure(target)) {
                    placements.computeIfAbsent(placement, ignored -> new ArrayList<>()).add(target);
                }
            }
        }
        var check = new StructureCheck(source.chunkScanner(), level.registryAccess(), server.getStructureManager(),
                level.dimension(), generator, source.randomState(), level, generator.getBiomeSource(),
                level.getSeed(), server.getFixerUpper());
        return AsyncLocator.submit(server, () -> {
            for (var candidate : candidates(state, placements, origin, radius)) {
                for (var target : placements.get(candidate.placement())) {
                    checkInterrupted();
                    if (check.checkStart(candidate.chunk(), target.value(), candidate.placement(), skipKnown)
                            == StructureCheckResult.START_NOT_PRESENT) continue;
                    checkInterrupted();
                    var pos = candidate.chunk();
                    ChunkAccess chunk = source.getChunkFuture(pos.x, pos.z, ChunkStatus.STRUCTURE_STARTS, true).get().orElse(null);
                    if (chunk == null) continue;
                    if (validateAndAccept(level, chunk, target, skipKnown, active, accept)) return true;
                }
            }
            return false;
        });
    }

    private static boolean validateAndAccept(ServerLevel level, ChunkAccess chunk, Holder<Structure> target, boolean skipKnown,
                                             BooleanSupplier active, BiPredicate<BlockPos, Holder<Structure>> accept)
            throws ExecutionException, InterruptedException {
        var validation = level.getServer().submit(() -> {
            if (!active.getAsBoolean()) throw new CancellationException("Locate Structure ritual is no longer active");
            var pos = chunk.getPos();
            ChunkAccess live = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (live == null) live = chunk;
            StructureStart start = live.getStartForStructure(target.value());
            if (start == null || !start.isValid() || (skipKnown && !start.canBeReferenced())) return false;
            BlockPos center = start.getBoundingBox().getCenter();
            if (!level.isInWorldBounds(center) || !accept.test(center, target)) return false;
            if (skipKnown) {
                level.structureManager().addReference(start);
                live.setUnsaved(true);
            }
            return true;
        });
        try {
            return validation.get();
        } catch (InterruptedException error) {
            validation.cancel(false);
            throw error;
        }
    }

    private static List<Candidate> candidates(ChunkGeneratorStructureState state, Map<StructurePlacement, ?> placements,
                                              BlockPos origin, int radius) throws InterruptedException {
        List<Candidate> candidates = new ArrayList<>();
        int x = SectionPos.blockToSectionCoord(origin.getX());
        int z = SectionPos.blockToSectionCoord(origin.getZ());
        long limit = (long) radius * LocateStructureRecipe.BLOCKS_PER_RADIUS;
        for (var placement : placements.keySet()) {
            checkInterrupted();
            if (placement instanceof RandomSpreadStructurePlacement spread) {
                int spacing = spread.spacing();
                int rings = Math.min(radius, (int) (limit / (16L * spacing)) + 2);
                for (int dx = -rings; dx <= rings; dx++) {
                    checkInterrupted();
                    for (int dz = -rings; dz <= rings; dz++) {
                        var chunk = spread.getPotentialStructureChunk(state.getLevelSeed(), x + dx * spacing, z + dz * spacing);
                        addCandidate(candidates, origin, limit, placement, chunk);
                    }
                }
            } else if (placement instanceof ConcentricRingsStructurePlacement rings) {
                var positions = state.getRingPositionsFor(rings);
                if (positions != null) {
                    for (var chunk : positions) addCandidate(candidates, origin, limit, placement, chunk);
                }
            }
        }
        candidates.sort(Comparator.comparingLong(Candidate::distanceSquared));
        return candidates;
    }

    private static void addCandidate(List<Candidate> candidates, BlockPos origin, long limit,
                                     StructurePlacement placement, ChunkPos chunk) {
        BlockPos pos = placement.getLocatePos(chunk);
        long dx = (long) pos.getX() - origin.getX();
        long dz = (long) pos.getZ() - origin.getZ();
        if (Math.abs(dx) > limit || Math.abs(dz) > limit) return;
        long distance = dx * dx + dz * dz;
        if (distance <= limit * limit) candidates.add(new Candidate(placement, chunk, distance));
    }

    private static void checkInterrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
    }

    private record Candidate(StructurePlacement placement, ChunkPos chunk, long distanceSquared) {}
}
