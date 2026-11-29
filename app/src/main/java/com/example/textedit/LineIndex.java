package com.example.textedit;

/**
 * Chỉ mục vị trí đầu mỗi dòng. Khi gõ chữ chỉ cập nhật phần bị thay đổi (xê dịch các mục phía sau)
 * thay vì quét lại cả văn bản, nên số dòng và thanh trạng thái không làm chậm việc gõ ở file lớn.
 */
final class LineIndex {

    /** Thay đổi lớn hơn mức này thì dựng lại hẳn (nhanh hơn cập nhật từng phần). */
    private static final int INCREMENTAL_MAX = 1 << 16;

    private int[] starts = new int[1024];
    private int count = 1;
    private int length;          // độ dài văn bản mà chỉ mục đang phản ánh
    private boolean dirty = true;

    int count() {
        return count;
    }

    boolean isDirty() {
        return dirty;
    }

    void invalidate() {
        dirty = true;
    }

    /** Dựng lại toàn bộ từ n ký tự đầu của mảng chars (bên gọi tự sao chép văn bản vào mảng). */
    void rebuild(char[] chars, int n) {
        int c = 1;
        starts[0] = 0;
        for (int i = 0; i < n; i++) {
            if (chars[i] == '\n') {
                if (c >= starts.length) grow(c + 1, c);
                starts[c++] = i + 1;
            }
        }
        count = c;
        length = n;
        dirty = false;
    }

    /**
     * Áp dụng một thay đổi: trong văn bản mới, `after` ký tự bắt đầu từ `start` đã thay thế `before` ký tự
     * của văn bản cũ. Nếu không chắc chỉ mục còn khớp thì chuyển sang trạng thái cần dựng lại.
     */
    void change(CharSequence newText, int start, int before, int after) {
        if (dirty) return;
        int newLen = newText.length();
        if (length - before + after != newLen || start < 0 || before < 0 || after < 0
                || start + before > length || before > INCREMENTAL_MAX || after > INCREMENTAL_MAX) {
            dirty = true;
            return;
        }
        int eo = start + before;
        int ls = lineOf(start);
        int le = lineOf(eo);
        int ins = 0;
        for (int p = start; p < start + after; p++) {
            if (newText.charAt(p) == '\n') ins++;
        }
        int removed = le - ls;
        int newCount = count - removed + ins;
        if (newCount > starts.length) grow(newCount, count);
        int tailLen = count - (le + 1);
        int delta = after - before;
        int dst = ls + 1 + ins;
        if (tailLen > 0) System.arraycopy(starts, le + 1, starts, dst, tailLen);
        for (int i = dst; i < dst + tailLen; i++) starts[i] += delta;
        int k = ls + 1;
        for (int p = start; p < start + after; p++) {
            if (newText.charAt(p) == '\n') starts[k++] = p + 1;
        }
        count = newCount;
        length = newLen;
    }

    private void grow(int min, int valid) {
        int cap = Math.max(min, starts.length * 2);
        int[] bigger = new int[cap];
        System.arraycopy(starts, 0, bigger, 0, valid);
        starts = bigger;
    }

    /** Chỉ số dòng (từ 0) chứa vị trí ký tự offset. */
    int lineOf(int offset) {
        int lo = 0;
        int hi = count - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (starts[mid] <= offset) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    /** Vị trí ký tự đầu của dòng (từ 0), kẹp vào khoảng hợp lệ. */
    int startOf(int line) {
        return starts[Math.max(0, Math.min(line, count - 1))];
    }
}
