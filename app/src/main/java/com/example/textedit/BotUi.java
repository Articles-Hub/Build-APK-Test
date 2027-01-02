package com.example.textedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Bộ dựng giao diện dùng chung cho con bot Git, trình kết nối và trang hướng dẫn: màu theo giao diện Sáng / Tối /
 * Đen tuyền của app, thanh tiêu đề chàm, thẻ bo góc, nút phẳng, chip màu. Toàn bộ dựng bằng mã (app không dùng AndroidX).
 */
final class BotUi {
    static final int TEAL = 0xFF009688;
    static final int NAVY = 0xFF2B3A42;
    static final int RED = 0xFFD32F2F;
    static final int AMBER = 0xFFF9A825;
    static final int GREEN = 0xFF2E7D32;
    static final int BLUE = 0xFF1976D2;

    final Activity act;
    final boolean dark;
    final boolean black;
    final float density;
    final int bg;
    final int card;
    final int fg;
    final int dim;
    final int line;

    BotUi(Activity a) {
        act = a;
        dark = Prefs.isDark(a);
        black = Prefs.isBlack(a);
        density = a.getResources().getDisplayMetrics().density;
        bg = black ? 0xFF000000 : dark ? 0xFF1E1E1E : 0xFFF2F4F8;
        card = black ? 0xFF121212 : dark ? 0xFF2B2B2B : 0xFFFFFFFF;
        fg = dark ? 0xFFF2F2F2 : 0xFF212121;
        dim = dark ? 0xFFB5B5B5 : 0xFF757575;
        line = dark ? 0x33FFFFFF : 0x1F000000;
    }

    int dp(int v) {
        return Math.round(v * density);
    }

    String str(int res, Object... args) {
        return args.length == 0 ? act.getString(res) : act.getString(res, args);
    }

    // ---------------------------------------------------------------- cửa sổ

    /** Hộp thoại toàn màn hình (nền theo giao diện, trượt vào từ dưới như trang Giới thiệu). */
    Dialog newDialog() {
        return new Dialog(act, dark ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);
    }

