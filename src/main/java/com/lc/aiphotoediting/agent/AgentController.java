package com.lc.aiphotoediting.agent;

import com.lc.aiphotoediting.agent.dto.MessageIn;
import com.lc.aiphotoediting.agent.dto.TurnOut;
import com.lc.aiphotoediting.auth.User;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/sessions/{sessionId}/messages")
public class AgentController {

    private final AgentService agent;

    public AgentController(AgentService agent) {
        this.agent = agent;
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
