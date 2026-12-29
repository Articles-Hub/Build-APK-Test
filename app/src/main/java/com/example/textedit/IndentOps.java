package com.example.textedit;

/**
 * Thụt vào / thụt ra các dòng đang chọn (nút trên Mini bar, menu nổi, phím Tab). Thuần Java nên kiểm thử được; chỉ quét
 * quanh vùng chọn nên không tốn công theo kích thước cả file.
 *
 * Quy tắc: thụt vào thêm đơn vị thụt lề vào ĐẦU MỌI dòng đang chọn, kể cả dòng trống (con trỏ nằm trên một dòng trống
 * cũng chèn được khoảng trắng); thụt ra bỏ tối đa tabSize dấu cách ở đầu dòng, hoặc đúng một ký tự Tab.
 */
final class IndentOps {

    private IndentOps() { }

    /** Kết quả: thay đoạn [start, end) của văn bản cũ bằng replacement, rồi đặt vùng chọn [selStart, selEnd). */
    static final class Result {
        final int start;
        final int end;
        final String replacement;
        final int selStart;
        final int selEnd;

        Result(int start, int end, String replacement, int selStart, int selEnd) {
            this.start = start;
            this.end = end;
            this.replacement = replacement;
            this.selStart = selStart;
            this.selEnd = selEnd;
        }
    }

    /** Số ký tự đầu dòng bị bỏ khi thụt ra: tối đa tabSize dấu cách, nếu không có dấu cách nào thì một Tab. */
    static int outdentCount(CharSequence line, int tabSize) {
        int k = 0;
        int max = Math.max(1, tabSize);
        while (k < max && k < line.length() && line.charAt(k) == ' ') k++;
        if (k == 0 && line.length() > 0 && line.charAt(0) == '\t') k = 1;
        return k;
    }

    /**
     * @param pad     đơn vị thụt lề khi thụt vào (một Tab hoặc tabSize dấu cách)
     * @param tabSize số dấu cách tối đa bị bỏ mỗi dòng khi thụt ra
     */
    static Result shift(CharSequence text, int selStart, int selEnd, boolean indent, String pad, int tabSize) {
        int n = text.length();
        int a = Math.max(0, Math.min(n, Math.min(selStart, selEnd)));
        int b = Math.max(0, Math.min(n, Math.max(selStart, selEnd)));
        boolean hadSelection = a != b;

        int ls = a;
        while (ls > 0 && text.charAt(ls - 1) != '\n') ls--;
        int le = b;
        if (b > a && text.charAt(b - 1) == '\n') le = b - 1; // vùng chọn kết thúc ngay sau '\n': không thụt dòng kế tiếp
        int end = le;
        while (end < n && text.charAt(end) != '\n') end++;

        StringBuilder sb = new StringBuilder(end - ls + 16);
        int firstDelta = 0;
        int p = ls;
        boolean first = true;
        while (true) {
            int q = p;
            while (q < end && text.charAt(q) != '\n') q++;
            int lineLen = q - p;
            int delta;
            if (indent) {
                sb.append(pad);
                delta = pad.length();
            } else {
                int k = outdentCount(text.subSequence(p, q), tabSize);
                delta = -k;
                p += k;
                lineLen -= k;
            }
            sb.append(text, p, p + lineLen);
            if (first) {
                firstDelta = delta;
                first = false;
            }
            if (q >= end) break;
            sb.append('\n');
            p = q + 1;
        }

        String rep = sb.toString();
        if (hadSelection) return new Result(ls, end, rep, ls, ls + rep.length());
        int caret = Math.max(ls, a + firstDelta);
        return new Result(ls, end, rep, caret, caret);
    }
}
