package com.lc.aiphotoediting.run;

import com.lc.aiphotoediting.asset.AssetService;
import com.lc.aiphotoediting.queue.RunQueue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GenerationServiceCancelTest {

    private final UUID userId = UUID.randomUUID();
    private final UUID runId = UUID.randomUUID();

    @Mock
    private ToolRunService runs;

    @Mock
    private ToolRun run;

    @Test
    void cancelsAnActiveRun() {
        when(runs.get(runId, userId)).thenReturn(run);
        when(run.getStatus()).thenReturn(RunStatus.running);
        when(runs.cancel(runId)).thenReturn(run);

        assertThat(service().cancel(userId, runId)).isSameAs(run);
        verify(runs).cancel(runId);
    }

    @Test
    void keepsTerminalRunsUntouched() {
        when(runs.get(runId, userId)).thenReturn(run);
        when(run.getStatus()).thenReturn(RunStatus.succeeded);

        assertThat(service().cancel(userId, runId)).isSameAs(run);
        verify(runs, never()).cancel(runId);
    }

    private GenerationService service() {
        return new GenerationService(runs, org.mockito.Mockito.mock(AssetService.class),
                org.mockito.Mockito.mock(RunQueue.class),
                org.mockito.Mockito.mock(RunQuotaService.class));
    }
}
