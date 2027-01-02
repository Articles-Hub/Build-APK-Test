package com.example.textedit;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Trình kết nối 4 bước: (1) tài khoản + token, (2) chọn hoặc tạo repo, (3) nhánh + thư mục trong repo + thư mục trên máy,
 * (4) xác nhận. Mọi bước có chữ hướng dẫn ngắn, nút Dán token và nút mở sẵn trang tạo token. Token chỉ được lưu trong
 * bộ nhớ riêng của app.
 */
final class GitWizard {

    interface Done {
        void onDone(GitLink link, boolean created);
    }

    private final BotUi ui;
    private final Done done;
    private final GitLink edit;
    private final File defaultDir;

    private String provider = GitApi.GITHUB;
    private String base = GitApi.GITLAB_DEFAULT;
    private String token = "";
    private String user = "";
    private List<GitHost.Repo> repos = new ArrayList<>();
    private String repo = "";
    private String branch = "main";
    private String prefix = "";
    private File dir;
    private boolean ask = true;
    private boolean priv = true;
    private String manual = "";
    private String newName = "";
    private int step;

    private Dialog dialog;
    private boolean dismissed;
    private boolean busy;
    private GitHost pending;
    private LinearLayout page;
    private FrameLayout busyLayer;
    private TextView busyText;
    private TextView backBtn;
    private TextView nextBtn;
    private LinearLayout titleHolder;
    private View headerView;

    private EditText etServer;
    private EditText etToken;
    private EditText etManual;
    private EditText etNew;
    private EditText etBranch;
    private EditText etPrefix;
    private final List<View> repoRows = new ArrayList<>();

    /** existing = liên kết đang sửa (null = tạo mới); defaultDir = thư mục gợi ý cho bước 3. */
    static void show(Activity act, GitLink existing, File defaultDir, Done done) {
        new GitWizard(act, existing, defaultDir, done).open();
    }

    private GitWizard(Activity act, GitLink existing, File defaultDir, Done done) {
        this.ui = new BotUi(act);
        this.edit = existing;
        this.defaultDir = defaultDir;
        this.done = done;
        if (existing != null) {
            provider = existing.provider;
            if (!existing.base.isEmpty()) base = existing.base;
            token = existing.token;
            repo = existing.repo;
            branch = existing.branch;
            prefix = existing.prefix;
            dir = existing.dir();
            ask = existing.ask;
            step = 2;
        } else {
            File d = defaultDir;
            if (d == null || !d.isDirectory()) d = LocalFiles.workspace();
            if (d == null || !d.isDirectory()) d = LocalFiles.primary();
            dir = d;
        }
    }

    private boolean gitlab() {
        return GitApi.GITLAB.equals(provider);
    }

    // ---------------------------------------------------------------- khung

