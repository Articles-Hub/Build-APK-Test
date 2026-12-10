package com.example.textedit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Các cảnh hoạt hình nhỏ cho nút "Xem thử" cạnh mỗi công tắc trong Cài đặt: mỗi công tắc có một đoạn phim ngắn mô phỏng
 * tính năng đang BẬT hoặc TẮT trên một khung code mini. Mã này chỉ vẽ qua {@link Gfx} nên không phụ thuộc Android.
 *
 * Mỗi cảnh là hàm của (bật/tắt, t) với t thuộc [0, 1) là vị trí trong một chu kỳ hoạt hình. Trong khoảng 28% đầu chu kỳ
 * cảnh chuyển từ trạng thái đối diện sang trạng thái đang xem (ví dụ cột số dòng trượt ra hoặc vào) để thấy ngay tính năng
 * làm thay đổi điều gì; phần còn lại là hoạt cảnh lặp (con trỏ chạy, gõ chữ...). Chữ trong cảnh chỉ là code, tên tệp và
 * ký hiệu nên không cần dịch.
 */
final class PreviewScenes {

    private PreviewScenes() { }

    /** Các khóa cài đặt có cảnh xem thử. */
    static final String[] KEYS = {
            Prefs.LINES, Prefs.HIGHLIGHT, Prefs.CUR_LINE, Prefs.ACCESSORY, Prefs.STATUSBAR, Prefs.ACTIONS,
            Prefs.FULLSCREEN, Prefs.WRAP, Prefs.AUTOINDENT, Prefs.AUTOPAIR, Prefs.TAB_SPACES, Prefs.SHOW_WS,
            Prefs.SUGGEST, Prefs.BACK_UNDO, Prefs.RESTORE, Prefs.DRAFTS, Prefs.AUTOSAVE, Prefs.BACKUP, Prefs.ROOT};

    static boolean has(String key) {
        for (String k : KEYS) if (k.equals(key)) return true;
        return false;
    }

    // Bảng màu nền tối kiểu IDE (One Dark), cố định dù app đang ở giao diện sáng hay tối.
    static final int BG = 0xFF181A1F, GUT = 0xFF21252B, KEYC = 0xFF2C313A, LINE = 0xFF3E4451, FG = 0xFFABB2BF,
            DIM = 0xFF5C6370, KW = 0xFFC678DD, STR = 0xFF98C379, NUM = 0xFFD19A66, FN = 0xFF61AFEF,
            CY = 0xFF00E5FF, GRN = 0xFF00E676, RED = 0xFFFF5252, TEAL = 0xFF26A69A, AMB = 0xFFFFB74D;

    private static final String[] SAMPLE = {
            "local n = 0",
            "for i = 1, 3 do",
            "    n += i -- sum",
            "end",
            "print(n)"};

    private static final String LONG = "print(\"a long line wraps at the right edge of the screen\", n)";

    /** Vẽ khung hình tại thời điểm t của chu kỳ; không ném ngoại lệ ra ngoài với khóa lạ (không vẽ gì thêm). */
    static void draw(String key, Gfx g, boolean on, float t) {
        if (t < 0f) t = 0f;
        if (t >= 1f) t = 0.9999f;
        F f = new F(g);
        g.save();
        try {
            g.clip(0, 0, f.w, f.h, 8 * f.d);
            g.fill(0, 0, f.w, f.h, 0, BG);
            switch (key) {
                case Prefs.LINES: sceneLines(f, on, t); break;
                case Prefs.HIGHLIGHT: sceneHighlight(f, on, t); break;
                case Prefs.CUR_LINE: sceneCurLine(f, on, t); break;
                case Prefs.ACCESSORY: sceneAccessory(f, on, t); break;
                case Prefs.STATUSBAR: sceneStatus(f, on, t); break;
                case Prefs.ACTIONS: sceneActions(f, on, t); break;
                case Prefs.FULLSCREEN: sceneFullscreen(f, on, t); break;
                case Prefs.WRAP: sceneWrap(f, on, t); break;
                case Prefs.AUTOINDENT: sceneAutoIndent(f, on, t); break;
                case Prefs.AUTOPAIR: sceneAutoPair(f, on, t); break;
                case Prefs.TAB_SPACES: sceneTabSpaces(f, on, t); break;
                case Prefs.SHOW_WS: sceneShowWs(f, on, t); break;
                case Prefs.SUGGEST: sceneSuggest(f, on, t); break;
                case Prefs.BACK_UNDO: sceneBackUndo(f, on, t); break;
                case Prefs.RESTORE: sceneRestore(f, on, t); break;
                case Prefs.DRAFTS: sceneDrafts(f, on, t); break;
                case Prefs.AUTOSAVE: sceneAutosave(f, on, t); break;
                case Prefs.BACKUP: sceneBackup(f, on, t); break;
                case Prefs.ROOT: sceneRoot(f, on, t); break;
                default: break;
            }
        } finally {
            g.restore();
        }
    }

    // =================================================================================================================
    // Đồ dùng chung
    // =================================================================================================================

    /** Số đo của khung vẽ: cỡ chữ code 12dp, mỗi dòng cao 24dp. */
    private static final class F {
        final Gfx g;
        final float d, w, h, fs, cw, rh, top;

        F(Gfx g) {
            this.g = g;
            d = g.d();
            w = g.w();
            h = g.h();
            fs = 12 * d;
            cw = g.measure("0", fs);
            rh = 24 * d;
            top = 12 * d;
        }

        float rowTop(int i) {
            return top + i * rh;
        }

        float base(float rowTop) {
            return rowTop + rh * 0.68f;
        }
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    /** Tiến độ của t trong đoạn [a, b], kẹp về 0..1. */
    static float seg(float t, float a, float b) {
        return clamp01((t - a) / (b - a));
    }

    static float ease(float x) {
        x = clamp01(x);
        return x * x * (3f - 2f * x);
    }

    private static float lerp(float a, float b, float k) {
        return a + (b - a) * k;
    }

    static int alpha(int argb, float a) {
        int al = Math.round(((argb >>> 24) & 0xFF) * clamp01(a));
        return (al << 24) | (argb & 0x00FFFFFF);
    }

    /** Mức "đang có tính năng": bật thì tăng 0 → 1, tắt thì giảm 1 → 0 trong 28% đầu chu kỳ. */
    static float vis(boolean on, float t) {
        float k = ease(seg(t, 0f, 0.28f));
        return on ? k : 1f - k;
    }

    private static boolean blinkOn(float t) {
        return ((int) (t * 10f)) % 2 == 0;
    }

    private static String typed(String full, float prog) {
        int n = Math.round(full.length() * clamp01(prog));
        return full.substring(0, Math.min(full.length(), n));
    }

    private static final List<String> KEYWORDS = Arrays.asList("local", "function", "if", "then", "else", "elseif",
            "end", "for", "do", "while", "return", "and", "or", "not", "in", "true", "false", "nil");

