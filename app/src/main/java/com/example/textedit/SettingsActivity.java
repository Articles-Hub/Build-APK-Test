package com.example.textedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Màn hình cài đặt, chia ba nhóm: Hiển thị, Trình soạn thảo, Tệp và hệ thống.
 * Các mục chỉnh cỡ/độ dày dùng thanh trượt kèm nút Xong.
 */
public class SettingsActivity extends Activity {

    private static final int REQ_FONT = 10;
    private static final int REQ_IMAGE = 11;
    private static final int REQ_VIDEO = 12;

    private static final String[] FONT_KEYS = {"monospace", "sans", "serif", "casual", "cursive"};
    private static final String[] FONT_NAMES = {"Monospace", "Sans-serif", "Serif", "Casual", "Cursive"};
    private static final String[] THEME_KEYS = {"system", "light", "dark", "amoled"};
    private static final String[] EOL_KEYS = {"lf", "crlf", "cr"};
    private static final String[] EOL_NAMES = {"LF (Unix, Android, macOS)", "CRLF (Windows)", "CR (Mac cũ)"};
    private static final int[] PALETTE = {
            0xFF000000, 0xFFFFFFFF, 0xFF424242, 0xFF9E9E9E,
            0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047,
            0xFF00ACC1, 0xFF1E88E5, 0xFF8E24AA, 0xFFEC407A,
            0xFF6D4C41, 0xFFFFF8E1, 0xFF1B1B2F, 0xFFB3E5FC};

    // Kiểu xem trước bên dưới thanh trượt
    private static final int PREVIEW_NONE = 0;
    private static final int PREVIEW_FONT = 1;
    private static final int PREVIEW_SPACING = 2;
    private static final int PREVIEW_INDENT = 3;

    private interface IntCallback {
        void on(int value);
    }

    private interface StringCallback {
        void on(String value);
    }

    private interface Fmt {
        String format(int v);
    }

