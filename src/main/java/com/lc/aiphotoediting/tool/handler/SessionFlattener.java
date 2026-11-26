package com.lc.aiphotoediting.tool.handler;

import com.lc.aiphotoediting.canvas.CanvasRenderer;
import com.lc.aiphotoediting.canvas.LayerDocument;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.util.UUID;

/**
 * 把当前画布拍平成白底 PNG，交给生成模型或超分。
 */
@Component
public class SessionFlattener {

    private final CanvasRenderer renderer;

    public SessionFlattener(CanvasRenderer renderer) {
        this.renderer = renderer;
    }

    public byte[] flatten(UUID userId, LayerDocument document) {
        return flatten(userId, document, true);
    }

    /**
     * 提升物体时排除文字层，避免把文字烘进抠出的物体。
     */
    public byte[] flatten(UUID userId, LayerDocument document, boolean includeText) {
        return renderer.render(userId, document, Color.WHITE, includeText);
    }
}