    /** Màu từng ký tự theo cú pháp Luau (chú thích, chuỗi, số, từ khóa, tên hàm). */
    static int[] colorize(String s) {
        int n = s.length();
        int[] c = new int[n];
        Arrays.fill(c, FG);
        int i = 0;
        while (i < n) {
            char ch = s.charAt(i);
            if (ch == '-' && i + 1 < n && s.charAt(i + 1) == '-') {
                for (int k = i; k < n; k++) c[k] = DIM;
                break;
            }
            if (ch == '"') {
                int e = s.indexOf('"', i + 1);
                e = e < 0 ? n : e + 1;
                for (int k = i; k < e; k++) c[k] = STR;
                i = e;
                continue;
            }
            if (Character.isDigit(ch)) {
                int e = i;
                while (e < n && (Character.isDigit(s.charAt(e)) || s.charAt(e) == '.')) e++;
                for (int k = i; k < e; k++) c[k] = NUM;
                i = e;
                continue;
            }
            if (Character.isLetter(ch) || ch == '_') {
                int e = i;
                while (e < n && (Character.isLetterOrDigit(s.charAt(e)) || s.charAt(e) == '_')) e++;
                int col = FG;
                if (KEYWORDS.contains(s.substring(i, e))) col = KW;
                else if (e < n && s.charAt(e) == '(') col = FN;
                for (int k = i; k < e; k++) c[k] = col;
                i = e;
                continue;
            }
            i++;
        }
        return c;
    }

    /**
     * Vẽ một dòng code có tô màu cú pháp. Ký tự nằm bên trái splitX dùng tùy chọn left, bên phải dùng right
     * (true = tô màu, false = chữ một màu) — để làm hiệu ứng quét màu.
     */
    private static void codeEx(F f, String s, float x, float y, float alpha, float splitX, boolean left, boolean right) {
        int n = s.length();
        if (n == 0 || alpha <= 0.01f) return;
        int[] col = colorize(s);
        int[] fin = new int[n];
        for (int i = 0; i < n; i++) {
            boolean colored = (x + (i + 0.5f) * f.cw < splitX) ? left : right;
            fin[i] = colored ? col[i] : FG;
        }
        int start = 0;
        for (int i = 1; i <= n; i++) {
            if (i == n || fin[i] != fin[start]) {
                String run = s.substring(start, i);
                if (!run.trim().isEmpty()) f.g.text(run, x + start * f.cw, y, f.fs, alpha(fin[start], alpha));
                start = i;
            }
        }
    }

    private static void code(F f, String s, float x, float y) {
        codeEx(f, s, x, y, 1f, Float.MAX_VALUE, true, true);
    }

    private static void caret(F f, float x, float rowTop, boolean solid, float t, int color) {
        if (solid || blinkOn(t)) {
            f.g.fill(x, rowTop + 4 * f.d, x + 2 * f.d, rowTop + f.rh - 4 * f.d, 0, color);
        }
    }

    private static void dot(Gfx g, float cx, float cy, float r, int c) {
        g.fill(cx - r, cy - r, cx + r, cy + r, r, c);
    }

    private static void arc(Gfx g, float cx, float cy, float r, float a0, float a1, float width, int c) {
        int n = Math.max(4, (int) (Math.abs(a1 - a0) / 18f));
        float px = cx + r * (float) Math.cos(Math.toRadians(a0));
        float py = cy + r * (float) Math.sin(Math.toRadians(a0));
        for (int i = 1; i <= n; i++) {
            float a = a0 + (a1 - a0) * i / n;
            float x = cx + r * (float) Math.cos(Math.toRadians(a));
            float y = cy + r * (float) Math.sin(Math.toRadians(a));
            g.line(px, py, x, y, width, c);
            px = x;
            py = y;
        }
    }

    private static void check(Gfx g, float cx, float cy, float s, float width, int c) {
        g.line(cx - 0.45f * s, cy + 0.02f * s, cx - 0.12f * s, cy + 0.35f * s, width, c);
        g.line(cx - 0.12f * s, cy + 0.35f * s, cx + 0.5f * s, cy - 0.35f * s, width, c);
    }

    private static void cross(Gfx g, float cx, float cy, float s, float width, int c) {
        g.line(cx - 0.4f * s, cy - 0.4f * s, cx + 0.4f * s, cy + 0.4f * s, width, c);
        g.line(cx + 0.4f * s, cy - 0.4f * s, cx - 0.4f * s, cy + 0.4f * s, width, c);
    }

    /** Ký hiệu ↵ (xuống dòng / Enter). */
    private static void enterGlyph(Gfx g, float cx, float cy, float s, float width, int c) {
        g.line(cx + 0.45f * s, cy - 0.4f * s, cx + 0.45f * s, cy + 0.15f * s, width, c);
        g.line(cx + 0.45f * s, cy + 0.15f * s, cx - 0.4f * s, cy + 0.15f * s, width, c);
        g.poly(new float[]{cx - 0.5f * s, cy + 0.15f * s, cx - 0.15f * s, cy - 0.12f * s, cx - 0.15f * s, cy + 0.42f * s}, c);
    }

    private static void tabGlyph(Gfx g, float cx, float cy, float s, float width, int c) {
        g.line(cx - 0.55f * s, cy, cx + 0.35f * s, cy, width, c);
        g.poly(new float[]{cx + 0.55f * s, cy, cx + 0.2f * s, cy - 0.28f * s, cx + 0.2f * s, cy + 0.28f * s}, c);
        g.line(cx + 0.7f * s, cy - 0.35f * s, cx + 0.7f * s, cy + 0.35f * s, width, c);
    }

    private static void play(Gfx g, float cx, float cy, float s, int c) {
        g.poly(new float[]{cx - 0.3f * s, cy - 0.42f * s, cx - 0.3f * s, cy + 0.42f * s, cx + 0.45f * s, cy}, c);
    }

    private static void folder(Gfx g, float cx, float cy, float s, int c) {
        g.fill(cx - 0.5f * s, cy - 0.38f * s, cx - 0.05f * s, cy - 0.15f * s, 1.5f, c);
        g.fill(cx - 0.5f * s, cy - 0.22f * s, cx + 0.5f * s, cy + 0.38f * s, 2.5f, c);
    }

    private static void floppy(Gfx g, float cx, float cy, float s, float width, int c) {
        g.stroke(cx - 0.42f * s, cy - 0.42f * s, cx + 0.42f * s, cy + 0.42f * s, 2.5f, width, c);
        g.fill(cx - 0.2f * s, cy - 0.42f * s, cx + 0.2f * s, cy - 0.12f * s, 1f, c);
        g.fill(cx - 0.24f * s, cy + 0.06f * s, cx + 0.24f * s, cy + 0.42f * s, 1f, c);
    }

