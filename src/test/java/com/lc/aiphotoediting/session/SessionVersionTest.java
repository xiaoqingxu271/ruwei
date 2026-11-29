package com.lc.aiphotoediting.session;

import com.lc.aiphotoediting.asset.Asset;
import com.lc.aiphotoediting.asset.AssetKind;
import com.lc.aiphotoediting.asset.AssetRepository;
import com.lc.aiphotoediting.asset.AssetSource;
import com.lc.aiphotoediting.auth.User;
import com.lc.aiphotoediting.auth.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 验证 edit_sessions.version 真的参与 UPDATE 条件：基于旧版本加载的实体不能覆盖新版本。
 */
@SpringBootTest
@ActiveProfiles("test")
class SessionVersionTest {

    @Autowired
    private UserRepository users;

    @Autowired
    private AssetRepository assets;

    @Autowired
    private EditSessionRepository sessions;

    @Test
    void staleSessionWriteIsRejected() {
        UUID userId = users.save(new User(
                "ver_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12), "hash")).getId();
        Asset asset = assets.save(new Asset(
                UUID.randomUUID(), userId, AssetKind.original, AssetSource.upload,
                "users/" + userId + "/version-test.png", "PNG", 64, 64, 128, false));
        UUID sessionId = UUID.randomUUID();
        sessions.save(new EditSession(
                sessionId, userId, "初始标题", asset.getId(), asset.getId(), 1, 1,
                Map.of("width", 64, "height", 64, "layers", List.of())));

        EditSession stale = sessions.findById(sessionId).orElseThrow();
        EditSession fresh = sessions.findById(sessionId).orElseThrow();
        fresh.setTitle("第一次修改");
        sessions.saveAndFlush(fresh);

        stale.setTitle("基于旧版本的修改");

        assertThatThrownBy(() -> sessions.saveAndFlush(stale))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }
}
