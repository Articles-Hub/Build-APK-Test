package com.example.textedit;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bảng "Cập nhật repo": con bot quét thư mục liên kết, so với repo rồi liệt kê mọi thay đổi (thêm / sửa / xoá / đổi tên)
 * với ô tick chọn. Bấm Cập nhật để bot làm lần lượt từng thay đổi (mỗi thay đổi một commit), từng dòng hiện trạng thái;
 * nút Dừng chặn ngay yêu cầu đang chạy. Lỗi kỹ thuật dừng cả đợt và nói rõ nguyên nhân; chạy lại sẽ làm tiếp phần còn thiếu.
 */
final class GitChangesDialog {

    private enum Phase { LOADING, READY, RUNNING, DONE, FAILED }

    private final BotUi ui;
    private final GitLink link;
    private final String onlyRel;
    private final boolean autoRun;
    private final Runnable onClosed;

    private Dialog dialog;
    private boolean dismissed;
    private Phase phase = Phase.LOADING;
    private GitHost loadHost;
    private GitSync.Runner runner;
    private GitSync.Plan plan;
    private GitSync.Manifest man;
    private File manFile;
    private List<GitSync.Change> shown = new ArrayList<>();
    private final Map<GitSync.Change, GitSync.State> states = new IdentityHashMap<>();
    private final Map<GitSync.Change, String> infos = new IdentityHashMap<>();
    private int total;
    private int finished;
    private boolean stopping;
    private String failMsg = "";
    private String resultMsg = "";
    private int resultColor;

    private LinearLayout loadingBox;
    private LinearLayout failBox;
    private LinearLayout emptyBox;
    private LinearLayout notesBox;
    private LinearLayout summaryBar;
    private LinearLayout progressBox;
    private LinearLayout msgBox;
    private LinearLayout btnBar;
    private TextView failText;
    private TextView emptyText;
    private TextView summaryText;
    private TextView progressText;
    private ProgressBar bar;
    private ListView listView;
    private BaseAdapter adapter;
    private EditText msgField;
    private String savedMsg = "";

    /**
     * onlyRel: đường dẫn (trong thư mục liên kết) của file vừa lưu — chỉ thay đổi của file đó được chọn sẵn; null = chọn
     * theo mặc định. autoRun: chạy ngay khi đã có thay đổi được chọn (luồng "Lưu và cập nhật"), không chờ bấm Cập nhật.
     */
    static void show(Activity act, GitLink link, String onlyRel, boolean autoRun, Runnable onClosed) {
        new GitChangesDialog(act, link, onlyRel, autoRun, onClosed).open();
    }

    /** Đường dẫn tương đối của file so với thư mục liên kết ("a/b.txt"), hoặc null nếu file nằm ngoài thư mục đó. */
    static String relativeTo(GitLink link, File file) {
        if (!link.contains(file)) return null;
        String root = GitLink.canon(link.dir());
        String p = GitLink.canon(file);
        String rel = p.length() > root.length() ? p.substring(root.length()).replace(File.separatorChar, '/') : "";
        while (rel.startsWith("/")) rel = rel.substring(1);
        return rel.isEmpty() ? null : rel;
    }

    private GitChangesDialog(Activity act, GitLink link, String onlyRel, boolean autoRun, Runnable onClosed) {
        this.ui = new BotUi(act);
        this.link = link;
        this.onlyRel = onlyRel;
        this.autoRun = autoRun;
        this.onClosed = onClosed;
    }

    // ---------------------------------------------------------------- dựng giao diện

