package com.lc.aiphotoediting.batch;

import com.lc.aiphotoediting.auth.User;
import com.lc.aiphotoediting.batch.dto.BatchOut;
import com.lc.aiphotoediting.run.dto.RunOut;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/batches")
public class BatchController {

    private final BatchService batches;
    private final BatchQueryService queries;

    public BatchController(BatchService batches, BatchQueryService queries) {
        this.batches = batches;
        this.queries = queries;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RunOut create(@AuthenticationPrincipal User user,
                         @Valid @RequestBody BatchIn input) {
        return RunOut.of(batches.create(user.getId(), input), List.of());
    }

    @GetMapping
    public List<BatchOut> list(@AuthenticationPrincipal User user,
                               @RequestParam(defaultValue = "20") int limit) {
        return queries.list(user.getId(), limit);
    }

    @GetMapping("/{id}")
    public BatchOut get(@AuthenticationPrincipal User user, @PathVariable UUID id) {
        return queries.detail(user.getId(), id);
    }
}
