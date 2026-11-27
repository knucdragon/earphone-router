package com.feather.earphone;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 화면 공통 스타일 (프리텐다드 글꼴, 카드형) */
final class Ui {
    static final int BG = 0xFFF2F4F6;
    static final int CARD = 0xFFFFFFFF;
    static final int TEXT = 0xFF191F28;
    static final int SUB = 0xFF6B7684;
    static final int ACCENT = 0xFF3182F6;
    static final int ACCENT_SOFT = 0xFFE8F3FF;
    static final int WARN_SOFT = 0xFFFFF4E5;
    static final int WARN = 0xFFB25E00;
    static final int OK = 0xFF00A661;

    private static Typeface regular;
    private static Typeface bold;

    private Ui() {}

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static Typeface regular(Context c) {
        if (regular == null) {
            try {
                regular = c.getResources().getFont(R.font.pretendard_regular);
            } catch (Exception e) {
                regular = Typeface.DEFAULT;
            }
        }
        return regular;
    }

    static Typeface bold(Context c) {
        if (bold == null) {
            try {
                bold = c.getResources().getFont(R.font.pretendard_bold);
            } catch (Exception e) {
                bold = Typeface.DEFAULT_BOLD;
            }
        }
        return bold;
    }

    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static TextView text(Context c, String s, float sp, int color, boolean isBold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(isBold ? bold(c) : regular(c));
        t.setLineSpacing(0, 1.25f);
        return t;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(round(CARD, dp(c, 20)));
        int p = dp(c, 20);
        l.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 12);
        l.setLayoutParams(lp);
        return l;
    }

    static Button button(Context c, String s, boolean primary) {
        Button b = new Button(c);
        b.setAllCaps(false);
        b.setText(s);
        b.setTypeface(bold(c));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTextColor(primary ? Color.WHITE : ACCENT);
        b.setStateListAnimator(null);
        GradientDrawable bg = round(primary ? ACCENT : ACCENT_SOFT, dp(c, 14));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22000000), bg, null));
        b.setMinHeight(dp(c, 50));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 50));
        lp.topMargin = dp(c, 12);
        b.setLayoutParams(lp);
        return b;
    }

    static View gap(Context c, int dpH) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, dpH)));
        return v;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static void edgeToEdgeColors(Activity a) {
        a.getWindow().setStatusBarColor(BG);
        a.getWindow().setNavigationBarColor(BG);
        a.getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }
}
