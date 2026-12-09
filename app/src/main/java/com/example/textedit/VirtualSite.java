package com.example.textedit;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Máy chủ web ảo" http://localhost:8080 của hộp thoại Virtual Web Sandbox. Không mở cổng mạng nào: WebView hỏi trang ở địa
 * chỉ này thì {@link #serve} trả lời ngay trong bộ nhớ — nội dung đang soạn (kể cả chưa lưu) cho tài liệu đang chạy và các
 * thẻ khác cùng thư mục, còn lại đọc từ thư mục chứa tệp (css, js, ảnh... đi kèm). Nhờ vậy không cần quyền mạng, không bị
 * ứng dụng khác dò ra qua cổng 8080 và không lo trùng cổng.
 *
 * Lớp thuần Java (không dùng android.*) nên kiểm thử được trên JVM.
 */
final class VirtualSite {

    static final String ORIGIN = "http://localhost:8080";
    private static final String ORIGIN_IP = "http://127.0.0.1:8080";

    /** Giá trị relOf() trả về cho đường dẫn không hợp lệ (".." thoát khỏi thư mục gốc, ký tự cấm...). */
    static final String BAD = "?";

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int MAX_SCAN = 1 << 20;    // chỉ đọc để dò tối đa 1 MB mỗi tệp
    private static final int MAX_HOSTS = 60;

    /** Bề rộng (px CSS) của ba khung: điện thoại, máy tính bảng, máy tính. */
    static final int[] WIDTHS = {390, 768, 1280};

    // ---------------------------------------------------------------------------------------------------------------

    final File root;                    // thư mục gốc được phục vụ; null nếu tài liệu chưa lưu ở đâu
    final String selfRel;               // tài liệu đang chạy (đường dẫn tương đối trong root)
    final String entryRel;              // trang mở đầu: chính tài liệu HTML, hoặc trang chứa/mẫu cho CSS
    final boolean cssMode;
    final Map<String, String> overrides = new HashMap<String, String>();   // đường dẫn tương đối -> nội dung đang soạn
    private String demoRel;
    private String demoHtml;
    private File rootCanon;

    /** Kết quả kiểm tĩnh: lỗi CSS trong tệp nào (đường dẫn tương đối). */
    static final class Found {
        final String file;
        final CssChecker.Issue issue;

        Found(String file, CssChecker.Issue issue) {
            this.file = file;
            this.issue = issue;
        }
    }

    final ArrayList<Found> cssFound = new ArrayList<Found>();
    boolean noViewport;                 // trang HTML thiếu thẻ meta viewport
    int viewportLine = 1;               // dòng nên thêm thẻ đó (dòng chứa <head>)

    private VirtualSite(File root, String selfRel, String entryRel, boolean cssMode) {
        this.root = root;
        this.selfRel = selfRel;
        this.entryRel = entryRel;
        this.cssMode = cssMode;
        if (root != null) {
            try {
                rootCanon = root.getCanonicalFile();
            } catch (IOException e) {
                rootCanon = root.getAbsoluteFile();
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Dựng máy chủ cho một tài liệu
    // ---------------------------------------------------------------------------------------------------------------

    /**
     * Chạy một trang HTML. file: tệp trên máy (null nếu chưa lưu / không phải tệp cục bộ), name: tên hiển thị khi chưa có
     * tệp, text: nội dung đang soạn, open: các thẻ khác đang mở (tệp -> nội dung) để phục vụ bản chưa lưu của chúng.
     * Có đọc đĩa (dò CSS đi kèm) nên gọi ở luồng nền.
     */
    static VirtualSite html(File file, String name, String text, Map<File, String> open) {
        File dir = file == null ? null : file.getParentFile();
        String self = file != null ? file.getName() : cleanName(name, "index.html");
        VirtualSite s = new VirtualSite(dir, self, self, false);
        s.addOpen(open);
        s.overrides.put(self, text);
        s.scanHtml(text);
        return s;
    }

    /**
     * Chạy một tờ CSS: nếu cạnh nó (hoặc ở thư mục cha) có trang HTML nhắc tới nó thì mở trang đó, không thì dùng trang mẫu.
     */
    static VirtualSite css(File file, String name, String text, Map<File, String> open) {
        String cssName = cleanName(name, "style.css");
        Map<String, String> byPath = canonicalMap(open);
        VirtualSite s = null;
        if (file != null) {
            File dir = file.getParentFile();
            File[] cands = {dir, dir == null ? null : dir.getParentFile()};
            for (File cand : cands) {
                if (cand == null) continue;
                String relCss = relativeTo(cand, file);
                if (relCss == null) continue;
                String host = findHost(cand, relCss, byPath);
                if (host != null) {
                    s = new VirtualSite(cand, relCss, host, true);
                    break;
                }
            }
            if (s == null) {
                String demo = new File(dir, "index.html").exists() ? "demo.html" : "index.html";
                s = new VirtualSite(dir, file.getName(), demo, true);
                s.demoRel = demo;
            }
        } else {
            s = new VirtualSite(null, cssName, "index.html", true);
            s.demoRel = "index.html";
        }
        if (s.demoRel != null) s.demoHtml = demoPage(encodePath(s.selfRel));
        s.addOpen(open);
        s.overrides.put(s.selfRel, text);
        if (s.selfRel.toLowerCase(Locale.ROOT).endsWith(".css")) {
            for (CssChecker.Issue is : CssChecker.check(text)) s.cssFound.add(new Found(s.selfRel, is));
        }
        return s;
    }

    private static Map<String, String> canonicalMap(Map<File, String> open) {
        HashMap<String, String> m = new HashMap<String, String>();
        if (open != null) {
            for (Map.Entry<File, String> e : open.entrySet()) {
                try {
                    m.put(e.getKey().getCanonicalPath(), e.getValue());
                } catch (IOException ignored) {
                    // tệp không đọc được đường dẫn chuẩn thì bỏ qua
                }
            }
        }
        return m;
    }

    /** Thêm nội dung các thẻ đang mở nằm trong thư mục gốc. */
    private void addOpen(Map<File, String> open) {
        if (open == null || rootCanon == null) return;
        for (Map.Entry<File, String> e : open.entrySet()) {
            String rel = relativeTo(rootCanon, e.getKey());
            if (rel != null && e.getValue() != null) overrides.put(rel, e.getValue());
        }
    }

    /** Đường dẫn của f tính từ thư mục dir (dấu /), hoặc null nếu f không nằm trong dir. */
    static String relativeTo(File dir, File f) {
        try {
            String d = dir.getCanonicalPath();
            String p = f.getCanonicalPath();
            if (!p.startsWith(d + File.separator)) return null;
            return p.substring(d.length() + 1).replace(File.separatorChar, '/');
        } catch (IOException e) {
            return null;
        }
    }

    /** Tìm trang HTML trong dir có nhắc tới relCss (index.html trước, rồi theo tên). */
    private static String findHost(File dir, String relCss, Map<String, String> openByPath) {
        File[] list = dir.listFiles();
        if (list == null) return null;
        ArrayList<File> pages = new ArrayList<File>();
        for (File f : list) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            if ((n.endsWith(".html") || n.endsWith(".htm")) && f.isFile()) pages.add(f);
        }
        Collections.sort(pages, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                boolean ia = a.getName().equalsIgnoreCase("index.html");
                boolean ib = b.getName().equalsIgnoreCase("index.html");
                if (ia != ib) return ia ? -1 : 1;
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        int n = 0;
        for (File f : pages) {
            if (++n > MAX_HOSTS) break;
            String t = null;
            try {
                t = openByPath.get(f.getCanonicalPath());
            } catch (IOException ignored) {
                // dùng bản trên đĩa
            }
            if (t == null) t = readText(f);
            if (t != null && lineOfReference(t, relCss) > 0) return f.getName();
        }
        return null;
    }

    /** Dò trang HTML: khối &lt;style&gt;, các tệp .css đi kèm, thẻ meta viewport. */
    private void scanHtml(String text) {
        for (CssChecker.Issue is : CssChecker.checkHtml(text)) cssFound.add(new Found(selfRel, is));
        String base = selfRel.indexOf('/') < 0 ? "" : selfRel.substring(0, selfRel.lastIndexOf('/') + 1);
        int seen = 0;
        ArrayList<String> done = new ArrayList<String>();
        for (String href : linkedStyles(text)) {
            if (seen >= 10) break;
            String rel = normalize(base + href);
            if (rel == null || rel.isEmpty() || done.contains(rel)) continue;
            if (!rel.toLowerCase(Locale.ROOT).endsWith(".css")) continue;
            String css = overrides.get(rel);
            if (css == null) {
                File f = resolve(rel);
                if (f != null) css = readText(f);
            }
            if (css == null) continue;
            done.add(rel);
            seen++;
            for (CssChecker.Issue is : CssChecker.check(css)) cssFound.add(new Found(rel, is));
        }
        noViewport = !hasViewportMeta(text);
        viewportLine = headLine(text);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Địa chỉ
    // ---------------------------------------------------------------------------------------------------------------

    /** Địa chỉ đầy đủ của một đường dẫn tương đối. */
    static String url(String rel) {
        return ORIGIN + "/" + encodePath(rel);
    }

    String entryUrl() {
        return url(entryRel);
    }

    /**
     * Đường dẫn tương đối (đã giải mã %, đã chuẩn hóa) của một địa chỉ thuộc máy chủ ảo: "" nếu là gốc; {@link #BAD} nếu
     * không hợp lệ; null nếu địa chỉ không thuộc máy chủ ảo (để WebView tự tải).
     */
    static String relOf(String url) {
        if (url == null) return null;
        String low = url.toLowerCase(Locale.ROOT);
        String rest;
        if (low.startsWith(ORIGIN)) rest = url.substring(ORIGIN.length());
        else if (low.startsWith(ORIGIN_IP)) rest = url.substring(ORIGIN_IP.length());
        else return null;
        if (!rest.isEmpty() && rest.charAt(0) != '/' && rest.charAt(0) != '?' && rest.charAt(0) != '#') return null;
        int cut = rest.length();
        int q = rest.indexOf('?');
        int h = rest.indexOf('#');
        if (q >= 0) cut = Math.min(cut, q);
        if (h >= 0) cut = Math.min(cut, h);
        String path = decode(rest.substring(0, cut));
        if (path.indexOf('\0') >= 0 || path.indexOf('\\') >= 0) return BAD;
        String n = normalize(path);
        return n == null ? BAD : n;
    }

    /** Bỏ "." và dấu / thừa; trả về null nếu có ".." (không cho thoát khỏi thư mục gốc). Giữ dấu / ở cuối. */
    static String normalize(String path) {
        if (path == null) return null;
        String p = path.replace('\\', '/');
        boolean dir = p.endsWith("/");
        ArrayList<String> out = new ArrayList<String>();
        for (String seg : p.split("/")) {
            if (seg.isEmpty() || seg.equals(".")) continue;
            if (seg.equals("..")) return null;
            out.add(seg);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < out.size(); i++) {
            if (i > 0) sb.append('/');
            sb.append(out.get(i));
        }
        if (dir && sb.length() > 0) sb.append('/');
        return sb.toString();
    }

    /** Giải mã %XX theo UTF-8; chuỗi % hỏng thì giữ nguyên ký tự. */
    static String decode(String s) {
        if (s.indexOf('%') < 0) return s;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < s.length() && hex(s.charAt(i + 1)) >= 0 && hex(s.charAt(i + 2)) >= 0) {
                out.write(hex(s.charAt(i + 1)) * 16 + hex(s.charAt(i + 2)));
                i += 3;
                continue;
            }
            int len = Character.isHighSurrogate(c) && i + 1 < s.length() ? 2 : 1;
            byte[] b = s.substring(i, i + len).getBytes(UTF8);
            out.write(b, 0, b.length);
            i += len;
        }
        return new String(out.toByteArray(), UTF8);
    }

    private static int hex(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        if (c >= 'A' && c <= 'F') return c - 'A' + 10;
        return -1;
    }

    /** Mã hóa % từng đoạn của đường dẫn (UTF-8), giữ nguyên dấu /. */
    static String encodePath(String rel) {
        StringBuilder sb = new StringBuilder();
        byte[] b = rel.getBytes(UTF8);
        for (byte x : b) {
            int c = x & 0xff;
            boolean keep = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || "-._~/!$&'()*+,;=:@".indexOf(c) >= 0;
            if (keep) {
                sb.append((char) c);
            } else {
                sb.append('%').append("0123456789ABCDEF".charAt(c >> 4)).append("0123456789ABCDEF".charAt(c & 15));
            }
        }
        return sb.toString();
    }

    /** Địa chỉ để hiện trên thanh địa chỉ: giải mã % cho dễ đọc (tên tệp tiếng Việt, dấu cách...). */
    static String displayUrl(String url) {
        return url == null ? "" : decode(url);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Phục vụ
    // ---------------------------------------------------------------------------------------------------------------

    static final class Reply {
        final int status;
        final String reason;
        final String mime;
        final byte[] body;      // nội dung trong bộ nhớ (null nếu phục vụ từ tệp)
        final File file;

        Reply(int status, String reason, String mime, byte[] body, File file) {
            this.status = status;
            this.reason = reason;
            this.mime = mime;
            this.body = body;
            this.file = file;
        }

        boolean text() {
            return isText(mime);
        }
    }

    /**
     * Trả lời một yêu cầu tới máy chủ ảo; null nếu địa chỉ không thuộc máy chủ ảo. Có thể được gọi từ luồng nền của WebView.
     */
    Reply serve(String method, String url) {
        String rel = relOf(url);
        if (rel == null) return null;
        if (rel == BAD) return error(400, "Bad Request", "Bad path");
        if (method != null && !method.equalsIgnoreCase("GET") && !method.equalsIgnoreCase("HEAD")) {
            return error(405, "Method Not Allowed", method + " is not supported by the virtual server");
        }
        if (rel.isEmpty()) rel = entryRel;
        if (rel.endsWith("/")) rel = rel + "index.html";

        String text = overrides.get(rel);
        if (text != null) {
            String mime = rel.equals(entryRel) ? "text/html" : (cssMode && rel.equals(selfRel) ? "text/css" : mime(rel));
            return new Reply(200, "OK", mime, text.getBytes(UTF8), null);
        }
        if (demoRel != null && rel.equals(demoRel) && demoHtml != null) {
            return new Reply(200, "OK", "text/html", demoHtml.getBytes(UTF8), null);
        }
        File f = resolve(rel);
        if (f != null) return new Reply(200, "OK", mime(rel), null, f);
        if (rel.equals("favicon.ico")) return new Reply(204, "No Content", "image/x-icon", new byte[0], null);
        return error(404, "Not Found", "/" + rel);
    }

    private static Reply error(int status, String reason, String detail) {
        String page = "<!doctype html><meta charset=\"utf-8\"><title>" + status + "</title>"
                + "<body style=\"font-family:monospace;background:#181A1F;color:#C9D1D9;padding:16px\">"
                + "<h3 style=\"color:#FF8A80\">" + status + " " + reason + "</h3><p>" + escapeHtml(detail) + "</p>";
        return new Reply(status, reason, "text/html", page.getBytes(UTF8), null);
    }

    static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** Nội dung văn bản của tệp rel: bản đang soạn nếu có, không thì đọc từ đĩa (tối đa 1 MB); null nếu không có. */
    String textOf(String rel) {
        String t = overrides.get(rel);
        if (t != null) return t;
        File f = resolve(rel);
        return f == null ? null : readText(f);
    }

    /**
     * Dòng trong text nhắc tới tệp thiếu: thử đường dẫn đầy đủ rồi các đoạn đuôi ngắn dần (trong css/main.css chỉ viết
     * "img/a.png" dù tệp thiếu là css/img/a.png). 0 nếu không thấy.
     */
    static int referenceLine(String text, String missing) {
        String m = missing;
        while (true) {
            int ln = lineOfReference(text, m);
            if (ln > 0) return ln;
            int i = m.indexOf('/');
            if (i < 0) return 0;
            m = m.substring(i + 1);
            if (m.isEmpty()) return 0;
        }
    }

    /** Tệp thật trong thư mục gốc cho đường dẫn tương đối rel; null nếu không có hoặc thoát khỏi thư mục gốc (kể cả qua symlink). */
    File resolve(String rel) {
        if (rootCanon == null || rel == null || rel.isEmpty()) return null;
        try {
            File c = new File(rootCanon, rel.replace('/', File.separatorChar)).getCanonicalFile();
            String root = rootCanon.getPath();
            String cp = c.getPath();
            if (!cp.startsWith(root + File.separator)) return null;
            return c.isFile() ? c : null;
        } catch (IOException e) {
            return null;
        }
    }

    static String mime(String name) {
        int i = name.lastIndexOf('.');
        String e = i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
        switch (e) {
            case "html":
            case "htm":
            case "xhtml":
                return "text/html";
            case "css":
                return "text/css";
            case "js":
            case "mjs":
                return "text/javascript";
            case "json":
            case "map":
                return "application/json";
            case "webmanifest":
                return "application/manifest+json";
            case "txt":
            case "log":
                return "text/plain";
            case "md":
                return "text/markdown";
            case "csv":
                return "text/csv";
            case "xml":
                return "application/xml";
            case "svg":
                return "image/svg+xml";
            case "png":
                return "image/png";
            case "jpg":
            case "jpeg":
                return "image/jpeg";
            case "gif":
                return "image/gif";
            case "webp":
                return "image/webp";
            case "avif":
                return "image/avif";
            case "bmp":
                return "image/bmp";
            case "ico":
                return "image/x-icon";
            case "woff":
                return "font/woff";
            case "woff2":
                return "font/woff2";
            case "ttf":
                return "font/ttf";
            case "otf":
                return "font/otf";
            case "mp3":
                return "audio/mpeg";
            case "wav":
                return "audio/wav";
            case "ogg":
            case "oga":
                return "audio/ogg";
            case "m4a":
                return "audio/mp4";
            case "mp4":
            case "m4v":
                return "video/mp4";
            case "webm":
                return "video/webm";
            case "pdf":
                return "application/pdf";
            case "wasm":
                return "application/wasm";
            default:
                return "application/octet-stream";
        }
    }

    static boolean isText(String mime) {
        return mime.startsWith("text/") || mime.contains("json") || mime.contains("xml") || mime.contains("javascript");
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Dò nội dung
    // ---------------------------------------------------------------------------------------------------------------

    private static boolean refBefore(char c) {
        return c == '"' || c == '\'' || c == '(' || c == '/' || c == '=' || c == '>' || c == ',' || c == ' ' || c == '\t'
                || c == '\n' || c == '\r';
    }

    private static boolean refAfter(char c) {
        return c == '"' || c == '\'' || c == ')' || c == '?' || c == '#' || c == ' ' || c == '\t' || c == '\n'
                || c == '\r' || c == '>' || c == ';' || c == ',';
    }

    /**
     * Dòng (từ 1) đầu tiên trong text nhắc tới tệp rel như một đường dẫn trọn vẹn (trong src=, href=, url(), import...);
     * 0 nếu không có. Dùng để chỉ đúng dòng khi một tệp đi kèm bị thiếu, và để tìm trang HTML dùng một tờ CSS.
     */
    static int lineOfReference(String text, String rel) {
        if (rel == null || rel.isEmpty()) return 0;
        int from = 0;
        while (true) {
            int k = text.indexOf(rel, from);
            if (k < 0) return 0;
            char b = k == 0 ? ' ' : text.charAt(k - 1);
            int e = k + rel.length();
            char a = e >= text.length() ? ' ' : text.charAt(e);
            if (refBefore(b) && refAfter(a)) {
                int line = 1;
                for (int i = 0; i < k; i++) if (text.charAt(i) == '\n') line++;
                return line;
            }
            from = k + 1;
        }
    }

    private static final Pattern META_VIEWPORT = Pattern.compile("<meta\\b[^>]*\\bname\\s*=\\s*[\"']?viewport\\b",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    static boolean hasViewportMeta(String html) {
        return META_VIEWPORT.matcher(html).find();
    }

    private static final Pattern HEAD_TAG = Pattern.compile("<head\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_TAG = Pattern.compile("<html\\b", Pattern.CASE_INSENSITIVE);

    /** Dòng chứa thẻ &lt;head&gt; (hoặc &lt;html&gt;); 1 nếu không có. */
    static int headLine(String html) {
        Matcher m = HEAD_TAG.matcher(html);
        if (!m.find()) {
            m = HTML_TAG.matcher(html);
            if (!m.find()) return 1;
        }
        int line = 1;
        for (int i = 0; i < m.start(); i++) if (html.charAt(i) == '\n') line++;
        return line;
    }

    private static final Pattern LINK_TAG = Pattern.compile("<link\\b[^>]*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern REL_STYLESHEET = Pattern.compile("\\brel\\s*=\\s*[\"']?[^\"'>]*stylesheet",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HREF = Pattern.compile("\\bhref\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))",
            Pattern.CASE_INSENSITIVE);

    /** Các href cục bộ (không có scheme, không bắt đầu bằng //) của thẻ link rel=stylesheet, đã bỏ ?query và #hash. */
    static List<String> linkedStyles(String html) {
        ArrayList<String> out = new ArrayList<String>();
        Matcher m = LINK_TAG.matcher(html);
        while (m.find()) {
            String tag = m.group();
            if (!REL_STYLESHEET.matcher(tag).find()) continue;
            Matcher h = HREF.matcher(tag);
            if (!h.find()) continue;
            String v = h.group(1) != null ? h.group(1) : (h.group(2) != null ? h.group(2) : h.group(3));
            v = v.trim();
            if (v.isEmpty() || v.startsWith("//") || v.startsWith("#")) continue;
            if (v.matches("(?i)^[a-z][a-z0-9+.-]*:.*")) continue;      // có scheme: http:, data:, ...
            int cut = v.length();
            int q = v.indexOf('?');
            int hh = v.indexOf('#');
            if (q >= 0) cut = Math.min(cut, q);
            if (hh >= 0) cut = Math.min(cut, hh);
            v = decode(v.substring(0, cut));
            if (v.startsWith("/")) v = v.substring(1);
            if (!v.isEmpty()) out.add(v);
        }
        return out;
    }

    private static String readText(File f) {
        FileInputStream in = null;
        try {
            if (f.length() > MAX_SCAN) return null;
            in = new FileInputStream(f);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), UTF8);
        } catch (IOException e) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                    // đóng không được thì thôi
                }
            }
        }
    }

    private static String cleanName(String name, String def) {
        if (name == null) return def;
        String n = name.trim().replace('/', '_').replace('\\', '_').replace("\0", "");
        return n.isEmpty() ? def : n;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Khung nhìn
    // ---------------------------------------------------------------------------------------------------------------

    /** Tỉ lệ thu nhỏ để khung rộng cssWidth (dp) lọt vừa chiều rộng availWidth (dp); không phóng to quá 1. */
    static float scale(float availWidth, int cssWidth) {
        if (availWidth <= 0 || cssWidth <= 0) return 1f;
        return Math.min(1f, availWidth / cssWidth);
    }

    /** Chiều cao (dp) của khung ảo để sau khi thu nhỏ vừa kín chiều cao availHeight (dp). */
    static int virtualHeight(float availHeight, float scale) {
        if (availHeight <= 0 || scale <= 0) return 1;
        return Math.max(1, Math.round(availHeight / scale));
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Trang mẫu cho CSS
    // ---------------------------------------------------------------------------------------------------------------

    private static final String SAMPLE = ""
            + "<header class=\"header\"><nav class=\"nav navbar\"><a href=\"#\" class=\"brand logo\">Brand</a> "
            + "<a href=\"#\">Home</a> <a href=\"#\">About</a> <a href=\"#\">Contact</a></nav></header>\n"
            + "<main class=\"main content container\">\n"
            + "<h1>Heading 1</h1><h2>Heading 2</h2><h3>Heading 3</h3>\n"
            + "<p>A paragraph with <a href=\"#\">a link</a>, <strong>bold</strong>, <em>italic</em> and <code>code</code>.</p>\n"
            + "<div class=\"box container card\">div.box.container.card</div>\n"
            + "<ul><li>List item one</li><li>List item two</li></ul>\n"
            + "<ol><li>First</li><li>Second</li></ol>\n"
            + "<form class=\"form\"><label for=\"n\">Label</label> <input id=\"n\" type=\"text\" placeholder=\"Input\"> "
            + "<select><option>Select</option></select> <input type=\"checkbox\" checked> "
            + "<textarea placeholder=\"Textarea\"></textarea> <button class=\"btn button\" type=\"button\">Button</button></form>\n"
            + "<blockquote>Blockquote</blockquote>\n"
            + "<table><tr><th>Head</th><th>Head</th></tr><tr><td>Cell</td><td>Cell</td></tr></table>\n"
            + "<pre>pre block</pre><hr><img alt=\"img\" width=\"64\" height=\"40\">\n"
            + "</main>\n"
            + "<footer class=\"footer\">Footer</footer>\n";

    static String demoPage(String cssHref) {
        return "<!doctype html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n<title>Preview</title>\n"
                + "<link rel=\"stylesheet\" href=\"/" + cssHref + "\">\n</head>\n<body>\n" + SAMPLE + "</body>\n</html>\n";
    }
}
