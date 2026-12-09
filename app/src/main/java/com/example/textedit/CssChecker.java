package com.example.textedit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bộ kiểm CSS "cẩn thận" cho bảng Console của trang web ảo. Trình duyệt không bao giờ báo lỗi CSS: gặp dòng sai nó lặng lẽ
 * bỏ qua (thiếu dấu ; thì mất cả hai khai báo, thừa dấu } thì mất cả khối kế tiếp...). Lớp này chỉ báo những lỗi mà
 * trình duyệt chắc chắn sẽ bỏ qua đoạn mã đó, và im lặng khi không chắc — nên không báo nhầm trên CSS đúng.
 *
 * Lớp thuần Java (không dùng android.*) nên kiểm thử được trên JVM.
 */
final class CssChecker {

    static final int UNCLOSED_COMMENT = 1;
    static final int UNCLOSED_STRING = 2;
    static final int EXTRA_CLOSE = 3;
    static final int UNCLOSED_BLOCK = 4;
    static final int UNCLOSED_PAREN = 5;
    static final int MISSING_SEMI = 6;
    static final int MISSING_COLON = 7;
    static final int SLASH_COMMENT = 8;
    static final int UNKNOWN_PROP = 9;
    static final int NESTED_COMMENT = 10;

    static final int MAX_ISSUES = 40;

    private CssChecker() { }

    static final class Issue {
        final int kind;
        final int line;     // dòng (bắt đầu từ 1) trong văn bản được kiểm
        final String a;     // tên thuộc tính / ký tự mở
        final String b;     // gợi ý đúng / ký tự đóng

        Issue(int kind, int line, String a, String b) {
            this.kind = kind;
            this.line = line;
            this.a = a;
            this.b = b;
        }

        /** Gõ sai tên thuộc tính chỉ là cảnh báo: có thể là thuộc tính mới mà danh sách chưa biết. */
        boolean warning() {
            return kind == UNKNOWN_PROP;
        }

        String english() {
            switch (kind) {
                case UNCLOSED_COMMENT:
                    return "The comment opened on line " + line + " is never closed with */";
                case UNCLOSED_STRING:
                    return "The string on line " + line + " has no closing quote";
                case EXTRA_CLOSE:
                    return "Extra } on line " + line;
                case UNCLOSED_BLOCK:
                    return "The block opened on line " + line + " is missing its }";
                case UNCLOSED_PAREN:
                    return "Missing " + b + " for the " + a + " on line " + line;
                case MISSING_SEMI:
                    return "Missing ; after \"" + a + "\" on line " + line + ": the browser drops both declarations";
                case MISSING_COLON:
                    return "Missing : after \"" + a + "\" on line " + line;
                case SLASH_COMMENT:
                    return "// is not a CSS comment (line " + line + "); use /* ... */";
                case NESTED_COMMENT:
                    return "The comment opened on line " + line + " swallows another /* : a */ is probably missing";
                default:
                    return "\"" + a + "\" is not a CSS property (line " + line + "); did you mean \"" + b + "\"?";
            }
        }

        @Override
        public String toString() {
            return kind + "@" + line + (a == null ? "" : ":" + a) + (b == null ? "" : "/" + b);
        }
    }

    // ---------------------------------------------------------------------------------------------------------------

    private static final String[] CONTAINERS = {
            "@media", "@supports", "@layer", "@container", "@scope", "@document", "@-moz-document", "@starting-style",
            "@keyframes", "@-webkit-keyframes", "@-moz-keyframes", "@-o-keyframes", "@-ms-keyframes", "@nest"
    };

    /** Khối "@font-face", "@property", "@page"...: bên trong là bộ mô tả chứ không phải thuộc tính thường. */
    private static boolean isDescriptorBlock(String prelude) {
        String t = asciiLower(prelude.trim());
        if (!t.startsWith("@")) return false;
        for (String c : CONTAINERS) {
            if (t.startsWith(c) && (t.length() == c.length() || !isIdent(t.charAt(c.length())))) return false;
        }
        return true;
    }

    private static final class Buf {
        char[] c = new char[128];
        int[] ln = new int[128];
        int len;

        void add(char ch, int line) {
            if (len == c.length) {
                c = Arrays.copyOf(c, len * 2);
                ln = Arrays.copyOf(ln, len * 2);
            }
            c[len] = ch;
            ln[len++] = line;
        }

        void clear() {
            len = 0;
        }

        String text() {
            return new String(c, 0, len);
        }
    }

