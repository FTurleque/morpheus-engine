package com.morpheus.api.remote;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorpheusRemoteIdentitySnapshotCacheTest {
    @TempDir
    Path temp;

    @Test
    void repeatedAuthenticationReusesSecureSnapshotUntilFileChanges() {
        Path authFile = temp.resolve("remote-auth.txt");
        var credential = MorpheusRemoteIdentityFile.create(authFile, "reader", MorpheusRemoteRole.READ);
        AtomicInteger loads = new AtomicInteger();
        AtomicLong now = new AtomicLong(1_000_000L);
        MorpheusRemoteIdentitySnapshotCache cache = new MorpheusRemoteIdentitySnapshotCache(
                authFile,
                Duration.ofHours(1),
                path -> {
                    loads.incrementAndGet();
                    return MorpheusRemoteIdentityFile.load(path);
                },
                now::get);

        assertTrue(cache.authenticate(credential.token()).isPresent());
        assertFalse(cache.authenticate("invalid-token").isPresent());
        assertFalse(cache.authenticate("another-invalid-token").isPresent());
        assertEquals(1, loads.get(), "unchanged auth store should not repeat ACL-aware reloads");

        MorpheusRemoteIdentityFile.revoke(authFile, "reader");
        assertFalse(cache.authenticate(credential.token()).isPresent());
        assertEquals(2, loads.get(), "atomic identity mutation must invalidate the snapshot immediately");
    }

    @Test
    void aReloadOfAFileAnotherAccountCanWriteAuthenticatesNoIdentityUntilItsPermissionsAreRestored() throws Exception {
        Path authFile = temp.resolve("foreign-auth.txt");
        var credential = MorpheusRemoteIdentityFile.create(authFile, "reader", MorpheusRemoteRole.READ);
        AtomicLong now = new AtomicLong();
        MorpheusRemoteIdentitySnapshotCache cache = new MorpheusRemoteIdentitySnapshotCache(
                authFile, Duration.ofNanos(10), MorpheusRemoteIdentityFile::load, now::get);
        assertTrue(cache.authenticate(credential.token()).isPresent());

        ForeignWriteAccess.grant(authFile);
        java.nio.file.Files.setLastModifiedTime(authFile, java.nio.file.attribute.FileTime.fromMillis(
                java.nio.file.Files.getLastModifiedTime(authFile).toMillis() + 5_000));
        now.set(10);

        var refused = org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class, () -> cache.authenticate(credential.token()));
        assertEquals(RemoteIdentityFileStore.FOREIGN_WRITER_REFUSAL, refused.getMessage());
    }

    @Test
    void unchangedSnapshotIsPeriodicallyRevalidatedFailClosed() {
        Path authFile = temp.resolve("revalidate-auth.txt");
        var credential = MorpheusRemoteIdentityFile.create(authFile, "reader", MorpheusRemoteRole.READ);
        AtomicInteger loads = new AtomicInteger();
        AtomicLong now = new AtomicLong();
        MorpheusRemoteIdentitySnapshotCache cache = new MorpheusRemoteIdentitySnapshotCache(
                authFile,
                Duration.ofNanos(10),
                path -> {
                    loads.incrementAndGet();
                    return MorpheusRemoteIdentityFile.load(path);
                },
                now::get);

        assertTrue(cache.authenticate(credential.token()).isPresent());
        now.set(9);
        assertTrue(cache.authenticate(credential.token()).isPresent());
        assertEquals(1, loads.get());

        now.set(10);
        assertTrue(cache.authenticate(credential.token()).isPresent());
        assertEquals(2, loads.get());
    }

    /**
     * A request that waits for a slow reload gives its carrier back. The carriers are as many as the processors: requests
     * that waited while holding one would leave none to a request that needs no identity reload.
     */
    @Test
    void requestsWaitingForASlowReloadLeaveTheCarriersToTheOthers() throws Exception {
        Path authFile = temp.resolve("slow-auth.txt");
        var credential = MorpheusRemoteIdentityFile.create(authFile, "reader", MorpheusRemoteRole.READ);
        CountDownLatch reloading = new CountDownLatch(1);
        CountDownLatch diskAnswers = new CountDownLatch(1);
        MorpheusRemoteIdentitySnapshotCache cache = new MorpheusRemoteIdentitySnapshotCache(
                authFile,
                Duration.ofHours(1),
                path -> {
                    reloading.countDown();
                    awaitUninterrupted(diskAnswers);
                    return MorpheusRemoteIdentityFile.load(path);
                },
                System::nanoTime);
        AtomicInteger authenticated = new AtomicInteger();
        List<Thread> requests = new ArrayList<>();
        CountDownLatch elsewhere = new CountDownLatch(1);
        try {
            int moreThanTheCarriers = Runtime.getRuntime().availableProcessors() + 2;
            CountDownLatch arrived = new CountDownLatch(moreThanTheCarriers);
            Thread reloader = Thread.ofPlatform().start(() -> cache.authenticate(credential.token()));
            requests.add(reloader);
            assertTrue(reloading.await(10, TimeUnit.SECONDS), "the reload has started");
            for (int number = 0; number < moreThanTheCarriers; number++) {
                requests.add(Thread.ofVirtual().start(() -> {
                    arrived.countDown();
                    if (cache.authenticate(credential.token()).isPresent()) {
                        authenticated.incrementAndGet();
                    }
                }));
            }
            arrived.await(2, TimeUnit.SECONDS);
            TimeUnit.MILLISECONDS.sleep(200);

            Thread.ofVirtual().start(elsewhere::countDown);

            assertTrue(elsewhere.await(5, TimeUnit.SECONDS),
                    "a request that needs no reload must run while the others wait for one");
        } finally {
            diskAnswers.countDown();
            for (Thread request : requests) {
                request.join(TimeUnit.SECONDS.toMillis(30));
            }
        }
        assertEquals(requests.size() - 1, authenticated.get(), "every waiting request is answered once the disk is");
    }

    private static void awaitUninterrupted(CountDownLatch latch) {
        try {
            assertTrue(latch.await(30, TimeUnit.SECONDS), "the test releases the reload");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }
}
