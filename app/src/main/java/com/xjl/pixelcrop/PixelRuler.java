package com.xjl.pixelcrop;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import com.xjl.pixelcrop.CropBounds.Edge;

/** A separate, one-pixel-per-tick control stays usable even when two edges coincide on screen. */
final class PixelRuler extends View {
    private final Ui ui;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final CropBounds crop;
    private final CropCanvas.Listener listener;
    private final int width, height;
    private Edge edge = Edge.TOP;
    private float origin;
    private int value;
    private boolean dragged;

    PixelRuler(Ui ui, ImageStore.Source source, CropBounds crop, CropCanvas.Listener listener) {
        super(ui.context);
        this.ui = ui;
        this.width = source.width;
        this.height = source.height;
        this.crop = crop;
        this.listener = listener;
        setContentDescription("左右滑动刻度尺，每格调整 1 像素");
    }

    void setEdge(Edge edge) {
        this.edge = edge;
        invalidate();
    }

    private float unit() { return ui.dp(7); }

    @Override protected void onDraw(Canvas c) {
        int low = switch(edge) {
            case LEFT, TOP -> 0;
            case RIGHT -> crop.left() + 1;
            case BOTTOM -> crop.top() + 1;
        };
        int high = switch(edge) {
            case LEFT -> crop.right() - 1;
            case TOP -> crop.bottom() - 1;
            case RIGHT -> width;
            case BOTTOM -> height;
        };
        int count = (int)(getWidth()/unit()/2);
        float mid = getHeight()/2f;
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = -count; i <= count; i++) {
            int v = crop.get(edge) + i;
            float x = getWidth()/2f + i * unit();
            boolean major = v % 5 == 0;
            int half = ui.dp(i == 0 ? 16 : major ? 10 : 5);
            boolean valid = v >= low && v <= high;
            p.setColor(i == 0 ? Ui.ACCENT : !valid ? 0xffe6e8f0 : major ? 0xff8089a5 : 0xffb8bfd2);
            p.setStrokeWidth(ui.dp(i == 0 ? 3 : 1.4f));
            c.drawLine(x, mid-half, x, mid+half, p);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                origin = e.getX();
                value = crop.get(edge);
                dragged = false;
                listener.beginChange();
            }
            case MotionEvent.ACTION_MOVE -> {
                int delta = Math.round((origin - e.getX()) / unit());
                if (delta != 0) dragged = true;
                if (crop.set(edge, value + delta)) listener.changed();
            }
            case MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                if (!dragged && e.getActionMasked() == MotionEvent.ACTION_UP) {
                    int delta = Math.round((e.getX() - getWidth()/2f) / unit());
                    if (crop.move(edge, delta)) listener.changed();
                    performClick();
                }
                listener.endChange();
            }
        }
        return true;
    }

    @Override public boolean performClick() { super.performClick(); return true; }
}
