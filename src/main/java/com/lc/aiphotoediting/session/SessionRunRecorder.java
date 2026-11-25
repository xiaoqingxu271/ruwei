package com.lc.aiphotoediting.session;

import com.lc.aiphotoediting.run.ToolRun;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 异步工具完成后把结果写回会话。创作页直接发起的任务没有会话，跳过。
 */
@Service
public class SessionRunRecorder {

    private static final Logger log = LoggerFactory.getLogger(SessionRunRecorder.class);

    private final SessionService sessions;

    public SessionRunRecorder(SessionService sessions) {
        this.sessions = sessions;
    }

    public void record(ToolRun run, Map<String, Object> result) {
        if (run.getSessionId() == null) {
            return;
        }
        try {
            sessions.applyRunResult(
                    run.getUserId(), run.getSessionId(), run.getTool(),
                    run.getParams(), result);
        } catch (SessionNotFoundException exception) {
            // 会话在任务执行期间被删除时，结果只留在素材库
            log.warn("任务对应的会话已不存在 run={} session={}",
                    run.getId(), run.getSessionId());
        }
    }
}
