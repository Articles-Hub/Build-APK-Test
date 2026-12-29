package com.example.textedit;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Quyền truy cập bộ nhớ và các thư mục gốc cho trình duyệt file riêng. */
final class LocalFiles {

    private LocalFiles() { }

    static File primary() {
        return Environment.getExternalStorageDirectory();
    }

    /**
     * Thư mục làm việc cố định nằm NGOÀI bộ nhớ riêng của app (Documents/TextEditWorkspace): gỡ app hay xóa dữ liệu
     * app thì script trong đó vẫn còn. Tự tạo nếu chưa có; trả null nếu chưa có quyền truy cập bộ nhớ.
     */
    static File workspace() {
        try {
            File docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
            File w = new File(docs, "TextEditWorkspace");
            if (!w.isDirectory() && !w.mkdirs() && !w.isDirectory()) return null;
            return w;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Lối tắt tới các thư mục script hay dùng: TextEditWorkspace (nếu withWorkspace), Delta, Fluxus (thư mục của các
     * trình chạy script Roblox trên bộ nhớ trong) và Download. Chỉ trả về thư mục đang tồn tại; Workspace cần đã được cấp
     * quyền truy cập bộ nhớ mới tạo/hiện.
     */
    static List<File> quickPlaces(Context c, boolean withWorkspace) {
        ArrayList<File> out = new ArrayList<>();
        try {
            if (withWorkspace && hasAccess(c)) {
                File w = workspace();
                if (w != null) out.add(w);
            }
            File root = primary();
            for (String n : new String[]{"Delta", "Fluxus"}) {
                File f = new File(root, n);
                if (f.isDirectory()) out.add(f);
            }
            File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (dl != null && dl.isDirectory()) out.add(dl);
        } catch (RuntimeException ignored) {
            // không đọc được bộ nhớ thì không có lối tắt
        }
        return out;
    }

    /** Thẻ nhớ ngoài / USB (không gồm bộ nhớ trong). */
    static List<File> sdCards(Context c) {
        ArrayList<File> out = new ArrayList<>();
        try {
            File[] dirs = c.getExternalFilesDirs(null);
            if (dirs == null) return out;
            for (int i = 1; i < dirs.length; i++) {
                if (dirs[i] == null) continue;
                String path = dirs[i].getAbsolutePath();
                int k = path.indexOf("/Android/");
                if (k > 0) {
                    File root = new File(path.substring(0, k));
                    if (root.isDirectory()) out.add(root);
                }
            }
        } catch (RuntimeException ignored) {
            // không có thẻ nhớ
        }
        return out;
    }

    static boolean hasAccess(Context c) {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        if (Build.VERSION.SDK_INT >= 23) {
            return c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                    && c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        }
        return true; // Android 5.x cấp quyền khi cài đặt
    }

    /** Xin quyền: Android 11+ mở trang "Truy cập mọi tệp"; Android 6-10 hiện hộp xin quyền thường. */
    static void request(Activity a, int requestCode) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + a.getPackageName()));
                a.startActivityForResult(i, requestCode);
            } catch (RuntimeException e) {
                a.startActivityForResult(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), requestCode);
            }
        } else if (Build.VERSION.SDK_INT >= 23) {
            a.requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, requestCode);
        }
    }

    /** Thư mục duyệt lần trước (nếu còn), không thì Workspace (khi đã có quyền), không thì bộ nhớ trong. */
    static File startDir(Context c) {
        String last = Prefs.get(c).getString(Prefs.LAST_DIR, "");
        if (last != null && !last.isEmpty()) {
            File f = new File(last);
            if (f.isDirectory()) return f;
        }
        if (hasAccess(c)) {
            File w = workspace();
            if (w != null) return w;
        }
        return primary();
    }

    /**
     * Thư mục chứa tệp đang mở (nếu tệp nằm trên bộ nhớ máy và thư mục còn tồn tại), không thì null. Hộp thoại Mở
     * bắt đầu ở đây: đang sửa script trong Delta/Autoexecute thì mở file là thấy ngay các script cùng thư mục.
     */
    static File dirOf(File file) {
        if (file == null) return null;
        File p = file.getParentFile();
        return p != null && p.isDirectory() ? p : null;
    }

    static void rememberDir(Context c, File dir) {
        if (dir != null) Prefs.get(c).edit().putString(Prefs.LAST_DIR, dir.getAbsolutePath()).apply();
    }
}
