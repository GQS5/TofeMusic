package com.tofemusic.integration;

import com.tofemusic.api.v1.AvailabilityChange;
import com.tofemusic.api.v1.group.GroupListener;
import com.tofemusic.api.v1.group.GroupMusicService;
import com.tofemusic.api.v1.individual.IndividualMusicService;
import com.tofemusic.api.v1.individual.IndividualResult;
import com.tofemusic.core.service.ServiceRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The documented callback-thread contract: immediate refusals complete on the
 * caller, real work completes on the TofeMusic thread that finished it, and
 * listeners run on the thread that made the change. Nothing blocks the caller.
 */
class ApiCallbackThreadTest {

    private final ServiceRegistry registry = new ServiceRegistry();
    private final ApiFakes.Presence presence = new ApiFakes.Presence();
    private final UUID player = UUID.randomUUID();
    private final ExecutorService owner = Executors.newSingleThreadExecutor(
            runnable -> new Thread(runnable, "tofemusic-playback-owner"));

    @AfterEach
    void stop() {
        owner.shutdownNow();
    }

    @Test
    void immediateRefusalsCompleteSynchronouslyOnTheCaller() {
        ApiFakes.enableIndividual(registry);
        IndividualMusicService api = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence).individual().orElseThrow();
        AtomicReference<String> thread = new AtomicReference<>();

        CompletionStage<IndividualResult> stage = api.play(player, "intro"); // offline
        stage.thenRun(() -> thread.set(Thread.currentThread().getName()));

        assertTrue(stage.toCompletableFuture().isDone());
        assertEquals(Thread.currentThread().getName(), thread.get());
    }

    @Test
    void completionRunsOnTheInternalThreadAndTheCallerIsNotBlocked() throws Exception {
        ApiFakes.FakeIndividual internal = ApiFakes.enableIndividual(registry);
        presence.online.add(player);
        IndividualMusicService api = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence).individual().orElseThrow();
        CompletableFuture<com.tofemusic.modules.individual.IndividualResult> engine = new CompletableFuture<>();
        internal.next = engine;
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> thread = new AtomicReference<>();

        long start = System.nanoTime();
        api.play(player, "intro").thenAccept(result -> {
            thread.set(Thread.currentThread().getName());
            done.countDown();
        });
        long callNanos = System.nanoTime() - start;
        assertFalse(done.await(50, TimeUnit.MILLISECONDS), "nothing completes before the engine does");
        assertTrue(callNanos < TimeUnit.MILLISECONDS.toNanos(500), "the call returned without waiting");

        owner.execute(() -> engine.complete(new com.tofemusic.modules.individual.IndividualResult.Playing("intro")));

        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertEquals("tofemusic-playback-owner", thread.get());
    }

    @Test
    void listenerCallbacksRunOnTheThreadThatMadeTheChange() throws Exception {
        ApiFakes.FakeGroup internal = ApiFakes.enableGroup(registry, new ApiFakes.FakeDefaults());
        GroupMusicService api = ApiFakes.provider(registry, com.tofemusic.core.mode.MusicMode.GROUP, presence)
                .group().orElseThrow();
        List<String> threads = new CopyOnWriteArrayList<>();
        api.addListener(new GroupListener() {
            @Override
            public void onRegionDeleted(String regionName) {
                threads.add(Thread.currentThread().getName());
            }
        });

        owner.submit(() -> internal.listeners.forEach(listener -> listener.onRegionDeleted("arena")))
                .get(5, TimeUnit.SECONDS);

        assertEquals(List.of("tofemusic-playback-owner"), threads);
    }

    @Test
    void availabilityEventsRunOnTheThreadThatChangedTheModule() throws Exception {
        ApiFakes.enableIndividual(registry);
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence);
        List<String> threads = new CopyOnWriteArrayList<>();
        provider.addAvailabilityListener((AvailabilityChange change) -> threads.add(Thread.currentThread().getName()));

        Thread global = new Thread(() -> registry.removeAll(ApiFakes.INDIVIDUAL_MODULE), "global-region-thread");
        global.start();
        global.join(5000);

        assertEquals(List.of("global-region-thread"), threads);
    }

    @Test
    void handlesAreSafeToUseFromManyThreadsAtOnce() throws Exception {
        ApiFakes.enableIndividual(registry);
        presence.online.add(player);
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<CompletableFuture<IndividualResult>> results = new CopyOnWriteArrayList<>();
            CountDownLatch go = new CountDownLatch(1);
            for (int i = 0; i < 64; i++) {
                pool.execute(() -> {
                    try {
                        go.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    results.add(provider.individual().orElseThrow().setVolume(player, 40) instanceof IndividualResult r
                            ? CompletableFuture.completedFuture(r) : null);
                });
            }
            go.countDown();
            pool.shutdown();
            assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
            assertEquals(64, results.size());
            assertTrue(results.stream().allMatch(f -> f.join().isSuccess()));
        } finally {
            pool.shutdownNow();
        }
    }
}