    private static void undoIcon(Gfx g, float cx, float cy, float s, float width, int c, boolean mirror) {
        float m = mirror ? -1f : 1f;
        float r = 0.3f * s;
        float ccx = cx - m * 0.03f * s;
        // cung từ phải ngược lên trên rồi sang trái (hoặc ngược lại khi làm lại)
        int n = 8;
        float px = 0, py = 0;
        for (int i = 0; i <= n; i++) {
            float a = (float) Math.toRadians(20 - 190f * i / n);
            float x = ccx + m * r * (float) Math.cos(a);
            float y = cy + 0.08f * s + r * (float) Math.sin(a);
            if (i > 0) g.line(px, py, x, y, width, c);
            px = x;
            py = y;
        }
        float hx = ccx - m * r * 0.985f;
        g.poly(new float[]{hx - m * 0.12f * s, cy + 0.08f * s - 0.02f * s, hx + m * 0.22f * s, cy + 0.08f * s - 0.05f * s,
                hx + m * 0.04f * s, cy + 0.08f * s + 0.3f * s}, c);
    }

    private static void lock(Gfx g, float cx, float cy, float s, boolean open, int c) {
        float w = Math.max(1.5f, s * 0.12f);
        g.fill(cx - 0.36f * s, cy - 0.02f * s, cx + 0.36f * s, cy + 0.42f * s, s * 0.08f, c);
        if (!open) {
            arc(g, cx, cy - 0.02f * s, 0.24f * s, 180, 360, w, c);
        } else {
            g.line(cx - 0.24f * s, cy - 0.02f * s, cx - 0.24f * s, cy - 0.22f * s, w, c);
            arc(g, cx, cy - 0.22f * s, 0.24f * s, 180, 330, w, c);
        }
    }

    private static void fileIcon(Gfx g, float x, float y, float s, int c) {
        g.fill(x, y, x + 0.72f * s, y + s, 2f, c);
        g.poly(new float[]{x + 0.46f * s, y, x + 0.72f * s, y + 0.26f * s, x + 0.46f * s, y + 0.26f * s},
                alpha(0xFFFFFFFF, 0.45f));
    }

    /** Phím bàn phím: nền bo góc + chữ giữa phím; flash 0..1 làm phím sáng lên. */
    private static void keycap(F f, float l, float t, float r, float b, String label, float flash) {
        f.g.fill(l, t, r, b, 4 * f.d, flash > 0.01f ? alpha(TEAL, 0.35f + 0.5f * flash) : KEYC);
        f.g.stroke(l, t, r, b, 4 * f.d, 1f, flash > 0.01f ? TEAL : LINE);
        float size = 11 * f.d;
        float tw = f.g.measure(label, size);
        f.g.text(label, (l + r) / 2f - tw / 2f, (t + b) / 2f + size * 0.34f, size, flash > 0.01f ? 0xFFFFFFFF : FG);
    }

    private static float flash(float t, float a, float b) {
        if (t < a || t > b) return 0f;
        float m = (a + b) / 2f;
        return t < m ? seg(t, a, m) : 1f - seg(t, m, b);
    }

    private static void gutter(F f, float gw) {
        if (gw > 0.5f) f.g.fill(0, 0, gw, f.h, 0, GUT);
    }

    /** Số dòng căn phải trong cột số dòng rộng gw. */
    private static void lineNo(F f, int n, float gw, float y, int color) {
        String s = String.valueOf(n);
        f.g.text(s, gw - 8 * f.d - f.g.measure(s, f.fs), y, f.fs, color);
    }

    /** Hàng con trỏ đi qua các dòng 0 → 2 → 4 → 1 (số thực để dải sáng trượt mượt). */
    static float caretRowAt(float t) {
        if (t < 0.12f) return 0f;
        if (t < 0.30f) return lerp(0f, 2f, ease(seg(t, 0.12f, 0.30f)));
        if (t < 0.42f) return 2f;
        if (t < 0.56f) return lerp(2f, 4f, ease(seg(t, 0.42f, 0.56f)));
        if (t < 0.72f) return 4f;
        if (t < 0.86f) return lerp(4f, 1f, ease(seg(t, 0.72f, 0.86f)));
        return 1f;
    }

    // =================================================================================================================
    // Các cảnh
    // =================================================================================================================

    private static void sceneLines(F f, boolean on, float t) {
        float v = vis(on, t);
        float gw = 34 * f.d * v;
        gutter(f, gw);
        for (int i = 0; i < SAMPLE.length; i++) {
            float y = f.base(f.rowTop(i));
            float a = clamp01(v * 1.7f - i * 0.12f);
            if (gw > 0.5f && a > 0.02f) lineNo(f, i + 1, gw, y, alpha(DIM, a));
            code(f, SAMPLE[i], gw + 12 * f.d, y);
        }
    }

    private static void sceneHighlight(F f, boolean on, float t) {
        float k = ease(seg(t, 0.06f, 0.6f));
        float x0 = 14 * f.d;
        float sx = lerp(x0, x0 + 18 * f.cw, k);
        for (int i = 0; i < SAMPLE.length; i++) {
            codeEx(f, SAMPLE[i], x0, f.base(f.rowTop(i)), 1f, sx, on, !on);
        }
        if (k > 0.01f && k < 0.99f) f.g.line(sx, f.top - 2 * f.d, sx, f.rowTop(SAMPLE.length), 1.5f * f.d, alpha(CY, 0.85f));
    }

    private static void sceneCurLine(F f, boolean on, float t) {
        float gw = 34 * f.d;
        gutter(f, gw);
        float row = caretRowAt(t);
        int ci = Math.round(row);
        if (on) {
            float y = f.top + row * f.rh;
            f.g.fill(gw + 4 * f.d, y + 1 * f.d, f.w - 8 * f.d, y + f.rh - 1 * f.d, 5 * f.d, alpha(CY, 0.15f));
            f.g.stroke(gw + 4 * f.d, y + 1 * f.d, f.w - 8 * f.d, y + f.rh - 1 * f.d, 5 * f.d, 1.5f * f.d, alpha(CY, 0.55f));
            f.g.fill(gw + 4 * f.d, y + 5 * f.d, gw + 7 * f.d, y + f.rh - 5 * f.d, 1.5f * f.d, CY);
        }
        for (int i = 0; i < SAMPLE.length; i++) {
            float y = f.base(f.rowTop(i));
            lineNo(f, i + 1, gw, y, i == ci ? (on ? CY : FG) : DIM);
            code(f, SAMPLE[i], gw + 14 * f.d, y);
        }
        boolean moving = Math.abs(row - ci) > 0.02f || (t > 0.12f && t < 0.30f) || (t > 0.42f && t < 0.56f) || (t > 0.72f && t < 0.86f);
        caret(f, gw + 14 * f.d + SAMPLE[ci].length() * f.cw, f.rowTop(ci), moving, t, on ? CY : FG);
    }

