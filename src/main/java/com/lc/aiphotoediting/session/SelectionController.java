package com.lc.aiphotoediting.session;

import com.lc.aiphotoediting.auth.User;
import com.lc.aiphotoediting.session.dto.SelectionIn;
import com.lc.aiphotoediting.session.dto.SelectionOut;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/sessions")
public class SelectionController {

    private final SelectionService selections;

    public SelectionController(SelectionService selections) {
        this.selections = selections;
    }

    @PostMapping("/{sessionId}/selection/prepare")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void prepare(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId
    ) {
        selections.prepare(user.getId(), sessionId);
    }

    @PostMapping("/{sessionId}/selection")
    public SelectionOut select(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId,
            @Valid @RequestBody SelectionIn input
    ) {
        return selections.select(user.getId(), sessionId, input);
    }

    @GetMapping("/{sessionId}/selection")
    public ResponseEntity<SelectionOut> current(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId
    ) {
        SelectionOut selection = selections.current(user.getId(), sessionId);
        return selection == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(selection);
    }

    @DeleteMapping("/{sessionId}/selection")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(
            @AuthenticationPrincipal User user,
            @PathVariable UUID sessionId
    ) {
        selections.clear(user.getId(), sessionId);
    }
}