    private static boolean isWs(char c) {
        return c == ' ' || c == '\n' || c == '\t' || c == '\r' || c == '\f';
    }

    private static boolean isLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean isIdent(char c) {
        return isLetter(c) || (c >= '0' && c <= '9') || c == '-' || c == '_';
    }

    private static String disp(String s) {
        return s.replace('\u0003', '\\');
    }

    /** Ký tự có thể nằm trong một "từ" của giá trị (tên, số, màu #fff, 50%...). */
    private static boolean isNameChar(char c) {
        return isIdent(c) || c == '#' || c == '.' || c == '%' || c == '\u0003';   // \u0003: ký tự thoát \x
    }

    private static String asciiLower(String s) {
        char[] a = s.toCharArray();
        for (int i = 0; i < a.length; i++) {
            if (a[i] >= 'A' && a[i] <= 'Z') a[i] = (char) (a[i] + 32);
        }
        return new String(a);
    }

    // ---------------------------------------------------------------------------------------------------------------

    /** Kiểm tra một tệp CSS. Trả về danh sách lỗi theo thứ tự dòng (rỗng nếu không thấy gì). */
    static List<Issue> check(String s) {
        return check(s, 0);
    }

    /** lineOffset: số dòng đứng trước đoạn CSS này trong tệp gốc (cho khối &lt;style&gt; trong HTML). */
    static List<Issue> check(String s, int lineOffset) {
        final ArrayList<Issue> out = new ArrayList<Issue>();
        final int n = s.length();
        int line = 1 + lineOffset;
        int i = 0;

        int[] bLine = new int[16];
        boolean[] bDesc = new boolean[16];
        int depth = 0;

        char[] pClose = new char[16];
        char[] pOpen = new char[16];
        int[] pLine = new int[16];
        int pd = 0;

        final Buf st = new Buf();

        while (i < n) {
            char c = s.charAt(i);
            char nx = i + 1 < n ? s.charAt(i + 1) : '\0';

            if (c == '/' && nx == '*') {
                int start = line;
                int e = s.indexOf("*/", i + 2);
                int stop = e < 0 ? n : e;
                for (int k = i + 2; k < stop; k++) if (s.charAt(k) == '\n') line++;
                if (e < 0) {
                    out.add(new Issue(UNCLOSED_COMMENT, start, null, null));
                    i = n;
                    break;
                }
                if (nestedOpener(s, i + 2, e)) out.add(new Issue(NESTED_COMMENT, start, null, null));
                i = e + 2;
                if (pd == 0) st.add(' ', line);
                continue;
            }

            if (c == '/' && nx == '/' && pd == 0) {
                out.add(new Issue(SLASH_COMMENT, line, null, null));
                while (i < n && s.charAt(i) != '\n') i++;
                continue;
            }

            if (c == '"' || c == '\'') {
                int sl = line;
                int j = i + 1;
                boolean closed = false;
                while (j < n) {
                    char ch = s.charAt(j);
                    if (ch == '\\') {
                        if (j + 1 < n && s.charAt(j + 1) == '\n') line++;
                        j += 2;
                        continue;
                    }
                    if (ch == c) {
                        j++;
                        closed = true;
                        break;
                    }
                    if (ch == '\n') break; // xuống dòng giữa chuỗi: chuỗi hỏng
                    j++;
                }
                if (j > n) j = n;
                if (!closed) out.add(new Issue(UNCLOSED_STRING, sl, null, null));
                if (pd == 0) st.add(closed ? '\u0001' : '\u0004', sl);
                i = j;
                continue;
            }

            if (c == '\\') {
                if (nx == '\n' || nx == '\0') {
                    if (pd == 0) st.add(c, line);
                    i++;
                } else {
                    if (pd == 0) st.add('\u0003', line);
                    i += 2;
                }
                continue;
            }

            if (c == '(' || c == '[') {
                if (c == '(' && endsWithUrl(s, i)) {
                    // url( không nháy ) là một token trọn vẹn: dấu ; { } bên trong không có ý nghĩa cấu trúc.
                    int w = i + 1;
                    while (w < n && isWs(s.charAt(w))) w++;
                    char q = w < n ? s.charAt(w) : '\0';
                    if (q != '"' && q != '\'') {
                        int pl = line;
                        int j = i + 1;
                        boolean started = false;
                        boolean ended = false;
                        boolean bad = false;
                        while (j < n) {
                            char ch = s.charAt(j);
                            if (ch == '\\') {
                                if (j + 1 < n && s.charAt(j + 1) == '\n') line++;
                                j += 2;
                                started = true;
                                continue;
                            }
                            if (ch == ')') {
                                j++;
                                ended = true;
                                break;
                            }
                            if (isWs(ch)) {
                                int k = j;
                                int nl = 0;
                                while (k < n && isWs(s.charAt(k))) {
                                    if (s.charAt(k) == '\n') nl++;
                                    k++;
                                }
                                if (!started || (k < n && s.charAt(k) == ')')) {
                                    line += nl;
                                    j = k;
                                    continue;
                                }
                                // khoảng trắng giữa đường dẫn: url không nháy bị hỏng (thường do thiếu dấu ) đóng)
                                out.add(new Issue(UNCLOSED_PAREN, pl, "(", ")"));
                                bad = true;
                                ended = true;
                                break;
                            }
                            if (ch == '"' || ch == '\'' || ch == '(') {
                                out.add(new Issue(UNCLOSED_PAREN, pl, "(", ")"));
                                bad = true;
                                ended = true;
                                break;
                            }
                            started = true;
                            j++;
                        }
                        if (j > n) j = n;
                        if (!ended) {
                            out.add(new Issue(UNCLOSED_PAREN, pl, "(", ")"));
                            bad = true;
                        }
                        if (pd == 0) st.add(bad ? '\u0004' : '\u0002', pl);
                        i = j;
                        continue;
                    }
                }
                if (pd == pClose.length) {
                    pClose = Arrays.copyOf(pClose, pd * 2);
                    pOpen = Arrays.copyOf(pOpen, pd * 2);
                    pLine = Arrays.copyOf(pLine, pd * 2);
                }
                pOpen[pd] = c;
                pClose[pd] = c == '(' ? ')' : ']';
                pLine[pd] = line;
                if (pd == 0) st.add('\u0002', line);
                pd++;
                i++;
                continue;
            }

            if (c == ')' || c == ']') {
                if (pd > 0 && pClose[pd - 1] == c) pd--;
                i++;
                continue;
            }

            if (c == '{' || c == '}') {
                if (pd > 0) {
                    out.add(new Issue(UNCLOSED_PAREN, pLine[0], String.valueOf(pOpen[0]), String.valueOf(pClose[0])));
                    pd = 0;
                }
                if (c == '{') {
                    if (depth == bLine.length) {
                        bLine = Arrays.copyOf(bLine, depth * 2);
                        bDesc = Arrays.copyOf(bDesc, depth * 2);
                    }
                    String prelude = st.text();
                    if (isStatementAtRule(prelude)) {
                        int f = 0;
                        while (f < st.len && isWs(st.c[f])) f++;
                        out.add(new Issue(MISSING_SEMI, st.ln[f], firstWord(prelude), null));
                    }
                    bLine[depth] = line;
                    bDesc[depth] = isDescriptorBlock(prelude);
                    depth++;
                } else if (depth == 0) {
                    out.add(new Issue(EXTRA_CLOSE, line, null, null));
                } else {
                    checkDecl(st, bDesc[depth - 1], out);
                    depth--;
                }
                st.clear();
                i++;
                continue;
            }

            if (c == ';') {
                if (pd == 0) {
                    if (depth > 0) checkDecl(st, bDesc[depth - 1], out);
                    st.clear();
                }
                i++;
                continue;
            }

            if (pd == 0) st.add(c, line);
            if (c == '\n') line++;
            i++;
        }

        if (pd > 0) out.add(new Issue(UNCLOSED_PAREN, pLine[0], String.valueOf(pOpen[0]), String.valueOf(pClose[0])));
        if (depth > 0) {
            checkDecl(st, bDesc[depth - 1], out);
            for (int k = 0; k < depth; k++) out.add(new Issue(UNCLOSED_BLOCK, bLine[k], null, null));
        }

        Collections.sort(out, new Comparator<Issue>() {
            @Override
            public int compare(Issue x, Issue y) {
                return x.line < y.line ? -1 : (x.line > y.line ? 1 : 0);
            }
        });
        if (out.size() > MAX_ISSUES) return new ArrayList<Issue>(out.subList(0, MAX_ISSUES));
        return out;
    }

