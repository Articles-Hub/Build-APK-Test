package com.example.textedit;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Hướng dẫn từng bước ngay trong app: kết nối GitHub, kết nối GitLab, cập nhật file / thư mục lên repo bằng con bot,
 * và cập nhật chính TextEdit. Mỗi bước có biểu tượng, tiêu đề, lời giải thích và (nếu cần) một nút làm ngay việc đó.
 */
final class GuideDialog {
    static final int G_GITHUB = 0;
    static final int G_GITLAB = 1;
    static final int G_PUSH = 2;
    static final int G_UPDATE = 3;

    private static final int A_NONE = 0;
    private static final int A_BOT = 1;
    private static final int A_TOKEN_GH = 2;
    private static final int A_TOKEN_GL = 3;
    private static final int A_UPDATE = 4;

    private static final class Step {
        final int icon;
        final int title;
        final int body;
        final int action;
        final int actionLabel;

        Step(int icon, int title, int body, int action, int actionLabel) {
            this.icon = icon;
            this.title = title;
            this.body = body;
            this.action = action;
            this.actionLabel = actionLabel;
        }
    }

    private static Step s(int icon, int t, int b) {
        return new Step(icon, t, b, A_NONE, 0);
    }

    private static Step s(int icon, int t, int b, int action, int label) {
        return new Step(icon, t, b, action, label);
    }

    private static final Step OPEN = s(R.drawable.ic_dr_bot, R.string.gs_open_t, R.string.gs_open_b, A_BOT, R.string.guide_act_bot);
    private static final Step PASTE = s(R.drawable.ic_paste, R.string.gs_paste_t, R.string.gs_paste_b);
    private static final Step REPO = s(R.drawable.ic_multi, R.string.gs_repo_t, R.string.gs_repo_b);
    private static final Step FOLDER = s(R.drawable.ic_folder, R.string.gs_folder_t, R.string.gs_folder_b);
    private static final Step DONE = s(R.drawable.ic_check, R.string.gs_done_t, R.string.gs_done_b, A_BOT, R.string.guide_act_bot);

    private static final Step[] GITHUB = {
            OPEN,
            s(R.drawable.ic_dr_github, R.string.gs_tgh_t, R.string.gs_tgh_b, A_TOKEN_GH, R.string.guide_act_token_gh),
            PASTE, REPO, FOLDER, DONE};

    private static final Step[] GITLAB = {
            OPEN,
            s(R.drawable.ic_dr_gitlab, R.string.gs_tgl_t, R.string.gs_tgl_b, A_TOKEN_GL, R.string.guide_act_token_gl),
            PASTE, REPO, FOLDER, DONE};

    private static final Step[] PUSH = {
            s(R.drawable.ic_edit, R.string.gs_edit_t, R.string.gs_edit_b),
            s(R.drawable.ic_save, R.string.gs_save_t, R.string.gs_save_b),
            s(R.drawable.ic_sort, R.string.gs_list_t, R.string.gs_list_b),
            s(R.drawable.ic_play, R.string.gs_run_t, R.string.gs_run_b),
            s(R.drawable.ic_redo, R.string.gs_resume_t, R.string.gs_resume_b),
            s(R.drawable.ic_shield, R.string.gs_safe_t, R.string.gs_safe_b)};

    private static final Step[] UPDATE = {
            s(R.drawable.ic_search, R.string.gs_u1_t, R.string.gs_u1_b),
            s(R.drawable.ic_dr_drive, R.string.gs_u2_t, R.string.gs_u2_b),
            s(R.drawable.ic_close, R.string.gs_u3_t, R.string.gs_u3_b),
            s(R.drawable.ic_dr_settings, R.string.gs_u4_t, R.string.gs_u4_b, A_UPDATE, R.string.guide_act_update)};

    private static Step[] steps(int guide) {
        switch (guide) {
            case G_GITLAB:
                return GITLAB;
            case G_PUSH:
                return PUSH;
            case G_UPDATE:
                return UPDATE;
            default:
                return GITHUB;
        }
    }

