package com.lc.aiphotoediting.run;

import com.lc.aiphotoediting.event.RunEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ToolRunService {

    private final ToolRunRepository repository;
    private final RunEventPublisher publisher;
    private final RunMetrics metrics;

    public ToolRunService(ToolRunRepository repository, RunEventPublisher publisher,
                          RunMetrics metrics) {
        this.repository = repository;
        this.publisher = publisher;
        this.metrics = metrics;
    }

    @Transactional
    public ToolRun create(UUID userId, UUID sessionId, String tool, Map<String, Object> params) {
        if (tool == null || tool.isBlank()) {
            throw new IllegalArgumentException("工具名不能为空");
        }
        return repository.save(new ToolRun(userId, sessionId, tool.strip(), params));
    }

    @Transactional
    public ToolRun start(UUID id) {
        ToolRun run = load(id);
        run.start(Instant.now());
        metrics.started(run);
        publisher.publishAfterCommit(run);
        return run;
    }

    @Transactional
    public ToolRun report(UUID id, int progress, String stage, Map<String, Object> result) {
        ToolRun run = load(id);
        run.report(progress, stage, result);
        publisher.publishAfterCommit(run);
        return run;
    }

    @Transactional
    public ToolRun succeed(UUID id, Map<String, Object> result) {
        ToolRun run = load(id);
        run.succeed(result, Instant.now());
        metrics.finished(run);
        publisher.publishAfterCommit(run);
        return run;
    }

    @Transactional
    public ToolRun fail(UUID id, String error) {
        ToolRun run = load(id);
        run.fail(error, Instant.now());
        metrics.finished(run);
        publisher.publishAfterCommit(run);
        return run;
    }

    @Transactional
    public ToolRun cancel(UUID id) {
        ToolRun run = load(id);
        run.cancel(Instant.now());
        metrics.finished(run);
        publisher.publishAfterCommit(run);
        return run;
    }

    /**
     * 把崩溃时停在 running 的任务放回队列；状态已被其他实例推进时抛 IllegalStateException。
     */
    @Transactional
    public ToolRun recover(UUID id, int maxRecoveries) {
        ToolRun run = load(id);
        run.recover(Instant.now(), maxRecoveries);
        if (run.getStatus() == RunStatus.queued) {
            metrics.recovered();
        } else if (run.getStatus().isTerminal()) {
            metrics.finished(run);
        }
        publisher.publishAfterCommit(run);
        return run;
    }

    @Transactional(readOnly = true)
    public ToolRun get(UUID id, UUID userId) {
        return repository.findByIdAndUserId(id, userId).orElseThrow(RunNotFoundException::new);
    }

    @Transactional(readOnly = true)
    public ToolRun load(UUID id) {
        return repository.findById(id).orElseThrow(RunNotFoundException::new);
    }

    @Transactional(readOnly = true)
    public List<ToolRun> recentForUser(UUID userId, int limit) {
        int size = Math.max(1, Math.min(limit, 200));
        return repository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, size));
    }
}
