package com.example.textedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.Spanned;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Bảng chọn màu giống QuickEdit: không tiêu đề; vòng chọn sắc độ (đỏ ở 3 giờ, sắc độ tăng NGƯỢC chiều kim đồng hồ) có nút
 * tròn và đĩa màu hiện tại ở giữa; dưới là hai thanh trượt (S: trắng → màu thuần, V: màu thuần → đen); ô "# RRGGBB" đồng bộ hai
 * chiều với vòng và thanh; hai nút "Hủy bỏ" / "OK". Trả về 0xRRGGBB. Phần tính toán nằm trong ColorUtil.
 */
final class ColorPickerDialog {

    interface Callback {
        void onColor(int rgb);
    }

    private ColorPickerDialog() { }

    static void show(final Activity a, int initialRgb, final Callback cb) {
        final float d = a.getResources().getDisplayMetrics().density;
        final float[] hsv = new float[3]; // sắc độ 0..360, bão hòa 0..1, sáng 0..1: nguồn dữ liệu màu duy nhất
        ColorUtil.rgbToHsv(initialRgb & 0xFFFFFF, hsv);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Math.round(24 * d), Math.round(16 * d), Math.round(24 * d), Math.round(4 * d));

        final WheelView wheel = new WheelView(a);
        col.addView(wheel, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        final SliderView sat = new SliderView(a);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Math.round(6 * d);
        col.addView(sat, slp);
        final SliderView val = new SliderView(a);
        col.addView(val, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        // Hàng "# RRGGBB"
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        final TextView hash = new TextView(a);
        hash.setText("#");
        hash.setTextSize(22);
        final EditText hex = new EditText(a);
        hex.setSingleLine(true);
        hex.setTextSize(22);
        hex.setGravity(Gravity.CENTER);
        hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        hex.setFilters(new InputFilter[]{HEX_ONLY, new InputFilter.LengthFilter(6)});
        hex.setBackgroundTintList(ColorStateList.valueOf(hex.getCurrentTextColor())); // gạch chân cùng màu chữ (trắng ở nền tối)
        hash.setTextColor(hex.getTextColors().withAlpha(0xB0).getDefaultColor());
        row.addView(hash, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(Math.round(104 * d),
                LinearLayout.LayoutParams.WRAP_CONTENT);
        hp.leftMargin = Math.round(8 * d);
        row.addView(hex, hp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        rp.topMargin = Math.round(12 * d);
        col.addView(row, rp);

        final boolean[] fromHex = {false}; // đang cập nhật theo ô hex: không ghi đè chữ người dùng đang gõ
        final Runnable refresh = new Runnable() {
            @Override
            public void run() {
                int rgb = ColorUtil.hsvToRgb(hsv[0], hsv[1], hsv[2]);
                wheel.set(hsv[0], rgb);
                sat.set(opaque(ColorUtil.hsvToRgb(hsv[0], 0f, hsv[2])), opaque(ColorUtil.hsvToRgb(hsv[0], 1f, hsv[2])),
                        hsv[1], opaque(rgb));
                val.set(opaque(ColorUtil.hsvToRgb(hsv[0], hsv[1], 1f)), 0xFF000000, 1f - hsv[2], opaque(rgb));
                if (!fromHex[0]) {
                    String t = ColorUtil.toHex(rgb);
                    if (!t.contentEquals(hex.getText())) {
                        fromHex[0] = true;
                        hex.setText(t);
                        hex.setSelection(t.length());
                        fromHex[0] = false;
                    }
                }
            }
        };
        wheel.setListener(new WheelView.Listener() {
            @Override
            public void onHue(float hue) {
                hsv[0] = hue;
                refresh.run();
            }
        });
        sat.setListener(new SliderView.Listener() {
            @Override
            public void onFraction(float f) {
                hsv[1] = f;
                refresh.run();
            }
        });
        val.setListener(new SliderView.Listener() {
            @Override
            public void onFraction(float f) {
                hsv[2] = 1f - f; // thanh V chạy từ sáng nhất (trái) tới đen (phải)
                refresh.run();
            }
        });
        hex.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                if (fromHex[0] || s.length() != 6) return; // chỉ đổi màu khi đủ 6 chữ số (3 chữ số được xử lý lúc bấm OK / xong)
                int rgb = ColorUtil.parseHex(s.toString());
                if (rgb < 0) return;
                float[] t = new float[3];
                ColorUtil.rgbToHsv(rgb, t);
                if (t[1] > 0f && t[2] > 0f) hsv[0] = t[0]; // xám / đen không có sắc độ: giữ sắc độ đang chọn
                hsv[1] = t[1];
                hsv[2] = t[2];
                fromHex[0] = true;
                refresh.run();
                fromHex[0] = false;
            }
        });
        hex.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    applyHexField(hex, hsv, fromHex, refresh);
                    android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                            a.getSystemService(Activity.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.hideSoftInputFromWindow(hex.getWindowToken(), 0);
                    hex.clearFocus();
                    return true;
                }
                return false;
            }
        });

        refresh.run();

        ScrollView scroll = new ScrollView(a);
        scroll.addView(col);

        AlertDialog dlg = new AlertDialog.Builder(a)
                .setView(scroll)
                .setNegativeButton(R.string.cancel_full, null)
                .setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int w) {
                        applyHexField(hex, hsv, fromHex, refresh); // ô hex còn dở (ví dụ 3 chữ số) thì lấy theo ô, rồi mới chốt
                        cb.onColor(ColorUtil.hsvToRgb(hsv[0], hsv[1], hsv[2]));
                    }
                })
                .create();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        }
        dlg.show();
    }

    /** Ô hex có 3 hoặc 6 chữ số hợp lệ thì lấy làm màu hiện tại (và viết lại thành 6 chữ số). */
    private static void applyHexField(EditText hex, float[] hsv, boolean[] fromHex, Runnable refresh) {
        int rgb = ColorUtil.parseHex(hex.getText().toString());
        if (rgb >= 0) {
            float[] t = new float[3];
            ColorUtil.rgbToHsv(rgb, t);
            if (t[1] > 0f && t[2] > 0f) hsv[0] = t[0];
            hsv[1] = t[1];
            hsv[2] = t[2];
        }
        fromHex[0] = false;
        refresh.run(); // viết lại ô hex theo màu hiện tại (kể cả khi gõ dở không hợp lệ: về lại màu đang chọn)
    }

    private static int opaque(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    /** Chỉ nhận chữ số hex, tự đổi thành chữ hoa (dán "#80ff00" cũng được). */
    private static final InputFilter HEX_ONLY = new InputFilter() {
        @Override
        public CharSequence filter(CharSequence src, int start, int end, Spanned dest, int dstart, int dend) {
            StringBuilder sb = new StringBuilder(end - start);
            for (int i = start; i < end; i++) {
                char c = Character.toUpperCase(src.charAt(i));
                if ((c >= '0' && c <= '9') || (c >= 'A' && c <= 'F')) sb.append(c);
            }
            return sb.toString();
        }
    };

    // =====================================================================================================
    // Vòng chọn sắc độ
    // =====================================================================================================

    private static final class WheelView extends View {

        interface Listener {
            void onHue(float hue);
        }

        private final float d;
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] pt = new float[2];
        private float[] geo;
        private float hue;
        private int rgb;
        private boolean tracking;
        private Listener listener;

        WheelView(Activity a) {
            super(a);
            d = a.getResources().getDisplayMetrics().density;
            ring.setStyle(Paint.Style.STROKE);
        }

        void setListener(Listener l) {
            listener = l;
        }

        void set(float hue, int rgb) {
            this.hue = hue;
            this.rgb = rgb;
            invalidate();
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int want = Math.round(256 * d);
            int size = MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED
                    ? want : Math.min(want, MeasureSpec.getSize(wSpec));
            setMeasuredDimension(size, size);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            geo = ColorUtil.wheelGeometry(w, h, d);
            // SweepGradient chạy THEO chiều kim đồng hồ từ 3 giờ; sắc độ tăng NGƯỢC chiều kim đồng hồ nên thứ tự là
            // đỏ → tím hồng → lam → lục lam → lục → vàng → đỏ.
            ring.setShader(new SweepGradient(geo[0], geo[1], new int[]{0xFFFF0000, 0xFFFF00FF, 0xFF0000FF, 0xFF00FFFF,
                    0xFF00FF00, 0xFFFFFF00, 0xFFFF0000}, null));
            ring.setStrokeWidth(geo[3]);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (geo == null) return;
            c.drawCircle(geo[0], geo[1], geo[2], ring);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(0xFF000000 | rgb);
            c.drawCircle(geo[0], geo[1], geo[4], fill);
            ColorUtil.wheelThumb(geo, hue, pt);
            fill.setColor(0x66000000);
            c.drawCircle(pt[0], pt[1], geo[5], fill);
            fill.setColor(0xFF000000 | ColorUtil.hsvToRgb(hue, 1f, 1f));
            c.drawCircle(pt[0], pt[1], geo[6], fill);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (geo == null) return false;
            float dx = e.getX() - geo[0];
            float dy = geo[1] - e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    double dist = Math.hypot(dx, dy);
                    // Chỉ nhận chạm gần vành (vành mảnh nên chừa vùng chạm rộng); chạm vào đĩa giữa thì để ScrollView xử lý.
                    if (Math.abs(dist - geo[2]) > 40 * d) return false;
                    tracking = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    move(dx, dy);
                    return true;
                }
                case MotionEvent.ACTION_MOVE:
                    if (tracking) move(dx, dy);
                    return tracking;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    boolean was = tracking;
                    tracking = false;
                    return was;
                default:
                    return tracking;
            }
        }

        private void move(float dx, float dy) {
            float h = ColorUtil.hueAt(dx, dy);
            hue = h;
            invalidate();
            if (listener != null) listener.onHue(h);
        }
    }

    // =====================================================================================================
    // Thanh trượt S / V
    // =====================================================================================================

    private static final class SliderView extends View {

        interface Listener {
            void onFraction(float f);
        }

        private final float d;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float[] geo;
        private int c0 = 0xFFFFFFFF;
        private int c1 = 0xFF000000;
        private int dot = 0xFFFFFFFF;
        private float frac;
        private boolean tracking;
        private boolean shaderDirty = true;
        private Listener listener;

        SliderView(Activity a) {
            super(a);
            d = a.getResources().getDisplayMetrics().density;
        }

        void setListener(Listener l) {
            listener = l;
        }

        void set(int from, int to, float fraction, int dotColor) {
            c0 = from;
            c1 = to;
            frac = ColorUtil.clamp01(fraction);
            dot = dotColor;
            shaderDirty = true;
            invalidate();
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int want = Math.round(256 * d); // đúng bề rộng vòng màu: đường ray thẳng hàng với mép vành
            int w = MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED
                    ? want : Math.min(want, MeasureSpec.getSize(wSpec));
            setMeasuredDimension(w, Math.round(36 * d));
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            geo = ColorUtil.sliderGeometry(w, h, d);
            shaderDirty = true;
        }

        @Override
        protected void onDraw(Canvas c) {
            if (geo == null) return;
            if (shaderDirty) {
                track.setShader(new LinearGradient(geo[0], 0, geo[1], 0, c0, c1, Shader.TileMode.CLAMP));
                shaderDirty = false;
            }
            float half = geo[3] / 2f;
            box.set(geo[0], geo[2] - half, geo[1], geo[2] + half);
            c.drawRoundRect(box, half, half, track);
            float x = geo[0] + frac * (geo[1] - geo[0]);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(0x66000000);
            c.drawCircle(x, geo[2], geo[4], fill);
            fill.setColor(dot);
            c.drawCircle(x, geo[2], geo[5], fill);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (geo == null) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    tracking = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    move(e.getX());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (tracking) move(e.getX());
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    tracking = false;
                    return true;
                default:
                    return true;
            }
        }

        private void move(float x) {
            float span = Math.max(1f, geo[1] - geo[0]);
            frac = ColorUtil.clamp01((x - geo[0]) / span);
            invalidate();
            if (listener != null) listener.onFraction(frac);
        }
    }
}