    private static void sceneAccessory(F f, boolean on, float t) {
        float v = vis(on, t);
        for (int i = 0; i < 3; i++) code(f, SAMPLE[i], 14 * f.d, f.base(f.rowTop(i)));
        caret(f, 14 * f.d + SAMPLE[2].length() * f.cw, f.rowTop(2), false, t, FG);
        float barH = 34 * f.d;
        float y = f.h - barH * v;
        if (v > 0.01f) {
            f.g.fill(0, y, f.w, f.h + 2, 0, GUT);
            f.g.line(0, y, f.w, y, 1f, LINE);
            String[] keys = {"(", ")", "{", "}", "[", "]", "\"", "'", "=", ":", ";"};
            float cell = Math.min(26 * f.d, (f.w - 12 * f.d) / keys.length);
            float x = (f.w - cell * keys.length) / 2f;
            int pressed = t > 0.55f && t < 0.7f ? 2 : -1;
            for (int i = 0; i < keys.length; i++) {
                float l = x + i * cell + 2 * f.d;
                float r = x + (i + 1) * cell - 2 * f.d;
                float tt = y + 5 * f.d;
                float bb = y + barH - 5 * f.d;
                keycap(f, l, tt, r, bb, keys[i], i == pressed ? 1f : 0f);
            }
        }
    }

    private static void sceneStatus(F f, boolean on, float t) {
        float v = vis(on, t);
        float x0 = 14 * f.d;
        for (int i = 0; i < SAMPLE.length; i++) code(f, SAMPLE[i], x0, f.base(f.rowTop(i)));
        float row = caretRowAt(t);
        int ci = Math.round(row);
        boolean moving = Math.abs(row - ci) > 0.02f;
        caret(f, x0 + SAMPLE[ci].length() * f.cw, f.rowTop(ci), moving, t, FG);
        float barH = 26 * f.d;
        float y = f.h - barH * v;
        if (v > 0.01f) {
            f.g.fill(0, y, f.w, f.h + 2, 0, GUT);
            f.g.line(0, y, f.w, y, 1f, LINE);
            float size = 10.5f * f.d;
            f.g.text((ci + 1) + ":" + (SAMPLE[ci].length() + 1), 12 * f.d, y + barH * 0.66f, size, CY);
            String right = "Luau  UTF-8  LF";
            f.g.text(right, f.w - 12 * f.d - f.g.measure(right, size), y + barH * 0.66f, size, DIM);
        }
    }

    private static void sceneActions(F f, boolean on, float t) {
        float v = vis(on, t);
        float barH = 34 * f.d;
        float shift = barH * v;
        f.g.save();
        f.g.translate(0, shift);
        for (int i = 0; i < 4; i++) code(f, SAMPLE[i], 14 * f.d, f.base(f.rowTop(i)));
        caret(f, 14 * f.d + SAMPLE[3].length() * f.cw, f.rowTop(3), false, t, FG);
        f.g.restore();
        if (v > 0.01f) {
            f.g.save();
            f.g.clip(0, 0, f.w, shift, 0);
            f.g.translate(0, shift - barH);
            f.g.fill(0, 0, f.w, barH, 0, GUT);
            f.g.line(0, barH, f.w, barH, 1f, LINE);
            float s = 15 * f.d;
            float cy = barH / 2f;
            float step = f.w / 5f;
            float pulse = flash(t, 0.55f, 0.75f);
            folder(f.g, step * 0.5f, cy, s, FG);
            floppy(f.g, step * 1.5f, cy, s, 1.6f * f.d, FG);
            undoIcon(f.g, step * 2.5f, cy, s, 1.6f * f.d, FG, false);
            undoIcon(f.g, step * 3.5f, cy, s, 1.6f * f.d, FG, true);
            if (pulse > 0.01f) dot(f.g, step * 4.5f, cy, 13 * f.d, alpha(TEAL, 0.3f * pulse));
            play(f.g, step * 4.5f, cy, s, TEAL);
            f.g.restore();
        }
    }

    private static void sceneFullscreen(F f, boolean on, float t) {
        float v = vis(on, t);                       // 1 = toàn màn hình (đã ẩn thanh trạng thái hệ thống)
        float sysH = 20 * f.d;
        float sys = sysH * (1f - v);
        float tabH = 26 * f.d;
        // thanh trạng thái hệ thống trượt lên khi bật
        if (sys > 0.5f) {
            f.g.save();
            f.g.clip(0, 0, f.w, sys, 0);
            f.g.translate(0, sys - sysH);
            f.g.fill(0, 0, f.w, sysH, 0, 0xFF0D0E11);
            float size = 10 * f.d;
            f.g.text("12:30", 10 * f.d, sysH * 0.7f, size, FG);
            float bx = f.w - 26 * f.d;
            f.g.stroke(bx, sysH * 0.3f, bx + 16 * f.d, sysH * 0.7f, 2 * f.d, 1f * f.d, FG);
            f.g.fill(bx + 2 * f.d, sysH * 0.3f + 2 * f.d, bx + 12 * f.d, sysH * 0.7f - 2 * f.d, 1f, GRN);
            f.g.fill(bx + 16.5f * f.d, sysH * 0.42f, bx + 18 * f.d, sysH * 0.58f, 0.5f, FG);
            f.g.poly(new float[]{bx - 14 * f.d, sysH * 0.7f, bx - 4 * f.d, sysH * 0.7f, bx - 4 * f.d, sysH * 0.28f}, FG);
            f.g.restore();
        }
        f.g.save();
        f.g.translate(0, sys);
        f.g.fill(0, 0, f.w, tabH, 0, GUT);
        float tw = f.g.measure("main.lua", 10.5f * f.d) + 22 * f.d;
        f.g.fill(8 * f.d, 4 * f.d, 8 * f.d + tw, tabH, 5 * f.d, KEYC);
        f.g.text("main.lua", 18 * f.d, tabH * 0.68f, 10.5f * f.d, FG);
        for (int i = 0; i < SAMPLE.length; i++) {
            code(f, SAMPLE[i], 14 * f.d, f.base(tabH + 4 * f.d + i * f.rh));
        }
        f.g.restore();
    }

    private static List<String> wrapParts(String s, int cap) {
        ArrayList<String> out = new ArrayList<>();
        int i = 0;
        while (s.length() - i > cap && out.size() < 3) {
            int cut = s.lastIndexOf(' ', i + cap);
            cut = cut <= i ? i + cap : cut + 1;
            out.add(s.substring(i, cut));
            i = cut;
        }
        out.add(s.substring(i));
        return out;
    }