    /**
     * Trong thân chú thích s[from, to) có một "/*" mở chú thích khác kèm mã CSS (dấu { } hoặc ;) ở giữa? Đó là dấu hiệu
     * quên đóng chú thích trước: trình duyệt nuốt luôn đoạn mã nằm giữa. Chú thích chỉ có chữ, hoặc "/*" dính liền vào chữ
     * phía trước (đường dẫn mẫu như "assets/*"), thì không tính.
     */
    private static boolean nestedOpener(String s, int from, int to) {
        boolean code = false;
        for (int k = from; k < to; k++) {
            char ch = s.charAt(k);
            if (ch == '{' || ch == '}' || ch == ';') {
                code = true;
                break;
            }
        }
        if (!code) return false;
        int k = from;
        while (true) {
            k = s.indexOf("/*", k);
            if (k < 0 || k >= to) return false;
            char before = s.charAt(k - 1);
            char after = k + 2 < s.length() ? s.charAt(k + 2) : ' ';
            if ((isWs(before) || before == '}' || before == '{' || before == ';') && after != '/') return true;
            k += 2;
        }
    }

    private static boolean isStatementAtRule(String prelude) {
        String t = asciiLower(prelude.trim());
        return startsWord(t, "@import") || startsWord(t, "@charset") || startsWord(t, "@namespace");
    }

