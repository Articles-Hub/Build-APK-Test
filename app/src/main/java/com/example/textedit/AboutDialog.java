package com.example.textedit;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Trang Giới thiệu: banner chàm/xanh lơ có bong bóng trôi nhẹ, biểu tượng bút chì nảy vào rồi đung đưa, các thẻ trượt lên
 * lần lượt; có nút mở thẳng GitHub của dự án, trang phát hành, trang báo lỗi và kiểm tra cập nhật.
 * Mọi hoạt ảnh đều tự dừng khi đóng trang (không chạy ngầm).
 */
final class AboutDialog {

    static final String REPO_URL = "https://github.com/Articles-Hub/Build-APK-Test";
    private static final int NAVY = 0xFF1B245D;

    private final Activity act;
    private final boolean dark;
    private final boolean black;
    private final float density;
    private Dialog dialog;
    private ObjectAnimator bob;
    private ObjectAnimator sway;

    private AboutDialog(Activity a) {
        act = a;
        dark = Prefs.isDark(a);
        black = Prefs.isBlack(a);
        density = a.getResources().getDisplayMetrics().density;
    }

    static void show(Activity a) {
        new AboutDialog(a).open();
    }

    /** Tên hiển thị gọn của một liên kết: bỏ "https://". */
    static String shortUrl(String url) {
        return url.startsWith("https://") ? url.substring(8) : url;
    }

    private int dp(int v) {
        return Math.round(v * density);
    }