    private void open() {
        dialog = ui.newDialog();
        LinearLayout col = new LinearLayout(ui.act);
        col.setOrientation(LinearLayout.VERTICAL);

        titleHolder = new LinearLayout(ui.act);
        titleHolder.setOrientation(LinearLayout.VERTICAL);
        col.addView(titleHolder, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout bodyFrame = new FrameLayout(ui.act);
        ScrollView scroll = new ScrollView(ui.act);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setFillViewport(true);
        page = new LinearLayout(ui.act);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(24));
        scroll.addView(page, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bodyFrame.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        busyLayer = new FrameLayout(ui.act);
        busyLayer.setBackgroundColor(ui.dark ? 0xCC000000 : 0xCCFFFFFF);
        busyLayer.setClickable(true);
        busyLayer.setVisibility(View.GONE);
        LinearLayout bc = new LinearLayout(ui.act);
        bc.setOrientation(LinearLayout.VERTICAL);
        bc.setGravity(Gravity.CENTER);
        bc.addView(new ProgressBar(ui.act));
        busyText = ui.text("", 14, ui.fg, false);
        busyText.setGravity(Gravity.CENTER);
        busyText.setPadding(ui.dp(24), ui.dp(12), ui.dp(24), 0);
        bc.addView(busyText);
        busyLayer.addView(bc, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        bodyFrame.addView(busyLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        col.addView(bodyFrame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        col.addView(ui.divider());
        LinearLayout bar = new LinearLayout(ui.act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        backBtn = ui.button(ui.str(R.string.wiz_back), false, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                back();
            }
        });
        bar.addView(backBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        nextBtn = ui.button(ui.str(R.string.wiz_next), true, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                next();
            }
        });
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
        np.leftMargin = ui.dp(10);
        bar.addView(nextBtn, np);
        col.addView(bar);

        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface d) {
                dismissed = true;
                if (pending != null) pending.abort();
            }
        });
        render();
        ui.present(dialog, col, new Runnable() {
            @Override
            public void run() {
                back();
            }
        });
    }

    private void setBusy(boolean on, int msgRes) {
        busy = on;
        busyLayer.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) busyText.setText(msgRes);
        BotUi.enable(nextBtn, !on);
        BotUi.enable(backBtn, !on);
    }

    private int lastStep() {
        return 3;
    }

    private void render() {
        collect();
        page.removeAllViews();
        repoRows.clear();
        titleHolder.removeAllViews();
        String title = ui.str(R.string.wiz_title);
        String sub = ui.str(R.string.wiz_step, step + 1, lastStep() + 1) + " · " + stepTitle();
        headerView = ui.header(title, sub, new Runnable() {
            @Override
            public void run() {
                dialog.dismiss();
            }
        });
        titleHolder.addView(headerView);
        switch (step) {
            case 0:
                buildAccount();
                break;
            case 1:
                buildRepo();
                break;
            case 2:
                buildFolders();
                break;
            default:
                buildConfirm();
        }
        ((TextView) backBtn).setText(step == 0 || (edit != null && step == 2) ? R.string.cancel : R.string.wiz_back);
        ((TextView) nextBtn).setText(step == lastStep() ? R.string.wiz_finish : R.string.wiz_next);
    }

    private String stepTitle() {
        switch (step) {
            case 0:
                return ui.str(R.string.wiz_s1_title);
            case 1:
                return ui.str(R.string.wiz_s2_title);
            case 2:
                return ui.str(R.string.wiz_s3_title);
            default:
                return ui.str(R.string.wiz_s4_title);
        }
    }

    /** Đọc lại các ô nhập của bước hiện tại vào biến trạng thái (trước khi dựng lại hoặc chuyển bước). */
    private void collect() {
        if (etServer != null) base = etServer.getText().toString().trim();
        if (etToken != null) token = etToken.getText().toString().trim();
        if (etManual != null) manual = etManual.getText().toString().trim();
        if (etNew != null) newName = etNew.getText().toString().trim();
        if (etBranch != null) branch = etBranch.getText().toString().trim();
        if (etPrefix != null) prefix = etPrefix.getText().toString().trim();
        etServer = null;
        etToken = null;
        etManual = null;
        etNew = null;
        etBranch = null;
        etPrefix = null;
    }

    private void back() {
        if (busy) return;
        if (step == 0 || (edit != null && step == 2)) {
            dialog.dismiss();
            return;
        }
        collect();
        step--;
        render();
    }

    private void next() {
        if (busy) return;
        collect();
        switch (step) {
            case 0:
                verifyAccount();
                break;
            case 1:
                chooseRepo();
                break;
            case 2:
                checkFolders();
                break;
            default:
                finish();
        }
    }

    // ---------------------------------------------------------------- bước 1: tài khoản

    private View providerChip(String label, final String p) {
        boolean on = provider.equals(p);
        TextView t = ui.button(label, on, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                if (provider.equals(p)) return;
                collect();
                provider = p;
                repos = new ArrayList<>();
                user = "";
                repo = "";
                render();
            }
        });
        return t;
    }

    private void buildAccount() {
        LinearLayout chips = new LinearLayout(ui.act);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        View gh = providerChip(ui.str(R.string.drawer_github), GitApi.GITHUB);
        View gl = providerChip(ui.str(R.string.drawer_gitlab), GitApi.GITLAB);
        chips.addView(gh, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = ui.dp(10);
        chips.addView(gl, lp);
        page.addView(chips);
        page.addView(ui.spacer(14));

        if (gitlab()) {
            page.addView(ui.text(ui.str(R.string.wiz_server), 13, ui.dim, true));
            etServer = ui.field(GitApi.GITLAB_DEFAULT, false);
            etServer.setText(base);
            page.addView(etServer);
            page.addView(ui.spacer(10));
        }
        page.addView(ui.text(ui.str(R.string.wiz_token), 13, ui.dim, true));
        etToken = ui.field("", true);
        etToken.setText(token);
        page.addView(etToken);
        page.addView(ui.spacer(8));

        LinearLayout btns = new LinearLayout(ui.act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.addView(ui.button(ui.str(R.string.wiz_paste), false, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                String c = ui.clipboardText();
                if (c.isEmpty()) {
                    ui.toast(ui.str(R.string.wiz_clip_empty));
                } else if (etToken != null) {
                    etToken.setText(c);
                    etToken.setSelection(etToken.getText().length());
                }
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f);
        mp.leftMargin = ui.dp(10);
        btns.addView(ui.button(ui.str(R.string.wiz_make_token), false, BotUi.BLUE, new Runnable() {
            @Override
            public void run() {
                openTokenPage();
            }
        }), mp);
        page.addView(btns);
        page.addView(ui.spacer(14));
        page.addView(ui.hint(ui.str(gitlab() ? R.string.wiz_hint_gl : R.string.wiz_hint_gh)));
        page.addView(ui.spacer(10));
        page.addView(ui.hint(ui.str(R.string.wiz_token_safe)));
    }

    private GitHost makeHost() {
        return GitApi.host(provider, gitlab() ? base : "", token);
    }

    /** Địa chỉ máy chủ GitLab đã chuẩn hoá, hoặc null nếu ô nhập không hợp lệ (chỉ với GitLab). */
    private boolean baseOk() {
        if (!gitlab()) return true;
        String n = GitApi.normalizeBase(base);
        if (n == null) return false;
        base = n;
        return true;
    }

    private void openTokenPage() {
        collect();
        if (!baseOk()) {
            ui.toast(ui.str(R.string.wiz_bad_server));
            return;
        }
        ui.openUrl(makeHost().tokenUrl());
    }

    private void verifyAccount() {
        if (!baseOk()) {
            ui.toast(ui.str(R.string.wiz_bad_server));
            return;
        }
        if (token.isEmpty()) {
            ui.toast(ui.str(R.string.wiz_need_token));
            return;
        }
        final GitHost host = makeHost();
        pending = host;
        setBusy(true, R.string.wiz_checking);
        Net.run(new Net.Task<Object[]>() {
            @Override
            public Object[] call() throws Exception {
                String u = host.verify();
                List<GitHost.Repo> r = host.repos();
                return new Object[]{u, r};
            }
        }, new Net.Done<Object[]>() {
            @Override
            @SuppressWarnings("unchecked")
            public void done(Object[] res, Exception err) {
                pending = null;
                if (dismissed) return;
                setBusy(false, 0);
                if (err != null) {
                    ui.toast(ui.errorText(err));
                    return;
                }
                user = (String) res[0];
                repos = (List<GitHost.Repo>) res[1];
                step = 1;
                render();
            }
        });
    }

    // ---------------------------------------------------------------- bước 2: repo

    private void buildRepo() {
        page.addView(ui.text(ui.str(R.string.wiz_hello, user.isEmpty() ? "?" : user), 15, ui.fg, true));
        page.addView(ui.spacer(10));
        if (!repos.isEmpty()) {
            page.addView(ui.text(ui.str(R.string.wiz_repo_pick), 13, ui.dim, true));
            page.addView(ui.spacer(6));
            for (final GitHost.Repo r : repos) {
                View row = repoRow(r);
                repoRows.add(row);
                page.addView(row, ui.wrapLp(0, 0, 0, 6));
            }
        } else if (edit == null || !user.isEmpty()) {
            page.addView(ui.hint(ui.str(R.string.wiz_repo_none)));
        }
        page.addView(ui.spacer(10));
        page.addView(ui.text(ui.str(R.string.wiz_repo_manual), 13, ui.dim, true));
        etManual = ui.field(gitlab() ? "group/project" : "owner/repo", false);
        etManual.setText(manual);
        if (manual.isEmpty() && !repo.isEmpty() && !containsRepo(repo)) etManual.setText(repo);
        page.addView(etManual);
        page.addView(ui.spacer(18));

        LinearLayout box = ui.card();
        box.addView(ui.text(ui.str(R.string.wiz_repo_new), 14, ui.fg, true));
        box.addView(ui.spacer(4));
        etNew = ui.field(ui.str(R.string.wiz_repo_name), false);
        etNew.setText(newName);
        box.addView(etNew);
        final CheckBox cb = new CheckBox(ui.act);
        cb.setText(R.string.wiz_repo_private);
        cb.setTextColor(ui.fg);
        cb.setChecked(priv);
        cb.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                priv = on;
            }
        });
        box.addView(cb);
        box.addView(ui.button(ui.str(R.string.wiz_repo_create), false, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                createRepo();
            }
        }), ui.wrapLp(0, 6, 0, 0));
        page.addView(box);
        updateRepoSelection();
    }

    private boolean containsRepo(String name) {
        for (GitHost.Repo r : repos) {
            if (r.name.equals(name)) return true;
        }
        return false;
    }

    private View repoRow(final GitHost.Repo r) {
        LinearLayout row = new LinearLayout(ui.act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        row.setTag(r.name);
        TextView name = ui.text(r.name, 14.5f, ui.fg, false);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView br = ui.text(r.branch, 11.5f, ui.dim, false);
        br.setPadding(ui.dp(8), 0, ui.dp(8), 0);
        row.addView(br);
        row.addView(ui.chip(ui.str(r.priv ? R.string.wiz_repo_private_tag : R.string.wiz_repo_public_tag), r.priv ? BotUi.NAVY : BotUi.GREEN));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                repo = r.name;
                branch = r.branch;
                manual = "";
                if (etManual != null) etManual.setText("");
                updateRepoSelection();
            }
        });
        return row;
    }

    private void updateRepoSelection() {
        for (View v : repoRows) {
            boolean on = v.getTag().equals(repo);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(ui.dp(10));
            g.setColor(on ? (ui.dark ? 0x33009688 : 0x1F009688) : ui.card);
            g.setStroke(Math.max(1, ui.dp(on ? 2 : 1)), on ? BotUi.TEAL : ui.line);
            v.setBackground(g);
        }
    }

    private void createRepo() {
        collect();
        if (!GitApi.validNewRepoName(newName)) {
            ui.toast(ui.str(R.string.wiz_repo_bad_name));
            return;
        }
        final GitHost host = makeHost();
        pending = host;
        setBusy(true, R.string.wiz_checking);
        final String name = newName;
        final boolean isPriv = priv;
        Net.run(new Net.Task<GitHost.Repo>() {
            @Override
            public GitHost.Repo call() throws Exception {
                return host.create(name, isPriv);
            }
        }, new Net.Done<GitHost.Repo>() {
            @Override
            public void done(GitHost.Repo r, Exception err) {
                pending = null;
                if (dismissed) return;
                setBusy(false, 0);
                if (err != null) {
                    ui.toast(ui.errorText(err));
                    return;
                }
                repos.add(0, r);
                repo = r.name;
                branch = r.branch;
                manual = "";
                newName = "";
                ui.toast(ui.str(R.string.wiz_repo_created, r.name));
                render();
            }
        });
    }

    private void chooseRepo() {
        if (!manual.isEmpty()) {
            if (!GitApi.validRepo(provider, manual)) {
                ui.toast(ui.str(R.string.wiz_repo_bad));
                return;
            }
            repo = manual;
        }
        if (repo.isEmpty()) {
            ui.toast(ui.str(R.string.wiz_need_repo));
            return;
        }
        if (!GitApi.validRepo(provider, repo)) {
            ui.toast(ui.str(R.string.wiz_repo_bad));
            return;
        }
        step = 2;
        render();
    }

    // ---------------------------------------------------------------- bước 3: nhánh + thư mục

    private TextView dirLabel;

    private void buildFolders() {
        page.addView(ui.text(ui.str(R.string.wiz_branch), 13, ui.dim, true));
        etBranch = ui.field("main", false);
        etBranch.setText(branch);
        page.addView(etBranch);
        page.addView(ui.spacer(14));
        page.addView(ui.text(ui.str(R.string.wiz_prefix), 13, ui.dim, true));
        etPrefix = ui.field("docs/notes", false);
        etPrefix.setText(prefix);
        page.addView(etPrefix);
        page.addView(ui.spacer(4));
        page.addView(ui.hint(ui.str(R.string.wiz_prefix_note)));
        page.addView(ui.spacer(18));
        page.addView(ui.text(ui.str(R.string.wiz_local), 13, ui.dim, true));
        page.addView(ui.spacer(6));
        LinearLayout box = ui.card();
        dirLabel = ui.text(dir == null ? "" : dir.getAbsolutePath(), 13.5f, ui.fg, false);
        dirLabel.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        dirLabel.setMaxLines(3);
        box.addView(dirLabel);
        box.addView(ui.button(ui.str(R.string.wiz_pick_folder), false, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                collect();
                FolderPicker.show(ui.act, dir, new FolderPicker.Callback() {
                    @Override
                    public void onPick(File d) {
                        dir = d;
                        render();
                    }
                });
            }
        }), ui.wrapLp(0, 10, 0, 0));
        page.addView(box);
    }

    private void checkFolders() {
        if (!GitApi.validBranch(branch)) {
            ui.toast(ui.str(R.string.wiz_bad_branch));
            return;
        }
        String p = GitUtil.cleanPath(prefix);
        if (p == null) {
            ui.toast(ui.str(R.string.wiz_bad_prefix));
            return;
        }
        prefix = p;
        if (dir == null || !dir.isDirectory() || FolderPicker.tooBroad(dir)) {
            ui.toast(ui.str(R.string.wiz_need_folder));
            return;
        }
        step = 3;
        render();
    }

    // ---------------------------------------------------------------- bước 4: xác nhận

    private void buildConfirm() {
        LinearLayout box = ui.card();
        box.addView(ui.text(ui.str(gitlab() ? R.string.drawer_gitlab : R.string.drawer_github) + " · " + repo, 16, ui.fg, true));
        if (gitlab()) box.addView(ui.hint(base));
        box.addView(ui.spacer(8));
        box.addView(summary(R.string.wiz_branch, branch));
        box.addView(summary(R.string.wiz_prefix, prefix.isEmpty() ? "/" : "/" + prefix));
        box.addView(summary(R.string.wiz_local, dir.getAbsolutePath()));
        page.addView(box);
        page.addView(ui.spacer(14));
        final CheckBox cb = new CheckBox(ui.act);
        cb.setText(R.string.wiz_ask_save);
        cb.setTextColor(ui.fg);
        cb.setChecked(ask);
        cb.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                ask = on;
            }
        });
        page.addView(cb);
        page.addView(ui.spacer(10));
        page.addView(ui.hint(ui.str(R.string.wiz_confirm_note)));
    }

    private View summary(int labelRes, String value) {
        LinearLayout r = new LinearLayout(ui.act);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, ui.dp(4), 0, ui.dp(4));
        r.addView(ui.text(ui.str(labelRes), 12, ui.dim, true));
        TextView v = ui.text(value, 14, ui.fg, false);
        v.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        v.setMaxLines(3);
        r.addView(v);
        return r;
    }

    private static boolean sameTarget(GitLink a, GitLink b) {
        return a.provider.equals(b.provider) && a.base.equals(b.base) && a.repo.equals(b.repo) && a.branch.equals(b.branch)
                && a.prefix.equals(b.prefix) && a.localDir.equals(b.localDir);
    }

    private void finish() {
        GitLink l = edit != null ? edit.copy() : new GitLink();
        l.provider = provider;
        l.base = gitlab() ? base : "";
        l.repo = repo;
        l.branch = branch;
        l.prefix = prefix;
        l.localDir = dir.getAbsolutePath();
        l.token = token;
        l.ask = ask;
        boolean created = edit == null;
        if (edit == null) {
            l.id = "";
            for (GitLink o : GitLinks.all(ui.act)) {
                if (sameTarget(o, l)) {
                    l.id = o.id;
                    l.lastSync = o.lastSync;
                    created = false;
                    break;
                }
            }
            if (l.id.isEmpty()) l.id = GitLink.newId();
        } else if (!sameTarget(edit, l)) {
            // đổi repo / nhánh / thư mục: sổ "đã đẩy gì" của đích cũ không còn đúng
            File m = GitLinks.manifestFile(ui.act, l.id);
            if (m.exists()) m.delete();
            l.lastSync = 0;
        }
        GitLinks.put(ui.act, l);
        dialog.dismiss();
        done.onDone(l, created);
    }
}
