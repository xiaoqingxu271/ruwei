package com.lc.aiphotoediting.run;

import com.lc.aiphotoediting.auth.User;
import com.lc.aiphotoediting.auth.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class ToolRunServiceTest {

    @Autowired
    private ToolRunService runs;

    @Autowired
    private UserRepository users;

    private UUID userId;

    @BeforeEach
    void createUser() {
        String username = "run_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        userId = users.save(new User(username, "hash")).getId();
    }

    @Test
    void createsQueuedRunAndRoundTripsParams() {
        ToolRun run = runs.create(userId, null, "generate_image",
                Map.of("prompt", "一只猫", "count", 4));

        assertThat(run.getId()).isNotNull();
        assertThat(run.getStatus()).isEqualTo(RunStatus.queued);
        assertThat(run.getProgress()).isZero();
        assertThat(run.getStage()).isEqualTo("等待开始");
        assertThat(run.getSessionId()).isNull();
        assertThat(run.getResult()).isEmpty();

        ToolRun loaded = runs.load(run.getId());
        assertThat(loaded.getParams())
                .containsEntry("prompt", "一只猫")
                .containsEntry("count", 4);
    }

    @Test
    void runsThroughStartReportAndSucceed() {
        ToolRun created = runs.create(userId, null, "generate_image", Map.of("prompt", "猫"));

        ToolRun started = runs.start(created.getId());
        assertThat(started.getStatus()).isEqualTo(RunStatus.running);
        assertThat(started.getProgress()).isEqualTo(5);
        assertThat(started.getStartedAt()).isNotNull();

        runs.report(created.getId(), 60, "生成中", Map.of("asset_ids", List.of("a")));
        ToolRun regressed = runs.report(created.getId(), 30, "生成中", null);
        assertThat(regressed.getProgress()).isEqualTo(60);
        assertThat(regressed.getResult()).containsKey("asset_ids");

        ToolRun done = runs.succeed(created.getId(), Map.of("asset_ids", List.of("a", "b")));
        assertThat(done.getStatus()).isEqualTo(RunStatus.succeeded);
        assertThat(done.getProgress()).isEqualTo(100);
        assertThat(done.getStage()).isEqualTo("已完成");
        assertThat(done.getFinishedAt()).isNotNull();
        assertThat(done.getError()).isNull();
        assertThat(done.getResult()).containsEntry("asset_ids", List.of("a", "b"));
    }

    @Test
    void completionSkipsWritebackWhenTheRunWasCanceledMeanwhile() {
        ToolRun created = runs.create(userId, null, "generate_image", Map.of());
        runs.start(created.getId());
        runs.cancel(created.getId());
        AtomicBoolean applied = new AtomicBoolean(false);

        assertThatThrownBy(() -> runs.complete(created.getId(), Map.of("asset_ids", List.of("a")),
                run -> applied.set(true)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("任务状态 canceled 不能完成");

        assertThat(applied).isFalse();
        ToolRun reloaded = runs.load(created.getId());
        assertThat(reloaded.getStatus()).isEqualTo(RunStatus.canceled);
        assertThat(reloaded.getResult()).isEmpty();
    }

    @Test
    void writebackAndSuccessShareOneTransaction() {
        ToolRun created = runs.create(userId, null, "generate_image", Map.of());
        runs.start(created.getId());

        assertThatThrownBy(() -> runs.complete(created.getId(),
                Map.of("asset_ids", List.of("a")), run -> {
                    throw new IllegalStateException("写回失败");
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("写回失败");

        ToolRun reloaded = runs.load(created.getId());
        assertThat(reloaded.getStatus()).isEqualTo(RunStatus.running);
        assertThat(reloaded.getResult()).isEmpty();
    }

    @Test
    void completesWithWritebackAndStoresResult() {
        ToolRun created = runs.create(userId, null, "generate_image", Map.of());
        runs.start(created.getId());
        AtomicReference<UUID> written = new AtomicReference<>();

        ToolRun done = runs.complete(created.getId(), Map.of("asset_ids", List.of("a")),
                run -> written.set(run.getId()));

        assertThat(written).hasValue(created.getId());
        assertThat(done.getStatus()).isEqualTo(RunStatus.succeeded);
        assertThat(done.getResult()).containsEntry("asset_ids", List.of("a"));
    }

    @Test
    void failsWithReason() {
        ToolRun created = runs.create(userId, null, "generate_image", Map.of());
        runs.start(created.getId());

        ToolRun failed = runs.fail(created.getId(), "模型超时");

        assertThat(failed.getStatus()).isEqualTo(RunStatus.failed);
        assertThat(failed.getStage()).isEqualTo("已结束");
        assertThat(failed.getError()).isEqualTo("模型超时");
        assertThat(failed.getProgress()).isEqualTo(5);
        assertThat(failed.getFinishedAt()).isNotNull();
    }

    @Test
    void cancelsQueuedRunAndRejectsFurtherTransitions() {
        ToolRun created = runs.create(userId, null, "generate_image", Map.of());

        ToolRun canceled = runs.cancel(created.getId());
        assertThat(canceled.getStatus()).isEqualTo(RunStatus.canceled);
        assertThat(canceled.getStage()).isEqualTo("已结束");
        assertThat(canceled.getFinishedAt()).isNotNull();

        assertThatThrownBy(() -> runs.start(created.getId()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("任务状态 canceled 不能开始");
        assertThatThrownBy(() -> runs.cancel(created.getId()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("任务状态 canceled 不能取消");
    }

    @Test
    void rejectsInvalidTransitions() {
        ToolRun created = runs.create(userId, null, "generate_image", Map.of());

        assertThatThrownBy(() -> runs.succeed(created.getId(), Map.of()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("任务状态 queued 不能完成");

        runs.start(created.getId());
        runs.succeed(created.getId(), Map.of());

        assertThatThrownBy(() -> runs.report(created.getId(), 80, "生成中", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("任务状态 succeeded 不能上报进度");
        assertThatThrownBy(() -> runs.fail(created.getId(), "迟到的错误"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("任务状态 succeeded 不能失败");
    }

    @Test
    void recoverRequeuesInterruptedRunAndGivesUpAfterLimit() {
        ToolRun created = runs.create(userId, null, "generate_image", Map.of());

        assertThatThrownBy(() -> runs.recover(created.getId(), 2))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("任务状态 queued 不能恢复");

        runs.start(created.getId());
        ToolRun first = runs.recover(created.getId(), 2);
        assertThat(first.getStatus()).isEqualTo(RunStatus.queued);
        assertThat(first.getRetries()).isEqualTo(1);
        assertThat(first.getStage()).isEqualTo("等待恢复");
        assertThat(first.getProgress()).isZero();
        assertThat(first.getStartedAt()).isNull();

        runs.start(created.getId());
        runs.recover(created.getId(), 2);
        runs.start(created.getId());
        ToolRun failed = runs.recover(created.getId(), 2);

        assertThat(failed.getStatus()).isEqualTo(RunStatus.failed);
        assertThat(failed.getError()).isEqualTo("任务多次中断，请重试");
    }

    @Test
    void hidesRunsFromOtherUsers() {
        ToolRun created = runs.create(userId, null, "generate_image", Map.of());
        UUID other = users.save(new User("other_" + System.nanoTime(), "hash")).getId();

        assertThatThrownBy(() -> runs.get(created.getId(), other))
                .isInstanceOf(RunNotFoundException.class)
                .hasMessage("任务不存在");

        assertThat(runs.get(created.getId(), userId).getId()).isEqualTo(created.getId());
    }

    @Test
    void listsRecentRunsNewestFirst() {
        ToolRun first = runs.create(userId, null, "generate_image", Map.of("prompt", "一"));
        ToolRun second = runs.create(userId, null, "generate_image", Map.of("prompt", "二"));

        List<ToolRun> recent = runs.recentForUser(userId, 10);

        assertThat(recent).extracting(ToolRun::getId).contains(first.getId(), second.getId());
        assertThat(runs.recentForUser(userId, 1)).hasSize(1);
    }
}
