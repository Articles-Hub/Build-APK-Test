package com.example.textedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/**
 * Màn hình quản lý con bot GitHub / GitLab: danh sách thư mục đã kết nối với repo (Cập nhật / Sửa / Ngắt kết nối, bật tắt
 * "hỏi khi lưu"), nút Kết nối mở trình kết nối 4 bước, và hộp thoại "Lưu và cập nhật?" hiện trước mỗi lần lưu file nằm
 * trong thư mục đã kết nối.
 */
final class GitBotDialog {

    /** Lựa chọn khi lưu: update = lưu rồi cập nhật repo; false = chỉ lưu. Huỷ thì không gọi gì. */
    interface Choice {
        void save(boolean update);
    }

    private final BotUi ui;
    private final File defaultDir;
    private Dialog dialog;
    private LinearLayout list;
    private View emptyBox;

    static void show(Activity act, File defaultDir) {
        new GitBotDialog(act, defaultDir).open();
    }

    private GitBotDialog(Activity act, File defaultDir) {
        this.ui = new BotUi(act);
        this.defaultDir = defaultDir;
    }

    // ---------------------------------------------------------------- màn hình chính

    private void open() {
        dialog = ui.newDialog();
        LinearLayout col = new LinearLayout(ui.act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(ui.header(ui.str(R.string.bot_title), ui.str(R.string.bot_sub), new Runnable() {
            @Override
            public void run() {
                dialog.dismiss();
            }
        }, ui.headerAction(ui.str(R.string.bot_guide), new Runnable() {
            @Override
            public void run() {
                GuideDialog.showList(ui.act);
            }
        })), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(ui.act);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = new LinearLayout(ui.act);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(20));
        list = new LinearLayout(ui.act);
        list.setOrientation(LinearLayout.VERTICAL);
        body.addView(list);

        LinearLayout empty = new LinearLayout(ui.act);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER_HORIZONTAL);
        empty.setPadding(ui.dp(20), ui.dp(40), ui.dp(20), ui.dp(20));
        empty.addView(ui.icon(R.drawable.ic_dr_bot, 72, 0));
        TextView et = ui.text(ui.str(R.string.bot_empty_title), 18, ui.fg, true);
        et.setGravity(Gravity.CENTER);
        et.setPadding(0, ui.dp(14), 0, ui.dp(8));
        empty.addView(et);
        TextView em = ui.text(ui.str(R.string.bot_empty_msg), 14, ui.dim, false);
        em.setGravity(Gravity.CENTER);
        em.setLineSpacing(0, 1.15f);
        empty.addView(em);
        emptyBox = empty;
        body.addView(empty);
        scroll.addView(body, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        col.addView(ui.divider());
        LinearLayout bar = new LinearLayout(ui.act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        bar.addView(ui.button(ui.str(R.string.bot_connect), true, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                connect();
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(bar);

        refresh();
        ui.present(dialog, col, null);
    }

    private void connect() {
        GitWizard.show(ui.act, null, defaultDir, new GitWizard.Done() {
            @Override
            public void onDone(GitLink link, boolean created) {
                refresh();
                // vừa kết nối xong: đề nghị đẩy lần đầu ngay
                GitChangesDialog.show(ui.act, link, null, false, new Runnable() {
                    @Override
                    public void run() {
                        refresh();
                    }
                });
            }
        });
    }

    private void refresh() {
        list.removeAllViews();
        List<GitLink> links = GitLinks.all(ui.act);
        emptyBox.setVisibility(links.isEmpty() ? View.VISIBLE : View.GONE);
        for (GitLink l : links) list.addView(linkCard(l), ui.wrapLp(0, 0, 0, 12));
    }

    private View linkCard(final GitLink l) {
        LinearLayout c = ui.card();
        LinearLayout top = new LinearLayout(ui.act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(ui.icon(l.isGitlab() ? R.drawable.ic_dr_gitlab : R.drawable.ic_dr_github, 40, 0));
        LinearLayout texts = new LinearLayout(ui.act);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = ui.dp(12);
        top.addView(texts, tp);
        TextView name = ui.text(l.repo, 16, ui.fg, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(name);
        TextView br = ui.text(l.branch + (l.prefix.isEmpty() ? "" : " \u00B7 /" + l.prefix), 12.5f, ui.dim, false);
        br.setSingleLine(true);
        br.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        texts.addView(br);
        c.addView(top);

        TextView dir = ui.text(l.localDir, 12.5f, ui.dim, false);
        dir.setSingleLine(true);
        dir.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        dir.setPadding(0, ui.dp(8), 0, 0);
        c.addView(dir);
        final boolean exists = l.dir().isDirectory();
        if (!exists) {
            c.addView(ui.text(ui.str(R.string.bot_folder_missing, l.localDir), 12.5f, BotUi.RED, true));
        }
        String last = l.lastSync > 0
                ? DateUtils.getRelativeTimeSpanString(l.lastSync, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
                : ui.str(R.string.bot_unsynced);
        TextView lt = ui.text(ui.str(R.string.bot_last, last), 12.5f, ui.dim, false);
        lt.setPadding(0, ui.dp(2), 0, ui.dp(6));
        c.addView(lt);

        final CheckBox ask = new CheckBox(ui.act);
        ask.setText(l.ask ? R.string.bot_ask_on : R.string.bot_ask_off);
        ask.setTextColor(ui.fg);
        ask.setTextSize(13.5f);
        ask.setChecked(l.ask);
        ask.setButtonTintList(android.content.res.ColorStateList.valueOf(BotUi.TEAL));
        ask.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                GitLink fresh = GitLinks.find(ui.act, l.id);
                if (fresh == null) return;
                fresh.ask = on;
                GitLinks.put(ui.act, fresh);
                ask.setText(on ? R.string.bot_ask_on : R.string.bot_ask_off);
            }
        });
        c.addView(ask);

        LinearLayout btns = new LinearLayout(ui.act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setPadding(0, ui.dp(8), 0, 0);
        TextView up = ui.button(ui.str(R.string.upd_button), true, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                GitChangesDialog.show(ui.act, l, null, false, new Runnable() {
                    @Override
                    public void run() {
                        refresh();
                    }
                });
            }
        });
        BotUi.enable(up, exists);
        btns.addView(up, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ep.leftMargin = ui.dp(8);
        btns.addView(ui.button(ui.str(R.string.bot_edit), false, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                GitWizard.show(ui.act, l, null, new GitWizard.Done() {
                    @Override
                    public void onDone(GitLink link, boolean created) {
                        refresh();
                    }
                });
            }
        }), ep);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f);
        rp.leftMargin = ui.dp(8);
        btns.addView(ui.button(ui.str(R.string.bot_remove), false, BotUi.RED, new Runnable() {
            @Override
            public void run() {
                ui.confirm(ui.str(R.string.bot_remove), ui.str(R.string.bot_remove_q, l.repo), ui.str(R.string.bot_remove),
                        ui.str(R.string.cancel), new Runnable() {
                            @Override
                            public void run() {
                                GitLinks.remove(ui.act, l.id);
                                refresh();
                            }
                        });
            }
        }), rp);
        c.addView(btns);
        return c;
    }

    // ---------------------------------------------------------------- hỏi khi lưu

    /**
     * Hiện trước khi lưu một file nằm trong thư mục đã kết nối: "Lưu và cập nhật" / "Chỉ lưu" / Huỷ. Tick "không hỏi lại"
     * rồi chọn "Chỉ lưu" sẽ tắt việc hỏi cho thư mục này (bật lại trong màn hình bot).
     */
    static void askOnSave(final Activity act, final GitLink link, String fileName, final Choice choice) {
        final BotUi ui = new BotUi(act);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(22), ui.dp(8), ui.dp(22), 0);
        TextView msg = ui.text(ui.str(R.string.bot_ask_msg, fileName, link.repo), 15, ui.dark ? 0xFFE0E0E0 : 0xFF212121, false);
        msg.setLineSpacing(0, 1.15f);
        box.addView(msg);
        final CheckBox never = new CheckBox(act);
        never.setText(R.string.bot_never);
        never.setTextSize(13.5f);
        never.setTextColor(ui.dim);
        never.setButtonTintList(android.content.res.ColorStateList.valueOf(BotUi.TEAL));
        box.addView(never);
        String provider = ui.str(link.isGitlab() ? R.string.drawer_gitlab : R.string.drawer_github);
        new AlertDialog.Builder(act)
                .setTitle(ui.str(R.string.bot_ask_title, provider))
                .setView(box)
                .setPositiveButton(R.string.bot_ask_both, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        choice.save(true);
                    }
                })
                .setNegativeButton(R.string.bot_ask_save, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        if (never.isChecked()) {
                            GitLink fresh = GitLinks.find(act, link.id);
                            if (fresh != null) {
                                fresh.ask = false;
                                GitLinks.put(act, fresh);
                            }
                        }
                        choice.save(false);
                    }
                })
                .setNeutralButton(R.string.cancel, null)
                .show();
    }
}
