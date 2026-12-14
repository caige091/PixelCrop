package com.xjl.pixelcrop;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Ui {
    static final int INK = 0xff191e35, MUTED = 0xff636a81, ACCENT = 0xff5147cc;
    static final int LIGHT = 0xffeeedff, PAGE = 0xfff6f7fc, DARK = 0xff191d2c;
    static final int FAINT = 0xffb8bfd7, SURFACE = 0xff2b3042, ORANGE = 0xffffb45e;
    final Context context;
    final float density;
    Ui(Context context) {
        this.context = context;
        density = context.getResources().getDisplayMetrics().density;
    }

    int dp(float size) { return Math.round(size * density); }

    LinearLayout line(boolean vertical) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    LinearLayout.LayoutParams box(int width, int height) {
        return new LinearLayout.LayoutParams(width > 0 ? dp(width) : width,
                height > 0 ? dp(height) : height);
    }

    LinearLayout.LayoutParams fill(int height) {
        return new LinearLayout.LayoutParams(0, height > 0 ? dp(height) : height, 1);
    }

    void gap(LinearLayout row, int dp) {
        row.addView(new View(context), box(dp, dp));
    }

    void stretch(LinearLayout row) {
        row.addView(new View(context), fill(1));
    }

    TextView text(String value, float size, int color, boolean bold) {
        TextView t = new TextView(context);
        t.setText(value);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setIncludeFontPadding(false);
        return t;
    }

    GradientDrawable shape(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    Drawable touch(int color, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x333e479a),
                shape(color, radius), shape(Color.WHITE, radius));
    }

    Drawable icon(int res, int tint, int size) {
        Drawable d = context.getDrawable(res).mutate();
        d.setTint(tint);
        d.setBounds(0, 0, dp(size), dp(size));
        return d;
    }

    void labelIcon(TextView t, int res, int color, int size, boolean end) {
        Drawable d = icon(res, color, size);
        t.setCompoundDrawables(end ? null : d, null, end ? d : null, null);
        t.setCompoundDrawablePadding(dp(6));
    }

    TextView button(String title, int iconId, int color, int background, View.OnClickListener click) {
        TextView b = text(title, 14, color, true);
        if (iconId != 0) labelIcon(b, iconId, color, 18, false);
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setBackground(touch(background, 12));
        b.setSingleLine(true);
        b.setFocusable(true);
        b.setOnClickListener(click);
        return b;
    }

    ImageButton tool(int res, String label, int tint, int background, View.OnClickListener click) {
        ImageButton b = new ImageButton(context);
        b.setContentDescription(label);
        b.setImageDrawable(icon(res, tint, 22));
        b.setBackground(touch(background, 14));
        b.setPadding(dp(7), dp(7), dp(7), dp(7));
        b.setOnClickListener(click);
        return b;
    }

    void enabled(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.35f);
    }
}
