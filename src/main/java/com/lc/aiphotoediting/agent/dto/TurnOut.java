package com.lc.aiphotoediting.agent.dto;

import com.lc.aiphotoediting.agent.AgentTurn;
import com.lc.aiphotoediting.agent.tool.ToolRegistry;
import com.lc.aiphotoediting.run.RunStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record TurnOut(
        UUID id,
        int revision,
        String goal,
        String reply,
        RunStatus status,
        String error,
        Instant createdAt,
        List<PlanStepOut> steps
) {

    public static TurnOut of(AgentTurn turn, ToolRegistry registry) {
        return new TurnOut(
                turn.getId(),
                turn.getRevision(),
                turn.getGoal(),
                turn.getReply(),
                turn.getStatus(),
                turn.getError(),
                turn.getCreatedAt(),
                turn.getPlan().stream()
                        .map(step -> PlanStepOut.of(step, registry))
                        .toList());
    }
}