    private static void sceneWrap(F f, boolean on, float t) {
        float v = vis(on, t);                       // 1 = đã xuống dòng
        float x0 = 12 * f.d;
        int cap = Math.max(12, (int) ((f.w - x0 - 24 * f.d) / f.cw));
        List<String> parts = wrapParts(LONG, cap);
        int np = parts.size();
        code(f, SAMPLE[0], x0, f.base(f.rowTop(0)));
        float contentW = LONG.length() * f.cw;
        float viewW = f.w - 2 * x0;
        float overflow = Math.max(0f, contentW - viewW);
        float pan = overflow * ease(seg(t, 0.38f, 0.92f)) * (1f - v);
        int start = 0;
        for (int i = 0; i < np; i++) {
            String p = parts.get(i);
            float wrappedX = x0;
            float wrappedY = f.base(f.rowTop(1) + i * f.rh);
            float flatX = x0 + start * f.cw - pan;
            float flatY = f.base(f.rowTop(1));
            code(f, p, lerp(flatX, wrappedX, v), lerp(flatY, wrappedY, v));
            if (i < np - 1 && v > 0.3f) {
                float a = seg(v, 0.3f, 1f);
                enterGlyph(f.g, x0 + p.trim().length() * f.cw + 12 * f.d, f.rowTop(1) + i * f.rh + f.rh * 0.5f, 9 * f.d,
                        1.3f * f.d, alpha(TEAL, a));
            }
            start += p.length();
        }
        code(f, SAMPLE[3], x0, f.base(f.rowTop(2) + (np - 1) * f.rh * v));
        if (overflow > 0f && v < 0.99f) {
            float tx = x0, tw = viewW, y = f.h - 10 * f.d;
            f.g.fill(tx, y, tx + tw, y + 3 * f.d, 1.5f * f.d, alpha(LINE, 1f - v));
            float thumb = tw * viewW / contentW;
            float pos = tx + (tw - thumb) * (overflow > 0 ? pan / overflow : 0f);
            f.g.fill(pos, y, pos + thumb, y + 3 * f.d, 1.5f * f.d, alpha(TEAL, 1f - v));
        }
    }

    private static void sceneAutoIndent(F f, boolean on, float t) {
        float x0 = 16 * f.d;
        String l0 = typed("if ok then", seg(t, 0.05f, 0.35f));
        code(f, l0, x0, f.base(f.rowTop(1)));
        float kf = flash(t, 0.38f, 0.54f);
        keycap(f, f.w - 58 * f.d, 8 * f.d, f.w - 12 * f.d, 30 * f.d, "", kf);
        enterGlyph(f.g, f.w - 35 * f.d, 19 * f.d, 11 * f.d, 1.4f * f.d, kf > 0.01f ? 0xFFFFFFFF : FG);
        boolean entered = t >= 0.46f;
        int indent = on ? 4 : 0;
        code(f, SAMPLE[3], x0, f.base(f.rowTop(entered ? 3 : 2)));   // dòng "end" bị đẩy xuống khi xuống dòng mới
        if (!entered) {
            caret(f, x0 + l0.length() * f.cw, f.rowTop(1), t < 0.35f, t, FG);
        } else {
            float ix = x0 + indent * f.cw;
            if (on) {
                float a = seg(t, 0.46f, 0.58f);
                f.g.fill(x0, f.rowTop(2) + 5 * f.d, ix, f.rowTop(2) + f.rh - 5 * f.d, 3 * f.d, alpha(TEAL, 0.3f * a));
            }
            String l1 = typed("x = 1", seg(t, 0.62f, 0.92f));
            code(f, l1, ix, f.base(f.rowTop(2)));
            caret(f, ix + l1.length() * f.cw, f.rowTop(2), t > 0.62f && t < 0.92f, t, FG);
        }
    }

    private static void sceneAutoPair(F f, boolean on, float t) {
        float x0 = 16 * f.d;
        code(f, SAMPLE[0], x0, f.base(f.rowTop(0)));
        String typed;
        String auto = "";
        String key = "";
        if (t < 0.16f) {
            typed = typed("print", seg(t, 0.02f, 0.13f));
        } else if (t < 0.34f) {
            typed = "print(";
            auto = on ? ")" : "";
            key = "(";
        } else if (t < 0.52f) {
            typed = "print(\"";
            auto = on ? "\")" : "";
            key = "\"";
        } else if (t < 0.60f) {
            typed = "print(\"h";
            auto = on ? "\")" : "";
            key = "h";
        } else {
            typed = "print(\"hi";
            auto = on ? "\")" : "";
            key = "i";
        }
        float y = f.base(f.rowTop(1));
        code(f, typed + auto, x0, y);                       // tô màu cú pháp cả chuỗi để dấu đóng ghép đúng
        if (!auto.isEmpty()) {                              // phần app tự thêm vào được nhấn bằng màu ngọc
            float ax = x0 + typed.length() * f.cw;
            f.g.fill(ax, f.rowTop(1) + 4 * f.d, ax + auto.length() * f.cw, f.rowTop(1) + f.rh - 4 * f.d, 3 * f.d,
                    alpha(TEAL, 0.28f));
            f.g.text(auto, ax, y, f.fs, TEAL);
        }
        caret(f, x0 + typed.length() * f.cw, f.rowTop(1), t < 0.16f, t, FG);
        if (!key.isEmpty()) {
            float ev = t < 0.34f ? 0.16f : (t < 0.52f ? 0.34f : (t < 0.60f ? 0.52f : 0.60f));
            keycap(f, f.w - 48 * f.d, 8 * f.d, f.w - 14 * f.d, 32 * f.d, key, flash(t, ev, ev + 0.12f));
        }
        if (t > 0.72f) {
            // Kết quả ngay sau dòng vừa gõ: bật → ngoặc/nháy đã đủ cặp (✓); tắt → còn thiếu dấu đóng (✗ và gạch đỏ)
            float a = seg(t, 0.72f, 0.82f);
            float mx = x0 + (typed.length() + auto.length()) * f.cw + 22 * f.d;
            float my = f.rowTop(1) + f.rh * 0.5f;
            if (on) {
                check(f.g, mx, my, 12 * f.d, 2f * f.d, alpha(GRN, a));
            } else {
                cross(f.g, mx, my, 12 * f.d, 2f * f.d, alpha(RED, a));
                float uy = f.rowTop(1) + f.rh - 3 * f.d;
                f.g.line(x0 + 5 * f.cw, uy, x0 + 7 * f.cw, uy, 1.5f * f.d, alpha(RED, a));
            }
        }
    }

