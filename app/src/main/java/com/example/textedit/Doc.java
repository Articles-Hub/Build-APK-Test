package com.example.textedit;

import java.nio.charset.Charset;

/** Một tài liệu đang mở trong một thẻ (tab). */
final class Doc {
    Backend backend;                 // null nếu chưa lưu ở đâu cả
    String name;                     // tên hiển thị khi chưa có backend
    String text = "";                // nội dung (chỉ đáng tin khi thẻ không phải thẻ đang mở)
    Charset charset = Charset.forName("UTF-8");
    boolean bom;
    boolean encodingChanged;         // đổi bảng mã/BOM/kiểu xuống dòng nhưng chưa lưu
    boolean forceDirty;              // khôi phục từ phiên cũ khi còn thay đổi chưa lưu (lịch sử hoàn tác không được giữ)
    boolean readOnly;                // chế độ chỉ đọc
    String eol = Eol.LF;             // kiểu xuống dòng khi lưu
    int selStart;
    int selEnd;
    int scrollX;
    int scrollY;
    String langOverride;             // tên ngôn ngữ chọn thủ công
    final UndoStack undo = new UndoStack();

    // Nội dung của lần mở / lần lưu gần nhất (độ dài + băm 64 bit). Gõ rồi xoá tay về đúng như cũ thì thẻ hết "chưa lưu"
    // (dấu * tự mất, đóng thẻ không hỏi) dù lịch sử hoàn tác vẫn khác điểm đã lưu. savedLen < 0 = không biết bản đã lưu.
    private int savedLen = 0;
    private long savedHash = hash("");
    private boolean sameAsSaved = true;

    /** FNV-1a 64 bit trên từng ký tự: nhanh (khoảng 1-3 ms cho 1 MB) và gần như không va chạm. */
    static long hash(CharSequence s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0, n = s.length(); i < n; i++) {
            h ^= s.charAt(i);
            h *= 0x100000001b3L;
        }
        return h;
    }

    /** Ghi nhớ text là bản đã lưu / vừa mở (tài liệu đang đúng bản đó). */
    void markBaseline(CharSequence text) {
        savedLen = text.length();
        savedHash = hash(text);
        sameAsSaved = true;
    }

    /** Không còn biết bản đã lưu (khôi phục bản nháp của file): chỉ lưu lại mới hết "chưa lưu". */
    void forgetBaseline() {
        savedLen = -1;
        sameAsSaved = false;
    }

    /** So nội dung hiện tại với bản đã lưu: so độ dài trước (tức thì), chỉ tính băm khi độ dài khớp. */
    boolean updateSame(CharSequence text) {
        sameAsSaved = savedLen >= 0 && text.length() == savedLen && hash(text) == savedHash;
        return sameAsSaved;
    }

    boolean matchesSaved() {
        return sameAsSaved;
    }

    boolean dirty() {
        return (!sameAsSaved && (undo.isDirty() || forceDirty)) || encodingChanged;
    }

    String title(String untitled) {
        if (backend != null) {
            String n = backend.name();
            if (n != null && !n.isEmpty()) return n;
        }
        return (name != null && !name.isEmpty()) ? name : untitled;
    }

    String fileName() {
        if (backend != null) {
            String n = backend.name();
            if (n != null) return n;
        }
        return name == null ? "" : name;
    }

    private String langKey;
    private Lang langCache;

    /** Ngôn ngữ cú pháp; có nhớ kết quả vì được gọi sau mỗi phím gõ. */
    Lang lang() {
        String key = (langOverride == null ? "" : "o:" + langOverride) + "|" + fileName();
        if (langKey == null || !langKey.equals(key)) {
            langCache = langOverride != null ? Langs.byName(langOverride) : Langs.forFile(fileName());
            langKey = key;
        }
        return langCache;
    }

    /** Chỉ tên bảng mã (kèm BOM nếu có), không có kiểu xuống dòng: dùng trong menu ⋮. */
    String charsetLabel() {
        String n = charset.name();
        return bom ? n + " BOM" : n;
    }

    String encodingLabel() {
        return charsetLabel() + " " + Eol.label(eol);
    }
}
