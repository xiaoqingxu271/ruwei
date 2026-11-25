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
        return renderer.render(userId, document, Color.WHITE);
    }
}
