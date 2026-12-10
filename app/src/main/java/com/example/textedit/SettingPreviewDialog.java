package com.example.textedit;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

/**
 * Nút "⚡ Xem thử" cạnh mỗi công tắc trong Cài đặt và cửa sổ mô phỏng hoạt hình của nó: một khung code mini tự chạy
 * hoạt cảnh (xem {@link PreviewScenes}), tự đổi qua lại giữa BẬT và TẮT để so sánh; chạm vào khung thì dừng và đổi bằng
 * tay. Nút ở đáy cho phép bật / tắt thật công tắc ngay tại đây. Cửa sổ bung ra từ giữa với hiệu ứng đàn hồi.
 */
final class SettingPreviewDialog {

    private static final int TEAL = 0xFF26A69A;
    private static final int CARD = 0xFF21252B;
    private static final int CARD_EDGE = 0xFF3E4451;
    private static final int CYAN = 0xFF00E5FF;
    private static final int GREEN = 0xFF00E676;
    private static final int RED = 0xFFFF5252;
    private static final int MUTED = 0xFF9DA5B4;

    /** Một chu kỳ hoạt cảnh; hết chu kỳ thì đổi sang trạng thái ngược lại (khi còn ở chế độ tự động). */
    static final long CYCLE_MS = 2600;

    private SettingPreviewDialog() { }

