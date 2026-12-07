package com.example.textedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * Hộp thoại "Chạy như": mỗi ngôn ngữ có một huy hiệu màu riêng (LangBadge). Hai mục đầu là việc làm được ngay trên máy
 * không cần mạng — kiểm tra mã Roblox Luau và xem trang web HTML/CSS/JS — rồi tới danh sách ngôn ngữ chạy trên máy chủ
 * biên dịch online.
 */
final class RunAsDialog {

    interface Listener {
        void onLuau();

        void onWeb();

        void onCompiler(String langName);
    }

    private RunAsDialog() { }

    static void show(final Activity act, List<String> compilers, String current, final Listener l) {
        final float d = act.getResources().getDisplayMetrics().density;
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, Math.round(4 * d), 0, Math.round(8 * d));

        final AlertDialog[] box = new AlertDialog[1];

        col.addView(header(act, act.getString(R.string.runas_hdr_local), d));
        col.addView(row(act, LangBadge.LUAU, LangBadge.LUAU, act.getString(R.string.runas_luau_sub), true, false, d,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        box[0].dismiss();
                        l.onLuau();
                    }
                }));
        col.addView(row(act, LangBadge.WEB, LangBadge.WEB, act.getString(R.string.runas_web_sub), true, false, d,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        box[0].dismiss();
                        l.onWeb();
                    }
                }));

        col.addView(header(act, act.getString(R.string.runas_hdr_online), d));
        for (final String name : compilers) {
            col.addView(row(act, name, name, null, false, name.equals(current), d, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    box[0].dismiss();
                    l.onCompiler(name);
                }
            }));
        }

        ScrollView sv = new ScrollView(act);
        sv.addView(col);
        box[0] = new AlertDialog.Builder(act)
                .setTitle(R.string.run_as)
                .setView(sv)
                .setNegativeButton(R.string.cancel, null)
                .create();
        box[0].show();
    }

    private static TextView header(Activity act, String text, float d) {
        TextView h = new TextView(act);
        h.setText(text.toUpperCase(java.util.Locale.getDefault()));
        h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        h.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        h.setAlpha(0.6f);
        h.setPadding(Math.round(20 * d), Math.round(12 * d), Math.round(20 * d), Math.round(4 * d));
        return h;
    }

    private static View row(Activity act, String badgeName, String title, String sub, boolean isNew, boolean current,
                            float d, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pv = Math.round((sub == null ? 6 : 9) * d);
        row.setPadding(Math.round(20 * d), pv, Math.round(16 * d), pv);
        TypedValue ripple = new TypedValue();
        act.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        if (ripple.resourceId != 0) row.setBackgroundResource(ripple.resourceId);
        row.setOnClickListener(click);

        int size = sub == null ? 34 : 40;
        row.addView(LangBadge.make(act, badgeName, size), new LinearLayout.LayoutParams(Math.round(size * d),
                Math.round(size * d)));

        LinearLayout text = new LinearLayout(act);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = Math.round(14 * d);
        row.addView(text, tp);

        TextView t = new TextView(act);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setSingleLine(true);
        if (sub != null) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        text.addView(t);
        if (sub != null) {
            TextView s = new TextView(act);
            s.setText(sub);
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            s.setAlpha(0.65f);
            s.setPadding(0, Math.round(2 * d), 0, 0);
            text.addView(s);
        }

        if (isNew) {
            TextView tag = new TextView(act);
            tag.setText(R.string.runas_new);
            tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            tag.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            tag.setTextColor(Color.WHITE);
            tag.setSingleLine(true);
            tag.setPadding(Math.round(7 * d), Math.round(2 * d), Math.round(7 * d), Math.round(2 * d));
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFF009688);
            g.setCornerRadius(10 * d);
            tag.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Math.round(8 * d);
            row.addView(tag, lp);
        } else if (current) {
            TextView ck = new TextView(act);
            ck.setText("✓");
            ck.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            ck.setTextColor(0xFF009688);
            ck.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            row.addView(ck);
        }
        return row;
    }
}