    private static void sceneTabSpaces(F f, boolean on, float t) {
        float x0 = 16 * f.d;
        code(f, SAMPLE[1], x0, f.base(f.rowTop(1)));
        float kf = flash(t, 0.18f, 0.34f);
        keycap(f, f.w - 60 * f.d, 8 * f.d, f.w - 12 * f.d, 32 * f.d, "", kf);
        tabGlyph(f.g, f.w - 38 * f.d, 20 * f.d, 11 * f.d, 1.4f * f.d, kf > 0.01f ? 0xFFFFFFFF : FG);
        float rt = f.rowTop(2);
        float a = seg(t, 0.30f, 0.42f);
        float y = f.base(rt);
        if (a > 0.01f) {
            if (on) {                                       // bốn dấu cách rời nhau (bốn ô nhỏ, mỗi ô một chấm)
                for (int i = 0; i < 4; i++) {
                    float l = x0 + i * f.cw;
                    f.g.fill(l + 1.5f * f.d, rt + 6 * f.d, l + f.cw - 1.5f * f.d, rt + f.rh - 6 * f.d, 2 * f.d,
                            alpha(TEAL, 0.30f * a));
                    dot(f.g, l + f.cw / 2f, rt + f.rh / 2f, 1.5f * f.d, alpha(TEAL, a));
                }
            } else {                                        // một ký tự Tab dài bằng bốn ô (một khối liền, có mũi tên)
                f.g.fill(x0 + 1.5f * f.d, rt + 6 * f.d, x0 + 4 * f.cw - 1.5f * f.d, rt + f.rh - 6 * f.d, 2 * f.d,
                        alpha(AMB, 0.26f * a));
                f.g.line(x0 + 7 * f.d, rt + f.rh / 2f, x0 + 4 * f.cw - 9 * f.d, rt + f.rh / 2f, 1.3f * f.d, alpha(AMB, a));
                f.g.poly(new float[]{x0 + 4 * f.cw - 6 * f.d, rt + f.rh / 2f, x0 + 4 * f.cw - 12 * f.d, rt + f.rh / 2f - 3.5f * f.d,
                        x0 + 4 * f.cw - 12 * f.d, rt + f.rh / 2f + 3.5f * f.d}, alpha(AMB, a));
            }
        }
        String txt = typed("n += i", seg(t, 0.5f, 0.86f));
        float tx = x0 + 4 * f.cw;
        code(f, txt, tx, y);
        caret(f, a > 0.5f ? tx + txt.length() * f.cw : x0, rt, t > 0.5f && t < 0.86f, t, FG);
    }

    private static void sceneShowWs(F f, boolean on, float t) {
        float v = vis(on, t);
        float x0 = 14 * f.d;
        String[] rows = {SAMPLE[0], SAMPLE[1], "\tn += i -- sum", SAMPLE[3], "print(n)  "};
        for (int i = 0; i < rows.length; i++) {
            String raw = rows[i];
            String shown = raw.replace("\t", "    ");
            float rt = f.rowTop(i);
            code(f, shown, x0, f.base(rt));
            if (v < 0.01f) continue;
            float cy = rt + f.rh / 2f;
            int cell = 0;
            for (int k = 0; k < raw.length(); k++) {
                char ch = raw.charAt(k);
                if (ch == '\t') {
                    float l = x0 + cell * f.cw;
                    f.g.line(l + 4 * f.d, cy, l + 4 * f.cw - 5 * f.d, cy, 1.2f * f.d, alpha(AMB, 0.9f * v));
                    f.g.poly(new float[]{l + 4 * f.cw - 3 * f.d, cy, l + 4 * f.cw - 8 * f.d, cy - 3 * f.d,
                            l + 4 * f.cw - 8 * f.d, cy + 3 * f.d}, alpha(AMB, 0.9f * v));
                    cell += 4;
                } else {
                    if (ch == ' ') dot(f.g, x0 + (cell + 0.5f) * f.cw, cy, 1.3f * f.d, alpha(TEAL, v));
                    cell++;
                }
            }
            enterGlyph(f.g, x0 + (cell + 1.2f) * f.cw, cy, 8 * f.d, 1.1f * f.d, alpha(DIM, 0.9f * v));
        }
    }

    private static void sceneSuggest(F f, boolean on, float t) {
        float x0 = 14 * f.d;
        float typedP = seg(t, 0.04f, 0.32f);
        String word = typed("gamr", typedP);
        boolean fixed = t > 0.66f && on;
        String shownWord = fixed ? "game" : word;
        float y = f.base(f.rowTop(0));
        code(f, "local " + shownWord + " = 1", x0, y);
        float wx = x0 + 6 * f.cw;
        if (on && !fixed && word.length() >= 3 && t < 0.66f) {
            // đường lượn đỏ báo từ có thể gõ sai
            float yy = f.rowTop(0) + f.rh - 4 * f.d;
            int n = Math.max(2, (int) (word.length() * f.cw / (4 * f.d)));
            float sx = wx;
            for (int i = 0; i < n; i++) {
                float x1 = wx + i * 4 * f.d, x2 = x1 + 2 * f.d, x3 = x1 + 4 * f.d;
                f.g.line(x1, yy + (i % 2 == 0 ? 0 : 2 * f.d), x2, yy + (i % 2 == 0 ? 2 * f.d : 0), 1.2f * f.d, RED);
                sx = x3;
            }
        }
        if (fixed) {
            float a = 1f - seg(t, 0.66f, 0.8f);
            f.g.fill(wx - 2 * f.d, f.rowTop(0) + 3 * f.d, wx + 4 * f.cw + 2 * f.d, f.rowTop(0) + f.rh - 3 * f.d, 3 * f.d,
                    alpha(GRN, 0.3f * a));
        }
        caret(f, x0 + (6 + shownWord.length()) * f.cw, f.rowTop(0), t < 0.32f, t, FG);

        // dải gợi ý
        float sy = 40 * f.d, sh = 28 * f.d;
        if (on) {
            float a = ease(seg(t, 0.28f, 0.4f));
            f.g.fill(8 * f.d, sy, f.w - 8 * f.d, sy + sh, 5 * f.d, alpha(GUT, a));
            String[] sug = {"game", "gamer", "gamma"};
            float cell = (f.w - 16 * f.d) / 3f;
            for (int i = 0; i < 3; i++) {
                float cx = 8 * f.d + cell * (i + 0.5f);
                boolean hit = i == 0 && t > 0.58f && t < 0.72f;
                if (hit) f.g.fill(8 * f.d + cell * i + 3 * f.d, sy + 3 * f.d, 8 * f.d + cell * (i + 1) - 3 * f.d, sy + sh - 3 * f.d,
                        4 * f.d, alpha(TEAL, 0.5f));
                float size = 11.5f * f.d;
                String s = sug[i];
                f.g.text(s, cx - f.g.measure(s, size) / 2f, sy + sh * 0.66f, size, alpha(i == 0 ? 0xFFFFFFFF : FG, a));
                if (i > 0) f.g.line(8 * f.d + cell * i, sy + 7 * f.d, 8 * f.d + cell * i, sy + sh - 7 * f.d, 1f, alpha(LINE, a));
            }
        }
        // bàn phím
        String[] rows = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        String typedKeys = "gamr";
        float ky = sy + sh + 8 * f.d;
        float kh = 21 * f.d;
        float kw = (f.w - 14 * f.d) / 10f;
        int lastIdx = Math.min(typedKeys.length(), Math.round(typedKeys.length() * typedP)) - 1;
        for (int r = 0; r < rows.length; r++) {
            float rx = (f.w - kw * rows[r].length()) / 2f;
            for (int c = 0; c < rows[r].length(); c++) {
                String ch = rows[r].substring(c, c + 1);
                float fl = 0f;
                if (lastIdx >= 0 && typedP < 1f && typedKeys.substring(lastIdx, lastIdx + 1).equals(ch)) fl = 1f;
                keycap(f, rx + c * kw + 1.5f * f.d, ky + r * (kh + 3 * f.d), rx + (c + 1) * kw - 1.5f * f.d,
                        ky + r * (kh + 3 * f.d) + kh, ch, fl);
            }
        }
    }

