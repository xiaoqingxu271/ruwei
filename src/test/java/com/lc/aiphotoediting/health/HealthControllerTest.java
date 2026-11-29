package com.lc.aiphotoediting.health;

import com.lc.aiphotoediting.storage.StorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HealthControllerTest {

    @Mock
    private JdbcTemplate jdbc;

    @Mock
    private StorageService storage;

    @Mock
    private StringRedisTemplate redis;

    @Mock
    private RedisConnectionFactory connectionFactory;

    @Mock
    private RedisConnection connection;

    @Test
    void reusesOneSnapshotWithinTheCacheWindow() {
        when(jdbc.queryForObject(eq("select 1"), eq(Integer.class))).thenReturn(1);
        when(redis.getConnectionFactory()).thenReturn(connectionFactory);
        when(connectionFactory.getConnection()).thenReturn(connection);
        when(connection.ping()).thenReturn("PONG");
        HealthController controller = new HealthController(jdbc, storage, redis);

        Map<String, String> first = controller.health();
        Map<String, String> second = controller.health();

        assertThat(first)
                .containsEntry("api", "ok")
                .containsEntry("database", "ok")
                .containsEntry("storage", "ok")
                .containsEntry("redis", "ok");
        assertThat(second).isEqualTo(first);
        // 未登录也能访问的探针只允许每 30 秒真正打一次下游
        verify(jdbc, times(1)).queryForObject(eq("select 1"), eq(Integer.class));
        verify(storage, times(1)).ensureBucket();
        verify(connectionFactory, times(1)).getConnection();
        verify(connection).ping();
        verify(connection).close();
        verify(redis, times(1)).getConnectionFactory();
    }
}
