package com.example.textedit;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Kiểm tra lỗi cấu trúc cho Roblox Luau / Lua và đọc số dòng lỗi từ báo cáo của trình biên dịch online cho mọi ngôn
 * ngữ khác. Java thuần nên kiểm thử được bằng JVM.
 *
 * <p>Bộ kiểm tra Luau đọc mã theo từng từ (bỏ qua chú thích, chuỗi, chuỗi dài, chuỗi nội suy `...`) rồi theo dõi một
 * ngăn xếp các khối: function, if / elseif / else, for / while ... do, do, repeat ... until và các ngoặc ( ) { } [ ].
 * Nó bắt: thiếu hoặc thừa end, if / elseif thiếu then, for / while thiếu do, repeat thiếu until, ngoặc và chuỗi chưa
 * đóng. Biểu thức if kiểu Luau (<code>local x = if a then b else c</code>) không cần end nên được nhận riêng.
 * Đây KHÔNG phải bộ kiểm tra kiểu của Luau: chỉ báo các lỗi cấu trúc rõ ràng và cố ý im lặng khi không chắc chắn.</p>
 */
final class CodeChecker {

    private CodeChecker() { }

    /** Loại lỗi: giao diện dùng nó để chọn chuỗi đã dịch, các trường a / b / n là tham số của câu thông báo. */
    static final int MISSING_END = 1;       // a = từ khóa mở khối (function, if, for...), line = dòng mở khối
    static final int MISSING_KW = 2;        // a = từ khóa còn thiếu (then, do, until), b = lệnh cha (if, while...), line = dòng của lệnh cha
    static final int UNEXPECTED = 3;        // a = từ / ký hiệu lạc chỗ (end = thừa end), line = dòng của nó
    static final int UNCLOSED_BRACKET = 4;  // a = ngoặc mở, line = dòng mở
    static final int BRACKET_MISMATCH = 5;  // a = ngoặc đóng gặp phải, b = ngoặc mở, n = dòng của ngoặc mở, line = dòng của ngoặc đóng
    static final int UNCLOSED_STRING = 6;   // line = dòng bắt đầu chuỗi
    static final int UNCLOSED_COMMENT = 7;  // line = dòng bắt đầu chú thích
    static final int RAW = 8;               // a = thông báo gốc của trình biên dịch
    static final int RETURN_LAST = 9;       // line = dòng của return, n = dòng của lệnh còn lại phía sau nó

    /** Một lỗi: dòng cần đánh dấu (tính từ 1) cùng loại và tham số để dựng câu thông báo. */
    static final class Issue {
        final int kind;
        final int line;
        final String a;
        final String b;
        final int n;

        Issue(int kind, int line, String a, String b, int n) {
            this.kind = kind;
            this.line = line;
            this.a = a == null ? "" : a;
            this.b = b == null ? "" : b;
            this.n = n;
        }

        /** Câu tiếng Anh dùng khi kiểm thử (giao diện dùng chuỗi đã dịch theo loại lỗi). */
        String english() {
            switch (kind) {
                case MISSING_END:
                    return "'" + a + "' opened at line " + line + " is never closed: 'end' is missing.";
                case MISSING_KW:
                    return "'" + b + "' at line " + line + " is missing '" + a + "'.";
                case UNEXPECTED:
                    return "end".equals(a) ? "Extra 'end' at line " + line + ": there is no open block to close."
                            : "Unexpected '" + a + "' at line " + line + ".";
                case UNCLOSED_BRACKET:
                    return "Bracket '" + a + "' opened at line " + line + " is never closed.";
                case BRACKET_MISMATCH:
                    return "'" + a + "' at line " + line + " does not match '" + b + "' opened at line " + n + ".";
                case UNCLOSED_STRING:
                    return "The string that starts at line " + line + " is not closed.";
                case UNCLOSED_COMMENT:
                    return "The block comment that starts at line " + line + " is not closed.";
                case RETURN_LAST:
                    return "'return' at line " + line + " must be the last statement of its block, but line " + n
                            + " comes after it.";
                default:
                    return a;
            }
        }
    }

    // =====================================================================
    // Nhận biết mã Roblox
    // =====================================================================