    /** Gắn nội dung vào hộp thoại và hiện ra; phím Back chạy onBack (null = đóng hộp thoại). */
    void present(final Dialog d, View content, final Runnable onBack) {
        FrameLayout root = new FrameLayout(act);
        root.setBackgroundColor(bg);
        root.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new ColorDrawable(bg));
            w.setStatusBarColor(black ? 0xFF000000 : NAVY);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.setWindowAnimations(R.style.AboutAnim);
        }
        d.setOnKeyListener(new Dialog.OnKeyListener() {
            @Override
            public boolean onKey(android.content.DialogInterface di, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    if (onBack != null) onBack.run();
                    else d.dismiss();
                    return true;
                }
                return false;
            }
        });
        d.show();
    }

    /** Thanh tiêu đề: mũi tên quay lại, tên, dòng phụ, và các nút hành động bên phải. */
    LinearLayout header(String title, String sub, final Runnable onBack, View... actions) {
        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(black ? 0xFF000000 : NAVY);
        bar.setElevation(dp(4));
        ImageView back = new ImageView(act);
        back.setImageResource(R.drawable.ic_arrow_left);
        back.setColorFilter(Color.WHITE);
        back.setPadding(dp(14), dp(14), dp(14), dp(14));
        back.setContentDescription(act.getString(R.string.close));
        back.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, circle()));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBack.run();
            }
        });
        bar.addView(back, new LinearLayout.LayoutParams(dp(52), dp(56)));
        LinearLayout texts = new LinearLayout(act);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = text(title, 18, Color.WHITE, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = text(sub, 12, 0xCCFFFFFF, false);
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(s);
        }
        bar.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        for (View a : actions) {
            bar.addView(a, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(56)));
        }
        bar.setPadding(0, 0, dp(6), 0);
        return bar;
    }

    /** Nút chữ trắng nằm trên thanh tiêu đề. */
    TextView headerAction(String label, final Runnable click) {
        TextView b = text(label, 14, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, null));
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                click.run();
            }
        });
        return b;
    }

    private static android.graphics.drawable.Drawable circle() {
        GradientDrawable m = new GradientDrawable();
        m.setShape(GradientDrawable.OVAL);
        m.setColor(Color.WHITE);
        return m;
    }

    // ---------------------------------------------------------------- thành phần

    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(act);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    TextView body(String s) {
        TextView t = text(s, 14, fg, false);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    TextView hint(String s) {
        TextView t = text(s, 12.5f, dim, false);
        t.setLineSpacing(0, 1.1f);
        return t;
    }

    ImageView icon(int res, int sizeDp, int tint) {
        ImageView v = new ImageView(act);
        v.setImageResource(res);
        if (tint != 0) v.setColorFilter(tint);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return v;
    }

    /** Thẻ bo góc chứa nội dung xếp dọc. */
    LinearLayout card() {
        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(card);
        g.setCornerRadius(dp(14));
        if (!dark) g.setStroke(Math.max(1, dp(1)), 0x14000000);
        c.setBackground(g);
        c.setElevation(dark ? 0 : dp(1));
        return c;
    }

    /** Nút: đặc (filled) hoặc viền (outlined), màu nhấn accent. */
    TextView button(String label, boolean filled, int accent, final Runnable click) {
        TextView b = text(label, 14, filled ? Color.WHITE : accent, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(44));
        b.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(10));
        if (filled) {
            shape.setColor(accent);
        } else {
            shape.setColor(Color.TRANSPARENT);
            shape.setStroke(Math.max(1, dp(1)) + 1, accent);
        }
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(filled ? 0x33FFFFFF : 0x22000000 | (accent & 0xFFFFFF)), shape, null));
        b.setClickable(true);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                click.run();
            }
        });
        return b;
    }

    /** Bật / tắt một nút (mờ đi khi tắt). */
    static void enable(View v, boolean on) {
        v.setEnabled(on);
        v.setClickable(on);
        v.setAlpha(on ? 1f : 0.4f);
    }

    /** Nhãn nhỏ màu (Thêm / Sửa / Xoá...). */
    TextView chip(String label, int color) {
        TextView t = text(label, 11, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(7), dp(2), dp(7), dp(2));
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(8));
        t.setBackground(g);
        return t;
    }

    /** Ô nhập một dòng. */
    EditText field(String hint, boolean password) {
        EditText e = new EditText(act);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextColor(fg);
        e.setHintTextColor(dim);
        e.setTextSize(15);
        e.setInputType(password ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        return e;
    }

    View spacer(int dpH) {
        View v = new View(act);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(dpH)));
        return v;
    }

    View divider() {
        View v = new View(act);
        v.setBackgroundColor(line);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return v;
    }

    LinearLayout.LayoutParams lp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    LinearLayout.LayoutParams wrapLp(int l, int t, int r, int b) {
        return lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, l, t, r, b);
    }

    // ---------------------------------------------------------------- tiện ích

    void toast(String s) {
        Toast.makeText(act, s, Toast.LENGTH_LONG).show();
    }

    void openUrl(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addCategory(Intent.CATEGORY_BROWSABLE);
            act.startActivity(i);
        } catch (ActivityNotFoundException e) {
            toast(act.getString(R.string.about_no_browser, url));
        }
    }

    /** Chữ đang nằm trong bộ nhớ tạm (đã cắt khoảng trắng), hoặc "" nếu trống / không đọc được. */
    String clipboardText() {
        try {
            ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData cd = cm == null ? null : cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return "";
            CharSequence t = cd.getItemAt(0).coerceToText(act);
            return t == null ? "" : t.toString().trim();
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** Lời báo lỗi thân thiện, theo mã lỗi HTTP của GitHub/GitLab. */
    String errorText(Throwable e) {
        if (e instanceof GitException) {
            GitException g = (GitException) e;
            switch (g.code) {
                case 0:
                    return act.getString(R.string.git_err_net);
                case 401:
                    return act.getString(R.string.git_err_401);
                case 403:
                    return act.getString(R.string.git_err_403);
                case 404:
                    return act.getString(R.string.git_err_404);
                case 429:
                    return act.getString(R.string.git_err_429);
                default:
                    return act.getString(R.string.git_err_other, String.valueOf(g.getMessage()));
            }
        }
        if (e instanceof IllegalArgumentException) return act.getString(R.string.git_err_other, String.valueOf(e.getMessage()));
        return act.getString(R.string.git_err_other, String.valueOf(e == null ? "" : e.getMessage()));
    }

    /** Hỏi xác nhận bằng AlertDialog thường. */
    void confirm(String title, String msg, String yes, String no, final Runnable onYes) {
        new AlertDialog.Builder(act)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton(yes, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        onYes.run();
                    }
                })
                .setNegativeButton(no, null)
                .show();
    }
}
