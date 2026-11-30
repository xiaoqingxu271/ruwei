package com.lc.aiphotoediting.batch;

import com.lc.aiphotoediting.auth.User;
import com.lc.aiphotoediting.batch.dto.BatchOut;
import com.lc.aiphotoediting.run.dto.RunOut;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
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

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/batches")
public class BatchController {

    private final BatchService batches;
    private final BatchQueryService queries;
    private final BatchExportService exports;

    public BatchController(BatchService batches, BatchQueryService queries,
                           BatchExportService exports) {
        this.batches = batches;
        this.queries = queries;
        this.exports = exports;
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

    /**
     * 下载前的轻量预检：只跑与导出一致的校验，不读对象存储。
     * 前端先调它，失败时在页面内提示；成功后再用浏览器原生导航流式下载。
     */
    @GetMapping("/{id}/export/preflight")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void exportPreflight(@AuthenticationPrincipal User user, @PathVariable UUID id) {
        exports.prepare(user.getId(), id);
    }

    /**
     * 先校验再写响应头：准备阶段的失败（未完成、无产物、总大小超限）仍走全局异常处理返回 4xx。
     * 进入流式写出后响应头已发送，磁盘读取失败或实际大小超出上限只能中断连接，
     * 浏览器会把这份不完整的 ZIP 当作下载失败。
     */
    @GetMapping("/{id}/export")
    public void export(@AuthenticationPrincipal User user, @PathVariable UUID id,
                       HttpServletResponse response) throws IOException {
        BatchExportService.BatchExport archive = exports.prepare(user.getId(), id);
        String filename = URLEncoder.encode(archive.filename(), StandardCharsets.UTF_8)
                .replace("+", "%20");
        response.setContentType("application/zip");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"" + archive.filename()
                        + "\"; filename*=UTF-8''" + filename);
        exports.write(archive, response.getOutputStream());
    }
}
