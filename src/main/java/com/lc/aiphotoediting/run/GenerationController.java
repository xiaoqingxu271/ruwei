package com.lc.aiphotoediting.run;

import com.lc.aiphotoediting.auth.User;
import com.lc.aiphotoediting.run.dto.GenerateIn;
import com.lc.aiphotoediting.run.dto.RunOut;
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

import java.util.UUID;

@RestController
@RequestMapping("/api")
public class GenerationController {

    private final GenerationService generations;
    private final RunOutputService outputs;

    public GenerationController(GenerationService generations, RunOutputService outputs) {
        this.generations = generations;
        this.outputs = outputs;
    }

    @PostMapping("/generations")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RunOut generate(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody GenerateIn input
    ) {
        return outputs.output(generations.submit(user.getId(), input));
    }

    @GetMapping("/runs/{runId}")
    public RunOut get(
            @AuthenticationPrincipal User user,
            @PathVariable UUID runId
    ) {
        return outputs.output(generations.get(runId, user.getId()));
    }

    @PostMapping("/runs/{runId}/cancel")
    public RunOut cancel(
            @AuthenticationPrincipal User user,
            @PathVariable UUID runId
    ) {
        return outputs.output(generations.cancel(user.getId(), runId));
    }
}
