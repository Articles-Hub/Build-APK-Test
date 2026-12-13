package com.example.textedit;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Phần tính toán thuần của bảng chọn màu (không dùng android.* nên kiểm thử được trên JVM):
 * đổi HSV/RGB, đọc/ghi mã hex, hình học vòng màu và thanh trượt, và tìm đoạn mã màu đang nằm dưới con trỏ trong văn bản
 * (#RGB, #RRGGBB, 0xRRGGBB, Color3.fromRGB/new/fromHSV/fromHex, rgb()/rgba()) để nạp đúng màu đó và thay đúng đoạn đó.
 */
final class ColorUtil {

    private ColorUtil() { }

    // ------------------------------------------------------------------ HSV <-> RGB

    /** h: 0..360 (độ), s và v: 0..1. Trả về 0xRRGGBB. */
    static int hsvToRgb(float h, float s, float v) {
        h = h % 360f;
        if (h < 0) h += 360f;
        s = clamp01(s);
        v = clamp01(v);
        float c = v * s;
        float hp = h / 60f;
        float x = c * (1f - Math.abs(hp % 2f - 1f));
        float r1 = 0, g1 = 0, b1 = 0;
        switch ((int) hp) {
            case 0: r1 = c; g1 = x; break;
            case 1: r1 = x; g1 = c; break;
            case 2: g1 = c; b1 = x; break;
            case 3: g1 = x; b1 = c; break;
            case 4: r1 = x; b1 = c; break;
            default: r1 = c; b1 = x; break;
        }
        float m = v - c;
        int r = Math.round((r1 + m) * 255f);
        int g = Math.round((g1 + m) * 255f);
        int b = Math.round((b1 + m) * 255f);
        return (r << 16) | (g << 8) | b;
    }

    /** out[0] = sắc độ 0..360, out[1] = độ bão hòa 0..1, out[2] = độ sáng 0..1. */
    static void rgbToHsv(int rgb, float[] out) {
        float r = ((rgb >> 16) & 0xFF) / 255f;
        float g = ((rgb >> 8) & 0xFF) / 255f;
        float b = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float d = max - min;
        float h;
        if (d == 0f) h = 0f;
        else if (max == r) h = 60f * (((g - b) / d) % 6f);
        else if (max == g) h = 60f * (((b - r) / d) + 2f);
        else h = 60f * (((r - g) / d) + 4f);
        if (h < 0f) h += 360f;
        if (h >= 360f) h -= 360f;
        out[0] = h;
        out[1] = max == 0f ? 0f : d / max;
        out[2] = max;
    }

    static float clamp01(float x) {
        return x < 0f ? 0f : (x > 1f ? 1f : x);
    }

    static int clamp255(int x) {
        return x < 0 ? 0 : (x > 255 ? 255 : x);
    }

    // ------------------------------------------------------------------ hex

    /** "#RRGGBB", "RRGGBB", "#RGB" hoặc "RGB" (không phân biệt hoa thường) → 0xRRGGBB; không hợp lệ → -1. */
    static int parseHex(String s) {
        if (s == null) return -1;
        s = s.trim();
        if (s.startsWith("#")) s = s.substring(1);
        int n = s.length();
        if (n != 3 && n != 6) return -1;
        int v = 0;
        for (int i = 0; i < n; i++) {
            char ch = s.charAt(i);
            int d = ch < 128 ? Character.digit(ch, 16) : -1;
            if (d < 0) return -1;
            v = v * 16 + d;
        }
        if (n == 3) {
            int r = (v >> 8) & 0xF;
            int g = (v >> 4) & 0xF;
            int b = v & 0xF;
            return ((r * 17) << 16) | ((g * 17) << 8) | (b * 17);
        }
        return v;
    }

    /** 0xRRGGBB → "RRGGBB" (chữ hoa). */
    static String toHex(int rgb) {
        return String.format(Locale.US, "%06X", rgb & 0xFFFFFF);
    }

    // ------------------------------------------------------------------ hình học

    /** Góc (độ, 0..360) của điểm lệch (dx, dyLen) so với tâm; dyLen dương là đi LÊN. 3 giờ = 0°, 12 giờ = 90°, ngược chiều kim đồng hồ. */
    static float hueAt(float dx, float dyUp) {
        double deg = Math.toDegrees(Math.atan2(dyUp, dx));
        if (deg < 0) deg += 360.0;
        float h = (float) deg;
        return h >= 360f ? 0f : h;
    }

    /**
     * Hình học vòng chọn sắc độ trong khung w×h px với mật độ d: {tâm x, tâm y, bán kính đường giữa vành, độ dày vành,
     * bán kính đĩa màu ở giữa, bán kính quầng nút, bán kính chấm màu của nút}. Số đo lấy từ QuickEdit gốc (đo trên ảnh):
     * vành ≈ 222dp / dày 7dp, đĩa ≈ 94dp, nút ≈ 33dp.
     */
    static float[] wheelGeometry(float w, float h, float d) {
        float haloR = 16.5f * d;
        float dotR = 13f * d;
        float thick = 7f * d;
        float size = Math.min(w, h);
        float ringR = Math.max(thick, size / 2f - haloR - 2f * d);
        float discR = ringR * 0.44f;
        return new float[]{w / 2f, h / 2f, ringR, thick, discR, haloR, dotR};
    }

    /** Vị trí nút trên vành ứng với sắc độ hue: {x, y}. */
    static void wheelThumb(float[] g, float hue, float[] out) {
        double a = Math.toRadians(hue);
        out[0] = (float) (g[0] + g[2] * Math.cos(a));
        out[1] = (float) (g[1] - g[2] * Math.sin(a));
    }

    /** Thanh trượt ngang rộng w, cao h: {mép trái đường ray, mép phải, y giữa, độ dày, bán kính quầng nút, bán kính chấm}. */
    static float[] sliderGeometry(float w, float h, float d) {
        float haloR = 13f * d;
        float dotR = 6f * d;
        return new float[]{haloR, Math.max(haloR, w - haloR), h / 2f, 4f * d, haloR, dotR};
    }

    // ------------------------------------------------------------------ tìm mã màu trong văn bản

    private static final String NUM = "(\\d+(?:\\.\\d+)?|\\.\\d+)";
    private static final String SEP = "\\s*,\\s*";
    private static final Pattern P_FROM_RGB = Pattern.compile(
            "Color3\\.fromRGB\\(\\s*(\\d{1,3})" + SEP + "(\\d{1,3})" + SEP + "(\\d{1,3})\\s*\\)");
    private static final Pattern P_NEW = Pattern.compile(
            "Color3\\.new\\(\\s*" + NUM + SEP + NUM + SEP + NUM + "\\s*\\)");
    private static final Pattern P_FROM_HSV = Pattern.compile(
            "Color3\\.fromHSV\\(\\s*" + NUM + SEP + NUM + SEP + NUM + "\\s*\\)");
    private static final Pattern P_FROM_HEX = Pattern.compile(
            "Color3\\.fromHex\\(\\s*[\"']#?([0-9a-fA-F]{6})[\"']\\s*\\)");
    private static final Pattern P_CSS = Pattern.compile(
            "\\brgba?\\(\\s*(\\d{1,3})" + SEP + "(\\d{1,3})" + SEP + "(\\d{1,3})\\s*(?:,\\s*[0-9.]+\\s*)?\\)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern P_HEX = Pattern.compile(
            "#[0-9a-fA-F]{6}(?![0-9a-zA-Z_])|#[0-9a-fA-F]{3}(?![0-9a-zA-Z_])");
    private static final Pattern P_0X = Pattern.compile(
            "\\b0[xX]([0-9a-fA-F]{8}|[0-9a-fA-F]{6})(?![0-9a-zA-Z_])");

    private static final int K_HEX = 1, K_0X = 2, K_FROM_RGB = 3, K_NEW = 4, K_HSV = 5, K_FROM_HEX = 6, K_CSS = 7;

    /** Một đoạn mã màu tìm thấy trong văn bản. */
    static final class Literal {
        /** [start, end) trong chuỗi đã đưa vào find(). */
        final int start;
        final int end;
        /** Màu hiện tại của đoạn mã, 0xRRGGBB. */
        final int rgb;
        private final int kind;
        private final String text;
        /** Vị trí các con số/chữ số cần thay, tương đối so với start (cặp [đầu, cuối)). */
        private final int[] groups;

        Literal(int start, int end, int rgb, int kind, String text, int[] groups) {
            this.start = start;
            this.end = end;
            this.rgb = rgb;
            this.kind = kind;
            this.text = text;
            this.groups = groups;
        }

        /** Văn bản thay cho đoạn [start, end) khi người dùng chọn màu mới (giữ nguyên kiểu viết: hoa/thường, dấu cách...). */
        String replacement(int newRgb) {
            newRgb &= 0xFFFFFF;
            int r = (newRgb >> 16) & 0xFF;
            int g = (newRgb >> 8) & 0xFF;
            int b = newRgb & 0xFF;
            switch (kind) {
                case K_HEX:
                    return "#" + caseLike(toHex(newRgb), text);
                case K_0X: {
                    String digits = text.substring(2);
                    String alpha = digits.length() == 8 ? digits.substring(0, 2) : "";
                    return text.substring(0, 2) + alpha + caseLike(toHex(newRgb), digits);
                }
                case K_FROM_HEX:
                    return splice(new String[]{caseLike(toHex(newRgb), text.substring(groups[0], groups[1]))});
                case K_FROM_RGB:
                case K_CSS:
                    return splice(new String[]{String.valueOf(r), String.valueOf(g), String.valueOf(b)});
                case K_NEW:
                    return splice(new String[]{fmt(r / 255f), fmt(g / 255f), fmt(b / 255f)});
                case K_HSV: {
                    float[] hsv = new float[3];
                    rgbToHsv(newRgb, hsv);
                    return splice(new String[]{fmt(hsv[0] / 360f), fmt(hsv[1]), fmt(hsv[2])});
                }
                default:
                    return "#" + toHex(newRgb);
            }
        }

        private String splice(String[] vals) {
            StringBuilder sb = new StringBuilder();
            int at = 0;
            for (int i = 0; i < vals.length; i++) {
                sb.append(text, at, groups[i * 2]).append(vals[i]);
                at = groups[i * 2 + 1];
            }
            return sb.append(text, at, text.length()).toString();
        }
    }

    /** Có chữ cái a–f trong mẫu mà toàn chữ thường thì trả về chữ thường, còn lại chữ hoa. */
    private static String caseLike(String hexUpper, String sample) {
        boolean lower = false;
        boolean upper = false;
        for (int i = 0; i < sample.length(); i++) {
            char c = sample.charAt(i);
            if (c >= 'a' && c <= 'f') lower = true;
            else if (c >= 'A' && c <= 'F') upper = true;
        }
        return lower && !upper ? hexUpper.toLowerCase(Locale.US) : hexUpper;
    }

    /** 0 → "0", 1 → "1", còn lại tối đa 3 chữ số thập phân, bỏ số 0 thừa ở cuối. */
    static String fmt(float v) {
        v = clamp01(v);
        if (v == 0f) return "0";
        if (v == 1f) return "1";
        String s = String.format(Locale.US, "%.3f", v);
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '0') end--;
        if (end > 0 && s.charAt(end - 1) == '.') end--;
        s = s.substring(0, end);
        return s.isEmpty() || s.equals("0") ? "0" : s;
    }

    /**
     * Tìm đoạn mã màu bao quanh vùng chọn [a, b] (a ≤ b, tính trong chuỗi line, thường là MỘT dòng). Ưu tiên dạng hàm
     * (Color3.fromRGB(...), rgb(...)...) trước dạng mã hex; không có thì trả về null.
     */
    static Literal find(String line, int a, int b) {
        if (line == null) return null;
        Literal l;
        if ((l = scan(P_FROM_RGB, K_FROM_RGB, line, a, b)) != null) return l;
        if ((l = scan(P_NEW, K_NEW, line, a, b)) != null) return l;
        if ((l = scan(P_FROM_HSV, K_HSV, line, a, b)) != null) return l;
        if ((l = scan(P_FROM_HEX, K_FROM_HEX, line, a, b)) != null) return l;
        if ((l = scan(P_CSS, K_CSS, line, a, b)) != null) return l;
        if ((l = scan(P_0X, K_0X, line, a, b)) != null) return l;
        return scan(P_HEX, K_HEX, line, a, b);
    }

    private static Literal scan(Pattern p, int kind, String line, int a, int b) {
        Matcher m = p.matcher(line);
        while (m.find()) {
            int s = m.start();
            int e = m.end();
            if (s > b) break;
            if (a < s || b > e) continue;
            String text = line.substring(s, e);
            Literal lit = build(kind, m, s, e, text);
            if (lit != null) return lit;
        }
        return null;
    }

    private static Literal build(int kind, Matcher m, int s, int e, String text) {
        switch (kind) {
            case K_HEX: {
                int rgb = parseHex(text);
                return rgb < 0 ? null : new Literal(s, e, rgb, kind, text, null);
            }
            case K_0X: {
                String digits = m.group(1);
                int rgb = Integer.parseInt(digits.substring(digits.length() - 6), 16);
                return new Literal(s, e, rgb, kind, text, null);
            }
            case K_FROM_HEX: {
                int rgb = Integer.parseInt(m.group(1), 16);
                return new Literal(s, e, rgb, kind, text, new int[]{m.start(1) - s, m.end(1) - s});
            }
            case K_FROM_RGB:
            case K_CSS: {
                int rgb = (clamp255(Integer.parseInt(m.group(1))) << 16)
                        | (clamp255(Integer.parseInt(m.group(2))) << 8)
                        | clamp255(Integer.parseInt(m.group(3)));
                return new Literal(s, e, rgb, kind, text, groups(m, s));
            }
            case K_NEW: {
                int r = Math.round(clamp01(Float.parseFloat(m.group(1))) * 255f);
                int g = Math.round(clamp01(Float.parseFloat(m.group(2))) * 255f);
                int b = Math.round(clamp01(Float.parseFloat(m.group(3))) * 255f);
                return new Literal(s, e, (r << 16) | (g << 8) | b, kind, text, groups(m, s));
            }
            case K_HSV: {
                float h = clamp01(Float.parseFloat(m.group(1))) * 360f;
                float sa = Float.parseFloat(m.group(2));
                float v = Float.parseFloat(m.group(3));
                return new Literal(s, e, hsvToRgb(h, sa, v), kind, text, groups(m, s));
            }
            default:
                return null;
        }
    }

    private static int[] groups(Matcher m, int base) {
        int[] g = new int[6];
        for (int i = 0; i < 3; i++) {
            g[i * 2] = m.start(i + 1) - base;
            g[i * 2 + 1] = m.end(i + 1) - base;
        }
        return g;
    }
}