    private void open() {
        dialog = ui.newDialog();
        LinearLayout col = new LinearLayout(ui.act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(ui.header(ui.str(R.string.chg_title), link.title(), new Runnable() {
            @Override
            public void run() {
                onBack();
            }
        }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        notesBox = new LinearLayout(ui.act);
        notesBox.setOrientation(LinearLayout.VERTICAL);
        notesBox.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), 0);
        col.addView(notesBox);

        summaryBar = new LinearLayout(ui.act);
        summaryBar.setOrientation(LinearLayout.HORIZONTAL);
        summaryBar.setGravity(Gravity.CENTER_VERTICAL);
        summaryBar.setPadding(ui.dp(16), ui.dp(6), ui.dp(8), ui.dp(2));
        summaryText = ui.text("", 13, ui.dim, true);
        summaryBar.addView(summaryText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        summaryBar.addView(textButton(R.string.chg_select_all, new Runnable() {
            @Override
            public void run() {
                selectAll(true);
            }
        }));
        summaryBar.addView(textButton(R.string.chg_select_none, new Runnable() {
            @Override
            public void run() {
                selectAll(false);
            }
        }));
        col.addView(summaryBar);

        FrameLayout center = new FrameLayout(ui.act);
        listView = new ListView(ui.act);
        listView.setDivider(null);
        listView.setSelector(android.R.color.transparent);
        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size();
            }

            @Override
            public Object getItem(int i) {
                return shown.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View convert, ViewGroup parent) {
                return rowView(shown.get(i));
            }
        };
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                toggle(shown.get(pos));
            }
        });
        center.addView(listView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        loadingBox = centered();
        loadingBox.addView(new ProgressBar(ui.act));
        TextView lt = ui.text(ui.str(R.string.chg_checking), 14, ui.dim, false);
        lt.setGravity(Gravity.CENTER);
        lt.setPadding(0, ui.dp(12), 0, 0);
        loadingBox.addView(lt);
        center.addView(loadingBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        failBox = centered();
        failText = ui.text("", 14.5f, ui.fg, false);
        failText.setGravity(Gravity.CENTER);
        failBox.addView(failText);
        center.addView(failBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        emptyBox = centered();
        emptyBox.addView(ui.icon(R.drawable.ic_check, 56, BotUi.GREEN));
        emptyText = ui.text("", 15, ui.fg, false);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(0, ui.dp(10), 0, 0);
        emptyBox.addView(emptyText);
        center.addView(emptyBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        col.addView(center, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        col.addView(ui.divider());
        progressBox = new LinearLayout(ui.act);
        progressBox.setOrientation(LinearLayout.VERTICAL);
        progressBox.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), 0);
        bar = new ProgressBar(ui.act, null, android.R.attr.progressBarStyleHorizontal);
        bar.setProgressTintList(ColorStateList.valueOf(BotUi.TEAL));
        progressBox.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(8)));
        progressText = ui.text("", 13.5f, ui.fg, true);
        progressText.setPadding(0, ui.dp(8), 0, 0);
        progressBox.addView(progressText);
        col.addView(progressBox);

        msgBox = new LinearLayout(ui.act);
        msgBox.setOrientation(LinearLayout.VERTICAL);
        msgBox.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), 0);
        msgField = ui.field(ui.str(R.string.chg_msg_hint), false);
        msgBox.addView(msgField);
        col.addView(msgBox);

        btnBar = new LinearLayout(ui.act);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        col.addView(btnBar);

        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface d) {
                dismissed = true;
                if (loadHost != null) loadHost.abort();
                if (onClosed != null) onClosed.run();
            }
        });
        refresh();
        ui.present(dialog, col, new Runnable() {
            @Override
            public void run() {
                onBack();
            }
        });
        load();
    }

    private LinearLayout centered() {
        LinearLayout l = new LinearLayout(ui.act);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setPadding(ui.dp(28), ui.dp(20), ui.dp(28), ui.dp(20));
        return l;
    }

    private TextView textButton(int label, final Runnable click) {
        TextView t = ui.text(ui.str(label), 13, BotUi.TEAL, true);
        t.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                click.run();
            }
        });
        return t;
    }

    private void onBack() {
        if (phase == Phase.RUNNING) {
            askStop();
        } else {
            dialog.dismiss();
        }
    }

    // ---------------------------------------------------------------- nạp và lập kế hoạch

    private void fail(String msg) {
        phase = Phase.FAILED;
        failMsg = msg;
        refresh();
    }

    private void load() {
        phase = Phase.LOADING;
        plan = null;
        shown = new ArrayList<>();
        states.clear();
        infos.clear();
        refresh();
        final File root = link.dir();
        if (!root.isDirectory()) {
            fail(ui.str(R.string.chg_missing_folder, root.getAbsolutePath()));
            return;
        }
        final GitHost host;
        try {
            host = link.host();
        } catch (RuntimeException e) {
            fail(ui.errorText(e));
            return;
        }
        loadHost = host;
        final File mf = GitLinks.manifestFile(ui.act, link.id);
        Net.run(new Net.Task<Object[]>() {
            @Override
            public Object[] call() throws Exception {
                GitRemote remote = host.remote(link.repo, link.branch, link.prefix);
                GitRemote.Tree tree = remote.tree();
                GitSync.Scan scan = GitSync.scan(root, null);
                GitSync.Manifest m = GitSync.Manifest.load(mf);
                GitSync.Plan p = GitSync.plan(scan, m, tree);
                if (GitSync.applySilent(m, p)) {
                    try {
                        m.save(mf);
                    } catch (IOException ignored) {
                        // sổ chỉ là bộ nhớ đệm: lần sau bot tự nhận lại từ repo
                    }
                }
                return new Object[]{p, m};
            }
        }, new Net.Done<Object[]>() {
            @Override
            public void done(Object[] res, Exception err) {
                loadHost = null;
                if (dismissed) return;
                if (err != null) {
                    boolean local = err instanceof IOException && !(err instanceof GitException);
                    fail(local ? ui.str(R.string.chg_unreadable) : ui.errorText(err));
                    return;
                }
                plan = (GitSync.Plan) res[0];
                man = (GitSync.Manifest) res[1];
                manFile = mf;
                prepare();
            }
        });
    }

    private boolean isOnly(GitSync.Change c) {
        return onlyRel != null && (onlyRel.equals(c.path) || onlyRel.equals(c.from));
    }

    private void prepare() {
        if (onlyRel != null) {
            for (GitSync.Change c : plan.changes) c.checked = c.checked && isOnly(c);
        }
        shown = new ArrayList<>(plan.changes);
        phase = Phase.READY;
        if (autoRun && !GitSync.selected(plan).isEmpty()) {
            startRun();
            return;
        }
        refresh();
    }

    // ---------------------------------------------------------------- chọn

    private int selectedCount() {
        int n = 0;
        for (GitSync.Change c : shown) {
            if (c.checked) n++;
        }
        return n;
    }

    private void toggle(GitSync.Change c) {
        if (phase != Phase.READY) return;
        c.checked = !c.checked;
        if (c.checked && c.conflict) ui.toast(ui.str(R.string.chg_conflict_note));
        refresh();
    }

    /** "Chọn tất cả" không bao giờ tự tick các thay đổi xung đột (có thể ghi đè công việc của người khác). */
    private void selectAll(boolean on) {
        if (phase != Phase.READY) return;
        for (GitSync.Change c : shown) c.checked = on && !c.conflict;
        refresh();
    }

    // ---------------------------------------------------------------- chạy

    private void confirmRun() {
        List<GitSync.Change> sel = GitSync.selected(plan);
        if (sel.isEmpty()) {
            ui.toast(ui.str(R.string.chg_nothing_selected));
            return;
        }
        Map<GitSync.Kind, Integer> n = GitSync.counts(sel);
        String msg = ui.str(R.string.chg_confirm_msg, link.title()) + "\n\n"
                + ui.str(R.string.chg_counts, n.get(GitSync.Kind.ADD), n.get(GitSync.Kind.MOD), n.get(GitSync.Kind.DEL),
                n.get(GitSync.Kind.MOVE));
        if (n.get(GitSync.Kind.DEL) > 0) msg += "\n\n" + ui.str(R.string.chg_confirm_del, n.get(GitSync.Kind.DEL));
        ui.confirm(ui.str(R.string.chg_confirm_title), msg, ui.str(R.string.upd_button), ui.str(R.string.cancel), new Runnable() {
            @Override
            public void run() {
                startRun();
            }
        });
    }

    private void startRun() {
        final List<GitSync.Change> sel = GitSync.selected(plan);
        if (sel.isEmpty()) return;
        final GitHost host;
        final GitRemote remote;
        try {
            host = link.host();
            remote = host.remote(link.repo, link.branch, link.prefix);
        } catch (RuntimeException e) {
            fail(ui.errorText(e));
            return;
        }
        if (msgField != null) savedMsg = msgField.getText().toString();
        final GitSync.Runner r = new GitSync.Runner(remote, link.dir(), man, savedMsg, new Runnable() {
            @Override
            public void run() {
                try {
                    man.save(manFile);
                } catch (IOException ignored) {
                    // không lưu được sổ: lần sau bot nhận lại từ repo
                }
            }
        });
        runner = r;
        stopping = false;
        shown = new ArrayList<>(sel);
        states.clear();
        infos.clear();
        total = sel.size();
        finished = 0;
        phase = Phase.RUNNING;
        refresh();
        Net.run(new Net.Task<GitSync.Result>() {
            @Override
            public GitSync.Result call() {
                return r.run(sel, new GitSync.Listener() {
                    @Override
                    public void onStep(int index, int tot, final GitSync.Change change, final GitSync.State state, final String info) {
                        ui.act.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                onStepUi(change, state, info);
                            }
                        });
                    }
                });
            }
        }, new Net.Done<GitSync.Result>() {
            @Override
            public void done(GitSync.Result res, Exception err) {
                runner = null;
                stopping = false;
                if (dismissed) return;
                finishRun(res, err);
            }
        });
    }

    private void onStepUi(GitSync.Change c, GitSync.State st, String info) {
        if (dismissed) return;
        states.put(c, st);
        if (info != null) infos.put(c, info);
        if (st != GitSync.State.RUNNING) finished++;
        refresh();
    }

    private void finishRun(GitSync.Result res, Exception err) {
        phase = Phase.DONE;
        if (err != null || res == null) {
            resultMsg = ui.errorText(err);
            resultColor = BotUi.RED;
        } else if (res.aborted) {
            GitException ge = new GitException(res.errorCode < 0 ? 0 : res.errorCode, res.error);
            resultMsg = ui.str(R.string.chg_aborted, ui.errorText(ge));
            resultColor = BotUi.RED;
        } else if (res.stopped) {
            resultMsg = ui.str(R.string.chg_stopped, res.ok, res.skipped + res.failed);
            resultColor = BotUi.AMBER;
        } else if (res.failed > 0) {
            resultMsg = ui.str(R.string.chg_done_part, res.ok, res.failed);
            resultColor = BotUi.AMBER;
        } else {
            resultMsg = ui.str(R.string.chg_done_ok, res.ok);
            resultColor = BotUi.GREEN;
        }
        if (res != null && res.ok > 0) {
            GitLink fresh = GitLinks.find(ui.act, link.id);
            if (fresh != null) {
                fresh.lastSync = System.currentTimeMillis();
                GitLinks.put(ui.act, fresh);
            }
        }
        refresh();
    }

    private void askStop() {
        ui.confirm(ui.str(R.string.chg_stop_q), ui.str(R.string.chg_stop_msg), ui.str(R.string.chg_stop),
                ui.str(R.string.chg_keep_going), new Runnable() {
                    @Override
                    public void run() {
                        final GitSync.Runner r = runner;
                        if (r == null || phase != Phase.RUNNING || stopping) return;
                        stopping = true;
                        refresh();
                        // ngắt kết nối mạng ở luồng nền, không làm nghẽn luồng giao diện
                        Net.run(new Net.Task<Object>() {
                            @Override
                            public Object call() {
                                r.stop();
                                return null;
                            }
                        }, new Net.Done<Object>() {
                            @Override
                            public void done(Object o, Exception e) {
                                // kết quả thật do luồng chạy báo về
                            }
                        });
                    }
                });
    }

    // ---------------------------------------------------------------- hiển thị

    private void refresh() {
        boolean ready = phase == Phase.READY;
        boolean running = phase == Phase.RUNNING;
        boolean done = phase == Phase.DONE;
        loadingBox.setVisibility(phase == Phase.LOADING ? View.VISIBLE : View.GONE);
        failBox.setVisibility(phase == Phase.FAILED ? View.VISIBLE : View.GONE);
        failText.setText(failMsg);
        boolean rows = (ready || running || done) && !shown.isEmpty();
        listView.setVisibility(rows ? View.VISIBLE : View.GONE);
        emptyBox.setVisibility((ready || done) && shown.isEmpty() ? View.VISIBLE : View.GONE);
        emptyText.setText(onlyRel != null && ready ? R.string.chg_none_file : R.string.chg_none);

        notesBox.removeAllViews();
        if (ready && plan != null) {
            if (plan.tooMany) note(ui.str(R.string.chg_many), BotUi.RED);
            if (plan.wiped) note(ui.str(R.string.chg_wipe), BotUi.AMBER);
            if (plan.remoteUnknown) note(ui.str(R.string.chg_unknown_remote), BotUi.AMBER);
            if (!plan.skipped.isEmpty()) note(ui.str(R.string.chg_big, plan.skipped.size()), 0);
            if (onlyRel != null && !shown.isEmpty()) {
                boolean has = false;
                for (GitSync.Change c : shown) has |= isOnly(c);
                if (!has) note(ui.str(R.string.chg_none_file), 0);
            }
        }
        notesBox.setVisibility(notesBox.getChildCount() > 0 ? View.VISIBLE : View.GONE);

        summaryBar.setVisibility(ready && !shown.isEmpty() ? View.VISIBLE : View.GONE);
        summaryText.setText(ui.str(R.string.chg_summary, shown.size(), selectedCount()));

        progressBox.setVisibility(running || done ? View.VISIBLE : View.GONE);
        bar.setVisibility(running ? View.VISIBLE : View.GONE);
        bar.setMax(Math.max(1, total));
        bar.setProgress(finished);
        if (running) {
            progressText.setText(ui.str(stopping ? R.string.chg_stopping : R.string.chg_running, finished, total));
            progressText.setTextColor(ui.fg);
        } else if (done) {
            progressText.setText(resultMsg);
            progressText.setTextColor(resultColor);
        }
        msgBox.setVisibility(ready && !shown.isEmpty() ? View.VISIBLE : View.GONE);

        String key = phase + ":" + stopping + ":" + (selectedCount() > 0);
        if (!key.equals(btnKey)) {
            btnKey = key;
            rebuildButtons();
        }
        adapter.notifyDataSetChanged();
    }

    private String btnKey = "";

    private void rebuildButtons() {
        btnBar.removeAllViews();
        TextView close = ui.button(ui.str(R.string.close), false, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                dialog.dismiss();
            }
        });
        TextView primary = null;
        switch (phase) {
            case READY:
                primary = ui.button(ui.str(R.string.upd_button), true, BotUi.TEAL, new Runnable() {
                    @Override
                    public void run() {
                        confirmRun();
                    }
                });
                BotUi.enable(primary, selectedCount() > 0);
                break;
            case RUNNING:
                close = null;
                primary = ui.button(ui.str(stopping ? R.string.chg_stopping : R.string.chg_stop), true, BotUi.RED, new Runnable() {
                    @Override
                    public void run() {
                        askStop();
                    }
                });
                BotUi.enable(primary, !stopping);
                break;
            case DONE:
            case FAILED:
                primary = ui.button(ui.str(R.string.chg_recheck), true, BotUi.TEAL, new Runnable() {
                    @Override
                    public void run() {
                        load();
                    }
                });
                break;
            default:
                break;
        }
        if (close != null) btnBar.addView(close, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (primary != null) {
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, close != null ? 1.4f : 1f);
            if (close != null) pp.leftMargin = ui.dp(10);
            btnBar.addView(primary, pp);
        }
    }

    /** Dòng cảnh báo / ghi chú (màu 0 = chữ xám thường). */
    private void note(String s, int color) {
        TextView t = ui.text(s, 13, color == 0 ? ui.dim : ui.fg, false);
        t.setLineSpacing(0, 1.1f);
        t.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(ui.dp(10));
        g.setColor(color == 0 ? (ui.dark ? 0x22FFFFFF : 0x0F000000) : (color & 0x00FFFFFF) | (ui.dark ? 0x33000000 : 0x22000000));
        if (color != 0) g.setStroke(Math.max(1, ui.dp(1)), color);
        t.setBackground(g);
        notesBox.addView(t, ui.wrapLp(0, 0, 0, 6));
    }

    private int kindColor(GitSync.Kind k) {
        switch (k) {
            case ADD:
                return BotUi.GREEN;
            case MOD:
                return BotUi.BLUE;
            case DEL:
                return BotUi.RED;
            default:
                return 0xFF7B1FA2;
        }
    }

    private String kindLabel(GitSync.Kind k) {
        switch (k) {
            case ADD:
                return ui.str(R.string.chg_k_add);
            case MOD:
                return ui.str(R.string.chg_k_mod);
            case DEL:
                return ui.str(R.string.chg_k_del);
            default:
                return ui.str(R.string.chg_k_move);
        }
    }

    private View rowView(GitSync.Change c) {
        LinearLayout row = new LinearLayout(ui.act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(10), ui.dp(8), ui.dp(12), ui.dp(8));

        if (phase == Phase.READY) {
            CheckBox cb = new CheckBox(ui.act);
            cb.setChecked(c.checked);
            cb.setButtonTintList(ColorStateList.valueOf(BotUi.TEAL));
            cb.setClickable(false);
            cb.setFocusable(false);
            row.addView(cb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        LinearLayout mid = new LinearLayout(ui.act);
        mid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mp.leftMargin = ui.dp(phase == Phase.READY ? 4 : 6);
        row.addView(mid, mp);

        LinearLayout top = new LinearLayout(ui.act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(ui.chip(kindLabel(c.kind), kindColor(c.kind)));
        String shownPath = c.virtual ? c.path.substring(0, Math.max(0, c.path.length() - GitSync.KEEP.length() - 1)) + "/" : c.path;
        TextView p = ui.text(shownPath, 14.5f, ui.fg, false);
        p.setSingleLine(true);
        p.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pp.leftMargin = ui.dp(8);
        top.addView(p, pp);
        mid.addView(top);
        if (c.kind == GitSync.Kind.MOVE) {
            TextView from = ui.text("\u2190 " + c.from, 12, ui.dim, false);
            from.setSingleLine(true);
            from.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            mid.addView(from);
        }
        if (c.virtual) mid.addView(ui.text(ui.str(R.string.chg_empty_folder), 12, ui.dim, false));
        if (c.conflict) {
            TextView w = ui.text("\u26A0 " + ui.str(R.string.chg_conflict), 12, BotUi.AMBER, true);
            mid.addView(w);
        }
        String info = infos.get(c);
        if (info != null && states.get(c) == GitSync.State.FAILED) {
            TextView e = ui.text(info, 12, BotUi.RED, false);
            e.setMaxLines(3);
            e.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(e);
        }

        if (phase != Phase.READY) {
            FrameLayout st = new FrameLayout(ui.act);
            GitSync.State s = states.get(c);
            if (s == GitSync.State.RUNNING) {
                ProgressBar pb = new ProgressBar(ui.act, null, android.R.attr.progressBarStyleSmall);
                st.addView(pb, new FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER));
            } else {
                String g = s == null ? "\u00B7" : s == GitSync.State.OK ? "\u2713" : s == GitSync.State.FAILED ? "\u2717" : "\u2013";
                int col = s == null ? ui.dim : s == GitSync.State.OK ? BotUi.GREEN : s == GitSync.State.FAILED ? BotUi.RED : BotUi.AMBER;
                TextView t = ui.text(g, 20, col, true);
                t.setTypeface(Typeface.DEFAULT_BOLD);
                t.setGravity(Gravity.CENTER);
                st.addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ui.dp(28), ui.dp(28));
            sp.leftMargin = ui.dp(6);
            row.addView(st, sp);
        }
        return row;
    }
}
