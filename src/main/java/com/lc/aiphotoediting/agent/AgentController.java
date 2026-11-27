package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.agent.dto.MessageIn;
import com.lc.aiphotoediting.agent.dto.TurnOut;
import com.lc.aiphotoediting.auth.User;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/sessions/{sessionId}/messages")
public class AgentController {

    private final AgentService agent;
    private final AgentStreamService streams;

    public AgentController(AgentService agent, AgentStreamService streams) {
        this.agent = agent;
        this.streams = streams;
    }

    @GetMapping
    public List<TurnOut> list(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId
    ) {
        return agent.list(user.getId(), sessionId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TurnOut send(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId,
            @Valid @RequestBody MessageIn input
    ) {
        return agent.send(user.getId(), sessionId, input);
    }

    /**
     * 流式发送：先用事件把规划过程推给浏览器，最后一条 `turn` 事件携带与
     * 普通 POST 完全相同的 TurnOut。会话不存在时仍在建立流之前返回 404。
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter sendStream(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId,
            @Valid @RequestBody MessageIn input,
            HttpServletResponse response
    ) {
        agent.ensureSession(user.getId(), sessionId);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        return streams.stream(user, sessionId, input);
    }

    @PostMapping("/{turnId}/confirm")
    public TurnOut confirm(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId,
            @PathVariable UUID turnId
    ) {
        return agent.confirm(user.getId(), sessionId, turnId);
    }

    @PostMapping("/{turnId}/cancel")
    public TurnOut cancel(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId,
            @PathVariable UUID turnId
    ) {
        return agent.cancel(user.getId(), sessionId, turnId);
    }

    @PostMapping("/{turnId}/retry")
    public TurnOut retry(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId,
            @PathVariable UUID turnId
    ) {
        return agent.retry(user.getId(), sessionId, turnId);
    }
}
