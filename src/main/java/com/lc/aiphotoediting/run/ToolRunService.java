package com.lc.aiphotoediting.run;

import com.lc.aiphotoediting.event.RunEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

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
        ToolRun run = lock(id);
        run.start(Instant.now());
        metrics.started(run);
        publisher.publishAfterCommit(run);
        return run;
    }

    @Transactional
    public ToolRun report(UUID id, int progress, String stage, Map<String, Object> result) {
        ToolRun run = lock(id);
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

    /**
     * 完成异步任务：对任务行加写锁后再检查状态、执行写回并标记成功，整段在同一事务里。
     * 用户在工具执行期间取消了任务时，这里读到 {@code canceled} 直接抛异常，画布不会被
     * 迟到的结果覆盖；写回失败也会连同成功状态一起回滚。
     */
    @Transactional
    public ToolRun complete(UUID id, Map<String, Object> result, Consumer<ToolRun> writeback) {
        ToolRun run = repository.findByIdForUpdate(id).orElseThrow(RunNotFoundException::new);
        if (run.getStatus() != RunStatus.running) {
            throw new IllegalStateException("任务状态 " + run.getStatus() + " 不能完成");
        }
        writeback.accept(run);
        run.succeed(result, Instant.now());
        metrics.finished(run);
        publisher.publishAfterCommit(run);
        return run;
    }

    @Transactional
    public ToolRun fail(UUID id, String error) {
        ToolRun run = lock(id);
        run.fail(error, Instant.now());
        metrics.finished(run);
        publisher.publishAfterCommit(run);
        return run;
    }

    @Transactional
    public ToolRun cancel(UUID id) {
        ToolRun run = lock(id);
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
        ToolRun run = lock(id);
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

    /**
     * 状态流转统一用加锁读：取消与完成同时到达时，后来者能看到先提交的终态，
     * 不会用旧快照覆盖对方。
     */
    private ToolRun lock(UUID id) {
        return repository.findByIdForUpdate(id).orElseThrow(RunNotFoundException::new);
    }

    @Transactional(readOnly = true)
    public List<ToolRun> recentForUser(UUID userId, int limit) {
        int size = Math.max(1, Math.min(limit, 200));
        return repository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, size));
    }

    @Transactional(readOnly = true)
    public List<ToolRun> recentForUserByTool(UUID userId, String tool, int limit) {
        int size = Math.max(1, Math.min(limit, 50));
        return repository.findByUserIdAndToolOrderByCreatedAtDesc(
                userId, tool, PageRequest.of(0, size));
    }
}
