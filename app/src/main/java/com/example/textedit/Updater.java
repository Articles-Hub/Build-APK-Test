package com.example.textedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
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
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Cập nhật ngay trong app: hỏi GitHub bản phát hành mới nhất, tải APK rồi nhờ hệ thống cài ĐÈ lên bản đang dùng
 * (dữ liệu, thẻ và cài đặt được giữ nguyên). Cài đè chỉ thành công khi bản mới cùng chữ ký và có versionCode lớn hơn
 * — CI đã cấu hình khoá ký cố định và đánh số versionCode theo số lần chạy workflow.
 *
 * <p>Có hai đường vào: {@link #check} (người dùng bấm "Kiểm tra cập nhật", luôn báo kết quả) và {@link #autoCheck}
 * (tự chạy ngầm mỗi lần vào app, chỉ hiện bảng khi có bản mới; quy tắc hỏi lại / thôi hỏi nằm ở
 * {@link UpdatePolicy}).
 *
 * <p>Dùng PackageInstaller của khung Android nên không cần FileProvider hay thư viện ngoài.
 */
final class Updater {

    private static final String REPO = "Articles-Hub/Build-APK-Test";
    private static final String LATEST_URL = "https://api.github.com/repos/" + REPO + "/releases/latest";

    /** Đang kiểm tra ngầm hoặc đang hiện bảng "Có bản mới" (tránh hiện hai bảng chồng nhau). */
    private static volatile boolean autoBusy;
    /** Đang tải APK (không kiểm tra ngầm trong lúc đó). */
    private static volatile boolean downloading;

    private Updater() { }

    /** Thông tin bản phát hành mới nhất trên GitHub. */
    static final class Latest {
        String tag = "";
        String url;       // địa chỉ tải APK (https) hoặc null nếu bản này không có APK
        long size;
        int number;       // số hiệu bản = versionCode do CI đặt (số cuối của tag)
    }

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

    // ---------- Hỏi GitHub bản mới nhất ----------

    /** Gọi từ luồng nền. Ném lỗi nếu không có mạng hoặc GitHub trả mã khác 200. */
    private static Latest fetchLatest(int connectMs, int readMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(LATEST_URL).openConnection();
        c.setConnectTimeout(connectMs);
        c.setReadTimeout(readMs);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("User-Agent", "TextEdit-Updater");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            JSONObject o = new JSONObject(readAll(c.getInputStream()));
            Latest l = new Latest();
            l.tag = o.optString("tag_name", "");
            l.number = numberOf(l.tag);
            JSONArray assets = o.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject as = assets.getJSONObject(i);
                    if (as.optString("name", "").endsWith(".apk")) {
                        String u = as.optString("browser_download_url", "");
                        l.url = u.startsWith("https://") ? u : null;
                        l.size = as.optLong("size", 0);
                        break;
                    }
                }
            }
            return l;
        } finally {
            c.disconnect();
        }
    }

    // ---------- Người dùng bấm "Kiểm tra cập nhật" ----------

    static void check(final Activity a) {
        Toast.makeText(a, R.string.upd_checking, Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                Latest l = null;
                String err = null;
                try {
                    l = fetchLatest(15000, 20000);
                } catch (Exception e) {
                    err = e.getMessage() != null ? e.getMessage() : e.toString();
                }
                final Latest fl = l;
                final String fErr = err;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (a.isFinishing()) return;
                        onChecked(a, fl, fErr);
                    }
                });
            }
        }, "update-check").start();
    }

    private static void onChecked(final Activity a, final Latest l, String err) {
        if (err != null || l == null) {
            message(a, a.getString(R.string.upd_failed, err == null ? "?" : err));
            return;
        }
        if (l.number <= 0 || l.number <= versionCode(a)) {
            message(a, a.getString(R.string.upd_latest, versionName(a)));
            return;
        }
        if (l.url == null) {
            message(a, a.getString(R.string.upd_no_apk));
            return;
        }
        new AlertDialog.Builder(a)
                .setTitle(R.string.set_update)
                .setMessage(a.getString(R.string.upd_available, l.tag, versionName(a)))
                .setPositiveButton(R.string.upd_button, (d, w) -> download(a, l))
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

    // ---------- Tự kiểm tra khi vào app ----------

    private static UpdatePolicy policy(SharedPreferences p) {
        return new UpdatePolicy(p.getInt(Prefs.UPD_DEC_FOR, 0), p.getInt(Prefs.UPD_DEC_N, 0),
                p.getLong(Prefs.UPD_LAST, 0L));
    }

    private static void store(SharedPreferences p, UpdatePolicy u) {
        p.edit().putInt(Prefs.UPD_DEC_FOR, u.declinedFor()).putInt(Prefs.UPD_DEC_N, u.declines())
                .putLong(Prefs.UPD_LAST, u.lastCheck()).apply();
    }

    /**
     * Gọi mỗi lần màn hình chính hiện ra (kể cả khi quay lại từ app khác). Chạy ngầm, im lặng khi không có mạng; chỉ
     * hiện bảng "Có bản cập nhật mới" khi GitHub có bản mới hơn VÀ chưa bị bỏ qua đủ {@link UpdatePolicy#MAX_DECLINES}
     * lần. Tắt được ở Cài đặt.
     */
    static void autoCheck(final Activity a) {
        final SharedPreferences p = Prefs.get(a);
        if (!p.getBoolean(Prefs.UPD_AUTO, true) || autoBusy || downloading) return;
        UpdatePolicy pol = policy(p);
        long now = System.currentTimeMillis();
        if (!pol.due(now)) return;
        pol.markChecked(now);
        store(p, pol);
        autoBusy = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                Latest l = null;
                try {
                    l = fetchLatest(8000, 10000);
                } catch (Exception ignored) {
                    // không có mạng / GitHub bận: im lặng, lần vào app sau thử lại
                }
                final Latest fl = l;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        boolean shown = false;
                        try {
                            if (fl != null && !a.isFinishing() && !a.isDestroyed()) shown = askAuto(a, fl);
                        } finally {
                            if (!shown) autoBusy = false;
                        }
                    }
                });
            }
        }, "update-auto").start();
    }

    /** Hiện bảng "Có bản mới" nếu quy tắc cho phép; trả về true nếu đã hiện (autoBusy được hạ khi bảng đóng). */
    private static boolean askAuto(final Activity a, final Latest l) {
        final SharedPreferences p = Prefs.get(a);
        UpdatePolicy pol = policy(p);
        if (l.url == null || !pol.shouldAsk(l.number, versionCode(a))) return false;
        int left = pol.remindersAfterThis(l.number);
        String msg = a.getString(R.string.upd_auto_msg, l.tag, versionName(a)) + "\n\n"
                + (left > 0 ? a.getString(R.string.upd_auto_left, left) : a.getString(R.string.upd_auto_last));
        final boolean[] decided = {false};
        final Runnable decline = new Runnable() {
            @Override
            public void run() {
                if (decided[0]) return;
                decided[0] = true;
                UpdatePolicy u = policy(p);
                u.declined(l.number);
                store(p, u);
            }
        };
        AlertDialog d = new AlertDialog.Builder(a)
                .setTitle(R.string.upd_auto_title)
                .setMessage(msg)
                .setPositiveButton(R.string.upd_button, (x, w) -> {
                    decided[0] = true;
                    download(a, l);
                })
                .setNegativeButton(R.string.upd_later, (x, w) -> decline.run())
                .create();
        d.setOnCancelListener(x -> decline.run()); // chạm ra ngoài hoặc nút Back cũng tính là "Để sau"
        d.setOnDismissListener(x -> autoBusy = false);
        d.show();
        return true;
    }

    // ---------- Tải và cài đè ----------

    private static void download(final Activity a, final Latest l) {
        if (downloading) return;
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

        float dn = a.getResources().getDisplayMetrics().density;
        int pad = (int) (22 * dn);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        final ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setIndeterminate(true);
        box.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        final TextView detail = new TextView(a);
        detail.setTextSize(14);
        detail.setPadding(0, (int) (8 * dn), 0, (int) (8 * dn));
        box.addView(detail);

        final AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle(a.getString(R.string.upd_dl_title, l.tag))
                .setView(box)
                .setCancelable(false)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dlg.show();
        final AtomicBoolean cancel = new AtomicBoolean(false);
        final boolean[] installing = {false};
        final Button nb = dlg.getButton(AlertDialog.BUTTON_NEGATIVE);
        nb.setOnClickListener(v -> { // tự xử lý để nút không tự đóng hộp thoại khi đang tải
            if (installing[0]) {
                dlg.dismiss();
            } else {
                cancel.set(true);
                nb.setEnabled(false);
            }
        });

        downloading = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                String err = null;
                boolean cancelled = false;
                boolean committed = false;
                try {
                    stream(a, l, bar, detail, cancel);
                    committed = true;
                } catch (CancelledException e) {
                    cancelled = true;
                } catch (Exception e) {
                    err = e.getMessage() != null ? e.getMessage() : e.toString();
                }
                downloading = false;
                final boolean fDone = committed;
                final boolean fCancelled = cancelled;
                final String fErr = err;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (fDone && dlg.isShowing()) {
                            // Đã giao APK cho hệ thống: hộp xác nhận cài đặt của Android sẽ hiện (hoặc cài thẳng nếu
                            // hệ thống cho phép). Cài xong tiến trình app bị thay thế, nên dặn người dùng mở lại app.
                            installing[0] = true;
                            bar.setIndeterminate(false);
                            bar.setProgress(100);
                            detail.setText(R.string.upd_installing);
                            nb.setText(R.string.close);
                            nb.setEnabled(true);
                            return;
                        }
                        try {
                            dlg.dismiss();
                        } catch (RuntimeException ignored) {
                            // Activity đã đóng
                        }
                        if (!fDone && !fCancelled && fErr != null && !a.isFinishing()) {
                            message(a, a.getString(R.string.upd_failed, fErr));
                        }
                    }
                });
            }
        }, "update-download").start();
    }

    /** Người dùng bấm Hủy khi đang tải. */
    private static final class CancelledException extends IOException {
        private static final long serialVersionUID = 1L;
    }

    /** Lưu phiên làm việc trước khi hệ thống cài đè (cài thẳng không qua hộp xác nhận thì app bị tắt ngay). */
    private static void prepareForInstall(final Activity a) {
        if (!(a instanceof MainActivity)) return;
        final CountDownLatch gate = new CountDownLatch(1);
        a.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    ((MainActivity) a).flushSession();
                } catch (RuntimeException ignored) {
                    // không lưu được thì vẫn cài tiếp
                } finally {
                    gate.countDown();
                }
            }
        });
        try {
            gate.await(4, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String megabytes(long bytes) {
        return String.format(Locale.getDefault(), "%.1f", bytes / 1048576.0);
    }

    /**
     * Ghi thẳng APK vào phiên cài đặt (không lưu ra file tạm), xong thì commit để hệ thống hiện hộp xác nhận.
     * Android 12+: xin cài không cần xác nhận lại nếu app là bên đã cài bản hiện tại (hệ thống tự quyết định; nếu
     * không đủ điều kiện thì vẫn hiện hộp xác nhận như bình thường).
     */
    private static void stream(final Activity a, Latest l, final ProgressBar bar, final TextView detail,
                               AtomicBoolean cancel) throws Exception {
        PackageInstaller pi = a.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(a.getPackageName());
        if (l.size > 0) sp.setSize(l.size);
        if (Build.VERSION.SDK_INT >= 31) {
            sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = pi.createSession(sp);
        PackageInstaller.Session s = pi.openSession(id);
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(l.url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "TextEdit-Updater");
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            final long total = l.size > 0 ? l.size : c.getContentLength();
            InputStream in = c.getInputStream();
            OutputStream out = s.openWrite("textedit.apk", 0, total > 0 ? total : -1);
            byte[] buf = new byte[32768];
            long done = 0;
            int lastPct = -1;
            int n;
            while ((n = in.read(buf)) > 0) {
                if (cancel.get()) throw new CancelledException();
                out.write(buf, 0, n);
                done += n;
                final long fDone = done;
                final int pct = total > 0 ? (int) Math.min(100, done * 100 / total) : -1;
                if (pct != lastPct) {
                    lastPct = pct;
                    a.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (pct >= 0) {
                                bar.setIndeterminate(false);
                                bar.setProgress(pct);
                                detail.setText(a.getString(R.string.upd_dl_detail, pct, megabytes(fDone),
                                        megabytes(total)));
                            } else {
                                detail.setText(megabytes(fDone) + " MB");
                            }
                        }
                    });
                }
            }
            s.fsync(out);
            out.close();
            in.close();
            if (cancel.get()) throw new CancelledException();

            prepareForInstall(a);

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