    /** Mã có dấu hiệu của Roblox (dùng khi tệp chưa có đuôi .lua / .luau). */
    static boolean looksRoblox(String code) {
        if (code == null) return false;
        return code.contains("game:GetService") || code.contains("Instance.new") || code.contains("task.wait")
                || code.contains("script.Parent") || code.contains("game.Players") || code.contains("game.Workspace");
    }

    // =====================================================================
    // Luau
    // =====================================================================

    /** Kiểm tra cấu trúc một đoạn Luau / Lua; trả về null nếu không thấy lỗi. */
    static Issue checkLuau(String code) {
        if (code == null || code.isEmpty()) return null;
        return new Luau(code).run();
    }

    private static final int F_FUNC = 0, F_IF = 1, F_IFEXPR = 2, F_LOOP = 3, F_DO = 4, F_REPEAT = 5, F_BRACKET = 6;
    /** COND: if / elseif đang chờ then, hoặc đầu vòng lặp đang chờ do. BODY: thân khối. ELSE: sau else. */
    private static final int S_COND = 0, S_BODY = 1, S_ELSE = 2;

    private static final class Frame {
        final int type;
        final String kw;      // chữ hiện cho người dùng: function, if, for, while, do, repeat
        final char bracket;   // ký tự ngoặc mở với F_BRACKET
        final int line;       // dòng mở khối
        final int indent;     // độ thụt đầu dòng của dòng mở khối
        int state = S_COND;
        int condLine;         // dòng của if / elseif đang chờ then
        String condKw;        // "if" hoặc "elseif"
        boolean afterReturn;  // khối này đã gặp lệnh return: chỉ còn end / else / elseif / until được phép theo sau
        int returnLine;

        Frame(int type, String kw, char bracket, int line, int indent) {
            this.type = type;
            this.kw = kw;
            this.bracket = bracket;
            this.line = line;
            this.indent = indent;
            this.condLine = line;
            this.condKw = kw;
        }
    }

    private static final class Luau {
        private final String s;
        private final int n;
        private int i;
        private int line = 1;
        private int lineIndent;
        private boolean seenOnLine;
        private final ArrayList<Frame> st = new ArrayList<>();
        private boolean prevValueEnd;   // token ngay trước kết thúc một giá trị (tên, số, chuỗi, ")", "end"...)
        private String prevWord;        // từ khóa ngay trước (null nếu là ký hiệu, tên, số hay chuỗi)
        private char prevOp;            // ký hiệu cuối cùng ngay trước (0 nếu không phải ký hiệu)
        private boolean memberNext;     // vừa gặp '.' hoặc ':' nên từ kế tiếp là tên trường / phương thức / kiểu
        private Frame suspect;          // khối "có vẻ" thiếu end theo độ thụt dòng (chỉ dùng để chọn dòng đổ lỗi)
        private boolean rootReturned;   // khối gốc (ngoài mọi hàm) đã gặp return
        private int rootReturnLine;

        Luau(String code) {
            this.s = code;
            this.n = code.length();
            this.lineIndent = indentAt(0);
        }

        private int indentAt(int p) {
            int w = 0;
            while (p < n) {
                char c = s.charAt(p);
                if (c == ' ') w++;
                else if (c == '\t') w += 4;
                else break;
                p++;
            }
            return w;
        }

        /** Gọi khi vừa đi qua một '\n': i trỏ vào ký tự đầu của dòng mới. */
        private void newline() {
            line++;
            lineIndent = indentAt(i);
            seenOnLine = false;
        }

        private static boolean identStart(char c) {
            return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_';
        }

        private static boolean identPart(char c) {
            return identStart(c) || (c >= '0' && c <= '9');
        }

        /** Mức của ngoặc dài tại p: "[" + k dấu "=" + "[" cho k >= 0, ngược lại -1. */
        private int longLevel(int p) {
            if (p >= n || s.charAt(p) != '[') return -1;
            int q = p + 1;
            int lvl = 0;
            while (q < n && s.charAt(q) == '=') {
                lvl++;
                q++;
            }
            return q < n && s.charAt(q) == '[' ? lvl : -1;
        }

        /** Tìm "]" + lvl dấu "=" + "]" từ vị trí from; trả về vị trí ngay sau nó hoặc -1. */
        private int longClose(int from, int lvl) {
            int p = from;
            while (p < n) {
                int c = s.indexOf(']', p);
                if (c < 0) return -1;
                int q = c + 1;
                int k = 0;
                while (q < n && s.charAt(q) == '=' && k < lvl) {
                    k++;
                    q++;
                }
                if (k == lvl && q < n && s.charAt(q) == ']') return q + 1;
                p = c + 1;
            }
            return -1;
        }

