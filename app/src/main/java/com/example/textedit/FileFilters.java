package com.example.textedit;

import java.io.File;
import java.io.FileInputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Bộ lọc thông minh cho trình duyệt file: bỏ thư mục rác của hệ thống / ứng dụng khác và những tệp không phải
 * văn bản (ảnh, nhạc, video, APK, nén...) để việc tìm script .lua hay tệp mã nguồn không bị rối mắt.
 * Người dùng luôn có thể tắt bộ lọc bằng mục "Chỉ hiện tệp văn bản" trong menu ⋮ của trình duyệt.
 */
final class FileFilters {

    private FileFilters() { }

    /** Quá cỡ này app không mở được (khớp giới hạn mở file 12 MB) nên cũng không cần hiện. */
    static final long MAX_TEXT_BYTES = 12L * 1024 * 1024;

    static final int TEXT = 1, BINARY = 2, UNKNOWN = 0;

    private static final Set<String> JUNK_DIRS = new HashSet<>(Arrays.asList(
            "android", "lost.dir", "dcim", "pictures", "movies", "music", "podcasts", "ringtones", "alarms",
            "notifications", "zalo", "canva", "browser", "com_account_usercenter_new", "desktop-gifs-chromium",
            "cache", "code_cache"));

    private static final Set<String> TEXT_EXT = new HashSet<>(Arrays.asList(
            "txt", "lua", "luau", "json", "xml", "html", "htm", "css", "js", "ts", "jsx", "tsx", "py", "java", "kt",
            "kts", "c", "cpp", "h", "hpp", "cs", "php", "rb", "go", "rs", "swift", "sh", "bash", "bat", "cmd", "ps1",
            "yaml", "yml", "toml", "ini", "cfg", "conf", "properties", "gradle", "md", "markdown", "adoc", "sql", "csv",
            "tsv", "log", "smali", "bak", "svg", "tex", "rst", "vue", "scss", "less", "dart", "pl", "r", "gitignore"));

    private static final Set<String> BINARY_EXT = new HashSet<>(Arrays.asList(
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "mp4", "mkv", "avi", "mov", "3gp", "mp3", "wav", "ogg",
            "flac", "aac", "m4a", "apk", "xapk", "apks", "aab", "dex", "so", "zip", "rar", "7z", "tar", "gz", "bz2",
            "xz", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "ttf", "otf", "exe", "dll", "bin", "iso", "db",
            "sqlite", "class", "jar", "obb"));

    /** Thư mục rác: tên nằm trong danh sách hoặc là thư mục gói ứng dụng (com_..., com....). Tên so không phân biệt hoa thường. */
    static boolean isJunkDir(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        return JUNK_DIRS.contains(n) || n.startsWith("com_") || n.startsWith("com.");
    }

    /** Phân loại theo đuôi tệp (hoặc tên tệp như Makefile/Dockerfile mà bộ tô màu nhận ra). */
    static int classify(String name) {
        if (name == null) return UNKNOWN;
        String n = name.toLowerCase(Locale.ROOT);
        int dot = n.lastIndexOf('.');
        if (dot >= 0 && dot < n.length() - 1) {
            String ext = n.substring(dot + 1);
            if (TEXT_EXT.contains(ext)) return TEXT;
            if (BINARY_EXT.contains(ext)) return BINARY;
        }
        return Langs.forFile(name) != null ? TEXT : UNKNOWN;
    }

    /** Mẩu đầu tệp không có byte NUL thì coi là văn bản (tệp rỗng cũng là văn bản). */
    static boolean looksLikeText(byte[] head, int n) {
        for (int i = 0; i < n; i++) {
            if (head[i] == 0) return false;
        }
        return true;
    }

    /** Tệp này có nên hiện trong chế độ chỉ-văn-bản? Chỉ đọc 256 byte đầu khi đuôi tệp không cho biết. */
    static boolean showFile(File f, String name) {
        int c = classify(name);
        if (c == TEXT) return true;
        if (c == BINARY) return false;
        long len = f.length();
        if (len == 0) return true;
        if (len > MAX_TEXT_BYTES) return false;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[256];
            int n = in.read(buf);
            return n <= 0 || looksLikeText(buf, n);
        } catch (Exception e) {
            return false;
        }
    }
}
