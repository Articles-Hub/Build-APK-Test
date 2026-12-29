package com.example.textedit;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Cấu hình thanh Mini Bar: danh sách nút gồm ký hiệu / đoạn code mẫu (TEXT), hành động nhanh (ACTION) và vạch ngăn
 * cụm (SEP). Lưu thành một chuỗi trong Cài đặt nên người dùng đổi chữ, gắn ảnh PNG, thêm hoặc xóa nút được.
 * Lớp này không phụ thuộc giao diện nên kiểm thử được bằng Java thuần.
 */
final class MiniBar {

    private MiniBar() { }

    static final char TEXT = 't', ACTION = 'a', SEP = 's';

    static final String TAB = "TAB", UNTAB = "UNTAB", PASTE = "PASTE", COPY = "COPY", UNDO = "UNDO", REDO = "REDO",
            FIND = "FIND", RUN = "RUN", SAVE = "SAVE", OPEN = "OPEN", LEFT = "LEFT", RIGHT = "RIGHT", CLOSE = "CLOSE",
            INDENT = "INDENT", OUTDENT = "OUTDENT";

    /**
     * Các hành động có thể gán cho một nút. TAB / UNTAB là phím Tab (chèn Tab tại con trỏ); INDENT / OUTDENT là
     * Thụt vào / Thụt ra cả dòng đang đứng hoặc các dòng đang chọn (kể cả dòng trống), giống menu nổi khi chạm giữ.
     */
    static final String[] ACTIONS = {INDENT, OUTDENT, TAB, UNTAB, PASTE, COPY, UNDO, REDO, FIND, RUN, SAVE, OPEN, LEFT,
            RIGHT, CLOSE};

    static final String ICON_RES = "res:";
    static final String ICON_FILE = "file:";

    /** Nội dung chèn dài tối đa (ký tự), đủ cho một đoạn code mẫu. */
    static final int MAX_VALUE = 2000;

    static final class Item {
        char kind = TEXT;
        String label = "";   // chữ trên nút (rỗng = lấy từ nội dung)
        String icon = "";    // "" = không; "res:<tên drawable>" = icon có sẵn; "file:<đường dẫn>" = ảnh người dùng chọn
        String value = "";   // TEXT: nội dung chèn ($0 = vị trí con trỏ); ACTION: mã hành động

        Item() { }

        Item(char kind, String label, String icon, String value) {
            this.kind = kind;
            this.label = label == null ? "" : label;
            this.icon = icon == null ? "" : icon;
            this.value = value == null ? "" : value;
        }

        Item copy() {
            return new Item(kind, label, icon, value);
        }

        boolean isSingleSymbol() {
            return kind == TEXT && value.length() == 1;
        }
    }

    static Item text(String value) {
        return new Item(TEXT, "", "", value);
    }

    static Item action(String code) {
        return new Item(ACTION, "", "", code);
    }

    static Item sep() {
        return new Item(SEP, "", "", "");
    }

    /** Tên drawable mặc định của một hành động (không có thì rỗng). */
    static String defaultIcon(String action) {
        if (TAB.equals(action)) return "ic_tab_key";
        if (UNTAB.equals(action)) return "ic_untab_key";
        if (INDENT.equals(action)) return "ic_indent";
        if (OUTDENT.equals(action)) return "ic_outdent";
        if (PASTE.equals(action)) return "ic_paste";
        if (COPY.equals(action)) return "ic_copy";
        if (UNDO.equals(action)) return "ic_undo";
        if (REDO.equals(action)) return "ic_redo";
        if (FIND.equals(action)) return "ic_search";
        if (RUN.equals(action)) return "ic_play";
        if (SAVE.equals(action)) return "ic_save";
        if (OPEN.equals(action)) return "ic_folder";
        if (LEFT.equals(action)) return "ic_arrow_left";
        if (RIGHT.equals(action)) return "ic_arrow_right";
        if (CLOSE.equals(action)) return "ic_close";
        return "";
    }

    /**
     * Icon thực sự dùng để vẽ nút: icon người dùng chọn, nếu không có thì icon mặc định của hành động;
     * nút chữ thì trả về rỗng.
     */
    static String effectiveIcon(Item it) {
        if (it.kind == SEP) return "";
        if (!it.icon.isEmpty()) return it.icon;
        if (it.kind == ACTION) {
            String d = defaultIcon(it.value);
            return d.isEmpty() ? "" : ICON_RES + d;
        }
        return "";
    }

    /** Chữ hiện trên nút khi không có icon: nhãn do người dùng đặt, nếu không có thì vài ký tự đầu của nội dung. */
    static String displayLabel(Item it) {
        if (!it.label.isEmpty()) return it.label;
        String v = it.value.replace("\r", "").replace('\n', ' ').trim();
        if (v.isEmpty()) return "?";
        int cut = v.offsetByCodePoints(0, Math.min(4, v.codePointCount(0, v.length())));
        return v.length() > cut ? v.substring(0, cut) + "…" : v;
    }

