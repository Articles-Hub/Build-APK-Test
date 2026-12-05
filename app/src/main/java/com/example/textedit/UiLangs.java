package com.example.textedit;

import java.util.Locale;

/**
 * Ngôn ngữ giao diện có bản dịch thật (thư mục res/values-xx/strings.xml). Chọn một ngôn ngữ chưa có bản dịch thì
 * Android rơi về tiếng Anh, nên danh sách chọn chỉ liệt kê đúng những ngôn ngữ ở đây.
 *
 * Muốn thêm ngôn ngữ: tạo res/values-xx/strings.xml đủ chuỗi rồi thêm một dòng vào ALL
 * (tiếng Indonesia dùng mã cũ "in" của Android, khớp với thư mục values-in).
 */
final class UiLangs {

    private UiLangs() { }

    /** {mã, tên viết bằng chính ngôn ngữ đó}; giữ thứ tự hiển thị. */
    static final String[][] ALL = {
            {"en", "English"},
            {"vi", "Tiếng Việt"},
            {"zh", "中文（简体）"},
            {"ja", "日本語"},
            {"ko", "한국어"},
            {"ru", "Русский"},
            {"es", "Español"},
            {"fr", "Français"},
            {"pt", "Português"},
            {"de", "Deutsch"},
            {"th", "ไทย"},
            {"in", "Bahasa Indonesia"}};

    static boolean isSupported(String code) {
        for (String[] l : ALL) if (l[0].equals(code)) return true;
        return false;
    }

    /** Tên ngôn ngữ để hiển thị; mã không có trong danh sách thì trả về rỗng. */
    static String nativeName(String code) {
        for (String[] l : ALL) if (l[0].equals(code)) return l[1];
        return "";
    }

    /**
     * Chuẩn hóa mã đã lưu trong Cài đặt: "pt-BR" và "zh_CN" về "pt" và "zh", "id" về "in", mã không còn được hỗ trợ
     * (ví dụ "kru" lưu từ danh sách cũ) về "" nghĩa là theo ngôn ngữ hệ thống.
     */
    static String normalize(String saved) {
        if (saved == null) return "";
        String s = saved.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) return "";
        int cut = s.length();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '-' || c == '_') {
                cut = i;
                break;
            }
        }
        s = s.substring(0, cut);
        if (s.equals("id")) s = "in";
        return isSupported(s) ? s : "";
    }
}
