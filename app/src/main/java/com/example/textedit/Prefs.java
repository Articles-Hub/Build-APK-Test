package com.example.textedit;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;

import java.util.Locale;

/** Khóa cài đặt và tiện ích áp dụng ngôn ngữ, giao diện sáng/tối. */
final class Prefs {
    static final String FILE = "settings";

    static final String FONT = "font";               // monospace | sans | serif | casual | cursive | custom
    static final String FONT_SIZE = "font_size";     // sp
    static final String TEXT_COLOR = "text_color";   // ARGB int; không có = tự động theo giao diện
    static final String OVERLAY = "overlay";         // 0..100 (%)
    static final String BG_TYPE = "bg_type";         // none | color | image | video
    static final String BG_VALUE = "bg_value";       // màu (int) hoặc uri/link
    static final String LANG = "lang";               // mã ngôn ngữ ISO, rỗng = theo hệ thống
    static final String TOOLBAR = "toolbar";
    static final String WRAP = "wrap";
    static final String LINES = "line_numbers";
    static final String THEME = "theme";             // system | light | dark
    static final String HIGHLIGHT = "highlight";
    static final String AUTOINDENT = "auto_indent";
    static final String TAB_SIZE = "tab_size";
    static final String COMPILER_URL = "compiler_url";
    static final String COMPILER_TOKEN = "compiler_token";
    static final String COMPILER_OK = "compiler_consent"; // máy chủ compiler đã được người dùng đồng ý
    static final String DEFAULT_COMPILER = "https://ce.judge0.com";
    static final String LINE_SPACING = "line_spacing";  // phần mười: 10 = 1.0x ... 20 = 2.0x
    static final String SHOW_WS = "show_whitespace";
    static final String TAB_SPACES = "tab_spaces";      // Tab chèn dấu cách thay vì ký tự Tab
    static final String AUTOPAIR = "auto_pair";
    static final String AUTOSAVE = "auto_save";
    static final String DEFAULT_ENC = "default_encoding";
    static final String DEFAULT_EOL = "default_eol";    // lf | crlf | cr
    static final String RESTORE = "restore_tabs";
    static final String ROOT = "root_enabled";
    static final String RECENT = "recent_files";
    static final String ACCESSORY = "accessory_bar";    // thanh Mini Bar ký hiệu
    static final String ACTIONS = "action_row";         // hàng nút thao tác (Mở, Dán, Sao chép...)
    static final String STATUSBAR = "status_bar";       // thanh trạng thái dưới đáy
    static final String CUR_LINE = "highlight_line";    // tô nền dòng đang đặt con trỏ
    static final String LAST_DIR = "last_dir";          // thư mục cuối cùng của trình duyệt file
    static final String FULLSCREEN = "full_screen";     // ẩn thanh trạng thái hệ thống
    static final String SUGGEST = "keyboard_suggest";   // gợi ý / tự sửa của bàn phím
    static final String BACKUP = "backup_file";         // tạo file .bak trước khi ghi đè
    static final String SORT = "fb_sort";               // name | date | size | type
    static final String HIDDEN = "fb_hidden";           // hiện file ẩn trong trình duyệt file
    static final String MINIBAR = "minibar_items";      // danh sách nút Mini Bar do người dùng tuỳ biến (MiniBar.encode)
    static final String DRAFTS = "drafts_backup";       // sao lưu bản nháp chưa lưu ra Workspace (mặc định bật)
    static final String WEB_VIEWPORT = "web_viewport";  // khung xem trang web ảo: 0 điện thoại, 1 máy tính bảng, 2 máy tính
    static final String BACK_UNDO = "back_undo";        // phím Back của điện thoại = Hoàn tác (mặc định tắt)
    static final String TEXT_ONLY = "fb_text_only";     // chỉ hiện tệp văn bản/mã nguồn, ẩn thư mục rác (mặc định bật)
    static final String FB_MINI = "fb_mini";            // hộp thoại Mở file dạng ngăn kéo trượt gọn bên phải (mặc định bật)
    static final String UPD_AUTO = "upd_auto";          // tự kiểm tra bản mới khi vào app (mặc định bật)
    static final String UPD_DEC_FOR = "upd_dec_for";    // số hiệu bản đang đếm các lần "Để sau"
    static final String UPD_DEC_N = "upd_dec_n";        // đã "Để sau" bản đó bao nhiêu lần
    static final String UPD_LAST = "upd_last";          // lần kiểm tra tự động gần nhất (mili giây)

    static final int DEFAULT_FONT_SIZE = 14;
    static final int DEFAULT_SPACING = 12;              // 1.2x
    // Giá trị mặc định chung (khớp bản gốc): số dòng, Mini Bar, tự thụt lề bật; cắt dòng tắt.
    static final int MEDIA_OVERLAY = 80;                // % độ đặc của khung chữ khi có ảnh/video nền
    static final boolean DEF_WRAP = false;
    static final boolean DEF_LINES = true;
    static final boolean DEF_TAB_SPACES = true;      // Tab chèn dấu cách (khớp bản gốc)
    static final int DEF_TAB_SIZE = 4;                // độ rộng thụt lề chuẩn cho màn hình điện thoại
    static final String DEF_THEME = "dark";          // giao diện tối mặc định (nền #1E1E1E)

    private Prefs() { }

    static SharedPreferences get(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** Bọc context để dùng ngôn ngữ đã chọn trong app. */
    static Context wrap(Context base) {
        String saved = get(base).getString(LANG, "");
        String tag = UiLangs.normalize(saved);
        // Mã không còn được hỗ trợ (ví dụ "kru" từ danh sách ngôn ngữ cũ) bị đưa về "theo hệ thống" để giao diện
        // không còn "kẹt" ở tiếng Anh vì thiếu bản dịch.
        if (!tag.equals(saved == null ? "" : saved)) get(base).edit().putString(LANG, tag).apply();
        if (tag.isEmpty()) return base;
        Locale locale = new Locale(tag);
        Locale.setDefault(locale);
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        cfg.setLocale(locale);
        return base.createConfigurationContext(cfg);
    }

    static boolean isDark(Context c) {
        String t = get(c).getString(THEME, DEF_THEME);
        if ("dark".equals(t) || "amoled".equals(t)) return true;
        if ("light".equals(t)) return false;
        // Dùng cấu hình hệ thống để luôn phản ánh chế độ sáng/tối hiện tại của thiết bị.
        int ui = Resources.getSystem().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return ui == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Giao diện tối nền đen tuyền (tiết kiệm pin trên màn hình AMOLED). */
    static boolean isBlack(Context c) {
        return "amoled".equals(get(c).getString(THEME, DEF_THEME));
    }

    /** Gọi trước super.onCreate để áp dụng giao diện sáng/tối/đen tuyền (thanh trên #2B3A42, nhấn xanh ngọc). */
    static void applyTheme(Activity a) {
        a.setTheme(isBlack(a) ? R.style.AppBlack : isDark(a) ? R.style.AppDark : R.style.AppLight);
    }

    static int defaultTextColor(Context c) {
        return isDark(c) ? 0xFFE0E0E0 : 0xFF000000;
    }

    /** Khi khóa này thay đổi, Activity cần tạo lại để áp dụng ngôn ngữ hoặc giao diện mới. */
    static String configKey(Context c) {
        SharedPreferences p = get(c);
        return UiLangs.normalize(p.getString(LANG, "")) + "|" + isDark(c) + "|" + isBlack(c);
    }
}
