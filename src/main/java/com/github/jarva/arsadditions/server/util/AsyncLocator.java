package com.github.jarva.arsadditions.server.util;

import com.github.jarva.arsadditions.ArsAdditions;
import com.github.jarva.arsadditions.setup.config.ServerConfig;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jetbrains.annotations.NotNull;

import java.text.NumberFormat;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public class AsyncLocator {
    public static final String CREATE_TASK_MESSAGE = "Creating locate task for {} in {} around {} within {} chunks";
    public static final String ATTEMPT_LOCATE_MESSAGE = "Trying to locate {} in {} around {} within {} chunks";
    public static final String NOT_FOUND_MESSAGE = "No {} found (took {}ms)";
    public static final String FOUND_MESSAGE = "Found {} at {} (took {}ms)";
    private static final Set<LocateTask<?>> ACTIVE_TASKS = ConcurrentHashMap.newKeySet();
    private static ExecutorService LOCATING_EXECUTOR_SERVICE;

    private AsyncLocator() {}

    public static synchronized void setupExecutorService() {
        shutdownExecutorService();

        int threads = ServerConfig.SERVER.locating_threads.get();
        ArsAdditions.LOGGER.info("Starting locating executor service with thread pool size of {}", threads);
        LOCATING_EXECUTOR_SERVICE = Executors.newFixedThreadPool(
                threads,
                new ThreadFactory() {
                    private static final AtomicInteger poolNum = new AtomicInteger(1);
                    private final AtomicInteger threadNum = new AtomicInteger(1);
                    private final String namePrefix = ArsAdditions.MODID + "-" + poolNum.getAndIncrement() + "-thread-";

                    @Override
                    public Thread newThread(@NotNull Runnable r) {
                        return new Thread(r, namePrefix + threadNum.getAndIncrement());
                    }
                }
        );
    }

    public static synchronized void shutdownExecutorService() {
        if (LOCATING_EXECUTOR_SERVICE != null) {
            ArsAdditions.LOGGER.info("Shutting down locating executor service");
            for (var task : ACTIVE_TASKS) task.cancel();
            LOCATING_EXECUTOR_SERVICE.shutdownNow();
            LOCATING_EXECUTOR_SERVICE = null;
        }
    }

    /**
     * Queues a task to locate a feature using {@link ServerLevel#findNearestMapStructure(TagKey, BlockPos, int, boolean)}
     * and returns a {@link LocateTask} with the futures for it.
     */
    public static LocateTask<BlockPos> locate(
            ServerLevel level,
            TagKey<Structure> structureTag,
            BlockPos pos,
            int searchRadius,
            boolean skipKnownStructures
    ) {
        logCreateTask(structureTag.toString(), level, pos, searchRadius);
        return submit(level.getServer(), () -> doLocateLevel(level, structureTag, pos, searchRadius, skipKnownStructures));
    }

    /**
     * Queues a task to locate a feature using
     * {@link ChunkGenerator#findNearestMapStructure(ServerLevel, HolderSet, BlockPos, int, boolean)} and returns a
     * {@link LocateTask} with the futures for it.
     */
    public static LocateTask<Pair<BlockPos, Holder<Structure>>> locate(
            ServerLevel level,
            HolderSet<Structure> structureSet,
            BlockPos pos,
            int searchRadius,
            boolean skipKnownStructures
    ) {
        logCreateTask(structureSet.toString(), level, pos, searchRadius);
        return submit(level.getServer(), () -> doLocateChunkGenerator(level, structureSet, pos, searchRadius, skipKnownStructures));
    }

    static synchronized <T> LocateTask<T> submit(MinecraftServer server, Callable<T> work) {
        CompletableFuture<T> result = new CompletableFuture<>();
        FutureTask<Void> task = new FutureTask<>(() -> {
            try {
                result.complete(work.call());
            } catch (Throwable error) {
                result.completeExceptionally(error);
                if (error instanceof Error fatal) throw fatal;
            }
        }, null);
        LocateTask<T> lookup = new LocateTask<>(server, result, task);
        ACTIVE_TASKS.add(lookup);
        result.whenComplete((value, error) -> ACTIVE_TASKS.remove(lookup));
        try {
            if (LOCATING_EXECUTOR_SERVICE == null) throw new RejectedExecutionException("Locate executor is not running");
            LOCATING_EXECUTOR_SERVICE.execute(task);
        } catch (RuntimeException error) {
            result.completeExceptionally(error);
            task.cancel(false);
        }
        return lookup;
    }

    private static BlockPos doLocateLevel(
            ServerLevel level,
            TagKey<Structure> structureTag,
            BlockPos pos,
            int searchRadius,
            boolean skipExistingChunks
    ) {
        logLocateAttempt(structureTag.toString(), level, pos, searchRadius);
        long start = System.nanoTime();
        BlockPos foundPos = level.findNearestMapStructure(structureTag, pos, searchRadius, skipExistingChunks);
        String time = NumberFormat.getNumberInstance().format(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
        if (foundPos == null)
            logNotFound(structureTag.toString(), time);
        else
            logFound(structureTag.toString(), foundPos, time);
        return foundPos;
    }

    private static Pair<BlockPos, Holder<Structure>> doLocateChunkGenerator(
            ServerLevel level,
            HolderSet<Structure> structureSet,
            BlockPos pos,
            int searchRadius,
            boolean skipExistingChunks
    ) {
        logLocateAttempt(structureSet.toString(), level, pos, searchRadius);
        long start = System.nanoTime();
        Pair<BlockPos, Holder<Structure>> foundPair = level.getChunkSource().getGenerator()
                .findNearestMapStructure(level, structureSet, pos, searchRadius, skipExistingChunks);
        String time = NumberFormat.getNumberInstance().format(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
        if (foundPair == null)
            logNotFound(structureSet.toString(), time);
        else
            logFound(foundPair.getSecond().value().getClass().getSimpleName(), foundPair.getFirst(), time);
        return foundPair;
    }

    private static void logCreateTask(String structure, ServerLevel level, BlockPos pos, int searchRadius) {
        ArsAdditions.LOGGER.debug(CREATE_TASK_MESSAGE, structure, level, pos, searchRadius);
    }

    private static void logLocateAttempt(String structure, ServerLevel level, BlockPos pos, int searchRadius) {
        ArsAdditions.LOGGER.info(ATTEMPT_LOCATE_MESSAGE, structure, level, pos, searchRadius);
    }

    private static void logNotFound(String structure, String time) {
        ArsAdditions.LOGGER.info(NOT_FOUND_MESSAGE, structure, time);
    }

    private static void logFound(String structure, BlockPos pos, String time) {
        ArsAdditions.LOGGER.info(FOUND_MESSAGE, structure, pos.toString(), time);
    }

    /**
     * Holder of the futures for an async locate task as well as providing some helper functions.
     * The completableFuture will be completed once the call to
     * {@link ServerLevel#findNearestMapStructure(TagKey, BlockPos, int, boolean)} has completed, and will hold the
     * result of it.
     * The taskFuture is the future for the {@link Runnable} itself in the executor service.
     */
    public record LocateTask<T>(MinecraftServer server, CompletableFuture<T> completableFuture, Future<?> taskFuture) {
        /**
         * Helper function that calls {@link CompletableFuture#thenAccept(Consumer)} with the given action.
         * Bear in mind that the action will be executed from the task's thread. If you intend to change any game data,
         * it's strongly advised you use {@link #thenOnServerThread(Consumer)} instead so that it's queued and executed
         * on the main server thread instead.
         */
        public LocateTask<T> then(Consumer<T> action) {
            completableFuture.thenAccept(action);
            return this;
        }

        /**
         * Helper function that calls {@link CompletableFuture#thenAccept(Consumer)} with the given action on the server
         * thread.
         */
        public LocateTask<T> thenOnServerThread(Consumer<T> action) {
            completableFuture.thenAccept(pos -> server.submit(() -> action.accept(pos)));
            return this;
        }

        /**
         * Helper function that cancels both completableFuture and taskFuture.
         */
        public void cancel() {
            completableFuture.cancel(false);
            taskFuture.cancel(true);
        }
    }
}