    private static boolean startsWord(String t, String w) {
        return t.startsWith(w) && (t.length() == w.length() || !isIdent(t.charAt(w.length())));
    }

    private static String firstWord(String prelude) {
        String t = prelude.trim();
        int e = 0;
        while (e < t.length() && !isWs(t.charAt(e))) e++;
        return t.substring(0, e);
    }

    /** Ký tự đứng ngay trước s[at] ('(') có phải là "url" (không phân biệt hoa thường, không dính vào tên dài hơn)? */
    private static boolean endsWithUrl(String s, int at) {
        if (at < 3) return false;
        char a = s.charAt(at - 3), b = s.charAt(at - 2), c = s.charAt(at - 1);
        if ((a | 32) != 'u' || (b | 32) != 'r' || (c | 32) != 'l') return false;
        return at < 4 || !isIdent(s.charAt(at - 4));
    }

    /** Phân tích một khai báo "tên: giá trị" (đã gom chuỗi/ngoặc thành ký tự giữ chỗ). */
    private static void checkDecl(Buf st, boolean desc, List<Issue> out) {
        final char[] c = st.c;
        final int len = st.len;
        int a = 0;
        while (a < len && isWs(c[a])) a++;
        if (a >= len) return;
        int e = len;
        while (e > a && isWs(c[e - 1])) e--;
        if (c[a] == '@') return;
        for (int k = a; k < e; k++) {
            if (c[k] == '\u0004') return;   // đã có token hỏng (chuỗi/url): lỗi gốc đã được báo, không báo thêm dây chuyền
        }

        boolean hack = false;
        int p = a;
        if (c[p] == '*') {  // mẹo cho IE cũ: *zoom: 1
            hack = true;
            p++;
        }
        if (p >= e || !(isLetter(c[p]) || c[p] == '-' || c[p] == '_')) return; // không bắt đầu bằng tên: không phải khai báo
        int q = p;
        while (q < e && (isIdent(c[q]) || c[q] == '\u0003')) q++;   // tên thuộc tính tùy biến có thể chứa ký tự thoát
        String name = asciiLower(new String(c, p, q - p));
        final boolean custom = name.startsWith("--");
        int r = q;
        while (r < e && isWs(c[r])) r++;

        if (r >= e || c[r] != ':') {
            if (custom) return;
            boolean anyColon = false;
            for (int k = a; k < e; k++) {
                if (c[k] == ':') {
                    anyColon = true;
                    break;
                }
            }
            if (!anyColon) out.add(new Issue(MISSING_COLON, st.ln[p], disp(new String(c, p, q - p)), null));
            return;
        }

        // Thiếu dấu ; giữa hai khai báo: trong phần giá trị lại có thêm một dấu ':' ở ngoài ngoặc/chuỗi — khai báo kế tiếp
        // nằm ở dòng dưới ("color: red" xuống dòng "background: blue") hoặc dính liền (CSS nén: "red" + "background:blue").
        // Với thuộc tính tùy biến (--x) chỉ tin vào dấu hiệu rõ nhất: một tên "--y:" nằm trong giá trị.
        for (int x = r + 1; x < e; x++) {
            if (c[x] != ':') continue;
            if (x + 1 < e && c[x + 1] == ':') {
                x++;
                continue;
            }
            int y = x - 1;
            while (y > r && isWs(c[y])) y--;
            if (y <= r || !isNameChar(c[y])) continue;
            int k = y;
            while (k > r + 1 && isNameChar(c[k - 1])) k--;
            String run = asciiLower(new String(c, k, y - k + 1));
            if (run.endsWith("progid")) continue;
            if (custom && !run.contains("--")) continue;
            int pp = k - 1;
            int ln;
            if (pp > r && isWs(c[pp])) {
                while (pp > r && isWs(c[pp])) pp--;
                ln = st.ln[pp];   // dòng cuối của giá trị trước: chỗ cần thêm dấu ;
            } else {
                ln = st.ln[x];
            }
            out.add(new Issue(MISSING_SEMI, ln, disp(new String(c, p, q - p)), null));
            break;
        }
        if (custom) return;

        // Gõ sai tên thuộc tính.
        if (!desc && !hack && name.length() >= 4 && name.charAt(0) != '-' && name.charAt(0) != '_'
                && !CssProps.known(name)) {
            String sug = CssProps.nearest(name, name.length() <= 5 ? 1 : 2);
            if (sug != null) out.add(new Issue(UNKNOWN_PROP, st.ln[p], name, sug));
        }
    }

