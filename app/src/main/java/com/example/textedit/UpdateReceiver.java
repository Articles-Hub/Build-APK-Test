package com.example.textedit;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** Nhận kết quả từ PackageInstaller: hiện hộp xác nhận cài đặt của hệ thống, hoặc báo lỗi. */
public class UpdateReceiver extends BroadcastReceiver {

    @SuppressWarnings("deprecation")
    @Override
    public void onReceive(Context c, Intent i) {
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = (Intent) i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(confirm);
            }
        } else if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
            // STATUS_FAILURE_ABORTED = người dùng tự bấm Hủy ở hộp xác nhận của hệ thống: không báo lỗi (lần vào app sau sẽ hỏi lại).
            String m = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            Toast.makeText(c, c.getString(R.string.upd_failed, m == null ? String.valueOf(status) : m),
                    Toast.LENGTH_LONG).show();
        }
    }
}
