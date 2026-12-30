package ru.oneme.mirror;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

/**
 * Variant 3 ("glass on gradient") theme, applied programmatically:
 * blue-to-violet gradient background, translucent white rounded cards/buttons,
 * white/light text. No resources or external libraries needed.
 */
public final class Ui {

    private Ui() {}

    static final int TX = 0xFFFFFFFF;
    static final int TX_SUB = 0xFFE1DCFF;
    static final int TX_ACCENT_BTN = 0xFF3730B8;

    private static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable gradient(Context c) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF4353F7, 0xFFA855F7});
        g.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        return g;
    }

    private static GradientDrawable rounded(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(dp(c, radiusDp));
        g.setColor(color);
        g.setStroke(Math.max(1, dp(c, 1)), 0x66FFFFFF);
        return g;
    }

    public static GradientDrawable glassCard(Context c) { return rounded(c, 0x4DFFFFFF, 20); }
    public static GradientDrawable glassField(Context c) { return rounded(c, 0x4DFFFFFF, 14); }
    public static GradientDrawable glassButton(Context c) { return rounded(c, 0xB3FFFFFF, 16); }
    public static GradientDrawable tabSelected(Context c) { return rounded(c, 0xFFFFFFFF, 16); }
    public static GradientDrawable tabUnselected(Context c) { return rounded(c, 0x33FFFFFF, 16); }
    public static GradientDrawable darkGlass(Context c) { return rounded(c, 0x99000000, 14); }

    /** Recursively restyles framework widgets inside a just-built tree. */
    public static void styleTree(Context ctx, View v) {
        if (v instanceof Button) {
            Button b = (Button) v;
            b.setBackground(glassButton(ctx));
            b.setTextColor(TX_ACCENT_BTN);
            b.setAllCaps(false);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
            if (lp != null) { lp.topMargin = dp(ctx, 6); lp.bottomMargin = dp(ctx, 6); }
        } else if (v instanceof EditText) {
            EditText e = (EditText) v;
            e.setBackground(glassField(ctx));
            e.setTextColor(TX);
            e.setHintTextColor(TX_SUB);
            int p = dp(ctx, 12);
            e.setPadding(p, p, p, p);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
            if (lp != null) { lp.topMargin = dp(ctx, 6); lp.bottomMargin = dp(ctx, 6); lp.height = dp(ctx, 52); }
        } else if (v instanceof TextView) {
            ((TextView) v).setTextColor(TX);
        } else if (v instanceof ListView) {
            ListView lv = (ListView) v;
            lv.setBackgroundColor(Color.TRANSPARENT);
            lv.setCacheColorHint(Color.TRANSPARENT);
            lv.setDivider(new ColorDrawable(Color.TRANSPARENT));
            lv.setDividerHeight(dp(ctx, 10));
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) styleTree(ctx, g.getChildAt(i));
        }
    }

    private static TextView tv(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        return t;
    }

    /** Chat-list row: glass card, initial avatar, title + preview, time on the right. */
    public static View chatRow(Context c, String title, String subtitle, String time) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(glassCard(c));
        int p = dp(c, 14);
        row.setPadding(p, dp(c, 12), p, dp(c, 12));

        TextView av = tv(c, title.isEmpty() ? "?" : title.substring(0, 1).toUpperCase(), 18, 0xFF5546E8, true);
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(0xFFFFFFFF);
        av.setBackground(oval);
        av.setGravity(Gravity.CENTER);
        int avSize = dp(c, 48);
        av.setLayoutParams(new LinearLayout.LayoutParams(avSize, avSize));
        row.addView(av);

        LinearLayout mid = new LinearLayout(c);
        mid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mp.leftMargin = dp(c, 12);
        mid.setLayoutParams(mp);
        mid.addView(tv(c, title, 17, TX, true));
        TextView sub = tv(c, subtitle, 14, TX_SUB, false);
        sub.setMaxLines(1);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mid.addView(sub);
        row.addView(mid);

        TextView tm = tv(c, time, 13, TX_SUB, false);
        row.addView(tm);
        return row;
    }

    /** Message bubble in a chat: glass card, author (if different), text, time. */
    public static View messageRow(Context c, String author, String chat, String text, String time) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackground(glassCard(c));
        int p = dp(c, 14);
        col.setPadding(p, dp(c, 10), p, dp(c, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 10);
        col.setLayoutParams(lp);

        if (author != null && !author.isEmpty() && !author.equals(chat)) {
            col.addView(tv(c, author, 14, 0xFFFFD166, true));
        }
        col.addView(tv(c, text, 16, TX, false));
        TextView tm = tv(c, time, 12, TX_SUB, false);
        tm.setGravity(Gravity.END);
        col.addView(tm);
        return col;
    }
}