        /** Đi tới vị trí to và đếm các dòng mới trên đường đi để số dòng luôn đúng. */
        private void skipTo(int to) {
            while (i < to) {
                char c = s.charAt(i++);
                if (c == '\n') newline();
            }
        }

        Issue run() {
            if (n > 0 && s.charAt(0) == '﻿') i = 1;
            if (s.startsWith("#!", i)) { // dòng shebang
                while (i < n && s.charAt(i) != '\n') i++;
            }
            while (i < n) {
                char c = s.charAt(i);
                if (c == '\n') {
                    i++;
                    newline();
                    continue;
                }
                if (c == ' ' || c == '\t' || c == '\r' || c == '\f') {
                    i++;
                    continue;
                }
                if (c == '-' && i + 1 < n && s.charAt(i + 1) == '-') { // chú thích
                    int lvl = longLevel(i + 2);
                    if (lvl >= 0) {
                        int end = longClose(i + 2 + lvl + 2, lvl);
                        if (end < 0) return new Issue(UNCLOSED_COMMENT, line, null, null, 0);
                        skipTo(end);
                    } else {
                        while (i < n && s.charAt(i) != '\n') i++;
                    }
                    continue;
                }
                int tokLine = line;
                boolean first = !seenOnLine;
                if (c == '"' || c == '\'') {
                    if (!skipQuoted(c)) return new Issue(UNCLOSED_STRING, tokLine, null, null, 0);
                    value();
                    continue;
                }
                if (c == '`') {
                    int end = backtickBody(i + 1);
                    if (end < 0) return new Issue(UNCLOSED_STRING, tokLine, null, null, 0);
                    skipTo(end);
                    value();
                    continue;
                }
                if (c == '[') {
                    int lvl = longLevel(i);
                    if (lvl >= 0) {
                        int end = longClose(i + lvl + 2, lvl);
                        if (end < 0) return new Issue(UNCLOSED_STRING, tokLine, null, null, 0);
                        skipTo(end);
                        value();
                        continue;
                    }
                }
                if ((c >= '0' && c <= '9')
                        || (c == '.' && i + 1 < n && s.charAt(i + 1) >= '0' && s.charAt(i + 1) <= '9')) {
                    skipNumber();
                    value();
                    continue;
                }
                if (identStart(c)) {
                    int j = i + 1;
                    while (j < n && identPart(s.charAt(j))) j++;
                    String w = s.substring(i, j);
                    i = j;
                    seenOnLine = true;
                    Issue e = word(w, tokLine, first);
                    if (e != null) return e;
                    continue;
                }
                i++;
                seenOnLine = true;
                Issue e = symbol(c, tokLine);
                if (e != null) return e;
            }
            popFinished();
            if (!st.isEmpty()) {
                Frame t = top();
                if (t.type != F_BRACKET && suspect != null) t = suspect; // độ thụt dòng chỉ ra đúng khối bị thiếu end
                return blame(t);
            }
            return null;
        }

        private void setPrev(boolean valueEnd, String word, char op) {
            prevValueEnd = valueEnd;
            prevWord = word;
            prevOp = op;
            memberNext = false;
        }

        /** Ghi nhận một giá trị (số, chuỗi) vừa đọc xong. */
        private void value() {
            seenOnLine = true;
            setPrev(true, null, (char) 0);
        }

        /** Chuỗi "..." hoặc '...': hết dòng mà chưa đóng là lỗi; "\" cuối dòng và \z nối sang dòng sau. */
        private boolean skipQuoted(char q) {
            int j = i + 1;
            while (j < n) {
                char d = s.charAt(j);
                if (d == '\\') {
                    if (j + 1 >= n) return false;
                    char e = s.charAt(j + 1);
                    if (e == 'z') { // \z bỏ qua mọi khoảng trắng kể cả xuống dòng
                        j += 2;
                        while (j < n && (s.charAt(j) == ' ' || s.charAt(j) == '\t' || s.charAt(j) == '\r'
                                || s.charAt(j) == '\n' || s.charAt(j) == '\f')) {
                            if (s.charAt(j) == '\n') {
                                i = j + 1;
                                newline();
                            }
                            j++;
                        }
                        continue;
                    }
                    if (e == '\r' && j + 2 < n && s.charAt(j + 2) == '\n') {
                        i = j + 3;
                        newline();
                        j += 3;
                        continue;
                    }
                    if (e == '\n') {
                        i = j + 2;
                        newline();
                        j += 2;
                        continue;
                    }
                    j += 2;
                    continue;
                }
                if (d == q) {
                    i = j + 1;
                    return true;
                }
                if (d == '\n') return false;
                j++;
            }
            return false;
        }