    /**
     * Bố cục mặc định giống QuickEdit gốc: các nút hành động (Mở, Dán, Chép, Lùi, Tiến, Tìm, ← Trái, Lưu, → Phải, rồi
     * Thụt vào / Thụt ra, Chạy, ✕ Đóng), vạch ngăn, rồi Tab / Lùi Tab nối liền cụm ký hiệu đầu tiên và 3 cụm ký hiệu nữa.
     */
    static List<Item> defaults() {
        ArrayList<Item> l = new ArrayList<>();
        for (String a : STANDARD) l.add(action(a));
        l.add(sep());
        l.add(action(TAB));
        l.add(action(UNTAB));
        String[][] clusters = {
                {"(", ")", "{", "}", "[", "]"},
                {"\"", "'", "=", ":", ";", ".", ","},
                {"+", "-", "*", "/", "<", ">", "!", "&", "|"},
                {"_", "\\", "?", "#", "$", "@", "%", "^", "~", "`"}};
        for (int i = 0; i < clusters.length; i++) {
            if (i > 0) l.add(sep());
            for (String s : clusters[i]) l.add(text(s));
        }
        return l;
    }

    // ---------- 11 nút chức năng chuẩn (Cài đặt → Thanh công cụ Mini) ----------

    /** 11 nút của QuickEdit gốc + Thụt vào / Thụt ra theo thứ tự mặc định; màn hình tùy chỉnh chỉ đổi chỗ / ẩn / hiện. */
    static final String[] STANDARD = {OPEN, PASTE, COPY, UNDO, REDO, FIND, LEFT, SAVE, RIGHT, INDENT, OUTDENT, RUN, CLOSE};

    static boolean isStandardCode(String code) {
        for (String s : STANDARD) if (s.equals(code)) return true;
        return false;
    }

    static boolean isStandard(Item it) {
        return it != null && it.kind == ACTION && isStandardCode(it.value);
    }

    /**
     * Thứ tự 11 nút cho màn hình tùy chỉnh: nút đang có trên thanh theo thứ tự xuất hiện (mỗi nút một lần), rồi các
     * nút đang bị ẩn theo thứ tự mặc định.
     */
    static List<String> standardOrder(List<Item> items) {
        ArrayList<String> out = new ArrayList<>();
        for (Item it : items) if (isStandard(it) && !out.contains(it.value)) out.add(it.value);
        for (String s : STANDARD) if (!out.contains(s)) out.add(s);
        return out;
    }

