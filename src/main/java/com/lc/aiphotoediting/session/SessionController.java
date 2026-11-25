package com.lc.aiphotoediting.session;

import com.lc.aiphotoediting.auth.User;
import com.lc.aiphotoediting.session.dto.HistoryOut;
import com.lc.aiphotoediting.session.dto.SessionCreateIn;
import com.lc.aiphotoediting.session.dto.SessionDetailOut;
import com.lc.aiphotoediting.session.dto.SessionOut;
import com.lc.aiphotoediting.session.dto.SessionPatchIn;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/sessions")
public class SessionController {

    private final SessionService sessions;

    public SessionController(SessionService sessions) {
        this.sessions = sessions;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SessionDetailOut create(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody SessionCreateIn input
    ) {
        return sessions.create(user.getId(), input);
    }

    @GetMapping
    public List<SessionOut> list(@AuthenticationPrincipal User user) {
        return sessions.list(user.getId());
    }

    @GetMapping("/{sessionId}")
    public SessionDetailOut detail(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId
    ) {
        return sessions.detail(user.getId(), sessionId);
    }

    @PatchMapping("/{sessionId}")
    public SessionDetailOut patch(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId,
            @Valid @RequestBody SessionPatchIn input
    ) {
        return sessions.patch(user.getId(), sessionId, input);
    }

    @GetMapping("/{sessionId}/history")
    public List<HistoryOut> history(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId
    ) {
        return sessions.history(user.getId(), sessionId);
    }

    @PostMapping("/{sessionId}/undo")
    public SessionDetailOut undo(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId
    ) {
        return sessions.undo(user.getId(), sessionId);
    }

    @PostMapping("/{sessionId}/redo")
    public SessionDetailOut redo(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId
    ) {
        return sessions.redo(user.getId(), sessionId);
    }
}