    private static void sceneBackUndo(F f, boolean on, float t) {
        float navH = 30 * f.d;
        float ny = f.h - navH;
        // Nền phía sau: màn hình chính với vài ô ứng dụng (lộ ra khi cửa sổ soạn thảo bị đóng).
        f.g.fill(0, 0, f.w, f.h, 0, 0xFF0F1115);
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 4; c++) {
                float cx = f.w * (c + 0.5f) / 4f, cy = ny * (0.3f + 0.4f * r);
                f.g.fill(cx - 15 * f.d, cy - 15 * f.d, cx + 15 * f.d, cy + 15 * f.d, 8 * f.d, alpha(TEAL, 0.18f + 0.04f * c));
            }
        }
        float pressT = 0.42f;
        float away = on ? 0f : ease(seg(t, pressT + 0.05f, pressT + 0.3f));
        f.g.save();
        f.g.clip(0, 0, f.w, ny, 0);
        f.g.translate(0, away * ny);
        f.g.fill(0, 0, f.w, ny, 0, BG);
        float x0 = 14 * f.d;
        code(f, "x = 1", x0, f.base(f.rowTop(0)));
        String added = typed(" + 2 + 3", seg(t, 0.04f, 0.34f));
        boolean undone = on && t >= pressT + 0.04f;
        String line1 = undone ? "x = 1" : "x = 1" + added;
        code(f, "y = " + line1.substring(4), x0, f.base(f.rowTop(1)));
        if (!undone) caret(f, x0 + (4 + line1.length() - 4) * f.cw, f.rowTop(1), t < 0.34f, t, FG);
        else caret(f, x0 + 5 * f.cw, f.rowTop(1), false, t, FG);
        if (undone) {
            float a = 1f - seg(t, pressT + 0.04f, pressT + 0.26f);
            undoIcon(f.g, f.w - 24 * f.d, f.rowTop(1) + f.rh / 2f, 18 * f.d, 1.8f * f.d, alpha(TEAL, a), false);
        }
        f.g.restore();
        // thanh điều hướng của điện thoại ◁ ○ □ đứng yên khi cửa sổ app trượt đi
        f.g.fill(0, ny, f.w, f.h, 0, 0xFF0D0E11);
        float pf = flash(t, pressT - 0.06f, pressT + 0.08f);
        float bx = f.w * 0.25f, by = ny + navH / 2f;
        if (pf > 0.01f) dot(f.g, bx, by, 14 * f.d, alpha(TEAL, 0.45f * pf));
        f.g.poly(new float[]{bx + 6 * f.d, by - 7 * f.d, bx + 6 * f.d, by + 7 * f.d, bx - 6 * f.d, by}, pf > 0.01f ? TEAL : FG);
        arc(f.g, f.w * 0.5f, by, 6.5f * f.d, 0, 360, 1.6f * f.d, FG);
        f.g.stroke(f.w * 0.75f - 6 * f.d, by - 6 * f.d, f.w * 0.75f + 6 * f.d, by + 6 * f.d, 2 * f.d, 1.6f * f.d, FG);
    }

    /** Hệ số phủ đen khi đóng app rồi mở lại: 0 = không phủ, 1 = tối hẳn. */
    private static float cover(float t) {
        if (t < 0.30f) return 0f;
        if (t < 0.42f) return ease(seg(t, 0.30f, 0.42f));
        if (t < 0.58f) return 1f;
        return 1f - ease(seg(t, 0.58f, 0.72f));
    }

    private static void powerGlyph(F f, float t) {
        float a = clamp01((cover(t) - 0.55f) / 0.45f);
        if (a < 0.02f) return;
        float cx = f.w / 2f, cy = f.h / 2f, r = 13 * f.d;
        arc(f.g, cx, cy, r, -60, 240, 2.2f * f.d, alpha(FG, a));
        f.g.line(cx, cy - r - 3 * f.d, cx, cy - 2 * f.d, 2.2f * f.d, alpha(FG, a));
    }

    private static void tab(F f, float x, float y, String name, boolean active, int dotColor, float a) {
        float size = 10.5f * f.d;
        float tw = f.g.measure(name, size) + 26 * f.d;
        f.g.fill(x, y, x + tw, y + 24 * f.d, 5 * f.d, alpha(active ? KEYC : GUT, a));
        f.g.text(name, x + 9 * f.d, y + 16 * f.d, size, alpha(active ? 0xFFFFFFFF : FG, a));
        if (dotColor != 0) dot(f.g, x + tw - 10 * f.d, y + 12 * f.d, 3 * f.d, alpha(dotColor, a));
    }

    private static float tabWidth(F f, String name) {
        return f.g.measure(name, 10.5f * f.d) + 26 * f.d + 4 * f.d;
    }

    private static void sceneRestore(F f, boolean on, float t) {
        boolean reopened = t >= 0.5f;
        f.g.fill(0, 0, f.w, 30 * f.d, 0, GUT);
        float x = 6 * f.d;
        if (!reopened || on) {
            String[] names = {"main.lua", "index.html", "notes.txt"};
            for (int i = 0; i < names.length; i++) {
                tab(f, x, 5 * f.d, names[i], i == 1, 0, 1f);
                x += tabWidth(f, names[i]);
            }
            for (int i = 0; i < 4; i++) code(f, SAMPLE[i], 14 * f.d, f.base(40 * f.d + i * f.rh));
            caret(f, 14 * f.d + SAMPLE[3].length() * f.cw, 40 * f.d + 3 * f.rh, false, t, FG);
        } else {
            f.g.fill(x, 5 * f.d, x + 34 * f.d, 29 * f.d, 5 * f.d, KEYC);
            f.g.fill(x + 8 * f.d, 15 * f.d, x + 26 * f.d, 19 * f.d, 2 * f.d, alpha(DIM, 0.7f));
            caret(f, 14 * f.d, 40 * f.d, false, t, FG);
        }
        float c = cover(t);
        if (c > 0.01f) f.g.fill(0, 0, f.w, f.h, 0, alpha(0xFF000000, c));
        powerGlyph(f, t);
    }

    private static void sceneDrafts(F f, boolean on, float t) {
        boolean reopened = t >= 0.5f;
        f.g.fill(0, 0, f.w, 30 * f.d, 0, GUT);
        boolean showUnsaved = !reopened || on;
        tab(f, 6 * f.d, 5 * f.d, "main.lua", true, showUnsaved ? AMB : 0, 1f);
        float x0 = 14 * f.d;
        code(f, SAMPLE[0], x0, f.base(40 * f.d));
        String added = reopened ? "n += 1" : typed("n += 1", seg(t, 0.04f, 0.26f));
        if (showUnsaved) {
            code(f, added, x0, f.base(40 * f.d + f.rh));
            caret(f, x0 + added.length() * f.cw, 40 * f.d + f.rh, t < 0.26f, t, FG);
        } else {
            caret(f, x0 + SAMPLE[0].length() * f.cw, 40 * f.d, false, t, FG);
        }
        float c = cover(t);
        if (c > 0.01f) f.g.fill(0, 0, f.w, f.h, 0, alpha(0xFF000000, c));
        powerGlyph(f, t);
    }

    private static void sceneAutosave(F f, boolean on, float t) {
        float prog = on ? seg(t, 0.34f, 0.62f) : 0f;
        boolean saved = on && t >= 0.62f;
        f.g.fill(0, 0, f.w, 30 * f.d, 0, GUT);
        boolean dirty = t >= 0.06f && !saved;
        tab(f, 6 * f.d, 5 * f.d, "main.lua", true, dirty ? AMB : 0, 1f);
        float tw = tabWidth(f, "main.lua");
        if (saved) {
            float a = ease(seg(t, 0.62f, 0.72f));
            check(f.g, 6 * f.d + tw - 14 * f.d, 17 * f.d, 9 * f.d, 1.8f * f.d, alpha(GRN, a));   // đúng chỗ chấm "chưa lưu"
        }
        float x0 = 14 * f.d;
        code(f, SAMPLE[0], x0, f.base(40 * f.d));
        String added = typed("n += 1", seg(t, 0.06f, 0.30f));
        code(f, added, x0, f.base(40 * f.d + f.rh));
        caret(f, x0 + added.length() * f.cw, 40 * f.d + f.rh, t < 0.30f, t, FG);
        // đồng hồ đếm lùi rồi biểu tượng đĩa mềm
        float cx = f.w - 28 * f.d, cy = 17 * f.d;
        if (on && prog > 0f && !saved) {
            arc(f.g, cx, cy, 8 * f.d, 0, 360, 1.6f * f.d, alpha(LINE, 1f));
            arc(f.g, cx, cy, 8 * f.d, -90, -90 + 360 * prog, 1.8f * f.d, TEAL);
        }
        if (saved) {
            float pulse = flash(t, 0.62f, 0.78f);
            if (pulse > 0.01f) dot(f.g, cx, cy, 13 * f.d, alpha(GRN, 0.25f * pulse));
            floppy(f.g, cx, cy, 14 * f.d, 1.5f * f.d, GRN);
        } else if (!on && t > 0.4f) {
            floppy(f.g, cx, cy, 14 * f.d, 1.5f * f.d, alpha(DIM, 0.6f + 0.4f * flash(t, 0.5f, 0.9f)));
        }
    }

    private static void sceneBackup(F f, boolean on, float t) {
        float x0 = 14 * f.d;
        float rowH = 30 * f.d;
        float top = 14 * f.d;
        // nút Lưu ở góc phải
        float pf = flash(t, 0.18f, 0.34f);
        float bcx = f.w - 28 * f.d, bcy = top + rowH / 2f;
        if (pf > 0.01f) dot(f.g, bcx, bcy, 15 * f.d, alpha(TEAL, 0.4f * pf));
        floppy(f.g, bcx, bcy, 15 * f.d, 1.6f * f.d, pf > 0.01f ? TEAL : FG);
        float wrote = flash(t, 0.30f, 0.60f);
        // hàng 1: tệp đang sửa
        f.g.fill(8 * f.d, top, f.w - 52 * f.d, top + rowH - 3 * f.d, 5 * f.d, alpha(TEAL, 0.14f + 0.2f * wrote));
        fileIcon(f.g, x0, top + 6 * f.d, 17 * f.d, FN);
        f.g.text("main.lua", x0 + 22 * f.d, top + rowH * 0.62f, 12 * f.d, 0xFFFFFFFF);
        // hàng 2: bản .bak (chỉ khi bật)
        float k = on ? ease(seg(t, 0.36f, 0.56f)) : 0f;
        float shift = rowH * k;
        if (k > 0.01f) {
            float slide = (1f - k) * f.w * 0.35f;
            f.g.save();
            f.g.translate(slide, 0);
            f.g.fill(8 * f.d, top + rowH, f.w - 8 * f.d, top + 2 * rowH - 3 * f.d, 5 * f.d, alpha(AMB, 0.16f * k));
            fileIcon(f.g, x0, top + rowH + 6 * f.d, 17 * f.d, alpha(AMB, k));
            f.g.text("main.lua.bak", x0 + 22 * f.d, top + rowH * 1.62f, 12 * f.d, alpha(0xFFFFFFFF, k));
            f.g.restore();
        }
        // hàng 3: tệp khác (bị đẩy xuống khi có .bak)
        float y3 = top + rowH + shift;
        fileIcon(f.g, x0, y3 + 6 * f.d, 17 * f.d, alpha(DIM, 1f));
        f.g.text("notes.txt", x0 + 22 * f.d, y3 + rowH * 0.62f, 12 * f.d, FG);
        float y4 = top + 2 * rowH + shift;
        fileIcon(f.g, x0, y4 + 6 * f.d, 17 * f.d, alpha(DIM, 1f));
        f.g.text("index.html", x0 + 22 * f.d, y4 + rowH * 0.62f, 12 * f.d, FG);
    }

    private static void sceneRoot(F f, boolean on, float t) {
        float x0 = 14 * f.d;
        float unlock = on ? ease(seg(t, 0.18f, 0.4f)) : 0f;
        boolean open = on && t >= 0.3f;
        int stateColor = on && t >= 0.3f ? GRN : RED;
        // dòng lệnh: # là quyền root, $ là người dùng thường
        f.g.fill(0, 0, f.w, 34 * f.d, 0, GUT);
        String prompt = on && t >= 0.3f ? "#" : "$";
        f.g.text(prompt, x0, 22 * f.d, f.fs, on && t >= 0.3f ? GRN : DIM);
        f.g.text("/data/data/app", x0 + 2 * f.cw, 22 * f.d, f.fs, FG);
        lock(f.g, f.w - 28 * f.d, 15 * f.d, 18 * f.d, open, stateColor);
        String[] rows = {"files/", "cache/", "a.lua"};
        for (int i = 0; i < rows.length; i++) {
            float a = on ? clamp01(seg(t, 0.38f + 0.07f * i, 0.5f + 0.07f * i)) : 0f;
            if (a < 0.01f) continue;
            float y = 44 * f.d + i * f.rh;
            if (i < 2) folder(f.g, x0 + 7 * f.d, y + f.rh / 2f, 14 * f.d, alpha(AMB, a));
            else fileIcon(f.g, x0 + 1 * f.d, y + 4 * f.d, 15 * f.d, alpha(FN, a));
            f.g.text(rows[i], x0 + 22 * f.d, y + f.rh * 0.68f, f.fs, alpha(FG, a));
        }
        if (!on) {
            float a = 0.5f + 0.5f * flash(t, 0.3f, 0.8f);
            float cx = f.w / 2f, cy = 92 * f.d;
            dot(f.g, cx, cy, 20 * f.d, alpha(RED, 0.14f));
            cross(f.g, cx, cy, 22 * f.d, 2.4f * f.d, alpha(RED, a));
        }
    }
}
