package com.lc.aiphotoediting.session;

import com.lc.aiphotoediting.common.ExportRejectedException;
import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.canvas.CanvasRenderer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import com.lc.aiphotoediting.session.dto.ExportIn;
import com.lc.aiphotoediting.storage.StorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExportServiceTest {

    private final UUID userId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    @Mock
    private SessionService sessions;

    @Mock
    private CanvasRenderer renderer;

    @Mock
    private StorageService storage;

    @Mock
    private EditSession session;

    @Test
    void rejectsTheExportWhenTheRawBytesExceedTheBudget() {
        UUID assetId = UUID.randomUUID();
        Asset asset = mock(Asset.class);
        when(sessions.requireSession(sessionId, userId)).thenReturn(session);
        when(sessions.wallAssets(userId, sessionId)).thenReturn(List.of(asset));
        when(asset.getId()).thenReturn(assetId);
        when(asset.getImageFormat()).thenReturn("PNG");
        when(asset.getStorageKey()).thenReturn("asset.png");
        when(storage.get("asset.png"))
                .thenReturn(new ByteArrayInputStream(new byte[1024]));

        assertThatThrownBy(() -> service(512).pack(userId, sessionId,
                new ExportIn(List.of(assetId))))
                .isInstanceOf(ExportRejectedException.class)
                .hasMessageContaining("过大");
    }

    @Test
    void rejectsAnOversizedCanvasBeforeRendering() {
        when(sessions.requireSession(sessionId, userId)).thenReturn(session);
        when(sessions.wallAssets(userId, sessionId)).thenReturn(List.of());
        when(sessions.document(userId, sessionId))
                .thenReturn(new LayerDocument(10_000, 10_000, List.of()));

        assertThatThrownBy(() -> service(1_000_000).pack(userId, sessionId,
                new ExportIn(List.of())))
                .isInstanceOf(ExportRejectedException.class)
                .hasMessageContaining("画布");

        verifyNoInteractions(renderer);
    }

    private ExportService service(long maxBytes) {
        return new ExportService(sessions, renderer, storage,
                JsonMapper.builder().build(), maxBytes);
    }
}
