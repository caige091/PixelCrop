package com.xjl.pixelcrop;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;

import com.xjl.pixelcrop.CropBounds.Edge;
import java.util.ArrayList;
import java.util.List;

import static com.xjl.pixelcrop.CropBounds.Edge.*;
import static java.lang.Math.*;

/** Transforms only the view. Bounds always stay in the original, upright pixel space. */
final class CropCanvas extends View {
    interface Listener {
        void select(Edge edge);
        void beginChange();
        void changed();
        void endChange();
    }

    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint();
    private final RectF image = new RectF(), selection = new RectF();
    private final float d = getResources().getDisplayMetrics().density;
    private final int slop;
    private final GestureDetector taps;
    private final ScaleGestureDetector pinch;
    private final Bitmap bitmap;
    private final int width, height;
    private final CropBounds bounds;
    private final Listener listener;
    private final boolean preview;
    private float scale, base, x0, y0, startX, startY, anchorX, anchorY, prevX, prevY;
    private final Rect initial = new Rect();
    private final List<Rect> sideHandles = new ArrayList<>(2);
    private Edge active = TOP, dragging;
    private boolean moving, multiTouch, started;

    CropCanvas(Context context, ImageStore.Source source, CropBounds bounds, Listener listener) {
        super(context);
        this.listener = listener;
        preview = listener == null;
        this.bounds = bounds;
        bitmap = source.preview;
        width = source.width;
        height = source.height;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setBackgroundColor(Ui.DARK);
        setContentDescription(preview ? "裁剪预览，可双指放大" : "拖动边线裁剪，双指缩放，双击放大或还原");
        taps = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (scale > base * 1.01f) fit();
                else zoom(3.5f, e.getX(), e.getY(), getWidth() / 2f, getHeight() / 2f);
                multiTouch = true;
                return true;
            }
        });
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector s) {
                prevX = s.getFocusX();
                prevY = s.getFocusY();
                return true;
            }
            @Override public boolean onScale(ScaleGestureDetector s) {
                zoom(s.getScaleFactor(), prevX, prevY, s.getFocusX(), s.getFocusY());
                prevX = s.getFocusX();
                prevY = s.getFocusY();
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
    }

    void setEdge(Edge e) { active = e; invalidate(); }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) { fit(); }

    void fit() {
        int w = preview ? bounds.width() : width, h = preview ? bounds.height() : height;
        float pad = (preview ? 10 : 18) * d;
        base = scale = max(0.00001f, min((getWidth() - 2 * pad) / w, (getHeight() - 2 * pad) / h));
        x0 = (getWidth() - scale * w) / 2 - (preview ? scale * bounds.left() : 0);
        y0 = (getHeight() - scale * h) / 2 - (preview ? scale * bounds.top() : 0);
        invalidate();
    }

    private void zoom(float factor, float fromX, float fromY, float toX, float toY) {
        float next = max(base, min(scale * factor, max(base * 4, 28 * d)));
        x0 = toX + (x0 - fromX) * next / scale;
        y0 = toY + (y0 - fromY) * next / scale;
        scale = next;
        constrainPan();
    }

    private void constrainPan() {
        float left = preview ? bounds.left() * scale : 0;
        float top = preview ? bounds.top() * scale : 0;
        x0 = limit(x0 + left, (preview ? bounds.width() : width) * scale, getWidth()) - left;
        y0 = limit(y0 + top, (preview ? bounds.height() : height) * scale, getHeight()) - top;
        invalidate();
    }

    private float limit(float origin, float size, float available) {
        float margin = 18 * d;
        return size < available - 2 * margin ? (available - size) / 2
                : min(margin, max(available - size - margin, origin));
    }

    private void map() {
        image.set(x0, y0, x0 + scale * width, y0 + scale * height);
        selection.set(x0 + scale * bounds.left(), y0 + scale * bounds.top(),
                x0 + scale * bounds.right(), y0 + scale * bounds.bottom());
    }

    @Override protected void onDraw(Canvas c) {
        map();
        if (!preview && Build.VERSION.SDK_INT >= 29) protectSideHandles();
        ink.setColor(0xff33384a);
        if (!preview) {
            for (float y = getHeight() / 2f % (18*d); y < getHeight(); y += 18*d) {
                for (float x = getWidth() / 2f % (18*d); x < getWidth(); x += 18*d)
                    c.drawCircle(x, y, .65f * d, ink);
            }
        }
        bitmapPaint.setFilterBitmap(scale * width / bitmap.getWidth() < 2);
        c.save();
        if (preview) c.clipRect(selection);
        c.drawBitmap(bitmap, null, image, bitmapPaint);
        c.restore();
        if (preview) return;
        c.save();
        c.clipRect(image);
        c.clipOutRect(selection);
        c.drawColor(0xa5111523);
        c.restore();
        for (Edge edge : Edge.values()) if (edge != active) drawEdge(c, edge);
        drawEdge(c, active);
        if (dragging != null && started) loupe(c);
    }

    // Keep the system back gesture available everywhere except on the two side grips.
    private void protectSideHandles() {
        int radius = round(28*d);
        int mid = round((max(0,selection.top) + min(getHeight(),selection.bottom)) / 2);
        int left = round(selection.left), right = round(selection.right);
        if (sideHandles.size() == 2 && sideHandles.get(0).centerX() == left
                && sideHandles.get(1).centerX() == right && sideHandles.get(0).centerY() == mid) return;
        sideHandles.clear();
        if (selection.bottom >= 0 && selection.top <= getHeight()) {
            sideHandles.add(new Rect(left-radius, mid-radius, left+radius, mid+radius));
            sideHandles.add(new Rect(right-radius, mid-radius, right+radius, mid+radius));
        }
        setSystemGestureExclusionRects(sideHandles);
    }

    private void drawEdge(Canvas c, Edge edge) {
        boolean row = horizontal(edge), before = edge == TOP || edge == LEFT;
        float pos = coordinate(edge), sign = before ? -1 : 1;
        float a = row ? selection.left : selection.top;
        float b = row ? selection.right : selection.bottom;
        if (b < 0 || a > (row ? getWidth() : getHeight())) return;
        float offset = edge == active ? 2*d : d;
        float handle = (max(0, a) + min(b, row ? getWidth() : getHeight())) / 2;
        float half = min(15*d, max(5*d, (b - a) / 5));
        c.save();
        if (!row) { c.rotate(90); c.scale(1, -1); }
        ink.setColor(0x990f162d);
        c.drawRect(a, min(pos, pos + sign*(offset+d)), b, max(pos, pos + sign*(offset+d)), ink);
        ink.setColor(edge == active ? Ui.ORANGE : Color.WHITE);
        c.drawRect(a, min(pos, pos + sign*offset), b, max(pos, pos + sign*offset), ink);
        float mid = pos + sign * 5*d;
        c.drawRoundRect(handle-half, mid-2.2f*d, handle+half, mid+2.2f*d, 3*d, 3*d, ink);
        c.restore();
    }

    private void loupe(Canvas c) {
        if (getHeight() < 145*d) return;
        boolean row = horizontal(dragging);
        float x = row ? max(selection.left, min(selection.right, startX)) : coordinate(dragging);
        float y = row ? coordinate(dragging) : max(selection.top, min(selection.bottom, startY));
        float cx = getWidth()/2f, cy = y > getHeight()/2f ? 49*d : getHeight()-49*d;
        float w = 78*d, h = 37*d;
        c.save();
        c.translate(cx, cy);
        ink.setColor(Ui.ORANGE);
        c.drawRoundRect(-w-1.5f*d, -h-1.5f*d, w+1.5f*d, h+1.5f*d, 3*d, 3*d, ink);
        c.clipRect(-w,-h,w,h);
        c.drawColor(Ui.DARK);
        c.save();
        float magnify = max(1.6f, 4*d / scale);
        c.scale(magnify, magnify);
        c.translate(-x, -y);
        bitmapPaint.setFilterBitmap(false);
        c.drawBitmap(bitmap, null, image, bitmapPaint);
        c.restore();
        ink.setStrokeWidth(d);
        if (row) c.drawLine(-w,0,w,0,ink);
        else c.drawLine(0,-h,0,h,ink);
        c.restore();
    }

    private static boolean horizontal(Edge e) { return e == TOP || e == BOTTOM; }

    private float coordinate(Edge e) {
        return (horizontal(e) ? y0 : x0) + scale * bounds.get(e);
    }

    private Edge hit(float x, float y) {
        float closest = 22*d;
        Edge best = null;
        for (Edge e : Edge.values()) {
            boolean row = horizontal(e);
            float a = row ? selection.left : selection.top, b = row ? selection.right : selection.bottom;
            float along = row ? x : y;
            if (along < a - 10*d || along > b + 10*d) continue;
            float dist = abs((row ? y : x) - coordinate(e));
            if (dist < closest || (dist == closest && e == active)) {
                best = e;
                closest = dist;
            }
        }
        return best;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        float x = event.getX(), y = event.getY();
        if (action == MotionEvent.ACTION_DOWN) {
            multiTouch = started = false;
            anchorX = x0; anchorY = y0;
            startX = x; startY = y;
            map();
            initial.set(bounds.left(), bounds.top(), bounds.right(), bounds.bottom());
            dragging = preview ? null : hit(x, y);
            moving = dragging == null && !preview && selection.contains(x,y) && scale <= base * 1.01f;
        }
        if (event.getPointerCount() > 1) multiTouch = true;
        taps.onTouchEvent(event);
        pinch.onTouchEvent(event);
        if (action == MotionEvent.ACTION_DOWN && !multiTouch && dragging != null) listener.select(dragging);
        if (action == MotionEvent.ACTION_MOVE && !multiTouch) {
            float dx = x-startX, dy = y-startY;
            if (!started && hypot(dx,dy) > slop) {
                started = true;
                if (dragging != null || moving) listener.beginChange();
            }
            if (started && dragging != null) {
                int delta = round((horizontal(dragging) ? dy : dx) / scale);
                int position = switch (dragging) {
                    case TOP -> initial.top;
                    case BOTTOM -> initial.bottom;
                    case LEFT -> initial.left;
                    case RIGHT -> initial.right;
                };
                if (bounds.set(dragging, position + delta)) listener.changed();
                invalidate();
            } else if (started && moving) {
                if (bounds.translate(initial.left + round(dx/scale) - bounds.left(),
                        initial.top + round(dy/scale) - bounds.top())) listener.changed();
            } else if (started) {
                x0 = anchorX + dx; y0 = anchorY + dy;
                constrainPan();
            }
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (started && (moving || dragging != null)) listener.endChange();
            if (!started && !multiTouch && action == MotionEvent.ACTION_UP) performClick();
            dragging = null;
            moving = started = false;
            invalidate();
        }
        return true;
    }

    @Override public boolean performClick() { super.performClick(); return true; }
}
