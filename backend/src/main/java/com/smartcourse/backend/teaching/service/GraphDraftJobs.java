package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.service.AiKnowledgeGraphService.Prepared;
import com.smartcourse.backend.teaching.service.GraphImportService.Preview;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

/** Per-course, single-instance graph previews. No raw upload, credentials, scheduler retries or database writes. */
@Service
public class GraphDraftJobs {
    private static final int CAPACITY = 32;
    private record Owner(Long teacher, Long course) {}

    public enum Phase { READY, RUNNING, COMPLETE, FAILED, CANCELLED }

    public record Status(String id, Phase phase, long graphVersion, int total, int completed, int characters,
                         Instant expiresAt, String message, Preview preview) {}

    private static final class Job {
        final Owner owner;
        final long version;
        final String id = UUID.randomUUID().toString();
        final int total, size;
        Prepared prepared;
        Instant expires = Instant.now().plusSeconds(900);
        Phase phase = Phase.READY;
        int completed;
        String message;
        Preview preview;

        Job(Owner owner, long version, Prepared prepared) {
            this.owner = owner;
            this.version = version;
            this.prepared = prepared;
            total = prepared.parts().size();
            size = prepared.size();
        }

        Status snapshot() {
            return new Status(id, phase, version, total, completed, size, expires, message, preview);
        }
    }

    private final Map<Owner, Job> jobs = new HashMap<>();
    private final MaterialJobs budget;
    private final TeacherCourseAccess access;
    private final GraphRevisions revisions;
    private final AiKnowledgeGraphService generator;
    private final GraphImportService imports;
    // MaterialJobs holds a permit throughout each worker's lifetime. No waiting queue or unbounded submissions.
    private final ExecutorService workers = Executors.newCachedThreadPool(r -> daemon(r, "teaching-graph"));
    private final ScheduledExecutorService expiry = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "teaching-preview-expiry"));

    private static Thread daemon(Runnable work, String name) {
        Thread thread = new Thread(work, name);
        thread.setDaemon(true);
        return thread;
    }

    public GraphDraftJobs(MaterialJobs budget, TeacherCourseAccess access,
                          GraphRevisions revisions,
                          AiKnowledgeGraphService generator, GraphImportService imports) {
        this.budget = budget;
        this.access = access;
        this.revisions = revisions;
        this.generator = generator;
        this.imports = imports;
        expiry.scheduleWithFixedDelay(this::purge, 1, 1, TimeUnit.MINUTES);
    }

    private Owner owner(String auth, Long course) {
        var owner = new Owner(access.teacherId(auth), course);
        authorize(owner);
        return owner;
    }

    private void authorize(Owner owner) {
        var course = access.course(owner.teacher(), owner.course());
        course.requireOpen();
        if (!PythonCourse.TITLE.equals(course.name())) throw new BusinessException(400, "仅支持 Python 课程");
    }

    private synchronized void purge() {
        var now = Instant.now();
        imports.expireBefore(now);
        jobs.values().removeIf(job -> !job.expires.isAfter(now)
                || job.preview != null && !imports.active(job.preview.id()));
    }

    public Status prepare(String auth, Long course, MultipartFile file, String guidance) {
        var scope = owner(auth, course);
        if (!generator.configured()) throw new BusinessException(503, "未配置图谱模型，可切换到本地提取");
        long version = revisions.current(course);
        var prepared = budget.run(() -> generator.prepare(course, file, guidance));
        if (version != revisions.current(course)) throw stale();
        synchronized (this) {
            purge();
            var previous = jobs.get(scope);
            if (previous != null && (previous.phase == Phase.RUNNING || previous.phase == Phase.COMPLETE)) {
                throw new BusinessException(409, "本课已有构图任务，请先查看进度或核对预览");
            }
            if (previous == null && jobs.size() >= CAPACITY) throw new BusinessException(429, "预检容量已满，请稍后重试");
            var job = new Job(scope, version, prepared);
            jobs.put(scope, job);
            return job.snapshot();
        }
    }

    // Never resume a READY job in another tab. The sender must still have the selected file and confirmation ID.
    public Status current(String auth, Long course) {
        var scope = owner(auth, course);
        synchronized (this) {
            purge();
            var job = jobs.get(scope);
            return job == null || job.phase == Phase.READY || job.phase == Phase.CANCELLED ? null : job.snapshot();
        }
    }

    public Status get(String auth, Long course, String id) {
        var scope = owner(auth, course);
        synchronized (this) {
            return find(scope, id).snapshot();
        }
    }

    private Job find(Owner owner, String id) {
        purge();
        var job = jobs.get(owner);
        if (job == null || !job.id.equals(id)) throw stale();
        return job;
    }

    public Status start(String auth, Long course, String id, int approvedBatches) {
        var scope = owner(auth, course);
        long version = revisions.current(course);
        synchronized (this) {
            var job = find(scope, id);
            if (job.total != approvedBatches || job.version != version) throw stale();
            if (job.phase == Phase.READY) {
                var input = job.prepared;
                budget.dispatch(workers, () -> run(job, input));
                job.phase = Phase.RUNNING;
                job.expires = Instant.now().plusSeconds(900);
                job.prepared = null;
            }
            return job.snapshot();
        }
    }

    public Status cancel(String auth, Long course, String id) {
        var scope = owner(auth, course);
        synchronized (this) {
            var job = find(scope, id);
            if (job.preview != null) imports.discard(job.preview.id());
            job.preview = null;
            job.prepared = null;
            job.phase = Phase.CANCELLED;
            return job.snapshot();
        }
    }

    private void checkpoint(Job job, int completed) {
        authorize(job.owner);
        if (revisions.current(job.owner.course()) != job.version) throw stale();
        synchronized (this) {
            if (jobs.get(job.owner) != job || job.phase != Phase.RUNNING) throw new CancellationException();
            job.completed = completed;
            job.expires = Instant.now().plusSeconds(900);
        }
    }

    private void run(Job job, Prepared input) {
        try {
            var draft = generator.generate(input, n -> checkpoint(job, n));
            var preview = imports.stage(job.owner.course(), job.owner.teacher(), job.version, draft, null);
            synchronized (this) {
                if (jobs.get(job.owner) != job || job.phase != Phase.RUNNING) {
                    imports.discard(preview.id());
                    return;
                }
                job.preview = preview;
                job.expires = preview.expiresAt();
                job.phase = Phase.COMPLETE;
            }
        } catch (RuntimeException e) {
            synchronized (this) {
                if (job.phase != Phase.RUNNING) return;
                job.phase = Phase.FAILED;
                job.message = e instanceof BusinessException ex ? ex.getMessage() : "图谱提取未完成，请检查材料与模型服务";
            }
        }
    }

    private static BusinessException stale() {
        return new BusinessException(409, "图谱、预检或任务状态已变化，请重新核对");
    }

    @PreDestroy
    void shutdown() {
        expiry.shutdownNow();
        workers.shutdownNow();
        synchronized (this) { jobs.clear(); }
    }
}
