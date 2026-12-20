package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** One budget per instance for expensive document parsing + model calls. Never queue uploaded files. */
@Component
public class MaterialJobs {
    private final Semaphore slots;

    public MaterialJobs(@Value("${teaching.ai.max-concurrent:4}") int limit) {
        if (limit < 1) throw new IllegalArgumentException("teaching.ai.max-concurrent must be positive");
        slots = new Semaphore(limit);
    }

    private void acquire() {
        if (!slots.tryAcquire()) throw new BusinessException(429, "正在处理其他教学材料，请稍后重试");
    }

    // Reserve a slot before dispatch so duplicate requests cannot build an unbounded backlog.
    void dispatch(Executor executor, Runnable work) {
        acquire();
        try {
            executor.execute(() -> {
                try {
                    work.run();
                } finally {
                    slots.release();
                }
            });
        } catch (RuntimeException ex) {
            slots.release();
            throw new BusinessException(503, "暂时无法启动图谱提取，请稍后重试");
        }
    }

    public <T> T run(Supplier<T> work) {
        acquire();
        try {
            return work.get();
        } finally {
            slots.release();
        }
    }
}
