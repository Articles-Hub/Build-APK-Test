package com.example.textedit;

import java.text.Normalizer;

/**
 * Lọc tên file / thư mục tức thì cho ô tìm kiếm của trình duyệt file. Không phân biệt hoa thường và bỏ dấu
 * ("tai lieu" khớp "Tài liệu", "dong ho" khớp "Đồng hồ"); nhiều từ cách nhau bằng khoảng trắng thì tên phải chứa đủ
 * mọi từ ("animal lua" khớp "Animal Hospital.lua"). Java thuần để kiểm thử được bằng JVM.
 */
final class FileSearch {

    private static final String[] NONE = new String[0];

    private FileSearch() { }

    /** Chữ thường, bỏ dấu phụ (kể cả dấu tiếng Việt), đ → d. Tính một lần cho mỗi tên khi nạp thư mục. */
    static String fold(String s) {
        if (s == null || s.isEmpty()) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD);
        StringBuilder sb = new StringBuilder(n.length());
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            int t = Character.getType(c);
            if (t == Character.NON_SPACING_MARK || t == Character.COMBINING_SPACING_MARK
                    || t == Character.ENCLOSING_MARK) {
                continue;
            }
            if (c == '\u0111' || c == '\u0110') c = 'd'; // đ / Đ không tách được thành chữ + dấu
            sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    /** Các từ khoá của ô tìm kiếm (đã bỏ dấu, chữ thường). Rỗng nghĩa là không lọc. */
    static String[] tokens(String query) {
        if (query == null) return NONE;
        String f = fold(query).trim();
        if (f.isEmpty()) return NONE;
        return f.split("\\s+");
    }

    /** foldedName (kết quả của {@link #fold}) phải chứa mọi từ khoá. tokens rỗng thì khớp tất cả. */
    static boolean matches(String foldedName, String[] tokens) {
        for (String t : tokens) {
            if (!foldedName.contains(t)) return false;
        }
        return true;
    }
}
