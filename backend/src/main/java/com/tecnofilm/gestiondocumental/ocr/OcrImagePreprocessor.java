package com.tecnofilm.gestiondocumental.ocr;

import org.springframework.stereotype.Component;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentSampleModel;
import java.awt.image.DataBufferByte;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Pure-Java image preprocessing pipeline tailored for mobile photos,
 * uneven illumination/shadows, skew, and low-resolution scans prior to OCR.
 */
@Component
public class OcrImagePreprocessor {

    private static final int UPSCALE_TRIGGER_DIM_PX = 2200;
    private static final int UPSCALE_TARGET_DIM_PX = 2800;
    private static final double MAX_UPSCALE_FACTOR = 3.0;
    private static final int BORDER_PADDING_PX = 24;
    private static final int EXIF_HEADER_READ_LIMIT = 65536;

    /**
     * Generates preprocessed candidate images for OCR from an arbitrary input image.
     */
    public PreprocessedCandidates preprocessForOcr(BufferedImage inputImage, int maxDimensionPx) {
        if (inputImage == null) {
            return null;
        }
        int effectiveMaxDim = maxDimensionPx > 0 ? maxDimensionPx : 4500;
        GrayImage gray = toGrayscaleWithWhiteBackground(inputImage);
        GrayImage resized = resizeGrayForOcr(gray, effectiveMaxDim);
        GrayImage normalized = normalizeIllumination(resized);
        GrayImage deskewed = detectAndCorrectSkew(normalized);

        byte[] sharpened = applyUnsharpMask(deskewed.pixels(), deskewed.width(), deskewed.height(), 0.65);
        byte[] stretched = applyPercentileContrastStretch(sharpened);
        BufferedImage enhancedGray = toBufferedGrayWithMargin(
                stretched,
                deskewed.width(),
                deskewed.height(),
                BORDER_PADDING_PX
        );

        return new PreprocessedCandidates(enhancedGray, deskewed);
    }

    /**
     * Reads up to 64 KB from an image file to extract the JPEG EXIF Orientation tag (0x0112).
     * Returns 1 when not present or not a JPEG stream.
     */
    public int readExifOrientation(Path imagePath) {
        if (imagePath == null) {
            return 1;
        }
        byte[] buffer = new byte[EXIF_HEADER_READ_LIMIT];
        int totalRead = 0;
        try (InputStream in = Files.newInputStream(imagePath)) {
            while (totalRead < buffer.length) {
                int n = in.read(buffer, totalRead, buffer.length - totalRead);
                if (n < 0) {
                    break;
                }
                totalRead += n;
            }
        } catch (IOException ex) {
            return 1;
        }
        return readExifOrientation(buffer, totalRead);
    }

    /**
     * Extracts EXIF orientation (1..8) from JPEG APP1 header bytes.
     */
    public int readExifOrientation(byte[] data, int length) {
        if (data == null || length < 12 || (data[0] & 0xFF) != 0xFF || (data[1] & 0xFF) != 0xD8) {
            return 1;
        }
        int pos = 2;
        while (pos + 4 <= length) {
            if ((data[pos] & 0xFF) != 0xFF) {
                break;
            }
            while (pos < length && (data[pos] & 0xFF) == 0xFF) {
                pos++;
            }
            if (pos >= length) {
                break;
            }
            int marker = data[pos++] & 0xFF;
            if (marker == 0xD9 || marker == 0xDA) {
                break;
            }
            if (marker == 0x00 || (marker >= 0xD0 && marker <= 0xD7) || marker == 0x01) {
                continue;
            }
            if (pos + 2 > length) {
                break;
            }
            int segmentLen = ((data[pos] & 0xFF) << 8) | (data[pos + 1] & 0xFF);
            if (segmentLen < 2 || pos + segmentLen > length) {
                break;
            }
            if (marker == 0xE1 && segmentLen >= 16
                    && data[pos + 2] == 'E' && data[pos + 3] == 'x'
                    && data[pos + 4] == 'i' && data[pos + 5] == 'f'
                    && data[pos + 6] == 0 && data[pos + 7] == 0) {
                return parseTiffOrientation(data, pos + 8, pos + segmentLen);
            }
            pos += segmentLen;
        }
        return 1;
    }

