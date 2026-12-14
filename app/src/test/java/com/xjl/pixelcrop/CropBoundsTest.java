package com.xjl.pixelcrop;

import static com.xjl.pixelcrop.CropBounds.Edge.*;
import static org.junit.Assert.*;

import org.junit.Test;

public class CropBoundsTest {
    private final CropBounds crop = new CropBounds(1022, 162);

    @Test public void keepsOnlyLastTableRow() {
        assertFalse(crop.reset());
        assertTrue(crop.set(TOP, 99));
        assertTrue(crop.move(BOTTOM, -13));
        assertRect(0, 99, 1022, 149);
        assertEquals(1022, crop.width());
        assertEquals(50, crop.height());
        assertFalse(crop.setRect(0, 99, 1022, 149));
        assertTrue(crop.reset());
        assertRect(0, 0, 1022, 162);
    }

    @Test public void oppositeEdgesStayFixedEvenAtOnePixel() {
        crop.setRect(10, 20, 50, 60);
        assertTrue(crop.set(LEFT, 100));
        assertTrue(crop.set(BOTTOM, 0));
        assertRect(49, 20, 50, 21);
        assertEquals(1, crop.width());
        assertEquals(1, crop.height());
        assertFalse(crop.move(RIGHT, -1));
        assertFalse(crop.move(TOP, 1));
        assertTrue(crop.move(TOP, -1));
        assertTrue(crop.move(RIGHT, 1));
        assertRect(49, 19, 51, 21);
    }

    @Test public void clampsLargeDeltasWithoutOverflow() {
        crop.setRect(10, 20, 50, 60);
        crop.move(LEFT, Integer.MIN_VALUE);
        crop.move(TOP, Integer.MIN_VALUE);
        crop.move(RIGHT, Integer.MAX_VALUE);
        crop.move(BOTTOM, Integer.MAX_VALUE);
        assertRect(0, 0, 1022, 162);
    }

    @Test public void translatesWithoutResizing() {
        crop.setRect(10, 20, 50, 60);
        assertTrue(crop.translate(5, -10));
        assertRect(15, 10, 55, 50);
        assertTrue(crop.translate(Integer.MAX_VALUE, Integer.MIN_VALUE));
        assertRect(982, 0, 1022, 40);
        assertFalse(crop.translate(1, -1));
        assertTrue(crop.translate(-2000, 2000));
        assertRect(0, 122, 40, 162);
    }

    @Test public void onePixelSourceCannotBeReducedOrMoved() {
        CropBounds pixel = new CropBounds(1, 1);
        for (CropBounds.Edge edge : CropBounds.Edge.values()) {
            assertFalse(pixel.move(edge, -1));
            assertFalse(pixel.move(edge, 1));
        }
        assertFalse(pixel.translate(10, 10));
    }

    @Test public void rejectsInvalidRectanglesWithoutChangingCrop() {
        assertThrows(IllegalArgumentException.class, () -> new CropBounds(0, 10));
        assertThrows(IllegalArgumentException.class, () -> new CropBounds(10, -1));
        assertThrows(IllegalArgumentException.class, () -> crop.setRect(1, 2, 1, 10));
        assertThrows(IllegalArgumentException.class, () -> crop.setRect(1, 2, 5, 1));
        assertThrows(IllegalArgumentException.class, () -> crop.setRect(-1, 0, 50, 50));
        assertThrows(IllegalArgumentException.class, () -> crop.setRect(0, 0, 1022, 163));
        assertRect(0, 0, 1022, 162);
    }

    private void assertRect(int left, int top, int right, int bottom) {
        assertEquals(left, crop.left());
        assertEquals(top, crop.top());
        assertEquals(right, crop.right());
        assertEquals(bottom, crop.bottom());
    }
}
