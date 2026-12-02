package com.example.textedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Cập nhật ngay trong app: hỏi GitHub bản phát hành mới nhất, tải APK rồi nhờ hệ thống cài ĐÈ lên bản đang dùng
 * (dữ liệu, thẻ và cài đặt được giữ nguyên). Cài đè chỉ thành công khi bản mới cùng chữ ký và có versionCode lớn hơn
 * — CI đã cấu hình khoá ký cố định và đánh số versionCode theo số lần chạy workflow.
 *
 * Dùng PackageInstaller của khung Android nên không cần FileProvider hay thư viện ngoài.
 */
final class Updater {

    private static final String REPO = "Articles-Hub/build-apk-test";
    private static final String LATEST_URL = "https://api.github.com/repos/" + REPO + "/releases/latest";

    private Updater() { }

    @SuppressWarnings("deprecation")
    private static PackageInfo info(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
        } catch (Exception e) {
            return null;
        }
    }

    static String versionName(Context c) {
        PackageInfo pi = info(c);
        return pi == null || pi.versionName == null ? "?" : pi.versionName;
    }

    @SuppressWarnings("deprecation")
    static int versionCode(Context c) {
        PackageInfo pi = info(c);
        return pi == null ? 0 : pi.versionCode;
    }

    /** "v1.0.14" -> 14 (số cuối cùng của tên tag chính là versionCode do CI đặt). */
    static int numberOf(String tag) {
        if (tag == null) return 0;
        int dot = tag.lastIndexOf('.');
        String n = dot >= 0 ? tag.substring(dot + 1) : tag.replaceAll("[^0-9]", "");
        try {
            return Integer.parseInt(n.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ---------- Kiểm tra bản mới ----------

    static void check(final Activity a) {
        Toast.makeText(a, R.string.upd_checking, Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String err = null;
                String tag = null;
                String url = null;
                long size = 0;
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(LATEST_URL).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(20000);
                    c.setRequestProperty("Accept", "application/vnd.github+json");
                    c.setRequestProperty("User-Agent", "TextEdit-Updater");
                    int code = c.getResponseCode();
                    if (code != 200) throw new IOException("HTTP " + code);
                    JSONObject o = new JSONObject(readAll(c.getInputStream()));
                    tag = o.optString("tag_name", "");
                    JSONArray assets = o.optJSONArray("assets");
                    if (assets != null) {
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject as = assets.getJSONObject(i);
                            if (as.optString("name", "").endsWith(".apk")) {
                                url = as.optString("browser_download_url", null);
                                size = as.optLong("size", 0);
                                break;
                            }
                        }
                    }
                } catch (Exception e) {
                    err = e.getMessage() != null ? e.getMessage() : e.toString();
                }
                final String fTag = tag;
                final String fUrl = url;
                final String fErr = err;
                final long fSize = size;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (a.isFinishing()) return;
                        onChecked(a, fTag, fUrl, fSize, fErr);
                    }
                });
            }
        }, "update-check").start();
    }

    private static void onChecked(final Activity a, String tag, final String url, final long size, String err) {
        if (err != null) {
            message(a, a.getString(R.string.upd_failed, err));
            return;
        }
        int remote = numberOf(tag);
        if (remote <= 0 || remote <= versionCode(a)) {
            message(a, a.getString(R.string.upd_latest, versionName(a)));
            return;
        }
        if (url == null || !url.startsWith("https://")) {
            message(a, a.getString(R.string.upd_no_apk));
            return;
        }
        new AlertDialog.Builder(a)
                .setTitle(R.string.set_update)
                .setMessage(a.getString(R.string.upd_available, tag, versionName(a)))
                .setPositiveButton(R.string.upd_button, (d, w) -> download(a, url, size))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static void message(Activity a, String text) {
        new AlertDialog.Builder(a)
                .setTitle(R.string.set_update)
                .setMessage(text)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    // ---------- Tải và cài đè ----------

    private static void download(final Activity a, final String url, final long size) {
        // Android 8+: mỗi app phải được người dùng cho phép "cài ứng dụng không rõ nguồn".
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(a)
                    .setMessage(R.string.upd_need_perm)
                    .setPositiveButton(R.string.upd_open_settings, (d, w) -> {
                        Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + a.getPackageName()));
                        a.startActivity(i);
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return;
        }

        final TextView msg = new TextView(a);
        int pad = (int) (24 * a.getResources().getDisplayMetrics().density);
        msg.setPadding(pad, pad, pad, pad);
        msg.setTextSize(16);
        msg.setText(a.getString(R.string.upd_downloading, 0));
        final AlertDialog dlg = new AlertDialog.Builder(a).setView(msg).setCancelable(false).show();

        new Thread(new Runnable() {
            @Override
            public void run() {
                String err = null;
                try {
                    stream(a, url, size, msg);
                } catch (Exception e) {
                    err = e.getMessage() != null ? e.getMessage() : e.toString();
                }
                final String fErr = err;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            dlg.dismiss();
                        } catch (RuntimeException ignored) {
                            // Activity đã đóng
                        }
                        if (fErr != null && !a.isFinishing()) message(a, a.getString(R.string.upd_failed, fErr));
                    }
                });
            }
        }, "update-download").start();
    }

    /** Ghi thẳng APK vào phiên cài đặt (không lưu ra file tạm), xong thì commit để hệ thống hiện hộp xác nhận. */
    private static void stream(final Activity a, String url, long size, final TextView msg) throws Exception {
        PackageInstaller pi = a.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(a.getPackageName());
        if (size > 0) sp.setSize(size);
        int id = pi.createSession(sp);
        PackageInstaller.Session s = pi.openSession(id);
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "TextEdit-Updater");
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            long total = size > 0 ? size : c.getContentLength();
            InputStream in = c.getInputStream();
            OutputStream out = s.openWrite("textedit.apk", 0, total > 0 ? total : -1);
            byte[] buf = new byte[32768];
            long done = 0;
            int lastPct = -1;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (total > 0) {
                    final int pct = (int) Math.min(100, done * 100 / total);
                    if (pct != lastPct) {
                        lastPct = pct;
                        a.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                msg.setText(a.getString(R.string.upd_downloading, pct));
                            }
                        });
                    }
                }
            }
            s.fsync(out);
            out.close();
            in.close();

            // Intent tường minh + FLAG_MUTABLE (hệ thống cần điền thêm kết quả vào intent này).
            Intent result = new Intent(a, UpdateReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pending = PendingIntent.getBroadcast(a, id, result, flags);
            s.commit(pending.getIntentSender());
        } catch (Exception e) {
            s.abandon();
            throw e;
        } finally {
            s.close();
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return bo.toString("UTF-8");
    }
}
