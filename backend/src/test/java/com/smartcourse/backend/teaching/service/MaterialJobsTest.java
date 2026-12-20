package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class MaterialJobsTest {
    @Test
    void saturationRejectsBeforeParsingAndEvenFailureReleasesCapacity() throws Exception {
        var jobs = new MaterialJobs(1);
        var started = new CountDownLatch(1);
        var finish = new CompletableFuture<String>();
        var pool = Executors.newSingleThreadExecutor();
        try {
            var slow = pool.submit(() -> jobs.run(() -> {
                started.countDown();
                return finish.orTimeout(10, TimeUnit.SECONDS).join();
            }));
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> jobs.run(() -> { throw new AssertionError("should not parse"); }))
                    .isInstanceOfSatisfying(BusinessException.class, ex -> assertThat(ex.getCode()).isEqualTo(429));
            finish.complete("ok");
            assertThat(slow.get(5, TimeUnit.SECONDS)).isEqualTo("ok");
            assertThatThrownBy(() -> jobs.run(() -> { throw new IllegalStateException(); }))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(jobs.run(() -> "available")).isEqualTo("available");
        } finally {
            finish.cancel(true);
            pool.shutdownNow();
        }
    }
}
