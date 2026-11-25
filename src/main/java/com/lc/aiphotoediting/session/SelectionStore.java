package com.lc.aiphotoediting.session;

import com.lc.aiphotoediting.session.dto.MarkerOut;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 选区只存 Redis：{@code selection:{sessionId}}，带 24 小时 TTL。
 * 值里只有遮罩素材 id，不把大图塞进 JSON。
 */
@Component
public class SelectionStore {

    private static final String PREFIX = "selection:";
    private static final Duration TTL = Duration.ofHours(24);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public SelectionStore(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    public Optional<StoredSelection> get(UUID sessionId) {
        try {
            String raw = redis.opsForValue().get(key(sessionId));
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(raw, StoredSelection.class));
        } catch (RuntimeException exception) {
            throw new SelectionUnavailableException("选区服务暂不可用，请稍后重试", exception);
        }
    }

    public void save(UUID sessionId, StoredSelection selection) {
        try {
            redis.opsForValue().set(key(sessionId),
                    objectMapper.writeValueAsString(selection), TTL);
        } catch (RuntimeException exception) {
            throw new SelectionUnavailableException("选区服务暂不可用，请稍后重试", exception);
        }
    }

    public void clear(UUID sessionId) {
        try {
            redis.delete(key(sessionId));
        } catch (RuntimeException exception) {
            throw new SelectionUnavailableException("选区服务暂不可用，请稍后重试", exception);
        }
    }

    private static String key(UUID sessionId) {
        return PREFIX + sessionId;
    }

    public record StoredSelection(int revision, UUID maskAssetId, List<MarkerOut> markers) {

        public StoredSelection {
            markers = markers == null ? List.of() : List.copyOf(markers);
        }
    }
}
