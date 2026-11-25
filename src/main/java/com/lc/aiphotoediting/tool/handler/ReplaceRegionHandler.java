package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.run.ToolRun;
import com.lc.aiphotoediting.tool.ToolException;
import com.lc.aiphotoediting.tool.ToolHandler;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 局部替换：提示词强调只改选中区域，结果羽化后合成回图层。
 */
@Component
public class ReplaceRegionHandler implements ToolHandler {

    public static final String TOOL = "replace_region";

    private final RegionEditSupport support;

    ReplaceRegionHandler(RegionEditSupport support) {
        this.support = support;
    }

    @Override
    public String tool() {
        return TOOL;
    }

    @Override
    public Map<String, Object> execute(ToolRun run) {
        String what = HandlerParams.string(run.getParams(), "prompt", null);
        if (what == null || what.isBlank()) {
            throw new ToolException("请说明要把选区改成什么");
        }
        String scoped = "只改选中区域：" + what
                + "。选区外的主体、光线和背景必须保持原样。";
        String whole = what + "。保持构图、透视与画幅不变，透明区域仍然透明。";
        return support.edit(run, scoped, whole, false);
    }
}
