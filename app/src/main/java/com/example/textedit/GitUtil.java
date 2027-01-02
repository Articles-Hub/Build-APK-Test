package com.example.textedit;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Tiện ích nhỏ cho con bot Git: mã SHA-1 "blob" giống hệt Git, base64, mã hoá phần trăm, làm sạch đường dẫn.
 * Toàn bộ là Java thuần (không gọi khung Android) nên chạy và kiểm thử được trên máy tính.
 */
final class GitUtil {
    private GitUtil() { }

    /** SHA-1 của blob rỗng — Git dùng mã này cho file 0 byte. */
    static final String EMPTY_SHA = "e69de29bb2d1d6434b8b29ae775ad8c2e48c5391";

    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final char[] UHEX = "0123456789ABCDEF".toCharArray();
    private static final char[] B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    static String hex(byte[] b) {
        char[] c = new char[b.length * 2];
        for (int i = 0; i < b.length; i++) {
            c[i * 2] = HEX[(b[i] >> 4) & 15];
            c[i * 2 + 1] = HEX[b[i] & 15];
        }
        return new String(c);
    }

    private static MessageDigest sha1() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** SHA-1 của blob Git = sha1("blob " + độ dài + "\0" + nội dung). Trùng với mã GitHub/GitLab trả về cho file. */
    static String blobSha(byte[] data) {
        MessageDigest md = sha1();
        md.update(utf8("blob " + data.length + "\0"));
        md.update(data);
        return hex(md.digest());
    }

    /** Như {@link #blobSha(byte[])} nhưng đọc từng khối, không nạp cả file vào bộ nhớ. */
    static String blobSha(File f) throws IOException {
        long len = f.length();
        MessageDigest md = sha1();
        md.update(utf8("blob " + len + "\0"));
        InputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[32768];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
                total += n;
            }
            if (total != len) throw new IOException("file changed while reading");
        } finally {
            in.close();
        }
        return hex(md.digest());
    }

    static byte[] utf8(String s) {
        try {
            return s.getBytes("UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Base64 chuẩn, có đệm "=", không xuống dòng (Android cũ không có java.util.Base64). */
    static String base64(byte[] d) {
        StringBuilder sb = new StringBuilder((d.length + 2) / 3 * 4);
        for (int i = 0; i < d.length; i += 3) {
            int b0 = d[i] & 255;
            int b1 = i + 1 < d.length ? d[i + 1] & 255 : 0;
            int b2 = i + 2 < d.length ? d[i + 2] & 255 : 0;
            sb.append(B64[b0 >> 2]);
            sb.append(B64[((b0 & 3) << 4) | (b1 >> 4)]);
            sb.append(i + 1 < d.length ? B64[((b1 & 15) << 2) | (b2 >> 6)] : '=');
            sb.append(i + 2 < d.length ? B64[b2 & 63] : '=');
        }
        return sb.toString();
    }

    /** Mã hoá phần trăm theo UTF-8. keepSlash = giữ nguyên dấu "/" (dùng cho đường dẫn file trong URL). */
    static String pct(String s, boolean keepSlash) {
        StringBuilder sb = new StringBuilder();
        byte[] b = utf8(s);
        for (byte x : b) {
            int c = x & 255;
            boolean safe = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '_' || c == '.' || c == '~' || (keepSlash && c == '/');
            if (safe) {
                sb.append((char) c);
            } else {
                sb.append('%').append(UHEX[c >> 4]).append(UHEX[c & 15]);
            }
        }
        return sb.toString();
    }

    /**
     * Chuẩn hoá đường dẫn tương đối trong repo: đổi "\" thành "/", bỏ "/" đầu cuối và đoạn rỗng.
     * Trả về null nếu có đoạn "." hoặc ".." hoặc ký tự điều khiển (tránh thoát ra ngoài thư mục gốc).
     */
    static String cleanPath(String p) {
        if (p == null) return null;
        String[] parts = p.replace('\\', '/').split("/");
        StringBuilder sb = new StringBuilder();
        for (String s : parts) {
            if (s.isEmpty()) continue;
            if (s.equals(".") || s.equals("..")) return null;
            for (int i = 0; i < s.length(); i++) {
                if (s.charAt(i) < 32 || s.charAt(i) == 127) return null;
            }
            if (sb.length() > 0) sb.append('/');
            sb.append(s);
        }
        return sb.toString();
    }

    static String join(String a, String b) {
        if (a == null || a.isEmpty()) return b;
        if (b == null || b.isEmpty()) return a;
        return a + "/" + b;
    }
}
