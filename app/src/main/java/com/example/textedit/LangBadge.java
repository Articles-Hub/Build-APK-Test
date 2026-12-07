package com.example.textedit;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Locale;

/**
 * Huy hiệu vuông bo góc có chữ viết tắt và màu riêng cho từng ngôn ngữ, dùng trong hộp thoại "Chạy như". Phần tính
 * chữ và màu là Java thuần nên kiểm thử được bằng JVM; chỉ make() chạm vào giao diện.
 */
final class LangBadge {

    private LangBadge() { }

    /** Tên đặc biệt (không phải ngôn ngữ của trình biên dịch online). */
    static final String LUAU = "Roblox Luau";
    static final String WEB = "HTML / CSS / JS";

    private static final HashMap<String, String> ABBR = new HashMap<>();
    private static final HashMap<String, Integer> COLOR = new HashMap<>();

    private static void put(String name, String abbr, int color) {
        ABBR.put(name, abbr);
        COLOR.put(name, color);
    }

    static {
        put(LUAU, "Lu", 0xFF00A2FF);             // xanh Roblox
        put(WEB, "</>", 0xFFE44D26);             // cam HTML5
        put("C", "C", 0xFF546E9E);
        put("C++", "C++", 0xFF00599C);
        put("C#", "C#", 0xFF68217A);
        put("Java", "Jv", 0xFFE76F00);
        put("Python", "Py", 0xFF3776AB);
        put("JavaScript", "JS", 0xFFF7DF1E);
        put("TypeScript", "TS", 0xFF3178C6);
        put("Go", "Go", 0xFF00ADD8);
        put("Rust", "Rs", 0xFFB7410E);
        put("PHP", "PHP", 0xFF777BB4);
        put("Ruby", "Rb", 0xFFCC342D);
        put("Kotlin", "Kt", 0xFF7F52FF);
        put("Swift", "Sw", 0xFFF05138);
        put("Scala", "Sc", 0xFFDC322F);
        put("Perl", "Pl", 0xFF39457E);
        put("Lua", "Lua", 0xFF000080);
        put("Haskell", "Hs", 0xFF5D4F85);
        put("R", "R", 0xFF276DC3);
        put("Dart", "Dt", 0xFF0175C2);
        put("Shell", "Sh", 0xFF4EAA25);
        put("SQL", "SQL", 0xFFE38C00);
        put("Pascal", "Pas", 0xFF8D6E63);
        put("Fortran", "F90", 0xFF734F96);
        put("D", "D", 0xFFB03931);
        put("Elixir", "Ex", 0xFF6E4A7E);
        put("Erlang", "Er", 0xFFA90533);
        put("Clojure", "Clj", 0xFF5881D8);
        put("Common Lisp", "CL", 0xFF3FB68B);
        put("OCaml", "ML", 0xFFEC6A15);
        put("MATLAB", "M", 0xFFED6C2E);
        put("Prolog", "Pro", 0xFF74283C);
        put("Groovy", "Gv", 0xFF4298B8);
        put("F#", "F#", 0xFF378BBA);
        put("Visual Basic", "VB", 0xFF945DB7);
        put("COBOL", "CBL", 0xFF005CA5);
        put("Objective-C", "OC", 0xFF438EFF);
        put("Assembly", "ASM", 0xFF6E4C13);
        put("QBasic", "QB", 0xFF2F6FA7);
    }

    /** Chữ viết tắt (1 đến 4 ký tự). Tên lạ: chữ cái đầu của từng từ, hoặc hai chữ cái đầu nếu chỉ có một từ. */
    static String abbr(String name) {
        if (name == null || name.trim().isEmpty()) return "?";
        String a = ABBR.get(name);
        if (a != null) return a;
        String[] w = name.trim().split("[\\s/_-]+");
        StringBuilder sb = new StringBuilder();
        if (w.length > 1) {
            for (String p : w) {
                if (!p.isEmpty() && sb.length() < 3) sb.append(Character.toUpperCase(p.charAt(0)));
            }
        } else {
            String p = w[0];
            sb.append(Character.toUpperCase(p.charAt(0)));
            if (p.length() > 1) sb.append(Character.toLowerCase(p.charAt(1)));
        }
        return sb.length() == 0 ? "?" : sb.toString();
    }

    /** Màu nền: màu riêng của ngôn ngữ, tên lạ thì suy ra từ tên nên luôn cùng một màu giữa các lần mở. */
    static int color(String name) {
        Integer c = name == null ? null : COLOR.get(name);
        if (c != null) return c;
        int hash = name == null ? 0 : name.toLowerCase(Locale.ROOT).hashCode();
        float h = Math.abs(hash % 360) / 60f;
        float v = 0.62f;
        float chroma = v * 0.5f;
        float x = chroma * (1 - Math.abs(h % 2 - 1));
        float m = v - chroma;
        float r, g, b;
        switch ((int) h) {
            case 0: r = chroma; g = x; b = 0; break;
            case 1: r = x; g = chroma; b = 0; break;
            case 2: r = 0; g = chroma; b = x; break;
            case 3: r = 0; g = x; b = chroma; break;
            case 4: r = x; g = 0; b = chroma; break;
            default: r = chroma; g = 0; b = x; break;
        }
        return 0xFF000000 | (Math.round((r + m) * 255) << 16) | (Math.round((g + m) * 255) << 8)
                | Math.round((b + m) * 255);
    }

    /** Chữ trắng trên nền tối, chữ đen trên nền sáng (JavaScript vàng). */
    static int textColor(int bg) {
        int lum = (((bg >> 16) & 0xFF) * 299 + ((bg >> 8) & 0xFF) * 587 + (bg & 0xFF) * 114) / 1000;
        return lum > 170 ? 0xFF222222 : 0xFFFFFFFF;
    }

    /** Dựng huy hiệu vuông cạnh sizeDp. */
    static TextView make(Context ctx, String name, int sizeDp) {
        float d = ctx.getResources().getDisplayMetrics().density;
        int bg = color(name);
        String a = abbr(name);
        TextView t = new TextView(ctx);
        t.setText(a);
        t.setTextColor(textColor(bg));
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        float sp = a.length() <= 2 ? sizeDp * 0.4f : a.length() == 3 ? sizeDp * 0.32f : sizeDp * 0.26f;
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sp);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(sizeDp * 0.22f * d);
        t.setBackground(g);
        t.setWidth(Math.round(sizeDp * d));
        t.setHeight(Math.round(sizeDp * d));
        return t;
    }
}
