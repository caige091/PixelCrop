package com.xjl.pixelcrop;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Rect;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.xjl.pixelcrop.CropBounds.Edge;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static com.xjl.pixelcrop.CropBounds.Edge.*;
import static com.xjl.pixelcrop.Ui.*;

final class Editor implements CropCanvas.Listener {
    private static final Edge[] ORDER = { TOP, BOTTOM, LEFT, RIGHT };
    private static final String[] NAMES = { "上边", "下边", "左边", "右边" };
    private final MainActivity activity;
    private final Ui ui;
    final ImageStore.Source source;
    final CropBounds crop;
    final List<Rect> rows;
    private final ArrayDeque<Rect> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private Rect before;
    private Edge edge = TOP;
    private CropCanvas canvas;
    private final TextView[] tabs = new TextView[4];
    private final List<TextView> rowButtons = new ArrayList<>();
    private TextView dimensions, position;
    private PixelRuler ruler;
    private ImageButton back, forward, minus, plus;
    private boolean vertical;

    Editor(MainActivity activity, ImageStore.Source source, List<Rect> rows) {
        this.activity = activity;
        this.source = source;
        ui = activity.ui;
        crop = new CropBounds(source.width, source.height);
        this.rows = rows;
    }

    Rect rect() { return new Rect(crop.left(), crop.top(), crop.right(), crop.bottom()); }

    void restore(Rect r) {
        if (r != null && r.left >= 0 && r.top >= 0 && !r.isEmpty()
                && r.right <= source.width && r.bottom <= source.height)
            crop.setRect(r.left, r.top, r.right, r.bottom);
    }

