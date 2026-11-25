package com.lc.aiphotoediting.canvas;

/**
 * 参数合法但无法应用到当前画布，例如图层不存在、裁剪区域过小。
 */
public class CanvasToolException extends RuntimeException {

    public CanvasToolException(String message) {
        super(message);
    }
}
