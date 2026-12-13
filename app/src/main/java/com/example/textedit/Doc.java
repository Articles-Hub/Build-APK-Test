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

    boolean dirty() {
        return undo.isDirty() || encodingChanged || forceDirty;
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
