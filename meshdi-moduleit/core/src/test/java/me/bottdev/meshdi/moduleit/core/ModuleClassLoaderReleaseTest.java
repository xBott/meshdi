package me.bottdev.meshdi.moduleit.core;

import me.bottdev.meshdi.moduleit.api.LeakDetectorResult;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/// A thread started by module code inherits the module class loader as its context class loader.
/// These tests cover how unloading releases that reference and how the detector reports late releases.
class ModuleClassLoaderReleaseTest {

    @Test
    void releaseContextClassLoaderResetsThreadsThatHoldTheLoader() throws Exception {
        URLClassLoader moduleLoader = new URLClassLoader(new URL[0], null);
        ClassLoader replacement = getClass().getClassLoader();
        CountDownLatch stop = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);
        AtomicReference<ClassLoader> seenAfterRelease = new AtomicReference<>();

        Thread worker = new Thread(() -> {
            started.countDown();
            try {
                stop.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            seenAfterRelease.set(Thread.currentThread().getContextClassLoader());
        }, "module-pool-1");
        worker.setContextClassLoader(moduleLoader);
        worker.setDaemon(true);
        worker.start();
        started.await();

        try {
            List<String> released = ModuleHandleSupport.releaseContextClassLoader(moduleLoader, replacement);

            assertThat(released).containsExactly("module-pool-1");
            assertThat(worker.getContextClassLoader()).isSameAs(replacement);
        } finally {
            stop.countDown();
            worker.join(5_000);
            moduleLoader.close();
        }
        assertThat(seenAfterRelease.get()).isSameAs(replacement);
    }

    @Test
    void releaseContextClassLoaderIgnoresOtherThreadsAndNull() {
        ClassLoader own = Thread.currentThread().getContextClassLoader();

        assertThat(ModuleHandleSupport.releaseContextClassLoader(null, own)).isEmpty();
        assertThat(ModuleHandleSupport.releaseContextClassLoader(new URLClassLoader(new URL[0], null), own)).isEmpty();
        assertThat(Thread.currentThread().getContextClassLoader()).isSameAs(own);
    }

    @Test
    void loaderReleasedAfterTheInitialNudgesIsReportedFreed() throws Exception {
        try (AsyncModuleClassLoaderLeakDetector detector = new AsyncModuleClassLoaderLeakDetector()) {
            AtomicReference<ClassLoader> holder = new AtomicReference<>(new URLClassLoader(new URL[0], null));
            detector.track("late", holder.get());

            CompletableFuture<LeakDetectorResult> result = detector.awaitUnloadAsync("late", Duration.ofSeconds(15));

            // Held past the last initial nudge (1 s), as a library thread would hold it until it idles out.
            Thread.sleep(1_500);
            assertThat(result).isNotDone();
            holder.set(null);

            assertThat(result.get(15, TimeUnit.SECONDS)).isInstanceOf(LeakDetectorResult.Freed.class);
        }
    }

}
