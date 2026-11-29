package com.lc.aiphotoediting.provider;

import com.lc.aiphotoediting.config.ImageProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;

/**
 * Agnes AI 的 OpenAI 风格图像接口（agnes-image-2.5-flash）。
 * 文生图与图生图共用 /images/generations；一次请求返回一张图，批量时并发多次调用。
 * 文档：https://www.agnes-ai.com/zh-Hans/docs/agnes-image-25-flash
 */
public class AgnesImageProvider implements ImageProvider {

    private static final List<String> SUPPORTED_RATIOS = List.of(
            "1:1", "3:4", "4:3", "16:9", "9:16", "2:3", "3:2", "21:9");

    private static final int MAX_CONCURRENCY = 3;
    private static final String DEFAULT_BASE_URL = "https://apihub.agnes-ai.com/v1";
    private static final String DEFAULT_MODEL = "agnes-image-2.5-flash";
    private static final String DEFAULT_SIZE = "2K";

    private final String model;
    private final String sizeTier;
    private final RestClient api;
    private final RestClient downloader;
    private final ObjectMapper objectMapper;

    public AgnesImageProvider(ImageProperties.Agnes config, ObjectMapper objectMapper) {
        if (config == null || config.apiKey() == null || config.apiKey().isBlank()) {
            throw new ProviderException("未配置 app.image.agnes.api-key");
        }

        String baseUrl = blankToDefault(config.baseUrl(), DEFAULT_BASE_URL);
        this.model = blankToDefault(config.model(), DEFAULT_MODEL);
        this.sizeTier = blankToDefault(config.size(), DEFAULT_SIZE);
        this.objectMapper = objectMapper;

        this.api = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + config.apiKey())
                .requestFactory(requestFactory(Duration.ofSeconds(300)))
                .build();
        this.downloader = RestClient.builder()
                .requestFactory(requestFactory(Duration.ofSeconds(120)))
                .build();
    }

    @Override
    public String name() {
        return "agnes";
    }

    @Override
    public List<byte[]> generate(GenerateRequest request, ProgressCallback onProgress) {
        ProgressCallback progress = ProgressCallback.orNone(onProgress);
        progress.report(1, "提交生成");

        return batch(request.count(), index -> {
            Map<String, Object> body = baseBody(
                    request.prompt(), request.negativePrompt(), request.width(), request.height());
            if (!request.references().isEmpty()) {
                body.put("extra_body", extraBody(request.references()));
            } else {
                body.put("extra_body", Map.of("response_format", "b64_json"));
            }
            byte[] raw = call(body);
            return ImageOps.normalize(raw, request.width(), request.height());
        }, progress);
    }

    @Override
    public List<byte[]> edit(EditRequest request, ProgressCallback onProgress) {
        ProgressCallback progress = ProgressCallback.orNone(onProgress);
        int width = request.width() != null ? request.width() : widthOf(request.image());
        int height = request.height() != null ? request.height() : heightOf(request.image());
        progress.report(1, "提交编辑");

        return batch(request.count(), index -> {
            Map<String, Object> body = baseBody(
                    request.prompt(), request.negativePrompt(), width, height);
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("image", List.of(ImageOps.dataUri(request.image())));
            extra.put("response_format", "b64_json");
            body.put("extra_body", extra);
            byte[] raw = call(body);
            return ImageOps.normalize(raw, width, height);
        }, progress);
    }

    @Override
    public byte[] upscale(byte[] image, int scale, ProgressCallback onProgress) {
        if (scale < 1 || scale > 8) {
            throw new IllegalArgumentException("放大倍数需在 1–8 之间");
        }
        ProgressCallback progress = ProgressCallback.orNone(onProgress);
        progress.report(40, "放大画幅");

        java.awt.image.BufferedImage source = ImageOps.decode(image);
        int width = source.getWidth() * scale;
        int height = source.getHeight() * scale;
        if (!ImageOps.upscaleFits(source.getWidth(), source.getHeight(), scale)) {
            throw new ProviderException("放大后像素总量过大");
        }

        byte[] enlarged = ImageOps.resize(image, width, height);
        progress.report(90, "保存结果");
        return enlarged;
    }

    private List<byte[]> batch(int count, IntFunction<byte[]> task, ProgressCallback progress) {
        List<byte[]> images = new ArrayList<>(count);
        if (count == 1) {
            images.add(task.apply(0));
            progress.report(100, "生成第 1 / 1 张");
            return images;
        }

        int concurrency = Math.min(count, MAX_CONCURRENCY);
        try (ExecutorService pool = Executors.newFixedThreadPool(
                concurrency, Thread.ofVirtual().name("agnes-image-", 0).factory())) {
            List<Future<byte[]>> futures = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                int taskIndex = index;
                futures.add(pool.submit(() -> task.apply(taskIndex)));
            }
            for (int index = 0; index < count; index++) {
                images.add(await(futures.get(index)));
                progress.report(
                        (int) Math.round((index + 1) * 100.0 / count),
                        "生成第 " + (index + 1) + " / " + count + " 张");
            }
        }
        return images;
    }

    private static byte[] await(Future<byte[]> future) {
        try {
            return future.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ProviderException("生成被中断", exception);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof ProviderException providerException) {
                throw providerException;
            }
            throw new ProviderException("生成失败", cause);
        }
    }

    Map<String, Object> baseBody(String prompt, String negativePrompt, int width, int height) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("prompt", withNegative(prompt, negativePrompt));
        body.put("size", sizeTier);
        body.put("ratio", nearestRatio(width, height));
        return body;
    }

    private static Map<String, Object> extraBody(List<byte[]> references) {
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("image", references.stream().map(ImageOps::dataUri).toList());
        extra.put("response_format", "b64_json");
        return extra;
    }

    private byte[] call(Map<String, Object> body) {
        try {
            String raw = api.post()
                    .uri("/images/generations")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(objectMapper.writeValueAsString(body))
                    .retrieve()
                    .body(String.class);
            return parseImage(raw);
        } catch (RestClientResponseException exception) {
            throw new ProviderException(
                    "图片模型调用失败（" + exception.getStatusCode().value() + "）："
                            + snippet(exception.getResponseBodyAsString()), exception);
        } catch (ProviderException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new ProviderException("图片模型服务不可用", exception);
        }
    }

    private byte[] parseImage(String raw) {
        JsonNode root = objectMapper.readTree(raw);
        JsonNode data = root.path("data");
        if (!data.isArray() || data.isEmpty()) {
            String message = root.path("message").asText("");
            String error = root.path("error").path("message").asText("");
            String detail = !message.isBlank() ? message : error;
            throw new ProviderException(detail.isBlank() ? "图片模型未返回图片" : "图片模型调用失败：" + detail);
        }

        JsonNode item = data.get(0);
        String base64 = item.path("b64_json").asText("");
        if (!base64.isBlank()) {
            return Base64.getDecoder().decode(base64);
        }

        String url = item.path("url").asText("");
        if (url.isBlank()) {
            throw new ProviderException("图片模型未返回图片");
        }
        try {
            return downloader.get().uri(url).retrieve().body(byte[].class);
        } catch (RestClientResponseException exception) {
            throw new ProviderException("下载生成结果失败（" + exception.getStatusCode().value() + "）", exception);
        } catch (RuntimeException exception) {
            throw new ProviderException("下载生成结果失败", exception);
        }
    }

    /**
     * 模型只支持固定比例，4:5 等比例取最接近的 3:4，返回后再按交付尺寸裁切。
     */
    static String nearestRatio(int width, int height) {
        if (width <= 0 || height <= 0) {
            return "1:1";
        }
        double target = (double) width / height;
        String best = "1:1";
        double bestDistance = Double.MAX_VALUE;
        for (String value : SUPPORTED_RATIOS) {
            String[] parts = value.split(":");
            double candidate = Double.parseDouble(parts[0]) / Double.parseDouble(parts[1]);
            double distance = Math.abs(Math.log(target / candidate));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = value;
            }
        }
        return best;
    }

    private static String withNegative(String prompt, String negativePrompt) {
        if (negativePrompt == null || negativePrompt.isBlank()) {
            return prompt;
        }
        return prompt + "\n避免出现：" + negativePrompt;
    }

    private static int widthOf(byte[] image) {
        return ImageOps.decode(image).getWidth();
    }

    private static int heightOf(byte[] image) {
        return ImageOps.decode(image).getHeight();
    }

    private static SimpleClientHttpRequestFactory requestFactory(Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(readTimeout);
        return factory;
    }

    private static String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.strip();
    }

    static String snippet(String body) {
        if (body == null || body.isBlank()) {
            return "无响应内容";
        }
        String flat = body.replaceAll("\\s+", " ").strip();
        return flat.length() <= 200 ? flat : flat.substring(0, 200) + "…";
    }
}
