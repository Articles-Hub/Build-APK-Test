package com.example.textedit;

/**
 * Tách và ghép "tên" với "đuôi tệp" cho hộp thoại Lưu có hai ô (Tên tập tin + đuôi). Lớp này không phụ thuộc giao diện
 * nên kiểm thử được bằng Java thuần.
 */
final class FileNames {

    private FileNames() { }

    /**
     * Tách tên đầy đủ thành {tên, đuôi}; đuôi không có dấu chấm. Không có dấu chấm, dấu chấm đứng đầu (.gitignore) hoặc
     * chấm ở cuối thì đuôi để rỗng và phần còn lại giữ nguyên là tên.
     */
    static String[] split(String full) {
        if (full == null) return new String[]{"", ""};
        int dot = full.lastIndexOf('.');
        if (dot <= 0) return new String[]{full, ""};
        if (dot == full.length() - 1) return new String[]{full.substring(0, dot), ""};
        return new String[]{full.substring(0, dot), full.substring(dot + 1)};
    }

    /**
     * Ghép lại thành tên tệp: bỏ khoảng trắng hai đầu, bỏ dấu chấm thừa ở đầu đuôi và ở cuối tên; đuôi rỗng thì chỉ
     * lấy tên. Tên rỗng thì trả về chuỗi rỗng để nơi gọi báo lỗi "chưa nhập tên".
     */
    static String join(String base, String ext) {
        String b = base == null ? "" : base.trim();
        String e = ext == null ? "" : ext.trim();
        while (e.startsWith(".")) e = e.substring(1);
        while (b.endsWith(".")) b = b.substring(0, b.length() - 1);
        if (b.isEmpty()) return "";
        return e.isEmpty() ? b : b + "." + e;
    }

    /**
     * Ô "Tên" đã chứa sẵn cả đuôi chưa (người dùng gõ "script.lua" vào ô tên và không đụng tới ô đuôi). Đuôi hợp lệ là
     * 1 đến 8 ký tự chữ hoặc số có ít nhất một chữ cái, nên "v1.2" vẫn được coi là tên chưa có đuôi.
     */
    static boolean looksComplete(String s) {
        if (s == null) return false;
        String[] p = split(s.trim());
        String ext = p[1];
        if (p[0].isEmpty() || ext.isEmpty() || ext.length() > 8) return false;
        boolean letter = false;
        for (int i = 0; i < ext.length(); i++) {
            char c = ext.charAt(i);
            boolean isLetter = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
            boolean isDigit = c >= '0' && c <= '9';
            if (!isLetter && !isDigit) return false;
            if (isLetter) letter = true;
        }
        return letter;
    }
}