    View build(boolean wide) {
        LinearLayout body = ui.line(!wide);
        body.setBackgroundColor(Color.WHITE);
        LinearLayout stage = ui.line(true);
        stage.setBackgroundColor(DARK);
        stage.addView(toolbar(), ui.box(MATCH_PARENT, 48));
        canvas = new CropCanvas(activity, source, crop, this);
        stage.addView(canvas, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        if (!wide) {
            TextView tip = ui.text("拖动边线裁剪  ·  双指缩放  ·  双击还原", 12, FAINT, false);
            stage.addView(tip, ui.box(MATCH_PARENT, 36));
        }
        rowButtons.clear();
        if (!rows.isEmpty()) stage.addView(rowPicker(), ui.box(MATCH_PARENT, 58));
        body.addView(stage, wide ? ui.fill(MATCH_PARENT) : new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        ScrollView controls = new ScrollView(activity);
        controls.setFillViewport(true);
        controls.addView(controls());
        body.addView(controls, wide ? ui.box(316, MATCH_PARENT) : ui.box(MATCH_PARENT,WRAP_CONTENT));
        select(edge);
        changed();
        return body;
    }

    private View toolbar() {
        LinearLayout tools = ui.line(false);
        tools.setPadding(ui.dp(8), 0, ui.dp(8), 0);
        back = ui.tool(R.drawable.ic_undo, "撤销", Color.WHITE, 0, v -> history(undo, redo));
        forward = ui.tool(R.drawable.ic_redo, "重做", Color.WHITE, 0, v -> history(redo, undo));
        tools.addView(back, ui.box(44,44));
        tools.addView(forward, ui.box(44,44));
        ui.stretch(tools);
        tools.addView(ui.button("重置", R.drawable.ic_reset, Color.WHITE, 0, v -> {
            beginChange();
            crop.reset();
            canvas.fit();
            endChange();
        }), ui.box(WRAP_CONTENT,44));
        tools.addView(ui.button("适屏", R.drawable.ic_fit, Color.WHITE, 0, v -> canvas.fit()),
                ui.box(WRAP_CONTENT,44));
        return tools;
    }

    private View rowPicker() {
        LinearLayout panel = ui.line(false);
        panel.setPadding(ui.dp(16), 0, ui.dp(8), ui.dp(10));
        TextView label = ui.text("选行", 14, FAINT, false);
        ui.labelIcon(label, R.drawable.ic_table, FAINT, 18, false);
        panel.addView(label);
        ui.gap(panel, 12);
        HorizontalScrollView rowScroll = new HorizontalScrollView(activity);
        rowScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout options = ui.line(false);
        for (int i=0; i<rows.size(); i++) {
            Rect row = rows.get(i);
            TextView b = ui.button("第 " + (i+1) + " 行", 0, Color.WHITE, SURFACE, v -> {
                beginChange();
                restore(row);
                canvas.fit();
                select(TOP);
                endChange();
            });
            rowButtons.add(b);
            options.addView(b, ui.box(WRAP_CONTENT, 40));
            ui.gap(options, 8);
        }
        rowScroll.addView(options);
        panel.addView(rowScroll, ui.fill(WRAP_CONTENT));
        return panel;
    }

    private LinearLayout controls() {
        LinearLayout panel = ui.line(true);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(16));
        LinearLayout sizing = ui.line(false);
        LinearLayout info = ui.line(true);
        info.setGravity(Gravity.START);
        TextView original = ui.text("原图  " + source.width + " × " + source.height + " px", 12, MUTED, false);
        dimensions = ui.text("", 21, INK, true);
        dimensions.setSingleLine();
        dimensions.setAutoSizeTextTypeUniformWithConfiguration(13, 21, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        dimensions.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        ui.labelIcon(dimensions, R.drawable.ic_edit, ACCENT, 16, true);
        info.addView(original, ui.box(WRAP_CONTENT, 20));
        info.addView(dimensions, ui.box(WRAP_CONTENT, 34));
        info.setBackground(ui.touch(Color.TRANSPARENT, 8));
        info.setOnClickListener(v -> precise());
        info.setFocusable(true);
        sizing.addView(info, ui.fill(WRAP_CONTENT));
        sizing.addView(ui.button("预览", R.drawable.ic_preview, ACCENT, LIGHT, v -> activity.showPreview()),
                ui.box(WRAP_CONTENT, 40));
        panel.addView(sizing, ui.box(MATCH_PARENT,60));
        ui.gap(panel, 8);
        LinearLayout edges = ui.line(false);
        int[] icons = { R.drawable.ic_up, R.drawable.ic_down, R.drawable.ic_left, R.drawable.ic_right };
        for (int i = 0; i < ORDER.length; i++) {
            Edge side = ORDER[i];
            if (i > 0) ui.gap(edges, 6);
            TextView t = ui.button(NAMES[i], icons[i], INK, PAGE, v -> select(side));
            int inset = ui.dp(activity.getResources().getConfiguration().screenWidthDp >= 365
                    && activity.getResources().getConfiguration().orientation != 2 ? 12 : 6);
            t.setPadding(inset, 0, inset, 0);
            t.setCompoundDrawablePadding(ui.dp(3));
            t.setGravity(Gravity.CENTER);
            t.setTextSize(14);
            t.setAutoSizeTextTypeUniformWithConfiguration(11, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            tabs[i] = t;
            edges.addView(t, ui.fill(46));
        }
        panel.addView(edges, ui.box(MATCH_PARENT,46));
        ui.gap(panel, 5);
        position = ui.text("", 14, MUTED, false);
        position.setOnClickListener(v -> precise());
        position.setFocusable(true);
        position.setBackground(ui.touch(0, 8));
        panel.addView(position, ui.box(MATCH_PARENT,40));
        LinearLayout adjustment = ui.line(false);
        minus = stepButton(-1);
        plus = stepButton(1);
        ruler = new PixelRuler(ui, source, crop, this);
        adjustment.addView(minus, ui.box(52,50));
        ui.gap(adjustment,8);
        adjustment.addView(ruler, ui.fill(54));
        ui.gap(adjustment,8);
        adjustment.addView(plus, ui.box(52,50));
        panel.addView(adjustment, ui.box(MATCH_PARENT,54));
        TextView help = ui.text("滑动刻度尺微调，轻点箭头移动 1 px",12,MUTED,false);
        panel.addView(help, ui.box(MATCH_PARENT,28));
        return panel;
    }

    private ImageButton stepButton(int direction) {
        ImageButton b = ui.tool(R.drawable.ic_up, "", ACCENT, LIGHT, v -> {
            beginChange();
            crop.move(edge, direction);
            endChange();
        });
        b.setOnTouchListener(new View.OnTouchListener() {
            boolean repeating;
            final Runnable repeat = new Runnable() {
                @Override public void run() {
                    if (!b.isPressed() || !b.isAttachedToWindow()) return;
                    if (!repeating) beginChange();
                    repeating = true;
                    if (crop.move(edge, direction)) {
                        changed();
                        b.postDelayed(this, 50);
                    }
                }
            };
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN -> {
                        repeating = false;
                        b.postDelayed(repeat, 400);
                    }
                    case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        b.removeCallbacks(repeat);
                        if (repeating) {
                            b.setPressed(false);
                            endChange();
                            return true;
                        }
                    }
                }
                return false;
            }
        });
        return b;
    }