    /** Các nút chuẩn đang hiện trên thanh. */
    static Set<String> standardShown(List<Item> items) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (Item it : items) if (isStandard(it)) out.add(it.value);
        return out;
    }

    /**
     * Áp dụng thứ tự và tích chọn của 11 nút chuẩn lên thanh hiện có mà không đụng tới các nút khác (ký hiệu, đoạn
     * code mẫu, Tab, vạch ngăn): các "chỗ" đang do nút chuẩn chiếm được giữ nguyên vị trí và được điền lại theo thứ tự
     * mới; thừa chỗ thì bỏ bớt, thiếu chỗ thì chèn thêm ngay sau chỗ cuối (hoặc đầu thanh nếu trước đó ẩn hết). Nhãn
     * và icon tự chọn của một nút đi theo nút đó khi đổi chỗ.
     */
    static List<Item> applyStandard(List<Item> items, List<String> order, Set<String> shown) {
        HashMap<String, Item> existing = new HashMap<>();
        for (Item it : items) if (isStandard(it) && !existing.containsKey(it.value)) existing.put(it.value, it);
        ArrayList<String> eff = new ArrayList<>();
        for (String c : order) if (isStandardCode(c) && !eff.contains(c)) eff.add(c);
        for (String c : STANDARD) if (!eff.contains(c)) eff.add(c);
        ArrayList<Item> want = new ArrayList<>();
        for (String c : eff) {
            if (!shown.contains(c)) continue;
            Item e = existing.get(c);
            want.add(e != null ? e.copy() : action(c));
        }
        ArrayList<Item> out = new ArrayList<>();
        int next = 0;
        int after = -1;   // vị trí ngay sau chỗ chuẩn cuối cùng đã điền
        for (Item it : items) {
            if (isStandard(it)) {
                if (next < want.size()) {
                    out.add(want.get(next++));
                    after = out.size();
                }
            } else {
                out.add(it.copy());
            }
        }
        if (next < want.size()) {
            boolean front = after < 0;
            int at = front ? 0 : after;
            for (int i = next; i < want.size(); i++) out.add(at++, want.get(i));
            if (front && at < out.size() && out.get(at).kind != SEP) out.add(at, sep());
        }
        return out;
    }

    /** Đưa 11 nút chuẩn về thứ tự và trạng thái hiện mặc định (nút tự thêm của người dùng giữ nguyên). */
    static List<Item> resetStandard(List<Item> items) {
        return applyStandard(items, Arrays.asList(STANDARD), new HashSet<>(Arrays.asList(STANDARD)));
    }

    // ---------- Lưu / đọc ----------

    private static String esc(String s) {
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') b.append("\\\\");
            else if (c == '\n') b.append("\\n");
            else if (c == '\t') b.append("\\t");
            else if (c == '\r') b.append("\\r");
            else b.append(c);
        }
        return b.toString();
    }

    private static String unesc(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'n') b.append('\n');
                else if (n == 't') b.append('\t');
                else if (n == 'r') b.append('\r');
                else b.append(n);
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }

    /** Mỗi nút một dòng: kind TAB label TAB icon TAB value (tab, xuống dòng và dấu \ trong nội dung được thoát). */
    static String encode(List<Item> items) {
        StringBuilder sb = new StringBuilder();
        for (Item it : items) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(it.kind).append('\t').append(esc(it.label)).append('\t').append(esc(it.icon)).append('\t')
                    .append(esc(it.value));
        }
        return sb.toString();
    }

    /** Đọc lại chuỗi đã lưu; dòng hỏng bị bỏ qua. Trả về null nếu không có nút hợp lệ nào (dùng bố cục mặc định). */
    static List<Item> decode(String s) {
        if (s == null || s.isEmpty()) return null;
        ArrayList<Item> out = new ArrayList<>();
        for (String line : s.split("\n", -1)) {
            String[] f = line.split("\t", -1);
            if (f.length != 4 || f[0].length() != 1) continue;
            char k = f[0].charAt(0);
            if (k != TEXT && k != ACTION && k != SEP) continue;
            Item it = new Item(k, unesc(f[1]), unesc(f[2]), unesc(f[3]));
            if (it.value.length() > MAX_VALUE) continue;
            if (k == ACTION && defaultIcon(it.value).isEmpty()) continue; // hành động không còn được hỗ trợ
            if (k == TEXT && it.value.isEmpty()) continue;
            out.add(it);
        }
        return out.isEmpty() ? null : out;
    }

    /** Bố cục mặc định của các bản trước (chưa có Thụt vào / Thụt ra trong nhóm nút chính). */
    static List<Item> legacyDefaults() {
        ArrayList<Item> l = new ArrayList<>();
        for (String a : new String[]{OPEN, PASTE, COPY, UNDO, REDO, FIND, LEFT, SAVE, RIGHT, RUN, CLOSE}) {
            l.add(action(a));
        }
        ArrayList<Item> rest = new ArrayList<>(defaults());
        for (int i = 0; i < STANDARD.length; i++) rest.remove(0);
        l.addAll(rest);
        return l;
    }

    static List<Item> load(SharedPreferences p) {
        List<Item> l = decode(p.getString(Prefs.MINIBAR, null));
        if (l == null) return defaults();
        // Người dùng chưa tuỳ chỉnh (bố cục đã lưu y hệt mặc định cũ): dùng mặc định mới có Thụt vào / Thụt ra.
        if (encode(l).equals(encode(legacyDefaults()))) return defaults();
        return l;
    }

    static void save(SharedPreferences p, List<Item> items) {
        p.edit().putString(Prefs.MINIBAR, encode(items)).apply();
    }

    static void reset(SharedPreferences p) {
        p.edit().remove(Prefs.MINIBAR).apply();
    }

    // ---------- Đoạn code mẫu ----------

    /** Kết quả mở rộng một đoạn code mẫu: chuỗi cần chèn và vị trí con trỏ nằm trong chuỗi đó. */
    static final class Expansion {
        final String text;
        final int caret;

        Expansion(String text, int caret) {
            this.text = text;
            this.caret = caret;
        }
    }

    /**
     * $0 đánh dấu nơi đặt con trỏ (chỉ lấy lần đầu), $$ là dấu $ thật; mỗi dòng sau dòng đầu được thụt đúng bằng
     * dòng đang gõ (indent) để đoạn mẫu nhiều dòng thẳng hàng với code xung quanh.
     */
    static Expansion expand(String value, String indent) {
        StringBuilder out = new StringBuilder(value.length() + 16);
        int caret = -1;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '$' && i + 1 < value.length()) {
                char n = value.charAt(i + 1);
                if (n == '0') {
                    if (caret < 0) caret = out.length();
                    i++;
                    continue;
                }
                if (n == '$') {
                    out.append('$');
                    i++;
                    continue;
                }
            }
            if (c == '\r') continue;
            out.append(c);
            if (c == '\n') out.append(indent);
        }
        return new Expansion(out.toString(), caret < 0 ? out.length() : caret);
    }
}
