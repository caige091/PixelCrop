package com.xjl.pixelcrop;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Finds rows bounded by long, dark horizontal rules on a light background. */
public final class RowDetector {
    private RowDetector() {}

    /** Both horizontal rules are retained. Adjacent rows share the dividing rule. */
    public static final class Row {
        public final int top;
        public final int bottom; // exclusive

        private Row(int top, int bottom) {
            this.top = top;
            this.bottom = bottom;
        }
    }

    public static List<Row> detect(int[] argb, int width, int height) {
        if (width < 32 || height < 11 || argb == null || (long) width * height > argb.length) {
            return Collections.emptyList();
        }

        // Classify each scanline. Most text and vertical dividers leave enough paper visible.
        final byte rule = 1, paper = 2;
        byte[] lines = new byte[height];
        for (int y = 0, p = 0; y < height; y++) {
            int dark = 0, light = 0;
            for (int x = 0; x < width; x++) {
                int c = argb[p++];
                int luma = (77 * (c >> 16 & 255) + 150 * (c >> 8 & 255) + 29 * (c & 255)) >> 8;
                // Composite transparent pixels over white.
                int ink = (255 - luma) * (c >>> 24);
                if (ink >= 55 * 255) dark++;
                if (ink <= 35 * 255) light++;
            }
            if (dark >= width * 0.7) lines[y] = rule;
            else if (light >= width * 0.55) lines[y] = paper;
        }

        List<Row> rows = new ArrayList<>();
        int maxThickness = Math.max(3, width / 100);
        int lastTop = -1, lastEnd = 0, paperLines = 0;
        for (int y = 0; y < height; ) {
            if (lines[y] != rule) {
                if (lines[y] == paper) paperLines++;
                y++;
                continue;
            }
            int top = y;
            while (y < height && lines[y] == rule) y++;
            // Wide bands (headers, toolbars) interrupt a table rather than define rows.
            if (y - top > maxThickness) {
                lastTop = -1;
                continue;
            }
            int gap = top - lastEnd;
            int thickness = Math.max(y - top, lastEnd - lastTop);
            if (lastTop >= 0 && gap >= Math.max(4, thickness * 2) && paperLines >= gap * 0.6) {
                rows.add(new Row(lastTop, y));
            }
            lastTop = top;
            lastEnd = y;
            paperLines = 0;
        }
        // A single pair of lines is also common in non-table images.
        return rows.size() < 2 ? Collections.emptyList() : rows;
    }
}