    private int parseTiffOrientation(byte[] data, int tiffStart, int limit) {
        if (tiffStart + 8 > limit) {
            return 1;
        }
        boolean littleEndian;
        if (data[tiffStart] == 'I' && data[tiffStart + 1] == 'I') {
            littleEndian = true;
        } else if (data[tiffStart] == 'M' && data[tiffStart + 1] == 'M') {
            littleEndian = false;
        } else {
            return 1;
        }
        if (readUInt16(data, tiffStart + 2, littleEndian) != 42) {
            return 1;
        }
        long ifdOffset = readUInt32(data, tiffStart + 4, littleEndian);
        if (ifdOffset < 8 || tiffStart + ifdOffset + 2 > limit) {
            return 1;
        }
        int ifdPos = tiffStart + (int) ifdOffset;
        int entryCount = readUInt16(data, ifdPos, littleEndian);
        int cursor = ifdPos + 2;
        for (int i = 0; i < entryCount && cursor + 12 <= limit; i++, cursor += 12) {
            int tag = readUInt16(data, cursor, littleEndian);
            if (tag == 0x0112) {
                int orientation = readUInt16(data, cursor + 8, littleEndian);
                return (orientation >= 1 && orientation <= 8) ? orientation : 1;
            }
        }
        return 1;
    }

