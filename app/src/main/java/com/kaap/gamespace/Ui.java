package com.kaap.gamespace;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Ui {
    static final int BG = 0xFF0E1116, CARD = 0xFF181D25, TEXT = 0xFFF2F4F8, DIM = 0xFF8C96A8;

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable box(Context c, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, 14));
        return g;
    }

    static TextView text(Context c, String s, int sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static TextView button(Context c, String s, int bg, int fg) {
        TextView t = text(c, s, 14, fg);
        t.setGravity(Gravity.CENTER);
        t.setBackground(box(c, bg));
        t.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        return t;
    }

    static LinearLayout.LayoutParams row(Context c) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(c, 8);
        return p;
    }

    interface Pick { void on(int index); }

    /** Segmented selector. */
    static LinearLayout segments(Context c, String[] labels, int selected, int[] colors, Pick pick) {
        LinearLayout l = new LinearLayout(c);
        TextView[] items = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            items[i] = button(c, labels[i], CARD, DIM);
            items[i].setTextSize(12);
            items[i].setPadding(0, dp(c, 10), 0, dp(c, 10));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.setMargins(dp(c, 2), 0, dp(c, 2), 0);
            l.addView(items[i], p);
            items[i].setOnClickListener(v -> {
                select(c, items, index, colors);
                pick.on(index);
            });
        }
        select(c, items, selected, colors);
        return l;
    }

    private static void select(Context c, TextView[] items, int selected, int[] colors) {
        for (int i = 0; i < items.length; i++) {
            boolean on = i == selected;
            int accent = colors == null ? 0xFF35E0A1 : colors[i];
            items[i].setBackground(box(c, on ? accent : 0xFF232A35));
            items[i].setTextColor(on ? BG : DIM);
        }
    }
}
