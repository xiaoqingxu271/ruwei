package com.lc.aiphotoediting.pixels;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.FloatBuffer;
import java.nio.file.Path;
import java.util.Map;

/**
 * U2Net 显著图抠图：缩放到 320×320 推理，输出单通道显著性图，
 * 反归一化后双线性放大回原尺寸作为 alpha。
 *
 * <p>模型输入输出与 rembg 的 u2netp.onnx 一致：输入 name 由模型决定，
 * 取第一个输出（d0）作为主体概率图。
 */
final class U2NetMatte implements AutoCloseable {

    static final int INPUT_SIZE = 320;

    private static final float[] MEAN = {0.485f, 0.456f, 0.406f};
    private static final float[] STD = {0.229f, 0.224f, 0.225f};

    private final OrtSession session;
    private final String inputName;

    private U2NetMatte(OrtSession session, String inputName) {
        this.session = session;
        this.inputName = inputName;
    }

    static U2NetMatte load(Path modelPath, int threads) throws OrtException {
        OrtEnvironment environment = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        try {
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            if (threads > 0) {
                options.setIntraOpNumThreads(threads);
            }
            OrtSession session = environment.createSession(modelPath.toString(), options);
            return new U2NetMatte(session, session.getInputNames().iterator().next());
        } finally {
            options.close();
        }
    }

    byte[] removeBackground(byte[] data) {
        BufferedImage source = ImagePixels.toArgb(data);
        int width = source.getWidth();
        int height = source.getHeight();
        float[] input = preprocess(source);

        try (OnnxTensor tensor = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(),
                FloatBuffer.wrap(input), new long[]{1, 3, INPUT_SIZE, INPUT_SIZE});
             OrtSession.Result result = session.run(Map.of(inputName, tensor))) {
            float[] saliency = saliency(result);
            return applyAlpha(source, resize(saliency, INPUT_SIZE, INPUT_SIZE, width, height));
        } catch (OrtException exception) {
            throw new IllegalStateException("U2Net 推理失败", exception);
        }
    }

    /** 图像 → 归一化 CHW 浮点数组（ImageNet 均值方差）。 */
    static float[] preprocess(BufferedImage source) {
        BufferedImage scaled = new BufferedImage(INPUT_SIZE, INPUT_SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = scaled.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING,
                    RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, INPUT_SIZE, INPUT_SIZE, null);
        } finally {
            graphics.dispose();
        }

        int[] pixels = scaled.getRGB(0, 0, INPUT_SIZE, INPUT_SIZE, null, 0, INPUT_SIZE);
        int plane = INPUT_SIZE * INPUT_SIZE;
        float[] chw = new float[3 * plane];
        for (int index = 0; index < pixels.length; index++) {
            int pixel = pixels[index];
            chw[index] = normalize((pixel >> 16) & 0xFF, 0);
            chw[plane + index] = normalize((pixel >> 8) & 0xFF, 1);
            chw[2 * plane + index] = normalize(pixel & 0xFF, 2);
        }
        return chw;
    }

    private static float normalize(int channel, int index) {
        return (channel / 255f - MEAN[index]) / STD[index];
    }

    /** 取第一个输出的第一张图，按 min-max 拉到 0–1。 */
    private static float[] saliency(OrtSession.Result result) {
        OnnxTensor output = (OnnxTensor) result.get(0);
        FloatBuffer buffer = output.getFloatBuffer();
        if (buffer == null) {
            throw new IllegalStateException("U2Net 输出不是浮点张量");
        }
        buffer.rewind();
        int size = INPUT_SIZE * INPUT_SIZE;
        if (buffer.remaining() < size) {
            throw new IllegalStateException("U2Net 输出尺寸不符：" + buffer.remaining());
        }

        float[] values = new float[size];
        buffer.get(values);
        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        for (float value : values) {
            min = Math.min(min, value);
            max = Math.max(max, value);
        }
        float span = max - min;
        if (span <= 1e-6f) {
            return new float[size];
        }
        for (int index = 0; index < size; index++) {
            values[index] = (values[index] - min) / span;
        }
        return values;
    }

    static float[] resize(float[] source, int sourceWidth, int sourceHeight,
                          int width, int height) {
        if (sourceWidth == width && sourceHeight == height) {
            return source.clone();
        }
        float[] target = new float[width * height];
        double scaleX = (double) sourceWidth / width;
        double scaleY = (double) sourceHeight / height;
        for (int y = 0; y < height; y++) {
            double sourceY = (y + 0.5) * scaleY - 0.5;
            int top = (int) Math.floor(sourceY);
            double blendY = sourceY - top;
            if (top < 0) {
                top = 0;
                blendY = 0;
            }
            int bottom = Math.min(sourceHeight - 1, top + 1);
            if (top >= sourceHeight) {
                top = sourceHeight - 1;
                bottom = top;
                blendY = 0;
            }
            for (int x = 0; x < width; x++) {
                double sourceX = (x + 0.5) * scaleX - 0.5;
                int left = (int) Math.floor(sourceX);
                double blendX = sourceX - left;
                if (left < 0) {
                    left = 0;
                    blendX = 0;
                }
                int right = Math.min(sourceWidth - 1, left + 1);
                if (left >= sourceWidth) {
                    left = sourceWidth - 1;
                    right = left;
                    blendX = 0;
                }
                float upper = (float) (source[top * sourceWidth + left] * (1 - blendX)
                        + source[top * sourceWidth + right] * blendX);
                float lower = (float) (source[bottom * sourceWidth + left] * (1 - blendX)
                        + source[bottom * sourceWidth + right] * blendX);
                target[y * width + x] = (float) (upper * (1 - blendY) + lower * blendY);
            }
        }
        return target;
    }

    /** 显著性图作为 alpha，并保留原图已有的透明区域。 */
    static byte[] applyAlpha(BufferedImage source, float[] alpha) {
        int width = source.getWidth();
        int height = source.getHeight();
        int[] pixels = source.getRGB(0, 0, width, height, null, 0, width);
        for (int index = 0; index < pixels.length; index++) {
            int value = Math.round(Math.max(0f, Math.min(1f, alpha[index])) * 255);
            int original = (pixels[index] >>> 24) & 0xFF;
            value = value * original / 255;
            pixels[index] = (value << 24) | (pixels[index] & 0x00FFFFFF);
        }
        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        output.setRGB(0, 0, width, height, pixels, 0, width);
        return ImagePixels.png(output);
    }

    @Override
    public void close() {
        try {
            session.close();
        } catch (OrtException exception) {
            // 关闭失败不影响进程退出
        }
    }
}