        /** Thân chuỗi nội suy `...{biểu thức}...`: trả về vị trí ngay sau dấu ` đóng, hoặc -1 nếu chưa đóng. */
        private int backtickBody(int j) {
            while (j < n) {
                char d = s.charAt(j);
                if (d == '\\') {
                    j += 2;
                } else if (d == '`') {
                    return j + 1;
                } else if (d == '{') {
                    j = interpolation(j + 1);
                    if (j < 0) return -1;
                } else {
                    j++;
                }
            }
            return -1;
        }

        /** Bỏ qua phần trong {} của chuỗi nội suy, trả về vị trí ngay sau "}" hoặc -1. */
        private int interpolation(int j) {
            int depth = 1;
            while (j < n) {
                char d = s.charAt(j);
                if (d == '{') {
                    depth++;
                    j++;
                } else if (d == '}') {
                    depth--;
                    j++;
                    if (depth == 0) return j;
                } else if (d == '"' || d == '\'') {
                    j++;
                    while (j < n && s.charAt(j) != d && s.charAt(j) != '\n') j += s.charAt(j) == '\\' ? 2 : 1;
                    j++;
                } else if (d == '`') {
                    int e = backtickBody(j + 1);
                    if (e < 0) return -1;
                    j = e;
                } else {
                    j++;
                }
            }
            return -1;
        }

        private void skipNumber() {
            int j = i;
            boolean hex = s.charAt(i) == '0' && i + 1 < n && (s.charAt(i + 1) == 'x' || s.charAt(i + 1) == 'X');
            while (j < n) {
                char d = s.charAt(j);
                if (identPart(d)) {
                    j++;
                } else if (d == '.' && j + 1 < n && s.charAt(j + 1) != '.') {
                    j++;
                } else if ((d == '+' || d == '-') && j > i && !hex && (s.charAt(j - 1) == 'e' || s.charAt(j - 1) == 'E')) {
                    j++;
                } else {
                    break;
                }
            }
            i = j;
        }

        // ---------- ngăn xếp ----------

        private Frame top() {
            return st.isEmpty() ? null : st.get(st.size() - 1);
        }

        private Frame push(int type, String kw, char bracket, int tokLine) {
            Frame f = new Frame(type, kw, bracket, tokLine, lineIndent);
            st.add(f);
            return f;
        }

        private boolean hasFrame(int type1, int type2) {
            for (int k = st.size() - 1; k >= 0; k--) {
                int t = st.get(k).type;
                if (t == type1 || t == type2) return true;
            }
            return false;
        }

        /** Bỏ các biểu thức if đã xong (thân then hoặc else): chúng không có end nên kết thúc khi gặp thứ không nối tiếp được. */
        private void popFinished() {
            while (!st.isEmpty()) {
                Frame t = top();
                if (t.type == F_IFEXPR && t.state != S_COND) st.remove(st.size() - 1);
                else break;
            }
        }

        private static boolean isCond(Frame t) {
            return t != null && (t.type == F_IF || t.type == F_IFEXPR) && t.state == S_COND;
        }

        private static boolean isHeader(Frame t) {
            return t != null && t.type == F_LOOP && t.state == S_COND;
        }

        /** Từ khóa không bao giờ nằm trực tiếp giữa một biểu thức. */
        private static boolean stmtWord(String w) {
            switch (w) {
                case "local": case "return": case "break": case "for": case "while": case "repeat": case "until":
                case "end": case "else": case "elseif": case "then": case "do":
                    return true;
                default:
                    return false;
            }
        }

        /** Từ có thể đi liền sau một giá trị trong cùng một lệnh. */
        private static boolean followsValue(String w) {
            switch (w) {
                case "and": case "or": case "then": case "else": case "elseif": case "do": case "end": case "until":
                case "in":
                    return true;
                default:
                    return false;
            }
        }