    private void open() {
        final int bg = black ? 0xFF000000 : dark ? 0xFF1E1E1E : 0xFFF2F4F8;
        dialog = new Dialog(act, dark ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);

        FrameLayout root = new FrameLayout(act);
        root.setBackgroundColor(bg);

        ScrollView scroll = new ScrollView(act);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(col, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        final View[] headerParts = new View[4];
        final View[] pencilHolder = new View[1];
        col.addView(buildHeader(headerParts, pencilHolder), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(276)));

        LinearLayout cards = new LinearLayout(act);
        cards.setOrientation(LinearLayout.VERTICAL);
        cards.setPadding(dp(16), dp(18), dp(16), dp(28));
        col.addView(cards, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        final java.util.ArrayList<View> rows = new java.util.ArrayList<>();
        rows.add(addRow(cards, R.drawable.ic_dr_github, act.getString(R.string.about_btn_github),
                shortUrl(REPO_URL), new Runnable() {
                    @Override
                    public void run() {
                        openUrl(REPO_URL);
                    }
                }));
        rows.add(addRow(cards, R.drawable.ic_dr_dropbox, act.getString(R.string.about_btn_releases),
                shortUrl(REPO_URL) + "/releases", new Runnable() {
                    @Override
                    public void run() {
                        openUrl(REPO_URL + "/releases");
                    }
                }));
        rows.add(addRow(cards, R.drawable.ic_dr_about, act.getString(R.string.about_btn_issues),
                shortUrl(REPO_URL) + "/issues", new Runnable() {
                    @Override
                    public void run() {
                        openUrl(REPO_URL + "/issues");
                    }
                }));
        rows.add(addRow(cards, R.drawable.ic_dr_guide, act.getString(R.string.drawer_guide),
                act.getString(R.string.guide_sub), new Runnable() {
                    @Override
                    public void run() {
                        GuideDialog.showList(act);
                    }
                }));
        rows.add(addRow(cards, R.drawable.ic_dr_drive, act.getString(R.string.set_update),
                act.getString(R.string.upd_version, Updater.versionName(act)), new Runnable() {
                    @Override
                    public void run() {
                        Updater.check(act);
                    }
                }));
        root.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        ImageView back = new ImageView(act);
        back.setImageResource(R.drawable.ic_arrow_left);
        back.setColorFilter(Color.WHITE);
        back.setPadding(dp(12), dp(12), dp(12), dp(12));
        back.setContentDescription(act.getString(R.string.close));
        back.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, circleMask()));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.START);
        bp.topMargin = dp(6);
        bp.leftMargin = dp(6);
        root.addView(back, bp);

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(bg));
            w.setStatusBarColor(black ? 0xFF000000 : NAVY);
            w.setWindowAnimations(R.style.AboutAnim);
        }
        dialog.setOnKeyListener(new Dialog.OnKeyListener() {
            @Override
            public boolean onKey(android.content.DialogInterface d, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    dialog.dismiss();
                    return true;
                }
                return false;
            }
        });
        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface d) {
                if (bob != null) bob.cancel();
                if (sway != null) sway.cancel();
            }
        });

        // Trạng thái đầu của hoạt ảnh vào: ẩn + lệch xuống / nhỏ lại, rồi chạy lần lượt.
        for (View v : headerParts) {
            v.setAlpha(0f);
            v.setTranslationY(dp(18));
        }
        for (View r : rows) {
            r.setAlpha(0f);
            r.setTranslationY(dp(30));
        }
        headerParts[0].setScaleX(0.2f);
        headerParts[0].setScaleY(0.2f);
        headerParts[0].setRotation(-24f);
        dialog.show();

        headerParts[0].animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f).rotation(0f)
                .setStartDelay(120).setDuration(700).setInterpolator(new OvershootInterpolator(1.7f)).start();
        for (int i = 1; i < headerParts.length; i++) {
            headerParts[i].animate().alpha(1f).translationY(0).setStartDelay(260 + 90L * i).setDuration(420)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).animate().alpha(1f).translationY(0).setStartDelay(560 + 80L * i).setDuration(420)
                    .setInterpolator(new DecelerateInterpolator(1.4f)).start();
        }
        // Sau khi nảy vào xong, cây bút nhẹ nhàng đung đưa lên xuống.
        View pencil = pencilHolder[0];
        bob = ObjectAnimator.ofFloat(pencil, View.TRANSLATION_Y, 0f, -dp(4));
        bob.setDuration(1800);
        bob.setStartDelay(1000);
        bob.setRepeatMode(ObjectAnimator.REVERSE);
        bob.setRepeatCount(ObjectAnimator.INFINITE);
        bob.setInterpolator(new AccelerateDecelerateInterpolator());
        bob.start();
        sway = ObjectAnimator.ofFloat(pencil, View.ROTATION, -5f, 5f);
        sway.setDuration(2300);
        sway.setStartDelay(1000);
        sway.setRepeatMode(ObjectAnimator.REVERSE);
        sway.setRepeatCount(ObjectAnimator.INFINITE);
        sway.setInterpolator(new AccelerateDecelerateInterpolator());
        sway.start();
    }

    private static android.graphics.drawable.Drawable circleMask() {
        GradientDrawable m = new GradientDrawable();
        m.setShape(GradientDrawable.OVAL);
        m.setColor(Color.WHITE);
        return m;
    }

    /** Banner + bong bóng; parts = [ô biểu tượng, tên app, nhãn phiên bản, mô tả] để làm hoạt ảnh vào. */
    private View buildHeader(View[] parts, View[] pencilHolder) {
        FrameLayout head = new FrameLayout(act);
        head.setBackground(new FbBanner(black));
        head.addView(new Bubbles(act, density), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setPadding(dp(24), dp(40), dp(24), dp(16));
        head.addView(c, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout tile = new FrameLayout(act);
        GradientDrawable tileBg = new GradientDrawable();
        tileBg.setColor(0x33FFFFFF);
        tileBg.setCornerRadius(dp(26));
        tileBg.setStroke(Math.max(1, dp(2)), 0x66FFFFFF);
        tile.setBackground(tileBg);
        tile.setElevation(dp(6));
        ImageView pencil = new ImageView(act);
        pencil.setImageResource(R.drawable.ic_pencil);
        pencil.setScaleType(ImageView.ScaleType.FIT_CENTER);
        tile.addView(pencil, new FrameLayout.LayoutParams(dp(54), dp(54), Gravity.CENTER));
        c.addView(tile, new LinearLayout.LayoutParams(dp(92), dp(92)));
        parts[0] = tile;
        pencilHolder[0] = pencil;

        TextView title = new TextView(act);
        title.setText(R.string.app_name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(30);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setPadding(0, dp(14), 0, 0);
        c.addView(title);
        parts[1] = title;

        TextView chip = new TextView(act);
        chip.setText("v" + Updater.versionName(act));
        chip.setTextColor(Color.WHITE);
        chip.setTextSize(12.5f);
        chip.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        chip.setPadding(dp(12), dp(3), dp(12), dp(3));
        GradientDrawable chipBg = new GradientDrawable();
        chipBg.setColor(0x33000000);
        chipBg.setCornerRadius(dp(12));
        chip.setBackground(chipBg);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = dp(6);
        c.addView(chip, cp);
        parts[2] = chip;

        TextView tag = new TextView(act);
        tag.setText(R.string.about_tagline);
        tag.setTextColor(0xDDFFFFFF);
        tag.setTextSize(13.5f);
        tag.setGravity(Gravity.CENTER);
        tag.setPadding(0, dp(10), 0, 0);
        c.addView(tag);
        parts[3] = tag;
        return head;
    }

    private View addRow(LinearLayout parent, int iconRes, String title, String sub, final Runnable action) {
        int card = black ? 0xFF121212 : dark ? 0xFF2B2B2B : 0xFFFFFFFF;
        int fg = dark ? 0xFFF2F2F2 : 0xFF212121;
        int dim = dark ? 0xFFB5B5B5 : 0xFF757575;

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(12), dp(12), dp(12));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(card);
        shape.setCornerRadius(dp(14));
        if (!dark) shape.setStroke(Math.max(1, dp(1)), 0x14000000);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33009688), shape, null));
        row.setElevation(dark ? 0 : dp(1));

        ImageView ic = new ImageView(act);
        ic.setImageResource(iconRes);
        row.addView(ic, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout texts = new LinearLayout(act);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = dp(14);
        row.addView(texts, tp);
        TextView t = new TextView(act);
        t.setText(title);
        t.setTextColor(fg);
        t.setTextSize(15.5f);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        texts.addView(t);
        TextView s = new TextView(act);
        s.setText(sub);
        s.setTextColor(dim);
        s.setTextSize(12.5f);
        s.setSingleLine(true);
        s.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        texts.addView(s);

        ImageView go = new ImageView(act);
        go.setImageResource(R.drawable.ic_arrow_right);
        go.setColorFilter(dim);
        row.addView(go, new LinearLayout.LayoutParams(dp(22), dp(22)));

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                action.run();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        parent.addView(row, lp);
        return row;
    }

    private void openUrl(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addCategory(Intent.CATEGORY_BROWSABLE);
            act.startActivity(i);
        } catch (RuntimeException e) {
            Toast.makeText(act, act.getString(R.string.about_no_browser, url), Toast.LENGTH_LONG).show();
        }
    }

    /** Bong bóng mờ trôi chậm trên banner; chỉ vẽ lại khi đang gắn vào cửa sổ nên đóng trang là dừng hẳn. */
    private static final class Bubbles extends View {
        // x, y (tỷ lệ), bán kính dp, tốc độ, pha, độ đậm
        private static final float[][] SPEC = {
                {0.10f, 0.28f, 38f, 0.8f, 0.0f, 0.10f}, {0.86f, 0.20f, 52f, 0.6f, 1.7f, 0.09f},
                {0.30f, 0.82f, 26f, 1.0f, 3.1f, 0.12f}, {0.72f, 0.74f, 44f, 0.7f, 4.4f, 0.08f},
                {0.52f, 0.12f, 18f, 1.2f, 2.2f, 0.14f}, {0.94f, 0.62f, 22f, 0.9f, 5.3f, 0.11f},
                {0.04f, 0.70f, 20f, 1.1f, 0.9f, 0.10f}};
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private boolean running;

        Bubbles(android.content.Context c, float density) {
            super(c);
            this.density = density;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            running = true;
            postInvalidateOnAnimation();
        }

        @Override
        protected void onDetachedFromWindow() {
            running = false;
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float t = SystemClock.uptimeMillis() / 1000f;
            int w = getWidth();
            int h = getHeight();
            for (float[] s : SPEC) {
                float cx = s[0] * w + (float) Math.sin(t * s[3] + s[4]) * 16f * density;
                float cy = s[1] * h + (float) Math.cos(t * s[3] * 0.8f + s[4]) * 13f * density;
                paint.setColor(((int) (s[5] * 255f) << 24) | 0x00FFFFFF);
                canvas.drawCircle(cx, cy, s[2] * density, paint);
            }
            if (running) postInvalidateOnAnimation();
        }
    }
}