    private SharedPreferences p;
    private LinearLayout list;
    private boolean black;
    private android.app.Dialog previewDialog;   // cửa sổ "Xem thử" đang mở (đóng khi màn hình bị hủy)

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Prefs.wrap(base));
    }

    @Override
    protected void onDestroy() {
        if (previewDialog != null && previewDialog.isShowing()) previewDialog.dismiss();
        previewDialog = null;
        super.onDestroy();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Prefs.applyTheme(this);
        super.onCreate(savedInstanceState);
        setTitle(R.string.action_settings);
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true); // nút ← quay lại
        p = Prefs.get(this);
        black = Prefs.isBlack(this);
        if (black) {
            getWindow().setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            if (getActionBar() != null) getActionBar().setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        }
        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        setContentView(sv);
        build();
    }

    @Override
    public boolean onOptionsItemSelected(android.view.MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void build() {
        list.removeAllViews();

        // ----- HIỂN THỊ (cái gì thuộc về mắt) -----
        section(R.string.grp_appearance);
        row(R.string.set_theme, themeName(), 0, v -> pickTheme());
        row(R.string.set_typography, typographySummary(), 0, v -> showTypography());
        toggle(R.string.set_line_numbers, R.string.dsc_lines, Prefs.LINES, Prefs.DEF_LINES);
        toggle(R.string.set_highlight, R.string.dsc_highlight, Prefs.HIGHLIGHT, true);
        toggle(R.string.set_cur_line, R.string.dsc_cur_line, Prefs.CUR_LINE, true);
        toggle(R.string.set_accessory, R.string.dsc_accessory, Prefs.ACCESSORY, true);
        toggle(R.string.set_status_bar, R.string.dsc_status_bar, Prefs.STATUSBAR, false);
        toggle(R.string.set_action_row, R.string.dsc_action_row, Prefs.ACTIONS, false);
        toggle(R.string.set_fullscreen, R.string.dsc_fullscreen, Prefs.FULLSCREEN, false);
        row(R.string.set_background, bgName(), 0, v -> pickBackground());
        String bgt = p.getString(Prefs.BG_TYPE, "none");
        boolean media = "image".equals(bgt) || "video".equals(bgt);
        if (media) { // chỉ hiện độ đậm nền khi đã chọn ảnh/video; thanh trượt nằm ngay trong dòng, kéo là áp dụng
            inlineSlider(R.string.set_overlay, Prefs.OVERLAY, 0, 100, 5, Prefs.MEDIA_OVERLAY, v -> v + "%");
        }
        if (p.contains(Prefs.TEXT_COLOR)) {
            row(R.string.set_text_color, "████", p.getInt(Prefs.TEXT_COLOR, Color.BLACK), v -> pickTextColor());
        } else {
            row(R.string.set_text_color, getString(R.string.color_auto), 0, v -> pickTextColor());
        }
        row(R.string.set_language, langName(), 0, v -> pickLanguage());

        // ----- SOẠN THẢO (cái gì thuộc về tay gõ phím) -----
        section(R.string.grp_editor);
        toggle(R.string.set_wrap, R.string.dsc_wrap, Prefs.WRAP, Prefs.DEF_WRAP);
        toggle(R.string.set_auto_indent, R.string.dsc_auto_indent, Prefs.AUTOINDENT, true);
        toggle(R.string.set_auto_pair, R.string.dsc_auto_pair, Prefs.AUTOPAIR, true);
        slider(R.string.set_tab_size, Prefs.TAB_SIZE, 2, 8, 1, Prefs.DEF_TAB_SIZE, new Fmt() {
            @Override
            public String format(int v) {
                return getString(R.string.fmt_spaces, v);
            }
        }, PREVIEW_INDENT);
        toggle(R.string.set_tab_spaces, R.string.dsc_tab_spaces, Prefs.TAB_SPACES, Prefs.DEF_TAB_SPACES);
        toggle(R.string.set_show_ws, R.string.dsc_show_ws, Prefs.SHOW_WS, false);
        toggle(R.string.set_suggest, R.string.dsc_suggest, Prefs.SUGGEST, false);
        // Thanh công cụ Mini: 11 nút chuẩn kéo đổi chỗ / ẩn hiện; đóng hộp thoại thì dựng lại để cập nhật dòng tóm tắt.
        row(R.string.set_minibar, getString(R.string.minibar_summary,
                MiniBar.standardShown(MiniBar.load(p)).size(), MiniBar.STANDARD.length), 0,
                v -> MiniBarSettingsDialog.show(this, () -> build()));
        toggle(R.string.set_back_undo, R.string.dsc_back_undo, Prefs.BACK_UNDO, false);

        // ----- TỆP VÀ HỆ THỐNG (cái gì thuộc về lưu trữ) -----
        section(R.string.grp_files);
        toggle(R.string.set_restore, R.string.dsc_restore, Prefs.RESTORE, true);
        toggle(R.string.set_drafts, R.string.dsc_drafts, Prefs.DRAFTS, true);
        toggle(R.string.set_auto_save, R.string.dsc_autosave, Prefs.AUTOSAVE, false);
        toggle(R.string.set_backup, R.string.dsc_backup, Prefs.BACKUP, false);
        row(R.string.set_enc_eol, p.getString(Prefs.DEFAULT_ENC, "UTF-8") + "  \u2022  " + eolName(), 0,
                v -> pickEncEol());
        toggle(R.string.set_root, R.string.dsc_root, Prefs.ROOT, false);
        row(R.string.set_compiler_url, p.getString(Prefs.COMPILER_URL, Prefs.DEFAULT_COMPILER) + "\n"
                + getString(R.string.dsc_compiler), 0, v -> pickCompiler());
        toggle(R.string.set_update_auto, R.string.dsc_update_auto, Prefs.UPD_AUTO, true);
        row(R.string.set_update, getString(R.string.upd_version, Updater.versionName(this)), 0,
                v -> Updater.check(this));
    }

    // ---------- Các mục gộp ----------

    private String typographySummary() {
        int size = clamp(p.getInt(Prefs.FONT_SIZE, Prefs.DEFAULT_FONT_SIZE), 8, 36);
        int sp = clamp(p.getInt(Prefs.LINE_SPACING, Prefs.DEFAULT_SPACING), 10, 20);
        return getString(R.string.typo_summary, fontName(), size, String.format(Locale.US, "%.1fx", sp / 10f));
    }

    /** Phông chữ + cỡ chữ + giãn dòng trong một hộp thoại: hai thanh trượt, xem trước trực tiếp, nút Xong. */
    private void showTypography() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(8), dp(24), dp(4));

        final TextView sample = new TextView(this);
        final SeekBar[] bars = new SeekBar[2];
        final Runnable refresh = () -> {
            if (bars[0] == null || bars[1] == null) return;
            sample.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8 + bars[0].getProgress());
            sample.setLineSpacing(0f, (10 + bars[1].getProgress()) / 10f);
        };
        bars[0] = sliderRow(box, R.string.set_font_size, 8, 36, 1,
                clamp(p.getInt(Prefs.FONT_SIZE, Prefs.DEFAULT_FONT_SIZE), 8, 36), v -> v + " sp", refresh);
        bars[1] = sliderRow(box, R.string.set_line_spacing, 10, 20, 1,
                clamp(p.getInt(Prefs.LINE_SPACING, Prefs.DEFAULT_SPACING), 10, 20),
                v -> String.format(Locale.US, "%.1fx", v / 10f), refresh);

        sample.setTypeface(previewTypeface());
        sample.setText(R.string.slider_sample_lines);
        sample.setPadding(dp(8), dp(16), dp(8), dp(8));
        box.addView(sample);
        refresh.run();

        new AlertDialog.Builder(this)
                .setTitle(R.string.set_typography)
                .setView(box)
                .setPositiveButton(R.string.done, (d, w) -> {
                    p.edit().putInt(Prefs.FONT_SIZE, 8 + bars[0].getProgress())
                            .putInt(Prefs.LINE_SPACING, 10 + bars[1].getProgress()).apply();
                    build();
                })
                .setNeutralButton(R.string.set_font, (d, w) -> pickFont())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private SeekBar sliderRow(LinearLayout box, int labelRes, final int min, int max, final int step, int cur,
                              final Fmt fmt, final Runnable onChange) {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        TextView label = new TextView(this);
        label.setText(labelRes);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        head.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final TextView value = new TextView(this);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setText(fmt.format(cur));
        head.addView(value);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(14);
        box.addView(head, hp);

        SeekBar bar = new SeekBar(this);
        bar.setMax((max - min) / step);
        bar.setProgress((cur - min) / step);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
                value.setText(fmt.format(min + progress * step));
                if (onChange != null) onChange.run();
            }

            @Override
            public void onStartTrackingTouch(SeekBar b) { }

            @Override
            public void onStopTrackingTouch(SeekBar b) { }
        });
        box.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return bar;
    }

    private void pickEncEol() {
        String[] items = {getString(R.string.set_default_enc), getString(R.string.set_default_eol)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.set_enc_eol)
                .setItems(items, (d, which) -> {
                    if (which == 0) pickDefaultEncoding();
                    else pickDefaultEol();
                })
                .show();
    }

    private void pickCompiler() {
        String[] items = {getString(R.string.set_compiler_url), getString(R.string.set_compiler_token)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.set_compiler_url)
                .setItems(items, (d, which) -> {
                    if (which == 0) askText(R.string.set_compiler_url, Prefs.COMPILER_URL, Prefs.DEFAULT_COMPILER, false);
                    else askText(R.string.set_compiler_token, Prefs.COMPILER_TOKEN, "", true);
                })
                .show();
    }

    // ---------- Dựng giao diện ----------

    private void section(int titleRes) {
        TextView t = new TextView(this);
        t.setText(titleRes);
        t.setAllCaps(true);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setTextColor(0xFF009688); // xanh ngọc như tiêu đề nhóm trong PreferenceScreen
        t.setPadding(dp(16), dp(22), dp(16), dp(6));
        list.addView(t);
    }

    private void row(int titleRes, String value, int valueColor, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(dp(16), dp(14), dp(16), dp(14));
        r.setBackgroundResource(android.R.drawable.list_selector_background);

        TextView t = new TextView(this);
        t.setText(titleRes);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);

        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        if (valueColor != 0) {
            v.setTextColor(valueColor);
            v.setBackgroundColor(0xFF9E9E9E);
        } else {
            v.setTextColor(0xFF757575);
        }

        r.addView(t);
        r.addView(v);
        r.setOnClickListener(click);
        list.addView(r);
        divider();
    }

    /** Vạch kẻ mảnh giữa các dòng, giúp mắt dò từ tên mục sang công tắc. */
    private void divider() {
        View v = new View(this);
        v.setBackgroundColor(Prefs.isDark(this) ? 0x33FFFFFF : 0x1F000000);
        list.addView(v, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
    }

    /** Dòng bật/tắt: tiêu đề chữ to, mô tả nhỏ màu xám bên dưới, công tắc ở lề phải. */
    private void toggle(int titleRes, int descRes, final String key, boolean def) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(16), dp(12), dp(16), dp(12));
        r.setBackgroundResource(android.R.drawable.list_selector_background);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(titleRes);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        col.addView(t);
        TextView d = new TextView(this);
        d.setText(descRes);
        d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        d.setTextColor(0xFF757575);
        col.addView(d);
        r.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final Switch sw = new Switch(this);
        sw.setChecked(p.getBoolean(key, def));
        sw.setOnCheckedChangeListener((b, checked) -> p.edit().putBoolean(key, checked).apply());
        if (PreviewScenes.has(key)) {
            // "⚡ Xem thử" nằm ngay bên trái công tắc: mở cửa sổ mô phỏng hoạt hình BẬT / TẮT của riêng mục này.
            r.addView(SettingPreviewDialog.createTestButton(this, v -> {
                if (previewDialog != null && previewDialog.isShowing()) previewDialog.dismiss();
                previewDialog = SettingPreviewDialog.show(this, key, titleRes, descRes, sw);
            }));
        }
        r.addView(sw);
        r.setOnClickListener(v -> sw.toggle());
        list.addView(r);
        divider();
    }

    /** Dòng có thanh kéo ngay tại chỗ (không mở hộp thoại): phần trăm nhảy theo ngón tay và lưu ngay khi kéo. */
    private void inlineSlider(int titleRes, final String key, final int min, final int max, final int step,
                              int def, final Fmt fmt) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(8));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        TextView title = new TextView(this);
        title.setText(titleRes);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        top.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final TextView value = new TextView(this);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setTextColor(0xFF009688);
        int cur = clamp(p.getInt(key, def), min, max);
        value.setText(fmt.format(cur));
        top.addView(value);
        box.addView(top);

        SeekBar bar = new SeekBar(this);
        bar.setMax((max - min) / step);
        bar.setProgress((cur - min) / step);
        bar.setPadding(dp(8), dp(10), dp(8), dp(4));
        bar.setOnTouchListener((v, ev) -> {
            // Kéo ngang trên thanh trượt thì danh sách không được cuộn dọc theo.
            if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
                int v = min + progress * step;
                value.setText(fmt.format(v));
                if (fromUser) p.edit().putInt(key, v).apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar b) { }

            @Override
            public void onStopTrackingTouch(SeekBar b) { }
        });
        box.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        list.addView(box);
        divider();
    }

    // ---------- Thanh trượt + nút Xong ----------

    private void slider(final int titleRes, final String key, final int min, final int max, final int step,
                        final int def, final Fmt fmt, final int preview) {
        final int current = clamp(p.getInt(key, def), min, max);
        row(titleRes, fmt.format(current), 0, v -> showSlider(titleRes, key, min, max, step, current, fmt, preview));
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private void showSlider(int titleRes, final String key, final int min, final int max, final int step,
                            int current, final Fmt fmt, final int previewMode) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(16), dp(24), dp(8));

        final TextView value = new TextView(this);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setGravity(Gravity.CENTER);
        value.setText(fmt.format(current));
        box.addView(value);

        final SeekBar bar = new SeekBar(this);
        bar.setMax((max - min) / step);
        bar.setProgress((current - min) / step);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        box.addView(bar, lp);

        final TextView sample = new TextView(this);
        if (previewMode != PREVIEW_NONE) {
            sample.setTypeface(previewTypeface());
            sample.setTextSize(TypedValue.COMPLEX_UNIT_SP, p.getInt(Prefs.FONT_SIZE, Prefs.DEFAULT_FONT_SIZE));
            sample.setPadding(dp(8), dp(16), dp(8), dp(8));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            sp.topMargin = dp(8);
            box.addView(sample, sp);
        }
        updatePreview(sample, previewMode, current);

        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
                int v = min + progress * step;
                value.setText(fmt.format(v));
                updatePreview(sample, previewMode, v);
            }

            @Override
            public void onStartTrackingTouch(SeekBar b) { }

            @Override
            public void onStopTrackingTouch(SeekBar b) { }
        });

        new AlertDialog.Builder(this)
                .setTitle(titleRes)
                .setView(box)
                .setPositiveButton(R.string.done, (d, w) -> {
                    int v = min + bar.getProgress() * step;
                    p.edit().putInt(key, v).apply();
                    build();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void updatePreview(TextView sample, int mode, int v) {
        switch (mode) {
            case PREVIEW_FONT:
                sample.setTextSize(TypedValue.COMPLEX_UNIT_SP, v);
                sample.setLineSpacing(0f, clamp(p.getInt(Prefs.LINE_SPACING, Prefs.DEFAULT_SPACING), 10, 20) / 10f);
                sample.setText(R.string.slider_sample);
                break;
            case PREVIEW_SPACING:
                sample.setLineSpacing(0f, v / 10f);
                sample.setText(R.string.slider_sample_lines);
                break;
            case PREVIEW_INDENT:
                sample.setTypeface(Typeface.MONOSPACE);
                StringBuilder pad = new StringBuilder();
                for (int i = 0; i < v; i++) pad.append(' ');
                sample.setText("if (x) {\n" + pad + "return 1;\n}");
                break;
            default:
                break;
        }
    }

    private Typeface previewTypeface() {
        String f = p.getString(Prefs.FONT, "monospace");
        switch (f) {
            case "sans":
                return Typeface.SANS_SERIF;
            case "serif":
                return Typeface.SERIF;
            case "casual":
                return Typeface.create("casual", Typeface.NORMAL);
            case "cursive":
                return Typeface.create("cursive", Typeface.NORMAL);
            case "custom":
                try {
                    File file = new File(getFilesDir(), "custom_font");
                    if (file.exists()) return Typeface.createFromFile(file);
                } catch (Exception ignored) {
                    // rơi về monospace
                }
                return Typeface.MONOSPACE;
            default:
                return Typeface.MONOSPACE;
        }
    }

    // ---------- Giao diện sáng/tối, màu chữ ----------

    private String themeName() {
        String t = p.getString(Prefs.THEME, Prefs.DEF_THEME);
        if ("light".equals(t)) return getString(R.string.theme_light);
        if ("dark".equals(t)) return getString(R.string.theme_dark);
        if ("amoled".equals(t)) return getString(R.string.theme_amoled);
        return getString(R.string.theme_system);
    }

    private void pickTheme() {
        String[] items = {getString(R.string.theme_system), getString(R.string.theme_light),
                getString(R.string.theme_dark), getString(R.string.theme_amoled)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.set_theme)
                .setItems(items, (d, which) -> {
                    p.edit().putString(Prefs.THEME, THEME_KEYS[which]).apply();
                    recreate();
                })
                .show();
    }

    private void pickTextColor() {
        String[] items = {getString(R.string.color_auto), getString(R.string.color_choose)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.set_text_color)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        p.edit().remove(Prefs.TEXT_COLOR).apply();
                        build();
                    } else {
                        colorDialog(R.string.set_text_color, c -> {
                            p.edit().putInt(Prefs.TEXT_COLOR, c).apply();
                            build();
                        });
                    }
                })
                .show();
    }

    // ---------- Tệp và hệ thống ----------

    private String eolName() {
        String k = p.getString(Prefs.DEFAULT_EOL, "lf");
        for (int i = 0; i < EOL_KEYS.length; i++) {
            if (EOL_KEYS[i].equals(k)) return EOL_NAMES[i];
        }
        return EOL_NAMES[0];
    }

    private void pickDefaultEol() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.set_default_eol)
                .setItems(EOL_NAMES, (d, which) -> {
                    p.edit().putString(Prefs.DEFAULT_EOL, EOL_KEYS[which]).apply();
                    build();
                })
                .show();
    }

    private void pickDefaultEncoding() {
        final List<String> names = Encodings.choices();
        new AlertDialog.Builder(this)
                .setTitle(R.string.set_default_enc)
                .setItems(names.toArray(new String[0]), (d, which) -> {
                    p.edit().putString(Prefs.DEFAULT_ENC, names.get(which)).apply();
                    build();
                })
                .show();
    }

    private void askText(int titleRes, final String key, final String def, boolean secret) {
        final EditText in = new EditText(this);
        in.setSingleLine(true);
        in.setInputType(secret
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        in.setText(p.getString(key, def));
        new AlertDialog.Builder(this)
                .setTitle(titleRes)
                .setView(in)
                .setPositiveButton(R.string.done, (d, w) -> {
                    String v = in.getText().toString().trim();
                    if (v.isEmpty()) v = def;
                    if (key.equals(Prefs.COMPILER_URL) && !v.toLowerCase(Locale.ROOT).startsWith("https://")
                            && !v.toLowerCase(Locale.ROOT).startsWith("http://")) {
                        Toast.makeText(this, R.string.compiler_url_invalid, Toast.LENGTH_LONG).show();
                        return;
                    }
                    p.edit().putString(key, v).apply();
                    build();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ---------- Font ----------

    private String fontName() {
        String f = p.getString(Prefs.FONT, "monospace");
        for (int i = 0; i < FONT_KEYS.length; i++) {
            if (FONT_KEYS[i].equals(f)) return FONT_NAMES[i];
        }
        return getString(R.string.font_custom);
    }

    private void pickFont() {
        String[] items = new String[FONT_NAMES.length + 1];
        System.arraycopy(FONT_NAMES, 0, items, 0, FONT_NAMES.length);
        items[FONT_NAMES.length] = getString(R.string.font_custom);
        new AlertDialog.Builder(this)
                .setTitle(R.string.set_font)
                .setItems(items, (d, which) -> {
                    if (which < FONT_KEYS.length) {
                        p.edit().putString(Prefs.FONT, FONT_KEYS[which]).apply();
                        build();
                    } else {
                        openPicker("*/*", REQ_FONT);
                    }
                })
                .show();
    }

    // ---------- Hình nền ----------

    private String bgName() {
        String type = p.getString(Prefs.BG_TYPE, "none");
        switch (type) {
            case "color":
                return getString(R.string.bg_color);
            case "image":
                return getString(R.string.bg_image);
            case "video":
                return getString(R.string.bg_video);
            default:
                return getString(R.string.bg_none);
        }
    }

    private void pickBackground() {
        String[] items = {
                getString(R.string.bg_none),
                getString(R.string.bg_color),
                getString(R.string.bg_image_file),
                getString(R.string.bg_image_url),
                getString(R.string.bg_video_file),
                getString(R.string.bg_video_url)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.set_background)
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0:
                            p.edit().putString(Prefs.BG_TYPE, "none").apply();
                            build();
                            break;
                        case 1:
                            colorDialog(R.string.bg_color, c -> {
                                p.edit().putString(Prefs.BG_TYPE, "color")
                                        .putString(Prefs.BG_VALUE, String.valueOf(c)).apply();
                                build();
                            });
                            break;
                        case 2:
                            openPicker("image/*", REQ_IMAGE);
                            break;
                        case 3:
                            askUrl(this::downloadImage);
                            break;
                        case 4:
                            openPicker("video/*", REQ_VIDEO);
                            break;
                        default:
                            askUrl(url -> {
                                p.edit().putString(Prefs.BG_TYPE, "video")
                                        .putString(Prefs.BG_VALUE, url).apply();
                                build();
                            });
                            break;
                    }
                })
                .show();
    }

    private void askUrl(final StringCallback cb) {
        final EditText in = new EditText(this);
        in.setHint(R.string.bg_enter_url);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this)
                .setView(in)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String url = in.getText().toString().trim();
                    if (!url.isEmpty()) cb.on(url);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void downloadImage(final String url) {
        new Thread(() -> {
            boolean ok = false;
            final File out = new File(getFilesDir(), "bg_download");
            try {
                if (!url.toLowerCase(Locale.ROOT).startsWith("https://")) throw new Exception("https only");
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(20000);
                InputStream in = c.getInputStream();
                FileOutputStream fo = new FileOutputStream(out);
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                fo.close();
                in.close();
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(out.getPath(), o);
                ok = o.outWidth > 0;
            } catch (Exception ignored) {
                ok = false;
            }
            final boolean success = ok;
            runOnUiThread(() -> {
                if (success) {
                    p.edit().putString(Prefs.BG_TYPE, "image")
                            .putString(Prefs.BG_VALUE, Uri.fromFile(out).toString()).apply();
                    build();
                } else {
                    Toast.makeText(this, R.string.bg_download_failed, Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    // ---------- Ngôn ngữ ----------

    private String langName() {
        String tag = UiLangs.normalize(p.getString(Prefs.LANG, ""));
        return tag.isEmpty() ? getString(R.string.lang_system) : UiLangs.nativeName(tag);
    }

    /** Chỉ liệt kê ngôn ngữ đã có bản dịch thật: chọn ngôn ngữ chưa dịch sẽ chỉ rơi về tiếng Anh. */
    private void pickLanguage() {
        final String[] codes = new String[UiLangs.ALL.length + 1];
        String[] labels = new String[codes.length];
        codes[0] = "";
        labels[0] = getString(R.string.lang_system);
        for (int i = 0; i < UiLangs.ALL.length; i++) {
            codes[i + 1] = UiLangs.ALL[i][0];
            labels[i + 1] = UiLangs.ALL[i][1];
        }
        String cur = UiLangs.normalize(p.getString(Prefs.LANG, ""));
        int checked = 0;
        for (int i = 0; i < codes.length; i++) if (codes[i].equals(cur)) checked = i;
        new AlertDialog.Builder(this)
                .setTitle(R.string.set_language)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    d.dismiss();
                    if (codes[which].equals(cur)) return;
                    p.edit().putString(Prefs.LANG, codes[which]).apply();
                    recreate();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ---------- Chọn file / màu ----------

    private void openPicker(String mime, int request) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, request);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();

        if (requestCode == REQ_FONT) {
            File dst = new File(getFilesDir(), "custom_font");
            boolean ok = copy(uri, dst);
            if (ok) {
                try {
                    ok = Typeface.createFromFile(dst) != null;
                } catch (Exception e) {
                    ok = false;
                }
            }
            if (ok) {
                p.edit().putString(Prefs.FONT, "custom").apply();
                build();
            } else {
                dst.delete();
                Toast.makeText(this, R.string.font_load_failed, Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQ_IMAGE || requestCode == REQ_VIDEO) {
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
                // vẫn dùng được trong phiên hiện tại
            }
            p.edit().putString(Prefs.BG_TYPE, requestCode == REQ_IMAGE ? "image" : "video")
                    .putString(Prefs.BG_VALUE, uri.toString()).apply();
            build();
        }
    }

    private boolean copy(Uri src, File dst) {
        try (InputStream in = getContentResolver().openInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void colorDialog(int titleRes, final IntCallback cb) {
        final AlertDialog[] dlg = new AlertDialog[1];
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(12), dp(12), dp(12), dp(4));
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 4; c++) {
                final int color = PALETTE[r * 4 + c];
                View sw = new View(this);
                GradientDrawable g = new GradientDrawable();
                g.setColor(color);
                g.setCornerRadius(dp(8));
                g.setStroke(dp(1), 0xFF9E9E9E);
                sw.setBackground(g);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(56), dp(56));
                lp.setMargins(dp(6), dp(6), dp(6), dp(6));
                sw.setLayoutParams(lp);
                sw.setOnClickListener(v -> {
                    dlg[0].dismiss();
                    cb.on(color);
                });
                row.addView(sw);
            }
            col.addView(row);
        }
        dlg[0] = new AlertDialog.Builder(this)
                .setTitle(titleRes)
                .setView(col)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dlg[0].show();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