        private static boolean isReserved(String w) {
            switch (w) {
                case "and": case "break": case "do": case "else": case "elseif": case "end": case "false": case "for":
                case "function": case "if": case "in": case "local": case "nil": case "not": case "or": case "repeat":
                case "return": case "then": case "true": case "until": case "while":
                    return true;
                default:
                    return false;
            }
        }

        /** Lỗi đúng cho một khối không thể để mở ở chỗ này. */
        private Issue blame(Frame f) {
            switch (f.type) {
                case F_BRACKET:
                    return new Issue(UNCLOSED_BRACKET, f.line, String.valueOf(f.bracket), null, 0);
                case F_REPEAT:
                    return new Issue(MISSING_KW, f.line, "until", "repeat", 0);
                case F_IF:
                case F_IFEXPR:
                    if (f.state == S_COND) return new Issue(MISSING_KW, f.condLine, "then", f.condKw, 0);
                    return new Issue(MISSING_END, f.line, "if", null, 0);
                case F_LOOP:
                    if (f.state == S_COND) return new Issue(MISSING_KW, f.line, "do", f.kw, 0);
                    return new Issue(MISSING_END, f.line, f.kw, null, 0);
                default:
                    return new Issue(MISSING_END, f.line, f.kw, null, 0);
            }
        }

        private Issue unexpected(String tok, int tokLine) {
            return new Issue(UNEXPECTED, tokLine, tok, null, 0);
        }

        /** "if" đứng ở vị trí biểu thức (sau =, (, {, ,, toán tử, return, and, or...) thì là biểu thức if, không cần end. */
        private boolean ifIsExpression() {
            if (prevValueEnd) return false;
            if (prevWord != null) {
                switch (prevWord) {
                    case "return": case "and": case "or": case "not": case "if": case "elseif": case "until":
                    case "while": case "in":
                        return true;
                    case "then": case "else": {
                        Frame t = top();
                        return t != null && t.type == F_IFEXPR;
                    }
                    default:
                        return false;
                }
            }
            // ">" có thể là phần cuối của kiểu có tham số (Array<number>), "?" của kiểu tùy chọn: sau chúng là lệnh mới.
            return prevOp != 0 && prevOp != ';' && prevOp != '>';
        }

        /**
         * Ghi nhớ khi một "end" đứng đầu dòng thụt ít hơn dòng mở khối đang bị đóng, trong khi khối ngay dưới lại thụt
         * đúng bằng "end" đó: nhiều khả năng khối đang đóng đã thiếu end của riêng nó.
         */
        private void noteIndent(Frame closing, int endIndent, boolean first) {
            if (suspect != null || !first || closing.indent <= endIndent) return;
            for (int k = st.size() - 2; k >= 0; k--) {
                Frame f = st.get(k);
                if (f.type == F_BRACKET || f.type == F_IFEXPR) continue;
                if (f.indent == endIndent) suspect = closing;
                return;
            }
        }

        // ---------- từ ----------