    private int readUInt16(byte[] data, int offset, boolean littleEndian) {
        return littleEndian
                ? ((data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8))
                : (((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF));
    }

    private long readUInt32(byte[] data, int offset, boolean littleEndian) {
        if (littleEndian) {
            return (data[offset] & 0xFFL)
                    | ((data[offset + 1] & 0xFFL) << 8)
                    | ((data[offset + 2] & 0xFFL) << 16)
                    | ((data[offset + 3] & 0xFFL) << 24);
        }
        return ((data[offset] & 0xFFL) << 24)
                | ((data[offset + 1] & 0xFFL) << 16)
                | ((data[offset + 2] & 0xFFL) << 8)
                | (data[offset + 3] & 0xFFL);
    }

    /**
     * Rotates/flips a decoded image according to its EXIF orientation code (1..8).
     */
    public BufferedImage applyExifOrientation(BufferedImage image, int orientation) {
        if (image == null || orientation <= 1 || orientation > 8) {
            return image;
        }
        int w = image.getWidth();
        int h = image.getHeight();
        boolean swapDims = (orientation >= 5 && orientation <= 8);
        int targetW = swapDims ? h : w;
        int targetH = swapDims ? w : h;

        AffineTransform tx = new AffineTransform();
        switch (orientation) {
            case 2 -> {
                tx.translate(w, 0);
                tx.scale(-1, 1);
            }
            case 3 -> {
                tx.translate(w, h);
                tx.rotate(Math.PI);
            }
            case 4 -> {
                tx.translate(0, h);
                tx.scale(1, -1);
            }
            case 5 -> {
                tx.rotate(Math.PI / 2.0);
                tx.scale(1, -1);
            }
            case 6 -> {
                tx.translate(h, 0);
                tx.rotate(Math.PI / 2.0);
            }
            case 7 -> {
                tx.translate(h, w);
                tx.rotate(-Math.PI / 2.0);
                tx.scale(1, -1);
            }
            case 8 -> {
                tx.translate(0, w);
                tx.rotate(-Math.PI / 2.0);
            }
            default -> {
                return image;
            }
        }

        int targetType = image.getColorModel().hasAlpha()
                ? BufferedImage.TYPE_INT_ARGB
                : BufferedImage.TYPE_INT_RGB;
        BufferedImage rotated = new BufferedImage(targetW, targetH, targetType);
        Graphics2D g = rotated.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, targetW, targetH);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(image, tx, null);
        } finally {
            g.dispose();
        }
        return rotated;
    }

    private GrayImage resizeGrayForOcr(GrayImage src, int maxDimensionPx) {
        int w = src.width();
        int h = src.height();
        int maxDim = Math.max(w, h);
        if (maxDim <= 0) {
            return src;
        }

        double scale = 1.0;
        if (maxDim < UPSCALE_TRIGGER_DIM_PX) {
            int target = Math.min(UPSCALE_TARGET_DIM_PX, maxDimensionPx);
            scale = Math.min(MAX_UPSCALE_FACTOR, (double) target / maxDim);
        } else if (maxDim > maxDimensionPx) {
            scale = (double) maxDimensionPx / maxDim;
        }

        if (Math.abs(scale - 1.0) < 0.02) {
            return src;
        }

        int targetW = Math.max(1, (int) Math.round(w * scale));
        int targetH = Math.max(1, (int) Math.round(h * scale));
        if (scale < 0.75) {
            return boxDownscaleGray(src, targetW, targetH, scale);
        }
        return catmullRomResizeGray(src, targetW, targetH, scale);
    }

    private GrayImage catmullRomResizeGray(GrayImage src, int targetW, int targetH, double scale) {
        int w = src.width();
        int h = src.height();
        byte[] pixels = src.pixels();

        int[] xIdx = new int[targetW * 4];
        double[] xWeights = new double[targetW * 4];
        prepareCatmullRomAxis(w, targetW, scale, xIdx, xWeights);

        byte[] tmp = new byte[targetW * h];
        for (int y = 0; y < h; y++) {
            int srcRow = y * w;
            int dstRow = y * targetW;
            for (int dx = 0; dx < targetW; dx++) {
                int base = dx * 4;
                double val = (pixels[srcRow + xIdx[base]] & 0xFF) * xWeights[base]
                        + (pixels[srcRow + xIdx[base + 1]] & 0xFF) * xWeights[base + 1]
                        + (pixels[srcRow + xIdx[base + 2]] & 0xFF) * xWeights[base + 2]
                        + (pixels[srcRow + xIdx[base + 3]] & 0xFF) * xWeights[base + 3];
                tmp[dstRow + dx] = (byte) clamp((int) Math.round(val), 0, 255);
            }
        }

        int[] yIdx = new int[targetH * 4];
        double[] yWeights = new double[targetH * 4];
        prepareCatmullRomAxis(h, targetH, scale, yIdx, yWeights);

        byte[] dst = new byte[targetW * targetH];
        for (int dy = 0; dy < targetH; dy++) {
            int base = dy * 4;
            int r0 = yIdx[base] * targetW;
            int r1 = yIdx[base + 1] * targetW;
            int r2 = yIdx[base + 2] * targetW;
            int r3 = yIdx[base + 3] * targetW;
            double w0 = yWeights[base];
            double w1 = yWeights[base + 1];
            double w2 = yWeights[base + 2];
            double w3 = yWeights[base + 3];
            int dstRow = dy * targetW;

            for (int dx = 0; dx < targetW; dx++) {
                double val = (tmp[r0 + dx] & 0xFF) * w0
                        + (tmp[r1 + dx] & 0xFF) * w1
                        + (tmp[r2 + dx] & 0xFF) * w2
                        + (tmp[r3 + dx] & 0xFF) * w3;
                dst[dstRow + dx] = (byte) clamp((int) Math.round(val), 0, 255);
            }
        }
        return new GrayImage(dst, targetW, targetH);
    }

    private void prepareCatmullRomAxis(int srcLen, int dstLen, double scale, int[] indices, double[] weights) {
        double invScale = 1.0 / scale;
        for (int dst = 0; dst < dstLen; dst++) {
            double srcPos = (dst + 0.5) * invScale - 0.5;
            int center = (int) Math.floor(srcPos);
            double f = srcPos - center;
            double f2 = f * f;
            double f3 = f2 * f;

            int base = dst * 4;
            indices[base] = clamp(center - 1, 0, srcLen - 1);
            indices[base + 1] = clamp(center, 0, srcLen - 1);
            indices[base + 2] = clamp(center + 1, 0, srcLen - 1);
            indices[base + 3] = clamp(center + 2, 0, srcLen - 1);

            weights[base] = -0.5 * f3 + f2 - 0.5 * f;
            weights[base + 1] = 1.5 * f3 - 2.5 * f2 + 1.0;
            weights[base + 2] = -1.5 * f3 + 2.0 * f2 + 0.5 * f;
            weights[base + 3] = 0.5 * f3 - 0.5 * f2;
        }
    }

    private GrayImage boxDownscaleGray(GrayImage src, int targetW, int targetH, double scale) {
        int w = src.width();
        int h = src.height();
        byte[] pixels = src.pixels();
        byte[] dst = new byte[targetW * targetH];
        double invScale = 1.0 / scale;

        for (int dy = 0; dy < targetH; dy++) {
            int y0 = clamp((int) Math.floor(dy * invScale), 0, h - 1);
            int y1 = clamp((int) Math.ceil((dy + 1) * invScale) - 1, y0, h - 1);
            int dstRow = dy * targetW;
            for (int dx = 0; dx < targetW; dx++) {
                int x0 = clamp((int) Math.floor(dx * invScale), 0, w - 1);
                int x1 = clamp((int) Math.ceil((dx + 1) * invScale) - 1, x0, w - 1);
                int sum = 0;
                int count = 0;
                for (int y = y0; y <= y1; y++) {
                    int row = y * w;
                    for (int x = x0; x <= x1; x++) {
                        sum += pixels[row + x] & 0xFF;
                        count++;
                    }
                }
                dst[dstRow + dx] = (byte) (count > 0 ? Math.round((double) sum / count) : 0);
            }
        }
        return new GrayImage(dst, targetW, targetH);
    }

    private GrayImage toGrayscaleWithWhiteBackground(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        byte[] gray = new byte[w * h];

        if (!src.getColorModel().hasAlpha()) {
            if (src.getType() == BufferedImage.TYPE_BYTE_GRAY) {
                byte[] raw = ((DataBufferByte) src.getRaster().getDataBuffer()).getData();
                if (raw.length == gray.length) {
                    System.arraycopy(raw, 0, gray, 0, gray.length);
                    return new GrayImage(gray, w, h);
                }
            } else if (src.getType() == BufferedImage.TYPE_3BYTE_BGR
                    && src.getRaster().getSampleModel() instanceof ComponentSampleModel csm
                    && csm.getPixelStride() == 3
                    && csm.getScanlineStride() == w * 3
                    && csm.getBandOffsets().length == 3) {
                byte[] bgr = ((DataBufferByte) src.getRaster().getDataBuffer()).getData();
                if (bgr.length >= gray.length * 3) {
                    int[] offsets = csm.getBandOffsets();
                    int rOff = offsets[0];
                    int gOff = offsets[1];
                    int bOff = offsets[2];
                    for (int i = 0, p = 0; i < gray.length; i++, p += 3) {
                        int r = bgr[p + rOff] & 0xFF;
                        int gr = bgr[p + gOff] & 0xFF;
                        int b = bgr[p + bOff] & 0xFF;
                        int lum = (2126 * r + 7152 * gr + 722 * b + 5000) / 10000;
                        gray[i] = (byte) Math.min(255, Math.max(0, lum));
                    }
                    return new GrayImage(gray, w, h);
                }
            } else if (src.getType() == BufferedImage.TYPE_INT_RGB) {
                int[] pixels = ((DataBufferInt) src.getRaster().getDataBuffer()).getData();
                if (pixels.length == gray.length) {
                    convertRgbIntsToLuminance(pixels, gray);
                    return new GrayImage(gray, w, h);
                }
            }
        }

        BufferedImage rgb = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, w, h);
            g.drawImage(src, 0, 0, null);
        } finally {
            g.dispose();
        }
        try {
            int[] pixels = ((DataBufferInt) rgb.getRaster().getDataBuffer()).getData();
            convertRgbIntsToLuminance(pixels, gray);
        } finally {
            rgb.flush();
        }
        return new GrayImage(gray, w, h);
    }

    private static void convertRgbIntsToLuminance(int[] rgbPixels, byte[] dstGray) {
        for (int i = 0; i < dstGray.length; i++) {
            int p = rgbPixels[i];
            int r = (p >> 16) & 0xFF;
            int gr = (p >> 8) & 0xFF;
            int b = p & 0xFF;
            int lum = (2126 * r + 7152 * gr + 722 * b + 5000) / 10000;
            dstGray[i] = (byte) Math.min(255, Math.max(0, lum));
        }
    }

    /**
     * Flattens shadows and uneven phone lighting using full-resolution sliding-box
     * local window statistics (~32 KB working memory, zero humongous allocations).
     */
    private GrayImage normalizeIllumination(GrayImage src) {
        int w = src.width();
        int h = src.height();
        byte[] in = src.pixels();
        byte[] out = new byte[in.length];
        int radius = clamp(Math.max(w, h) / 60, 20, 44);

        forEachLocalWindowStats(in, w, h, radius, (x, y, count, sum, sumSq) -> {
            double mean = (double) sum / count;
            double variance = Math.max(0.0, ((double) sumSq / count) - (mean * mean));
            double bg = Math.max(25.0, mean + 0.50 * Math.sqrt(variance));

            int idx = y * w + x;
            int val = in[idx] & 0xFF;
            int normalized = (int) Math.round((val / bg) * 245.0);
            out[idx] = (byte) clamp(normalized, 0, 255);
        });
        return new GrayImage(out, w, h);
    }

    /**
     * Estimates page tilt in [-4.5°, +4.5°] using horizontal projection variance and rotates back.
     */
    private GrayImage detectAndCorrectSkew(GrayImage src) {
        int w = src.width();
        int h = src.height();
        int maxDim = Math.max(w, h);
        int step = Math.max(1, maxDim / 700);
        byte[] pixels = src.pixels();

        int capacity = ((w / step) + 1) * ((h / step) + 1);
        int[] xs = new int[capacity];
        int[] ys = new int[capacity];
        int inkCount = 0;
        int sampledCount = 0;
        double cx = w / 2.0;
        double cy = h / 2.0;

        for (int y = 0; y < h; y += step) {
            int row = y * w;
            for (int x = 0; x < w; x += step) {
                sampledCount++;
                if ((pixels[row + x] & 0xFF) < 185) {
                    xs[inkCount] = (int) (x - cx);
                    ys[inkCount] = (int) (y - cy);
                    inkCount++;
                }
            }
        }

        if (inkCount < 50 || inkCount > sampledCount * 0.65) {
            return src;
        }

        double zeroVar = projectionVariance(xs, ys, inkCount, 0.0, w, h);
        double bestAngle = 0.0;
        double bestVar = zeroVar;

        for (double deg = -4.5; deg <= 4.501; deg += 0.5) {
            if (Math.abs(deg) < 0.01) {
                continue;
            }
            double var = projectionVariance(xs, ys, inkCount, deg, w, h);
            if (var > bestVar) {
                bestVar = var;
                bestAngle = deg;
            }
        }

        double coarseBest = bestAngle;
        for (double deg = coarseBest - 0.45; deg <= coarseBest + 0.451; deg += 0.15) {
            double var = projectionVariance(xs, ys, inkCount, deg, w, h);
            if (var > bestVar) {
                bestVar = var;
                bestAngle = deg;
            }
        }

        if (Math.abs(bestAngle) < 0.4 || zeroVar <= 0 || bestVar <= zeroVar * 1.03) {
            return src;
        }

        BufferedImage srcImg = toBufferedGrayDirect(pixels, w, h);
        BufferedImage rotated = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = rotated.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, w, h);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            AffineTransform tx = AffineTransform.getRotateInstance(Math.toRadians(bestAngle), cx, cy);
            g.drawImage(srcImg, tx, null);
        } finally {
            g.dispose();
            srcImg.flush();
        }

        byte[] rotatedBytes = ((DataBufferByte) rotated.getRaster().getDataBuffer()).getData();
        byte[] copy = Arrays.copyOf(rotatedBytes, rotatedBytes.length);
        rotated.flush();
        return new GrayImage(copy, w, h);
    }

    private double projectionVariance(int[] xs, int[] ys, int count, double angleDeg, int w, int h) {
        double rad = Math.toRadians(angleDeg);
        double sin = Math.sin(rad);
        double cos = Math.cos(rad);
        int halfDiag = (int) Math.ceil(Math.hypot(w, h) / 2.0) + 2;
        int binsLen = halfDiag * 2 + 1;
        int[] hist = new int[binsLen];
        int minBin = binsLen - 1;
        int maxBin = 0;

        for (int i = 0; i < count; i++) {
            int yProj = (int) Math.round(xs[i] * sin + ys[i] * cos) + halfDiag;
            if (yProj >= 0 && yProj < binsLen) {
                hist[yProj]++;
                if (yProj < minBin) {
                    minBin = yProj;
                }
                if (yProj > maxBin) {
                    maxBin = yProj;
                }
            }
        }

        int span = maxBin - minBin + 1;
        if (span <= 1) {
            return 0.0;
        }
        double sum = 0.0;
        double sumSq = 0.0;
        for (int b = minBin; b <= maxBin; b++) {
            double v = hist[b];
            sum += v;
            sumSq += v * v;
        }
        double mean = sum / span;
        return Math.max(0.0, (sumSq / span) - (mean * mean));
    }

    private byte[] applyUnsharpMask(byte[] pixels, int w, int h, double amount) {
        if (w < 3 || h < 3) {
            return Arrays.copyOf(pixels, pixels.length);
        }
        byte[] out = new byte[pixels.length];
        for (int y = 0; y < h; y++) {
            int ym1 = Math.max(0, y - 1) * w;
            int y0 = y * w;
            int yp1 = Math.min(h - 1, y + 1) * w;
            for (int x = 0; x < w; x++) {
                int xm1 = Math.max(0, x - 1);
                int xp1 = Math.min(w - 1, x + 1);

                int blur = ((pixels[ym1 + xm1] & 0xFF)
                        + 2 * (pixels[ym1 + x] & 0xFF)
                        + (pixels[ym1 + xp1] & 0xFF)
                        + 2 * (pixels[y0 + xm1] & 0xFF)
                        + 4 * (pixels[y0 + x] & 0xFF)
                        + 2 * (pixels[y0 + xp1] & 0xFF)
                        + (pixels[yp1 + xm1] & 0xFF)
                        + 2 * (pixels[yp1 + x] & 0xFF)
                        + (pixels[yp1 + xp1] & 0xFF) + 8) >> 4;

                int orig = pixels[y0 + x] & 0xFF;
                int sharp = (int) Math.round(orig + amount * (orig - blur));
                out[y0 + x] = (byte) clamp(sharp, 0, 255);
            }
        }
        return out;
    }

    private byte[] applyPercentileContrastStretch(byte[] pixels) {
        int[] hist = new int[256];
        for (byte pixel : pixels) {
            hist[pixel & 0xFF]++;
        }
        int total = pixels.length;
        int p1Target = Math.max(1, (int) Math.round(total * 0.01));
        int p85Target = Math.max(p1Target + 1, (int) Math.round(total * 0.85));

        int p1 = findPercentileBucket(hist, p1Target);
        int p85 = findPercentileBucket(hist, p85Target);
        if (p85 - p1 < 25) {
            return pixels;
        }

        double scale = 255.0 / (p85 - p1);
        for (int i = 0; i < total; i++) {
            int val = pixels[i] & 0xFF;
            int stretched = (int) Math.round((val - p1) * scale);
            pixels[i] = (byte) clamp(stretched, 0, 255);
        }
        return pixels;
    }

    private int findPercentileBucket(int[] hist, int targetCount) {
        int cumulative = 0;
        for (int i = 0; i < hist.length; i++) {
            cumulative += hist[i];
            if (cumulative >= targetCount) {
                return i;
            }
        }
        return 255;
    }

    /**
     * Applies O(W * H) Sauvola adaptive binarization using separable sliding-box sums.
     */
    private static BufferedImage binarizeSauvolaWithMargin(GrayImage src, int marginPx) {
        int w = src.width();
        int h = src.height();
        byte[] in = src.pixels();
        byte[] binary = new byte[in.length];

        int radius = clamp(Math.max(w, h) / 55, 16, 36);
        double k = 0.18;
        double dynamicRange = 128.0;

        forEachLocalWindowStats(in, w, h, radius, (x, y, count, sum, sumSq) -> {
            double mean = (double) sum / count;
            double stdDev = Math.sqrt(Math.max(0.0, ((double) sumSq / count) - (mean * mean)));
            double threshold = mean * (1.0 + k * ((stdDev / dynamicRange) - 1.0));
            int idx = y * w + x;
            int val = in[idx] & 0xFF;
            binary[idx] = (val < threshold) ? (byte) 0 : (byte) 255;
        });

        return toBufferedGrayWithMargin(binary, w, h, marginPx);
    }

    private static BufferedImage toBufferedGrayDirect(byte[] pixels, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        byte[] dst = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
        System.arraycopy(pixels, 0, dst, 0, Math.min(pixels.length, dst.length));
        return img;
    }

    private static BufferedImage toBufferedGrayWithMargin(byte[] pixels, int w, int h, int marginPx) {
        int outW = w + marginPx * 2;
        int outH = h + marginPx * 2;
        BufferedImage img = new BufferedImage(outW, outH, BufferedImage.TYPE_BYTE_GRAY);
        byte[] dst = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
        Arrays.fill(dst, (byte) 255);
        for (int y = 0; y < h; y++) {
            int srcOffset = y * w;
            int dstOffset = (y + marginPx) * outW + marginPx;
            System.arraycopy(pixels, srcOffset, dst, dstOffset, w);
        }
        return img;
    }

    private static void forEachLocalWindowStats(
            byte[] pixels,
            int w,
            int h,
            int radius,
            LocalWindowConsumer consumer
    ) {
        long[] colSum = new long[w];
        long[] colSumSq = new long[w];

        int initMaxY = Math.min(h - 1, radius);
        for (int r = 0; r <= initMaxY; r++) {
            int rowOffset = r * w;
            for (int x = 0; x < w; x++) {
                long v = pixels[rowOffset + x] & 0xFFL;
                colSum[x] += v;
                colSumSq[x] += v * v;
            }
        }

        int initMaxX = Math.min(w - 1, radius);
        for (int y = 0; y < h; y++) {
            int y0 = Math.max(0, y - radius);
            int y1 = Math.min(h - 1, y + radius);
            int rowSpan = y1 - y0 + 1;

            long winSum = 0;
            long winSumSq = 0;
            for (int i = 0; i <= initMaxX; i++) {
                winSum += colSum[i];
                winSumSq += colSumSq[i];
            }

            for (int x = 0; x < w; x++) {
                int x0 = Math.max(0, x - radius);
                int x1 = Math.min(w - 1, x + radius);
                int count = (x1 - x0 + 1) * rowSpan;
                consumer.accept(x, y, count, winSum, winSumSq);

                int addX = x + 1 + radius;
                if (addX < w) {
                    winSum += colSum[addX];
                    winSumSq += colSumSq[addX];
                }
                int removeX = x - radius;
                if (removeX >= 0) {
                    winSum -= colSum[removeX];
                    winSumSq -= colSumSq[removeX];
                }
            }

            int removeRow = y - radius;
            if (removeRow >= 0) {
                int rmOffset = removeRow * w;
                for (int x = 0; x < w; x++) {
                    long v = pixels[rmOffset + x] & 0xFFL;
                    colSum[x] -= v;
                    colSumSq[x] -= v * v;
                }
            }
            int addRow = y + 1 + radius;
            if (addRow < h) {
                int addOffset = addRow * w;
                for (int x = 0; x < w; x++) {
                    long v = pixels[addOffset + x] & 0xFFL;
                    colSum[x] += v;
                    colSumSq[x] += v * v;
                }
            }
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    @FunctionalInterface
    private interface LocalWindowConsumer {
        void accept(int x, int y, int count, long sum, long sumSq);
    }

    private record GrayImage(byte[] pixels, int width, int height) {
    }

    /**
     * Holds preprocessed OCR images and releases native image buffers via {@link #flushAll()}.
     */
    public static final class PreprocessedCandidates {

        private final BufferedImage enhancedGray;
        private final GrayImage deskewedNormalizedGray;
        private BufferedImage adaptiveBinary;

        private PreprocessedCandidates(BufferedImage enhancedGray, GrayImage deskewedNormalizedGray) {
            this.enhancedGray = enhancedGray;
            this.deskewedNormalizedGray = deskewedNormalizedGray;
        }

        public BufferedImage enhancedGray() {
            return enhancedGray;
        }

        public BufferedImage adaptiveBinary() {
            if (adaptiveBinary == null) {
                adaptiveBinary = binarizeSauvolaWithMargin(deskewedNormalizedGray, BORDER_PADDING_PX);
            }
            return adaptiveBinary;
        }

        public void flushAll() {
            if (enhancedGray != null) {
                enhancedGray.flush();
            }
            if (adaptiveBinary != null) {
                adaptiveBinary.flush();
            }
        }
    }
}
