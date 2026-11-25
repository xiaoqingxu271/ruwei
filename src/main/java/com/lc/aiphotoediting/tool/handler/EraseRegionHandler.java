package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.tool.ToolHandler;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 局部消除：遮罩外扩 3 px，再让模型用周围背景修补，结果只合成回遮罩内。
 */
@Component
public class EraseRegionHandler implements ToolHandler {

    public static final String TOOL = "erase_region";
    private static final String SCOPED =
            "移除选中物体，用周围背景自然填补，不要改变选区以外的画面。";
    private static final String WHOLE =
            "移除画面中的物体，用周围背景自然填补。";

    private final RegionEditSupport support;

    EraseRegionHandler(RegionEditSupport support) {
        this.support = support;
    }

    @Override
    public String tool() {
        return TOOL;
    }

    @Override
    public Map<String, Object> execute(ToolRun run) {
        String asked = HandlerParams.string(run.getParams(), "prompt", null);
        String scoped = asked == null || asked.isBlank()
                ? SCOPED
                : "移除选中区域中的：" + asked + "。用周围背景自然填补，不要改变选区以外的画面。";
        String whole = asked == null || asked.isBlank()
                ? WHOLE
                : asked + "。移除它并用周围背景自然填补。";
        return support.edit(run, scoped, whole, true);
    }
}