        private Issue word(String w, int tokLine, boolean first) {
            if (memberNext) { // tên sau '.' hoặc ':' là tên trường / phương thức / kiểu, không phải từ khóa
                setPrev(true, null, (char) 0);
                return null;
            }
            boolean boundary = prevValueEnd && !followsValue(w);

            // 1. Biểu thức if đã xong thì kết thúc "lười" tại đây.
            for (;;) {
                Frame t = top();
                if (t == null || t.type != F_IFEXPR || t.state == S_COND) break;
                boolean continues = t.state == S_BODY && (w.equals("else") || w.equals("elseif"));
                if (!(boundary || (stmtWord(w) && !continues))) break;
                st.remove(st.size() - 1);
            }

            // 2. Từ không thể nối tiếp phần đầu của khối đang mở thì chỉ thẳng khối đó.
            Frame t = top();
            if (t != null) {
                if (t.type == F_BRACKET && stmtWord(w)) return blame(t);
                if (isCond(t) && ((stmtWord(w) && !w.equals("then")) || boundary)) return blame(t);
                if (isHeader(t) && ((stmtWord(w) && !w.equals("do")) || boundary)) return blame(t);
            }

            // 3. Sau return chỉ được phép đóng khối: mọi lệnh khác nằm sau nó là lỗi cú pháp của Lua / Luau.
            boolean returned = t == null ? rootReturned : t.afterReturn;
            if (returned && (boundary || stmtWord(w))
                    && !(w.equals("end") || w.equals("else") || w.equals("elseif") || w.equals("until"))) {
                return new Issue(RETURN_LAST, t == null ? rootReturnLine : t.returnLine, null, null, tokLine);
            }

            boolean valueEnd = false;
            switch (w) {
                case "function":
                    push(F_FUNC, "function", '\0', tokLine);
                    break;
                case "if":
                    push(ifIsExpression() ? F_IFEXPR : F_IF, "if", '\0', tokLine);
                    break;
                case "then":
                    if (isCond(t)) t.state = S_BODY;
                    break; // "then" lạc chỗ thì bỏ qua để không báo nhầm
                case "elseif":
                case "else":
                    if (t == null) return unexpected(w, tokLine);
                    if (t.type != F_IF && t.type != F_IFEXPR) {
                        return hasFrame(F_IF, F_IFEXPR) ? blame(t) : unexpected(w, tokLine);
                    }
                    if (t.state != S_BODY) return unexpected(w, tokLine);
                    t.afterReturn = false; // nhánh mới là một khối mới
                    if (w.equals("else")) {
                        t.state = S_ELSE;
                    } else {
                        t.state = S_COND;
                        t.condLine = tokLine;
                        t.condKw = "elseif";
                    }
                    break;
                case "end":
                    if (t == null) return unexpected(w, tokLine);
                    if (t.type == F_REPEAT || t.type == F_BRACKET || isCond(t) || isHeader(t)) return blame(t);
                    noteIndent(t, lineIndent, first);
                    st.remove(st.size() - 1);
                    valueEnd = true;
                    break;
                case "for":
                case "while":
                    push(F_LOOP, w, '\0', tokLine);
                    break;
                case "do":
                    if (isHeader(t)) t.state = S_BODY;
                    else push(F_DO, "do", '\0', tokLine);
                    break;
                case "repeat":
                    push(F_REPEAT, "repeat", '\0', tokLine);
                    break;
                case "until":
                    if (t == null) return unexpected(w, tokLine);
                    if (t.type != F_REPEAT) {
                        return hasFrame(F_REPEAT, F_REPEAT) ? blame(t) : unexpected(w, tokLine);
                    }
                    st.remove(st.size() - 1);
                    break;
                case "return":
                    if (t == null) {
                        rootReturned = true;
                        rootReturnLine = tokLine;
                    } else if (t.type != F_BRACKET) {
                        t.afterReturn = true;
                        t.returnLine = tokLine;
                    }
                    break;
                case "local": case "and": case "or": case "not": case "in":
                    break;
                case "nil": case "true": case "false": case "break":
                    valueEnd = true;
                    break;
                default:
                    valueEnd = true; // tên biến, hàm, kiểu...
                    break;
            }
            setPrev(valueEnd, isReserved(w) ? w : null, (char) 0);
            return null;
        }

        // ---------- ký hiệu ----------

        private Issue symbol(char c, int tokLine) {
            switch (c) {
                case '(': case '{': case '[':
                    push(F_BRACKET, null, c, tokLine);
                    setPrev(false, null, c);
                    return null;
                case ')': case '}': case ']': {
                    popFinished();
                    Frame t = top();
                    if (t == null) return unexpected(String.valueOf(c), tokLine);
                    if (t.type != F_BRACKET) return blame(t);
                    char open = t.bracket;
                    char want = open == '(' ? ')' : open == '{' ? '}' : ']';
                    if (c != want) {
                        return new Issue(BRACKET_MISMATCH, tokLine, String.valueOf(c), String.valueOf(open), t.line);
                    }
                    st.remove(st.size() - 1);
                    setPrev(true, null, c);
                    return null;
                }
                case ',': case ';':
                    popFinished();
                    setPrev(false, null, c);
                    return null;
                case '.': {
                    int dots = 1;
                    while (i < n && s.charAt(i) == '.') {
                        i++;
                        dots++;
                    }
                    if (dots >= 3) { // "..." là một giá trị (đối số biến thiên)
                        setPrev(true, null, '.');
                    } else {
                        setPrev(false, null, '.');
                        memberNext = dots == 1;
                    }
                    return null;
                }
                case ':':
                    if (i < n && s.charAt(i) == ':') { // "::" ép kiểu
                        i++;
                        setPrev(false, null, ':');
                    } else {
                        setPrev(false, null, ':');
                        memberNext = true;
                    }
                    return null;
                case '?': // kiểu tùy chọn (string?): kết thúc một kiểu
                    setPrev(true, null, '?');
                    return null;
                default:
                    setPrev(false, null, c);
                    return null;
            }
        }
    }