    private static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** Nút viên thuốc "⚡ Xem thử" (icon tia chớp vẽ bằng vector + chữ), đặt bên trái công tắc. */
    static View createTestButton(Context ctx, View.OnClickListener click) {
        LinearLayout btn = new LinearLayout(ctx);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER_VERTICAL);
        btn.setPadding(dp(ctx, 9), dp(ctx, 4), dp(ctx, 11), dp(ctx, 4));
        btn.setMinimumHeight(dp(ctx, 32));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x1A26A69A);
        bg.setCornerRadius(dp(ctx, 16));
        bg.setStroke(Math.max(1, dp(ctx, 1)), 0x5526A69A);
        btn.setBackground(bg);

        ImageView ic = new ImageView(ctx);
        ic.setImageResource(R.drawable.ic_mn_bolt);
        ic.setColorFilter(TEAL);
        btn.addView(ic, new LinearLayout.LayoutParams(dp(ctx, 15), dp(ctx, 15)));

        TextView tv = new TextView(ctx);
        tv.setText(R.string.set_try);
        tv.setTextColor(TEAL);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setSingleLine(true);
        tv.setPadding(dp(ctx, 4), 0, 0, 0);
        btn.addView(tv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(ctx, 8), 0, dp(ctx, 10), 0);
        btn.setLayoutParams(lp);
        btn.setContentDescription(ctx.getString(R.string.set_try));
        btn.setOnClickListener(click);
        return btn;
    }

    /** Mở cửa sổ mô phỏng cho công tắc {@code sw} của cài đặt {@code key}; trả về hộp thoại để người gọi đóng khi cần. */
    static Dialog show(final Activity act, String key, int titleRes, int descRes, final Switch sw) {
        final Dialog dialog = new Dialog(act, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);

        // Thẻ nội dung nền tối; bọc thêm một lớp đệm trong suốt để hiệu ứng đàn hồi phóng quá cỡ không bị cửa sổ cắt.
        final LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(act, 18), dp(act, 16), dp(act, 18), dp(act, 12));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(CARD);
        cardBg.setCornerRadius(dp(act, 12));
        cardBg.setStroke(Math.max(1, dp(act, 1)), CARD_EDGE);
        card.setBackground(cardBg);

        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView bolt = new ImageView(act);
        bolt.setImageResource(R.drawable.ic_mn_bolt);
        bolt.setColorFilter(CYAN);
        head.addView(bolt, new LinearLayout.LayoutParams(dp(act, 18), dp(act, 18)));
        TextView header = new TextView(act);
        header.setText(act.getString(R.string.try_header, act.getString(titleRes).toUpperCase(Locale.getDefault())));
        header.setTextColor(CYAN);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setPadding(dp(act, 8), 0, 0, 0);
        head.addView(header, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(head);

        if (descRes != 0) {
            TextView desc = new TextView(act);
            desc.setText(descRes);
            desc.setTextColor(MUTED);
            desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            desc.setPadding(0, dp(act, 6), 0, 0);
            card.addView(desc);
        }

        final TextView state = new TextView(act);
        state.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        state.setTypeface(Typeface.DEFAULT_BOLD);

        final PreviewView pv = new PreviewView(act, key);
        pv.setOnStateChanged(new Runnable() {
            @Override
            public void run() {
                showState(act, state, pv.isOn());
            }
        });
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                dp(act, 160));
        pvLp.topMargin = dp(act, 12);
        pvLp.bottomMargin = dp(act, 10);
        card.addView(pv, pvLp);

        showState(act, state, true);
        card.addView(state);

        TextView hint = new TextView(act);
        hint.setText(R.string.try_hint);
        hint.setTextColor(MUTED);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setPadding(0, dp(act, 4), 0, 0);
        card.addView(hint);

        // Hàng nút: ĐÓNG và BẬT NGAY / TẮT NGAY (tùy công tắc đang ở đâu)
        LinearLayout actions = new LinearLayout(act);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(act, 14), 0, 0);

        TypedValue ripple = new TypedValue();
        act.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);

        TextView closeBtn = new TextView(act);
        closeBtn.setText(R.string.try_close);
        closeBtn.setTextColor(0xFFABB2BF);
        closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setMinimumHeight(dp(act, 40));
        closeBtn.setPadding(dp(act, 14), dp(act, 8), dp(act, 14), dp(act, 8));
        if (ripple.resourceId != 0) closeBtn.setBackgroundResource(ripple.resourceId);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        TextView applyBtn = new TextView(act);
        applyBtn.setText(sw.isChecked() ? R.string.try_off_now : R.string.try_on_now);
        applyBtn.setTextColor(0xFF1E2227);
        applyBtn.setTypeface(Typeface.DEFAULT_BOLD);
        applyBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        applyBtn.setGravity(Gravity.CENTER);
        applyBtn.setMinimumHeight(dp(act, 40));
        applyBtn.setPadding(dp(act, 16), dp(act, 8), dp(act, 16), dp(act, 8));
        GradientDrawable applyBg = new GradientDrawable();
        applyBg.setColor(GREEN);
        applyBg.setCornerRadius(dp(act, 6));
        applyBtn.setBackground(applyBg);
        applyBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sw.setChecked(!sw.isChecked());   // công tắc tự lưu vào cấu hình qua bộ lắng nghe của nó
                dialog.dismiss();
            }
        });

        actions.addView(closeBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams applyLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        applyLp.leftMargin = dp(act, 6);
        actions.addView(applyBtn, applyLp);
        card.addView(actions);

        FrameLayout holder = new FrameLayout(act);
        int pad = dp(act, 14);
        holder.setPadding(pad, pad, pad, pad);
        holder.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(holder);

        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            DisplayMetrics dm = act.getResources().getDisplayMetrics();
            int width = Math.min(dm.widthPixels - dp(act, 8), dp(act, 460));
            win.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        card.setScaleX(0.82f);
        card.setScaleY(0.82f);
        card.setAlpha(0f);
        dialog.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override
            public void onShow(android.content.DialogInterface di) {
                card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(340)
                        .setInterpolator(new OvershootInterpolator(1.4f)).start();
            }
        });
        dialog.show();
        return dialog;
    }

    private static void showState(Context ctx, TextView state, boolean on) {
        state.setText((on ? "● " : "○ ") + ctx.getString(on ? R.string.try_state_on : R.string.try_state_off));
        state.setTextColor(on ? GREEN : RED);
    }

    // ---------------------------------------------------------------------------------------------------------------

    /** Khung vẽ hoạt cảnh: chạy liên tục theo nhịp màn hình khi đang gắn vào cửa sổ. */
    private static final class PreviewView extends View {
        private final String key;
        private final CanvasGfx gfx = new CanvasGfx();
        private final float density;
        private long startMs;
        private boolean auto = true;       // tự đổi BẬT/TẮT cho tới khi người dùng chạm vào khung
        private boolean manualOn = true;
        private boolean running;
        private boolean shownOn = true;
        private Runnable onState;

        PreviewView(Context c, String key) {
            super(c);
            this.key = key;
            this.density = c.getResources().getDisplayMetrics().density;
            setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean now = currentOn(SystemClock.uptimeMillis());
                    auto = false;
                    manualOn = !now;
                    startMs = SystemClock.uptimeMillis();   // hoạt cảnh chạy lại từ đầu ở trạng thái mới
                    invalidate();
                }
            });
        }

        void setOnStateChanged(Runnable r) {
            onState = r;
        }

        boolean isOn() {
            return shownOn;
        }

        private boolean currentOn(long now) {
            return auto ? (((now - startMs) / CYCLE_MS) % 2 == 0) : manualOn;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            startMs = SystemClock.uptimeMillis();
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
            long now = SystemClock.uptimeMillis();
            long el = Math.max(0L, now - startMs);
            float t = (el % CYCLE_MS) / (float) CYCLE_MS;
            boolean on = currentOn(now);
            if (on != shownOn) {
                shownOn = on;
                if (onState != null) post(onState);   // cập nhật nhãn trạng thái ngoài lượt vẽ
            }
            gfx.begin(canvas, getWidth(), getHeight(), density);
            try {
                PreviewScenes.draw(key, gfx, on, t);
            } catch (RuntimeException e) {
                // Một cảnh vẽ lỗi chỉ làm trống khung, không được làm sập màn hình Cài đặt.
            }
            if (running) postInvalidateOnAnimation();
        }
    }

    /** {@link Gfx} chạy trên Canvas của Android; phông chữ đơn cách như trong khung soạn thảo. */
    private static final class CanvasGfx implements Gfx {
        private Canvas c;
        private float w, h, d;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Path path = new Path();

        void begin(Canvas canvas, int wpx, int hpx, float density) {
            c = canvas;
            w = wpx;
            h = hpx;
            d = density;
            p.setTypeface(Typeface.MONOSPACE);
        }

        @Override
        public float w() {
            return w;
        }

        @Override
        public float h() {
            return h;
        }

        @Override
        public float d() {
            return d;
        }

        @Override
        public void fill(float l, float t, float rr, float b, float radius, int argb) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(argb);
            if (radius > 0f) {
                r.set(l, t, rr, b);
                c.drawRoundRect(r, radius, radius, p);
            } else {
                c.drawRect(l, t, rr, b, p);
            }
        }

        @Override
        public void stroke(float l, float t, float rr, float b, float radius, float width, int argb) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(width);
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setColor(argb);
            if (radius > 0f) {
                r.set(l, t, rr, b);
                c.drawRoundRect(r, radius, radius, p);
            } else {
                c.drawRect(l, t, rr, b, p);
            }
        }

        @Override
        public void line(float x1, float y1, float x2, float y2, float width, int argb) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(width);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(argb);
            c.drawLine(x1, y1, x2, y2, p);
        }

        @Override
        public void poly(float[] xy, int argb) {
            if (xy.length < 6) return;
            path.reset();
            path.moveTo(xy[0], xy[1]);
            for (int i = 2; i + 1 < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
            path.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(argb);
            c.drawPath(path, p);
        }

        @Override
        public void text(String s, float x, float y, float size, int argb) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(argb);
            p.setTextSize(size);
            c.drawText(s, x, y, p);
        }

        @Override
        public float measure(String s, float size) {
            p.setTextSize(size);
            return p.measureText(s);
        }

        @Override
        public void save() {
            c.save();
        }

        @Override
        public void restore() {
            c.restore();
        }

        @Override
        public void translate(float dx, float dy) {
            c.translate(dx, dy);
        }

        @Override
        public void clip(float l, float t, float rr, float b, float radius) {
            if (radius > 0f) {
                path.reset();
                r.set(l, t, rr, b);
                path.addRoundRect(r, radius, radius, Path.Direction.CW);
                c.clipPath(path);
            } else {
                c.clipRect(l, t, rr, b);
            }
        }
    }
}
