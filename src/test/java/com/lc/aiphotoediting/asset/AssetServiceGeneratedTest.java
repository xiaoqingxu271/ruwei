package com.lc.aiphotoediting.asset;

import com.lc.aiphotoediting.config.ImageWorkGuard;
import com.lc.aiphotoediting.storage.StorageService;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AssetServiceGeneratedTest {

    private final UUID userId = UUID.randomUUID();

    @Test
    void storesGeneratedResultsAboveTheUploadByteLimit() throws IOException {
        AssetRepository repository = mock(AssetRepository.class);
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        StorageService storage = mock(StorageService.class);
        AssetService service = new AssetService(repository, storage,
                new ImageProbe(), new ImageWorkGuard());
        byte[] large = Arrays.copyOf(png(), ImageProbe.MAX_FILE_BYTES + 1024);

        Asset asset = service.createGenerated(
                userId, large, AssetKind.export, AssetSource.tool);

        assertThat(asset.getWidth()).isEqualTo(64);
        assertThat(asset.getHeight()).isEqualTo(64);
        verify(storage).put(anyString(), any(), anyLong(), anyString());
    }

    @Test
    void stillTreatsTheUploadPathAsUserInput() throws IOException {
        AssetService service = new AssetService(mock(AssetRepository.class),
                mock(StorageService.class), new ImageProbe(), new ImageWorkGuard());

        assertThatThrownBy(() -> service.createFromBytes(userId,
                Arrays.copyOf(png(), ImageProbe.MAX_FILE_BYTES + 1024),
                AssetKind.original, AssetSource.upload))
                .isInstanceOf(ImageRejectedException.class);
    }

    private static byte[] png() throws IOException {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        }
    }
}