    private static int titleOf(int guide) {
        switch (guide) {
            case G_GITLAB:
                return R.string.guide_gl_title;
            case G_PUSH:
                return R.string.guide_push_title;
            case G_UPDATE:
                return R.string.guide_upd_title;
            default:
                return R.string.guide_gh_title;
        }
    }

    private static int subOf(int guide) {
        switch (guide) {
            case G_GITLAB:
                return R.string.guide_gl_sub;
            case G_PUSH:
                return R.string.guide_push_sub;
            case G_UPDATE:
                return R.string.guide_upd_sub;
            default:
                return R.string.guide_gh_sub;
        }
    }

    private static int iconOf(int guide) {
        switch (guide) {
            case G_GITLAB:
                return R.drawable.ic_dr_gitlab;
            case G_PUSH:
                return R.drawable.ic_dr_bot;
            case G_UPDATE:
                return R.drawable.ic_dr_drive;
            default:
                return R.drawable.ic_dr_github;
        }
    }

    // ---------------------------------------------------------------- danh sách hướng dẫn

    static void showList(final Activity act) {
        final BotUi ui = new BotUi(act);
        final Dialog dialog = ui.newDialog();
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(ui.header(ui.str(R.string.guide_title), ui.str(R.string.guide_sub), new Runnable() {
            @Override
            public void run() {
                dialog.dismiss();
            }
        }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ScrollView scroll = new ScrollView(act);
        LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(20));
        for (int g = 0; g < 4; g++) {
            final int guide = g;
            LinearLayout card = ui.card();
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.addView(ui.icon(iconOf(g), 40, 0));
            LinearLayout texts = new LinearLayout(act);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tp.leftMargin = ui.dp(14);
            card.addView(texts, tp);
            texts.addView(ui.text(ui.str(titleOf(g)), 16, ui.fg, true));
            texts.addView(ui.text(ui.str(subOf(g)), 13, ui.dim, false));
            TextView count = ui.text(ui.str(R.string.guide_steps, steps(g).length), 12, BotUi.TEAL, true);
            count.setPadding(0, ui.dp(4), 0, 0);
            texts.addView(count);
            card.addView(ui.icon(R.drawable.ic_arrow_right, 22, ui.dim));
            card.setClickable(true);
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    show(act, guide);
                }
            });
            body.addView(card, ui.wrapLp(0, 0, 0, 12));
        }
        scroll.addView(body, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        ui.present(dialog, col, null);
    }

    // ---------------------------------------------------------------- một hướng dẫn, từng bước

    static void show(Activity act, int guide) {
        new GuideDialog(act, guide).open();
    }

    private final BotUi ui;
    private final int guide;
    private final Step[] steps;
    private int index;
    private Dialog dialog;
    private LinearLayout stage;
    private LinearLayout dots;
    private TextView backBtn;
    private TextView nextBtn;
    private LinearLayout titleHolder;

    private GuideDialog(Activity act, int guide) {
        this.ui = new BotUi(act);
        this.guide = guide;
        this.steps = steps(guide);
    }

    private void open() {
        dialog = ui.newDialog();
        LinearLayout col = new LinearLayout(ui.act);
        col.setOrientation(LinearLayout.VERTICAL);
        titleHolder = new LinearLayout(ui.act);
        titleHolder.setOrientation(LinearLayout.VERTICAL);
        col.addView(titleHolder, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(ui.act);
        scroll.setFillViewport(true);
        stage = new LinearLayout(ui.act);
        stage.setOrientation(LinearLayout.VERTICAL);
        stage.setGravity(Gravity.CENTER_HORIZONTAL);
        stage.setPadding(ui.dp(24), ui.dp(28), ui.dp(24), ui.dp(16));
        scroll.addView(stage, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        dots = new LinearLayout(ui.act);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER);
        dots.setPadding(0, ui.dp(8), 0, ui.dp(8));
        col.addView(dots);
        col.addView(ui.divider());

        LinearLayout bar = new LinearLayout(ui.act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        backBtn = ui.button(ui.str(R.string.wiz_back), false, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                go(-1);
            }
        });
        bar.addView(backBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        nextBtn = ui.button(ui.str(R.string.wiz_next), true, BotUi.TEAL, new Runnable() {
            @Override
            public void run() {
                go(1);
            }
        });
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
        np.leftMargin = ui.dp(10);
        bar.addView(nextBtn, np);
        col.addView(bar);

        render();
        ui.present(dialog, col, new Runnable() {
            @Override
            public void run() {
                if (index > 0) go(-1);
                else dialog.dismiss();
            }
        });
    }

    private void go(final int dir) {
        int n = index + dir;
        if (n < 0) {
            dialog.dismiss();
            return;
        }
        if (n >= steps.length) {
            dialog.dismiss();
            return;
        }
        index = n;
        final float shift = ui.dp(36) * dir;
        stage.animate().alpha(0f).translationX(-shift).setDuration(110).withEndAction(new Runnable() {
            @Override
            public void run() {
                render();
                stage.setTranslationX(shift);
                stage.animate().alpha(1f).translationX(0f).setDuration(170).start();
            }
        }).start();
    }

    private void render() {
        Step st = steps[index];
        titleHolder.removeAllViews();
        titleHolder.addView(ui.header(ui.str(titleOf(guide)), (index + 1) + "/" + steps.length + " \u00B7 " + ui.str(subOf(guide)),
                new Runnable() {
                    @Override
                    public void run() {
                        dialog.dismiss();
                    }
                }));

        stage.removeAllViews();
        LinearLayout disc = new LinearLayout(ui.act);
        disc.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(ui.dark ? 0x33009688 : 0x1F009688);
        disc.setBackground(g);
        disc.addView(ui.icon(st.icon, 44, BotUi.TEAL));
        stage.addView(disc, new LinearLayout.LayoutParams(ui.dp(96), ui.dp(96)));

        TextView t = ui.text(ui.str(st.title), 21, ui.fg, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, ui.dp(22), 0, ui.dp(10));
        stage.addView(t);
        TextView b = ui.text(ui.str(st.body), 15.5f, ui.fg, false);
        b.setGravity(Gravity.START);
        b.setLineSpacing(0, 1.22f);
        stage.addView(b);
        if (st.action != A_NONE) {
            final int action = st.action;
            stage.addView(ui.button(ui.str(st.actionLabel), true, BotUi.BLUE, new Runnable() {
                @Override
                public void run() {
                    perform(action);
                }
            }), ui.wrapLp(0, 22, 0, 0));
        }

        dots.removeAllViews();
        for (int i = 0; i < steps.length; i++) {
            View d = new View(ui.act);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            dg.setColor(i == index ? BotUi.TEAL : ui.line);
            d.setBackground(dg);
            int size = ui.dp(i == index ? 9 : 7);
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(size, size);
            dp.setMargins(ui.dp(4), 0, ui.dp(4), 0);
            dots.addView(d, dp);
        }
        backBtn.setText(index == 0 ? R.string.close : R.string.wiz_back);
        nextBtn.setText(index == steps.length - 1 ? R.string.done : R.string.wiz_next);
    }

    private void perform(int action) {
        switch (action) {
            case A_BOT:
                if (ui.act instanceof MainActivity) ((MainActivity) ui.act).openBot();
                break;
            case A_TOKEN_GH:
                ui.openUrl(GitApi.host(GitApi.GITHUB, "", "").tokenUrl());
                break;
            case A_TOKEN_GL:
                ui.openUrl(GitApi.host(GitApi.GITLAB, GitApi.GITLAB_DEFAULT, "").tokenUrl());
                break;
            default:
                Updater.check(ui.act);
        }
    }
}