    /** Khoảng cách sửa đổi (thêm/xóa/đổi một ký tự, hoặc hoán vị hai ký tự kề nhau); trả về max + 1 nếu vượt max. */
    static int editDistance(String a, String b, int max) {
        int la = a.length(), lb = b.length();
        if (Math.abs(la - lb) > max) return max + 1;
        int[] prev2 = new int[lb + 1];
        int[] prev = new int[lb + 1];
        int[] cur = new int[lb + 1];
        for (int j = 0; j <= lb; j++) prev[j] = j;
        for (int i = 1; i <= la; i++) {
            cur[0] = i;
            int rowMin = cur[0];
            for (int j = 1; j <= lb; j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                int v = Math.min(Math.min(prev[j] + 1, cur[j - 1] + 1), prev[j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    v = Math.min(v, prev2[j - 2] + 1);
                }
                cur[j] = v;
                if (v < rowMin) rowMin = v;
            }
            if (rowMin > max) return max + 1;
            int[] t = prev2;
            prev2 = prev;
            prev = cur;
            cur = t;
        }
        return Math.min(prev[lb], max + 1);
    }

    // ---------------------------------------------------------------------------------------------------------------

    private static final Pattern TYPE_ATTR = Pattern.compile("\\btype\\s*=\\s*[\"']?\\s*([^\"'\\s>]*)");

    /** Kiểm tra các khối &lt;style&gt; trong một trang HTML; số dòng là số dòng trong chính trang HTML. */
    static List<Issue> checkHtml(String html) {
        final ArrayList<Issue> all = new ArrayList<Issue>();
        final String low = asciiLower(html);
        final int n = low.length();
        int i = 0;
        int counted = 0;   // đã đếm xuống dòng tới vị trí này
        int newlines = 0;
        while (i < n) {
            int lt = low.indexOf('<', i);
            if (lt < 0) break;
            if (low.startsWith("<!--", lt)) {
                int e = low.indexOf("-->", lt + 4);
                if (e < 0) break;
                i = e + 3;
                continue;
            }
            if (startsTag(low, lt, "script")) {
                int e = low.indexOf("</script", lt + 7);
                if (e < 0) break;
                i = e + 8;
                continue;
            }
            if (startsTag(low, lt, "style")) {
                int gt = low.indexOf('>', lt + 6);
                if (gt < 0) break;
                int end = low.indexOf("</style", gt + 1);
                if (end < 0) end = n;
                boolean css = true;
                Matcher m = TYPE_ATTR.matcher(low.substring(lt, gt));
                if (m.find()) {
                    String t = m.group(1);
                    css = t.isEmpty() || t.equals("text/css");
                }
                if (css) {
                    for (int k = counted; k < gt + 1; k++) if (html.charAt(k) == '\n') newlines++;
                    counted = gt + 1;
                    all.addAll(check(html.substring(gt + 1, end), newlines));
                }
                i = Math.min(n, end + 7);
                continue;
            }
            i = lt + 1;
        }
        if (all.size() > MAX_ISSUES) return new ArrayList<Issue>(all.subList(0, MAX_ISSUES));
        return all;
    }

    private static boolean startsTag(String low, int lt, String name) {
        if (!low.startsWith(name, lt + 1)) return false;
        int e = lt + 1 + name.length();
        if (e >= low.length()) return false;
        char c = low.charAt(e);
        return c == '>' || c == '/' || isWs(c);
    }
}
