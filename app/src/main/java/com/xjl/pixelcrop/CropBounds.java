package com.xjl.pixelcrop;

/** Source pixel coordinates, with exclusive right and bottom edges. */
public final class CropBounds {
    public enum Edge { LEFT, TOP, RIGHT, BOTTOM }

    private final int imageWidth;
    private final int imageHeight;
    private int left, top, right, bottom;

    public CropBounds(int imageWidth, int imageHeight) {
        if (imageWidth <= 0 || imageHeight <= 0) {
            throw new IllegalArgumentException("Image dimensions must be positive");
        }
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
        reset();
    }

    public int left() { return left; }
    public int top() { return top; }
    public int right() { return right; }
    public int bottom() { return bottom; }
    public int width() { return right - left; }
    public int height() { return bottom - top; }

    public int get(Edge edge) {
        return switch (edge) {
            case LEFT -> left;
            case TOP -> top;
            case RIGHT -> right;
            case BOTTOM -> bottom;
        };
    }

    public boolean set(Edge edge, int position) {
        return switch (edge) {
            case LEFT -> setRect(clamp(position, 0, right - 1), top, right, bottom);
            case TOP -> setRect(left, clamp(position, 0, bottom - 1), right, bottom);
            case RIGHT -> setRect(left, top, clamp(position, left + 1, imageWidth), bottom);
            case BOTTOM -> setRect(left, top, right, clamp(position, top + 1, imageHeight));
        };
    }

    public boolean move(Edge edge, int delta) {
        return set(edge, clamp((long) get(edge) + delta, 0, Integer.MAX_VALUE));
    }

    public boolean setRect(int left, int top, int right, int bottom) {
        if (left < 0 || left >= right || right > imageWidth
                || top < 0 || top >= bottom || bottom > imageHeight) {
            throw new IllegalArgumentException("Crop must contain at least one pixel inside the image");
        }
        if (this.left == left && this.top == top && this.right == right && this.bottom == bottom) {
            return false;
        }
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        return true;
    }

    public boolean reset() {
        return setRect(0, 0, imageWidth, imageHeight);
    }

    public boolean translate(int dx, int dy) {
        int x = clamp(dx, -left, imageWidth - right);
        int y = clamp(dy, -top, imageHeight - bottom);
        return setRect(left + x, top + y, right + x, bottom + y);
    }

    private static int clamp(long value, int min, int max) {
        return (int) Math.max(min, Math.min(max, value));
    }
}