    // =====================================================================
    // Báo cáo của trình biên dịch online (mọi ngôn ngữ)
    // =====================================================================

    private static final Pattern SECTION = Pattern.compile("^--- ([a-z]+) ---$", Pattern.MULTILINE);
    private static final Pattern JAVAC_AT = Pattern.compile("\\.java:(\\d+):");
    private static final Pattern GCC_AT = Pattern.compile("\\.[A-Za-z0-9]{1,6}:(\\d+):\\d+");
    private static final Pattern PAREN_AT = Pattern.compile(
            "\\.[A-Za-z0-9]{1,6}\\((\\d+),\\s*\\d+\\)\\s*:?\\s*(?:error|fatal|warning)", Pattern.CASE_INSENSITIVE);
    private static final Pattern JAVA_FRAME = Pattern.compile("\\bat\\s+([\\w$.<>/]+)\\([\\w$]+\\.java:(\\d+)\\)");
    private static final Pattern PY_FRAME = Pattern.compile("File \"([^\"]*)\", line (\\d+)");
    private static final Pattern FILE_AT = Pattern.compile("\\.[A-Za-z0-9]{1,6}:(\\d+)\\b");
    private static final Pattern WORD_LINE = Pattern.compile("\\bline\\s+(\\d+)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern COLON_AT = Pattern.compile(":(\\d+):");
    private static final Pattern PREFIX = Pattern.compile(
            "^(?:[\\w./\\\\-]+)\\.[A-Za-z0-9]{1,6}[:(]\\d+(?:[:,]\\s*\\d+)?\\)?:?\\s*");

    /**
     * Lấy số dòng lỗi từ báo cáo do OnlineCompiler dựng (dòng đầu là [Trạng thái], rồi các mục "--- compile ---",
     * "--- stderr ---"...). Chỉ đọc mục compile, stderr và message để dòng in ra của chính chương trình không gây nhầm.
     * Trả về null nếu chạy thành công hoặc không tìm được dòng hợp lệ trong [1, totalLines].
     */
    static Issue fromReport(String report, int totalLines) {
        if (report == null || report.isEmpty()) return null;
        if (report.startsWith("[")) {
            int close = report.indexOf(']');
            if (close > 0 && report.substring(1, close).toLowerCase(Locale.ROOT).contains("accepted")) return null;
        }

        ArrayList<String> names = new ArrayList<>();
        ArrayList<int[]> spans = new ArrayList<>();
        Matcher m = SECTION.matcher(report);
        while (m.find()) {
            if (!spans.isEmpty()) spans.get(spans.size() - 1)[1] = m.start();
            names.add(m.group(1));
            spans.add(new int[]{m.end(), report.length()});
        }
        StringBuilder sb = new StringBuilder();
        for (String want : new String[]{"compile", "stderr", "message"}) {
            for (int k = 0; k < names.size(); k++) {
                if (names.get(k).equals(want)) sb.append(report, spans.get(k)[0], spans.get(k)[1]).append('\n');
            }
        }
        String text = sb.toString().trim();
        if (text.isEmpty()) return null;

        int lineNo = -1;
        String msg = null;

        int[] hit = null;
        for (Pattern p : new Pattern[]{JAVAC_AT, GCC_AT, PAREN_AT}) { // chẩn đoán của trình biên dịch
            hit = pickDiag(text, p);
            if (hit != null) break;
        }
        if (hit != null) {
            lineNo = hit[0];
            msg = hitMessage(text, hit[1]);
        }
        if (lineNo < 0) { // ngoại lệ Java: khung đầu tiên nằm trong mã của người dùng
            Matcher x = JAVA_FRAME.matcher(text);
            while (x.find()) {
                String method = x.group(1);
                if (method.startsWith("java.") || method.startsWith("javax.") || method.startsWith("jdk.")
                        || method.startsWith("sun.") || method.startsWith("kotlin.")) {
                    continue;
                }
                lineNo = parse(x.group(2));
                break;
            }
            if (lineNo > 0) msg = firstMatchingLine(text, "exception");
        }
        if (lineNo < 0) { // Python: khung cuối cùng thuộc tệp người dùng (đường dẫn tương đối) là nơi lỗi xảy ra
            Matcher x = PY_FRAME.matcher(text);
            int user = -1;
            int any = -1;
            while (x.find()) {
                int v = parse(x.group(2));
                any = v;
                if (!x.group(1).startsWith("/") && !x.group(1).startsWith("<")) user = v;
            }
            lineNo = user > 0 ? user : any;
            if (lineNo > 0) msg = lastLine(text);
        }
        if (lineNo < 0) {
            for (Pattern p : new Pattern[]{FILE_AT, WORD_LINE, COLON_AT}) {
                hit = pickDiag(text, p);
                if (hit != null) {
                    lineNo = hit[0];
                    msg = hitMessage(text, hit[1]);
                    break;
                }
            }
        }
        if (lineNo < 1 || (totalLines > 0 && lineNo > totalLines)) return null;
        if (msg == null || msg.isEmpty()) msg = firstLine(text);
        if (msg.length() > 240) msg = msg.substring(0, 240) + "…";
        return new Issue(RAW, lineNo, msg, null, 0);
    }

    /** Khớp đầu tiên của p có chữ "error" trên cùng dòng; nếu không có thì khớp đầu tiên. Trả về {số dòng, vị trí}. */
    private static int[] pickDiag(String text, Pattern p) {
        Matcher m = p.matcher(text);
        int[] firstAny = null;
        while (m.find()) {
            int ln = parse(m.group(1));
            if (ln < 1) continue;
            int[] cur = {ln, m.start(1)};
            if (firstAny == null) firstAny = cur;
            String l = lineText(text, m.start(1)).toLowerCase(Locale.ROOT);
            if (l.contains("error") || l.contains("fatal")) return cur;
        }
        return firstAny;
    }

    /**
     * Thông báo cho một khớp: dòng chứa nó (bỏ phần "tệp:dòng:cột:" đầu dòng). Nếu dòng đó chẳng có chữ error thì lấy
     * dòng error ngay phía trên (rustc, gcc kiểu cũ) hoặc phía dưới (Node: "SyntaxError: ..." nằm sau đoạn mã trích).
     */
    private static String hitMessage(String text, int pos) {
        String l = lineText(text, pos);
        if (!l.toLowerCase(Locale.ROOT).contains("error")) {
            int a = text.lastIndexOf('\n', pos - 1);
            for (int k = 0; k < 3 && a > 0; k++) {
                int b = text.lastIndexOf('\n', a - 1);
                String up = text.substring(b + 1, a).trim();
                if (up.toLowerCase(Locale.ROOT).contains("error")) return up;
                a = b;
            }
            int e = text.indexOf('\n', pos);
            for (int k = 0; k < 8 && e >= 0 && e + 1 < text.length(); k++) {
                int f = text.indexOf('\n', e + 1);
                String down = text.substring(e + 1, f < 0 ? text.length() : f).trim();
                if (down.toLowerCase(Locale.ROOT).contains("error")) return down;
                e = f;
            }
        }
        Matcher x = PREFIX.matcher(l);
        if (x.find() && x.end() < l.length()) return l.substring(x.end());
        return l;
    }

    private static int parse(String v) {
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String lineText(String text, int pos) {
        int a = text.lastIndexOf('\n', pos - 1) + 1;
        int b = text.indexOf('\n', pos);
        if (b < 0) b = text.length();
        return text.substring(a, b).trim();
    }

    private static String firstLine(String text) {
        for (String l : text.split("\n")) {
            if (!l.trim().isEmpty()) return l.trim();
        }
        return "";
    }

    private static String lastLine(String text) {
        String[] ls = text.split("\n");
        for (int k = ls.length - 1; k >= 0; k--) {
            if (!ls[k].trim().isEmpty()) return ls[k].trim();
        }
        return "";
    }

    private static String firstMatchingLine(String text, String word) {
        for (String l : text.split("\n")) {
            if (l.toLowerCase(Locale.ROOT).contains(word)) return l.trim();
        }
        return firstLine(text);
    }
}
