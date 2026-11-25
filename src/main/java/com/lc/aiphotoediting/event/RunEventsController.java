package com.lc.aiphotoediting.event;

import com.lc.aiphotoediting.auth.User;
import com.lc.aiphotoediting.run.ToolRunService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

/**
 * SSE 特意不挂在 /api 下，便于反向代理单独关闭缓冲。
 */
@RestController
public class RunEventsController {

    private final ToolRunService runs;
    private final RunEventStreamService streams;

    public RunEventsController(ToolRunService runs, RunEventStreamService streams) {
        this.runs = runs;
        this.streams = streams;
    }

    @GetMapping("/events/runs/{runId}")
    public SseEmitter stream(
            @AuthenticationPrincipal User user,
            @PathVariable UUID runId,
            HttpServletResponse response
    ) {
        // 先确认任务属于当前用户，不存在直接 404
        runs.get(runId, user.getId());

        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");

        return streams.open(runId, () -> RunSnapshot.of(runs.load(runId)));
    }
}
