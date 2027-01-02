package com.example.textedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Chọn một thư mục trên máy: danh sách thư mục con, hàng ".." đi lên, nút tạo thư mục mới và nút "Dùng thư mục này".
 * Dùng để chọn thư mục nguồn cho con bot GitHub/GitLab.
 */
final class FolderPicker {

    interface Callback {
        void onPick(File dir);
    }

    private final BotUi ui;
    private final Callback cb;
    private File cur;
    private Dialog dialog;
    private TextView pathView;
    private TextView infoView;
    private TextView useBtn;
    private final List<File> rows = new ArrayList<>();
    private BaseAdapter adapter;

    static void show(Activity act, File start, Callback cb) {
        new FolderPicker(act, start, cb).open();
    }

    private FolderPicker(Activity act, File start, Callback cb) {
        this.ui = new BotUi(act);
        this.cb = cb;
        File s = start;
        while (s != null && !s.isDirectory()) s = s.getParentFile();
        this.cur = s != null ? s : LocalFiles.primary();
    }

    /** Thư mục gốc hệ thống hoặc con trực tiếp của nó ("/", "/storage"): quá rộng để đồng bộ. */
    static boolean tooBroad(File f) {
        File p = f.getParentFile();
        return p == null || p.getParentFile() == null;
    }

    private void open() {
        dialog = ui.newDialog();
        LinearLayout col = new LinearLayout(ui.act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(ui.header(ui.str(R.string.fp_title), null, new Runnable() {
            @Override
            public void run() {
                dialog.dismiss();
            }
        }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        pathView = ui.text("", 13, ui.dim, false);
        pathView.setSingleLine(true);
        pathView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        pathView.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(8));
        col.addView(pathView);
        col.addView(ui.divider());

        infoView = ui.text("", 14, ui.dim, false);
        infoView.setGravity(Gravity.CENTER);
        infoView.setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(24));
        col.addView(infoView);

        ListView list = new ListView(ui.act);
        list.setDivider(null);
        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return rows.size();
            }

            @Override
            public Object getItem(int i) {
                return rows.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View convert, ViewGroup parent) {
                return rowView(rows.get(i));
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                File f = rows.get(pos);
                go(f);
            }
        });
        col.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        col.addView(ui.divider());
        LinearLayout bar = new LinearLayout(ui.act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        TextView mk = ui.button(ui.str(R.string.fb_new_folder), false, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                newFolder();
            }
        });
        bar.addView(mk, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        useBtn = ui.button(ui.str(R.string.fp_use), true, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                if (!cur.isDirectory() || tooBroad(cur)) return;
                dialog.dismiss();
                cb.onPick(cur);
            }
        });
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        up.leftMargin = ui.dp(10);
        bar.addView(useBtn, up);
        col.addView(bar);

        refresh();
        ui.present(dialog, col, null);
    }

    /** Hàng thư mục (null trong danh sách không dùng; hàng ".." là thư mục cha). */
    private View rowView(final File f) {
        LinearLayout row = new LinearLayout(ui.act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        boolean up = f.equals(cur.getParentFile());
        row.addView(ui.icon(R.drawable.ic_folder, 24, up ? ui.dim : BotUi.TEAL));
        TextView t = ui.text(up ? ".." : f.getName(), 15.5f, ui.fg, false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = ui.dp(14);
        row.addView(t, tp);
        return row;
    }

    private void go(File f) {
        if (f != null && f.isDirectory()) {
            cur = f;
            refresh();
        }
    }

    private void refresh() {
        pathView.setText(cur.getAbsolutePath());
        rows.clear();
        File parent = cur.getParentFile();
        if (parent != null) rows.add(parent);
        File[] kids = cur.listFiles(new java.io.FileFilter() {
            @Override
            public boolean accept(File f) {
                return f.isDirectory() && !f.getName().startsWith(".");
            }
        });
        if (kids == null) {
            infoView.setText(R.string.fp_unreadable);
            infoView.setVisibility(View.VISIBLE);
        } else {
            Arrays.sort(kids, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return a.getName().toLowerCase(Locale.getDefault()).compareTo(b.getName().toLowerCase(Locale.getDefault()));
                }
            });
            rows.addAll(Arrays.asList(kids));
            infoView.setText(R.string.fp_empty);
            infoView.setVisibility(kids.length == 0 ? View.VISIBLE : View.GONE);
        }
        BotUi.enable(useBtn, cur.isDirectory() && cur.canRead() && !tooBroad(cur));
        adapter.notifyDataSetChanged();
    }

    private void newFolder() {
        final EditText in = ui.field(ui.str(R.string.fb_folder_name), false);
        new AlertDialog.Builder(ui.act)
                .setTitle(R.string.fb_new_folder)
                .setView(in)
                .setPositiveButton(R.string.done, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        String n = in.getText().toString().trim();
                        if (n.isEmpty() || n.equals(".") || n.equals("..") || n.indexOf('/') >= 0 || n.indexOf('\\') >= 0) {
                            ui.toast(ui.str(R.string.fp_bad_name));
                            return;
                        }
                        File f = new File(cur, n);
                        if (!f.isDirectory() && !f.mkdir()) {
                            ui.toast(ui.str(R.string.fp_mkdir_failed));
                            return;
                        }
                        go(f);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
