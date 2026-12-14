package com.xjl.pixelcrop;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RowDetectorTest {
    private static final int W = 160;
    private static final int H = 88;

    private static int[] table(int thickness, int... dividers) {
        int[] pixels = new int[W * H];
        Arrays.fill(pixels, 0xfffdfdfd);
        for (int y : dividers) {
            for (int i = y; i < y + thickness; i++) {
                Arrays.fill(pixels, W * i + 5, W * (i + 1) - 5, 0xff303030);
            }
        }
        return pixels;
    }

    @Test public void keepsBothRulesDespiteMarginsTextAndVerticalGrid() {
        int[] pixels = table(1, 0, 23, 61, 87);
        for (int y = 0; y < H; y++) {
            for (int x = 5; x < W; x += 25) pixels[y * W + x] = 0xff111111;
            if (y % 20 < 7) Arrays.fill(pixels, y * W + 10, y * W + 46, 0xff333333);
        }
        List<RowDetector.Row> rows = RowDetector.detect(pixels, W, H);
        assertEquals(3, rows.size());
        assertEquals(0, rows.get(0).top);
        assertEquals(24, rows.get(0).bottom);
        assertEquals(23, rows.get(1).top);
        assertEquals(62, rows.get(1).bottom);
        assertEquals(61, rows.get(2).top);
        assertEquals(H, rows.get(2).bottom);
    }

    @Test public void groupsMultiPixelRules() {
        List<RowDetector.Row> rows = RowDetector.detect(table(3, 3, 32, 72), W, H);
        assertEquals(2, rows.size());
        assertEquals(3, rows.get(0).top);
        assertEquals(35, rows.get(0).bottom);
        assertEquals(32, rows.get(1).top);
        assertEquals(75, rows.get(1).bottom);
    }

    @Test public void suppressesWeakEvidenceAndLargeDarkBands() {
        assertTrue(RowDetector.detect(table(1, 7, 70), W, H).isEmpty());
        assertTrue(RowDetector.detect(table(6, 1, 17, 53, 77), W, H).isEmpty());
        int[] noise = new int[W * H];
        Random random = new Random(3);
        for (int i = 0; i < noise.length; i++) noise[i] = 0xff000000 | random.nextInt();
        assertTrue(RowDetector.detect(noise, W, H).isEmpty());
    }

    @Test public void ignoresTransparencyAndInvalidInputs() {
        int[] pixels = table(1, 0, 30, 60, 87);
        for (int i = 0; i < pixels.length; i++) pixels[i] &= 0x00ffffff;
        assertTrue(RowDetector.detect(pixels, W, H).isEmpty());
        assertTrue(RowDetector.detect(new int[1], 1, 1).isEmpty());
        assertTrue(RowDetector.detect(pixels, Integer.MAX_VALUE, H).isEmpty());
        assertTrue(RowDetector.detect(null, W, H).isEmpty());
    }
}