    @Override public void select(Edge current) {
        edge = current;
        vertical = edge == TOP || edge == BOTTOM;
        for (int i = 0; i < tabs.length; i++) {
            boolean selected = ORDER[i] == edge;
            TextView t = tabs[i];
            t.setSelected(selected);
            t.setTextColor(selected ? Color.WHITE : INK);
            t.getCompoundDrawables()[0].setTint(selected ? Color.WHITE : MUTED);
            t.setBackground(ui.touch(selected ? ACCENT : PAGE, 12));
        }
        minus.setImageDrawable(ui.icon(vertical ? R.drawable.ic_up : R.drawable.ic_left, ACCENT, 24));
        plus.setImageDrawable(ui.icon(vertical ? R.drawable.ic_down : R.drawable.ic_right, ACCENT, 24));
        minus.setContentDescription(vertical ? "向上移动 1 像素" : "向左移动 1 像素");
        plus.setContentDescription(vertical ? "向下移动 1 像素" : "向右移动 1 像素");
        ruler.setEdge(edge);
        canvas.setEdge(edge);
        changed();
    }

    @Override public void beginChange() { before = rect(); }

    @Override public void endChange() {
        if (before != null && !before.equals(rect())) {
            undo.push(before);
            if (undo.size() > 64) undo.removeLast();
            redo.clear();
        }
        before = null;
        changed();
    }

    private void history(ArrayDeque<Rect> from, ArrayDeque<Rect> to) {
        if (from.isEmpty()) return;
        to.push(rect());
        restore(from.pop());
        canvas.fit();
        changed();
    }

    @Override public void changed() {
        canvas.invalidate();
        ruler.invalidate();
        ui.enabled(back, !undo.isEmpty());
        ui.enabled(forward, !redo.isEmpty());
        dimensions.setText(crop.width() + " × " + crop.height() + " px");
        dimensions.setContentDescription("设置裁剪尺寸，当前宽 " + crop.width() + " 高 " + crop.height() + " 像素");
        String cut = switch (edge) {
            case TOP -> "上方已裁  " + crop.top();
            case BOTTOM -> "下方已裁  " + (source.height - crop.bottom());
            case LEFT -> "左侧已裁  " + crop.left();
            case RIGHT -> "右侧已裁  " + (source.width - crop.right());
        };
        position.setText(cut + " px");
        Rect r = rect();
        for (int i=0; i<rowButtons.size(); i++) {
            TextView b = rowButtons.get(i);
            boolean selected = rows.get(i).equals(r);
            if (b.isSelected() == selected) continue;
            b.setSelected(selected);
            b.setBackground(ui.touch(selected ? ORANGE : SURFACE, 12));
            b.setTextColor(selected ? DARK : Color.WHITE);
        }
    }

    private EditText field(LinearLayout row, String label, int initial) {
        LinearLayout group = ui.line(true);
        group.setGravity(Gravity.START);
        group.addView(ui.text(label, 13, MUTED, false));
        EditText input = new EditText(activity);
        input.setTextSize(18);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(initial));
        input.setContentDescription(label);
        input.setSelectAllOnFocus(true);
        input.setSingleLine();
        group.addView(input, ui.box(MATCH_PARENT,52));
        row.addView(group, ui.fill(WRAP_CONTENT));
        return input;
    }

    private void precise() {
        LinearLayout panel = ui.line(true);
        int padding = ui.dp(24);
        panel.setPadding(padding,ui.dp(10),padding,0);
        TextView hint = ui.text("从原图左上角起算，最小可裁至 1 × 1 像素",13,MUTED,false);
        hint.setGravity(Gravity.START);
        panel.addView(hint);
        ui.gap(panel,16);
        LinearLayout offsets = ui.line(false), size = ui.line(false);
        EditText left = field(offsets, "左侧裁掉", crop.left());
        ui.gap(offsets,16);
        EditText top = field(offsets, "上方裁掉", crop.top());
        EditText width = field(size, "保留宽度", crop.width());
        ui.gap(size,16);
        EditText height = field(size, "保留高度", crop.height());
        panel.addView(offsets);
        ui.gap(panel,8);
        panel.addView(size);
        TextView error = ui.text("",13,0xffbc3a25,false);
        panel.addView(error);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(panel);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("精确裁剪（像素）")
                .setView(scroll).setNegativeButton("取消",null).setPositiveButton("应用",null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                int x = Integer.parseInt(left.getText().toString());
                int y = Integer.parseInt(top.getText().toString());
                int w = Integer.parseInt(width.getText().toString());
                int h = Integer.parseInt(height.getText().toString());
                if (x < 0 || y < 0 || w < 1 || h < 1 || x > source.width-w || y > source.height-h) {
                    error.setText("请保留至少 1 像素，范围不能超出原图 " + source.width + " × " + source.height);
                    return;
                }
                beginChange();
                crop.setRect(x,y,x+w,y+h);
                canvas.fit();
                endChange();
                dialog.dismiss();
            } catch (NumberFormatException invalid) {
                error.setText("请填写全部四个整数");
            }
        }));
        dialog.show();
    }
}
