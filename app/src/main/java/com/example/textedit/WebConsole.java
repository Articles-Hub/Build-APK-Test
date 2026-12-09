package com.example.textedit;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Nhật ký Console của trang web ảo: lỗi/cảnh báo/log do trình duyệt báo lúc chạy, cộng với lỗi do bộ kiểm tĩnh tìm ra
 * (CSS sai cú pháp...). Lớp thuần Java (không dùng android.*) nên kiểm thử được trên JVM.
 */
final class WebConsole {

    static final int LOG = 0;
    static final int WARN = 1;
    static final int ERROR = 2;

    /** Số dòng tối đa giữ lại; vượt quá thì bỏ dòng cũ nhất. */
    static final int MAX = 300;

    static final class Entry {
        final int level;
        final String text;
        final String file;      // đường dẫn tương đối trong máy chủ ảo; null nếu không thuộc trang này (CDN, eval...)
        final int line;         // dòng trong file đó; 0 nếu không rõ
        final boolean fixed;    // đến từ bộ kiểm tĩnh (không mất đi khi tải lại trang)
        int count = 1;          // số lần lặp liên tiếp

        Entry(int level, String text, String file, int line, boolean fixed) {
            this.level = level;
            this.text = text == null ? "" : text;
            this.file = file;
            this.line = line;
            this.fixed = fixed;
        }

        /** Có thể nhảy tới đúng dòng trong trình soạn thảo không. */
        boolean jumpable() {
            return file != null && line > 0;
        }

        boolean same(int level, String text, String file, int line, boolean fixed) {
            return this.level == level && this.line == line && this.fixed == fixed
                    && this.text.equals(text == null ? "" : text)
                    && (this.file == null ? file == null : this.file.equals(file));
        }
    }

    final ArrayList<Entry> entries = new ArrayList<Entry>();
    int errors;     // tổng số lần xảy ra (tính cả lặp lại)
    int warnings;
    int logs;

    /** Thêm một dòng; trùng hệt dòng ngay trước thì chỉ tăng bộ đếm lặp. Trả về dòng đã thêm hoặc đã gộp. */
    Entry add(int level, String text, String file, int line, boolean fixed) {
        count(level, 1);
        if (!entries.isEmpty()) {
            Entry last = entries.get(entries.size() - 1);
            if (last.same(level, text, file, line, fixed)) {
                last.count++;
                return last;
            }
        }
        Entry e = new Entry(level, text, file, line, fixed);
        entries.add(e);
        if (entries.size() > MAX) entries.remove(0);
        return e;
    }

    private void count(int level, int by) {
        if (level == ERROR) errors += by;
        else if (level == WARN) warnings += by;
        else logs += by;
    }

    /** Xóa các dòng sinh ra lúc chạy (khi tải lại trang); giữ lại kết quả kiểm tĩnh. */
    void clearRuntime() {
        errors = 0;
        warnings = 0;
        logs = 0;
        for (Iterator<Entry> it = entries.iterator(); it.hasNext(); ) {
            Entry e = it.next();
            if (e.fixed) count(e.level, e.count);
            else it.remove();
        }
    }

    boolean isEmpty() {
        return entries.isEmpty();
    }

    /** Mức nặng nhất đang có: ERROR, WARN hoặc LOG. */
    int worst() {
        if (errors > 0) return ERROR;
        if (warnings > 0) return WARN;
        return LOG;
    }

    /**
     * Dòng đáng hiện trên thanh tóm tắt: lỗi lúc chạy mới nhất; không có thì lỗi kiểm tĩnh ở dòng đầu tiên; rồi tới cảnh báo
     * theo cùng thứ tự; không có gì thì null (log thường không làm hiện thanh báo).
     */
    Entry focus() {
        Entry e = lastRuntime(ERROR);
        if (e == null) e = firstFixed(ERROR);
        if (e == null) e = lastRuntime(WARN);
        if (e == null) e = firstFixed(WARN);
        return e;
    }

    private Entry lastRuntime(int level) {
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            if (e.level == level && !e.fixed) return e;
        }
        return null;
    }

    private Entry firstFixed(int level) {
        for (Entry e : entries) {
            if (e.level == level && e.fixed) return e;
        }
        return null;
    }

    /** Bản sao danh sách để vẽ (tránh bị đổi khi đang duyệt). */
    List<Entry> snapshot() {
        return new ArrayList<Entry>(entries);
    }
}
