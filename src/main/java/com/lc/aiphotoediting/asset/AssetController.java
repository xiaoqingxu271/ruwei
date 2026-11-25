package com.lc.aiphotoediting.asset;

import com.lc.aiphotoediting.asset.dto.AssetOut;
import com.lc.aiphotoediting.asset.dto.LibraryGroupOut;
import com.lc.aiphotoediting.auth.User;
import com.lc.aiphotoediting.storage.StorageService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/assets")
public class AssetController {

    private static final String ORPHAN_TITLE = "未归入会话";

    private final AssetService assetService;
    private final StorageService storageService;

    public AssetController(AssetService assetService, StorageService storageService) {
        this.assetService = assetService;
        this.storageService = storageService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AssetOut upload(
            @AuthenticationPrincipal User user,
            @RequestParam("file") MultipartFile file
    ) {
        if (file.isEmpty()) {
            throw new ImageRejectedException("文件为空");
        }
        if (file.getSize() > ImageProbe.MAX_FILE_BYTES) {
            throw new FileTooLargeException();
        }

        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException exception) {
            throw new ImageRejectedException("读取上传文件失败");
        }

        Asset asset = assetService.createFromBytes(
                user.getId(), data, AssetKind.original, AssetSource.upload);
        return AssetOut.from(asset, storageService);
    }

    @GetMapping
    public List<AssetOut> list(
            @AuthenticationPrincipal User user,
            @RequestParam(defaultValue = "50") int limit
    ) {
        return assetService.listForUser(user.getId(), clamp(limit)).stream()
                .map(asset -> AssetOut.from(asset, storageService))
                .toList();
    }

    @GetMapping("/library")
    public List<LibraryGroupOut> library(
            @AuthenticationPrincipal User user,
            @RequestParam(defaultValue = "50") int limit
    ) {
        List<Asset> visible = assetService.listVisibleForUser(user.getId(), clamp(limit));
        if (visible.isEmpty()) {
            return List.of();
        }

        Asset cover = visible.get(0);
        List<AssetOut> outputs = visible.stream()
                .map(asset -> AssetOut.from(asset, storageService))
                .toList();
        return List.of(new LibraryGroupOut(
                null,
                ORPHAN_TITLE,
                cover.getCreatedAt(),
                AssetOut.from(cover, storageService),
                outputs));
    }

    @GetMapping("/{id}")
    public AssetOut get(
            @AuthenticationPrincipal User user,
            @PathVariable UUID id
    ) {
        return AssetOut.from(assetService.getForUser(id, user.getId()), storageService);
    }

    private static int clamp(int limit) {
        return Math.max(1, Math.min(limit, 200));
    }
}
