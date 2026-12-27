package com.example.textedit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Danh mục ngôn ngữ tô màu cho hộp thoại chọn ngôn ngữ: nhóm "phổ biến" ghim lên đầu (Lua/Roblox Luau, HTML/CSS/JS,
 * JavaScript, Python), phần còn lại theo thứ tự chữ cái, và tìm kiếm tức thì theo tên, từ trong tên, đuôi file (py, .rs,
 * yml) hoặc tên file đặc biệt (makefile). Java thuần để kiểm thử được bằng JVM.
 */
final class LangCatalog {

    private LangCatalog() { }

    static final class Entry {
        final String name;    // tên trong Langs (đặt vào Doc.langOverride)
        final String title;   // tên hiển thị
        final String badge;   // khoá huy hiệu trong LangBadge
        final boolean popular;

        Entry(String name, String title, String badge, boolean popular) {
            this.name = name;
            this.title = title;
            this.badge = badge;
            this.popular = popular;
        }
    }

    private static List<Entry> all;
    private static int popularCount;

    private static synchronized void build() {
        if (all != null) return;
        ArrayList<String> names = new ArrayList<>(Langs.names());
        ArrayList<Entry> out = new ArrayList<>();
        pin(out, names, "Lua", "Lua / Roblox Luau", LangBadge.LUAU);
        pin(out, names, "HTML", "HTML / CSS / JS", LangBadge.WEB);
        pin(out, names, "JavaScript", "JavaScript", "JavaScript");
        pin(out, names, "Python", "Python", "Python");
        popularCount = out.size();
        for (String n : names) out.add(new Entry(n, n, n, false));
        all = Collections.unmodifiableList(out);
    }

    private static void pin(List<Entry> out, List<String> names, String name, String title, String badge) {
        if (names.remove(name)) out.add(new Entry(name, title, badge, true));
    }

    /** Tất cả ngôn ngữ: nhóm phổ biến trước, rồi theo chữ cái. Mỗi ngôn ngữ đúng một lần. */
    static List<Entry> all() {
        build();
        return all;
    }

    static List<Entry> popular() {
        build();
        return all.subList(0, popularCount);
    }

    static List<Entry> others() {
        build();
        return all.subList(popularCount, all.size());
    }

    /** Chuẩn hoá ô tìm kiếm: bỏ khoảng trắng hai đầu, chữ thường. */
    static String normalize(String q) {
        return q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
    }

    /** Điểm khớp (0 = không khớp). q phải đã qua normalize và không rỗng. */
    static int score(Entry e, String q) {
        if (q == null || q.isEmpty()) return 0;
        final String n = e.name.toLowerCase(Locale.ROOT);
        final String t = e.title.toLowerCase(Locale.ROOT);
        int best = 0;
        if (n.equals(q)) best = 100;
        else if (n.startsWith(q)) best = 80;
        else if (wordStart(t, q)) best = 70;
        else if (n.contains(q)) best = 45;
        else if (t.contains(q)) best = 40;
        // Đuôi file ("py", ".py", "yml") hoặc tên file đặc biệt ("makefile").
        String ext = q.startsWith(".") ? q.substring(1) : q;
        if (!ext.isEmpty() && ext.indexOf('.') < 0 && ext.indexOf(' ') < 0) {
            Lang l = Langs.forFile("x." + ext);
            if (l != null && l.name.equals(e.name)) best = Math.max(best, 90);
        }
        Lang f = Langs.forFile(q);
        if (f != null && f.name.equals(e.name)) best = Math.max(best, 90);
        return best;
    }

    /** q đứng đầu một từ nào đó của t (từ tách bởi khoảng trắng, '/', '-', '_', '.'). */
    private static boolean wordStart(String t, String q) {
        int from = 0;
        while (true) {
            int i = t.indexOf(q, from);
            if (i < 0) return false;
            if (i == 0) return true;
            char p = t.charAt(i - 1);
            if (p == ' ' || p == '/' || p == '-' || p == '_' || p == '.' || p == '+') return true;
            from = i + 1;
        }
    }

    /** Kết quả tìm kiếm theo điểm giảm dần; hoà điểm thì nhóm phổ biến trước rồi theo chữ cái. Truy vấn rỗng: toàn bộ danh mục. */
    static List<Entry> search(String query) {
        final String q = normalize(query);
        build();
        if (q.isEmpty()) return all;
        final ArrayList<Entry> hit = new ArrayList<>();
        final ArrayList<Integer> sc = new ArrayList<>();
        for (Entry e : all) {
            int s = score(e, q);
            if (s > 0) {
                hit.add(e);
                sc.add(s);
            }
        }
        final Integer[] order = new Integer[hit.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, new Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                int d = sc.get(b) - sc.get(a);
                if (d != 0) return d;
                Entry x = hit.get(a);
                Entry y = hit.get(b);
                if (x.popular != y.popular) return x.popular ? -1 : 1;
                return x.title.compareToIgnoreCase(y.title);
            }
        });
        ArrayList<Entry> out = new ArrayList<>(order.length);
        for (Integer i : order) out.add(hit.get(i));
        return out;
    }

    // ---------------------------------------------------------------------------------------------
    // Các dòng của hộp thoại (thuần Java để kiểm thử): hàng AUTO, tiêu đề nhóm và từng ngôn ngữ.
    // ---------------------------------------------------------------------------------------------

    static final int ROW_AUTO = 0;
    static final int ROW_HDR_POPULAR = 1;
    static final int ROW_HDR_ALL = 2;
    static final int ROW_LANG = 3;

    static final class Row {
        final int kind;
        final Entry entry; // chỉ có ở ROW_LANG

        Row(int kind, Entry entry) {
            this.kind = kind;
            this.entry = entry;
        }
    }

    /**
     * Danh sách dòng theo ô tìm kiếm. Rỗng: AUTO, nhóm "Phổ biến", nhóm "Tất cả". Có chữ: chỉ kết quả đã xếp hạng, kèm AUTO
     * khi autoMatches (nhãn của AUTO cũng khớp với chữ vừa gõ).
     */
    static List<Row> rows(String query, boolean autoMatches) {
        final String q = normalize(query);
        build();
        ArrayList<Row> out = new ArrayList<>();
        if (q.isEmpty()) {
            out.add(new Row(ROW_AUTO, null));
            out.add(new Row(ROW_HDR_POPULAR, null));
            for (Entry e : all.subList(0, popularCount)) out.add(new Row(ROW_LANG, e));
            out.add(new Row(ROW_HDR_ALL, null));
            for (Entry e : all.subList(popularCount, all.size())) out.add(new Row(ROW_LANG, e));
            return out;
        }
        if (autoMatches) out.add(new Row(ROW_AUTO, null));
        for (Entry e : search(q)) out.add(new Row(ROW_LANG, e));
        return out;
    }

    /** Vị trí của ngôn ngữ name trong rows (hoặc 0 — hàng AUTO — nếu name null / không có). */
    static int indexOfLang(List<Row> rows, String name) {
        if (name == null) return 0;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (r.kind == ROW_LANG && r.entry.name.equals(name)) return i;
        }
        return 0;
    }
}
