package com.example.textedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

/**
 * Hộp thoại "Ngôn ngữ tô màu cú pháp" làm lại theo kiểu hộp "Chạy như": ô tìm nhanh lọc tức thì (tên, đuôi file như py / yml),
 * hàng AUTO ("Tự nhận theo tên file") có dấu ✓ khi đang tự nhận, nhóm "Phổ biến" ghim lên đầu (Lua / Roblox Luau,
 * HTML / CSS / JS, JavaScript, Python) rồi tới toàn bộ ngôn ngữ, mỗi ngôn ngữ một huy hiệu màu riêng (LangBadge).
 * Danh sách dòng và việc xếp hạng nằm trong {@link LangCatalog} (thuần Java, có kiểm thử).
 */
final class LangDialog {

    interface Listener {
        /** name = tên ngôn ngữ chọn thủ công, hoặc null = tự nhận theo tên file. */
        void onPick(String name);
    }

    private static final int TEAL = 0xFF009688;
    private static final int GRAY = 0xFF8A8A8A;
    private static final int FAINT = 0x22808080;

    private static final int TYPE_AUTO = 0;
    private static final int TYPE_HEADER = 1;
    private static final int TYPE_LANG = 2;

    private LangDialog() { }

    /**
     * @param current  ngôn ngữ đang chọn thủ công (null = đang tự nhận)
     * @param detected tên ngôn ngữ tự nhận được từ tên file (null = văn bản thường)
     */
    static void show(Activity act, String current, String detected, Listener l) {
        new Ui(act, current, detected, l).open();
    }

    /** Cột có chiều cao tối đa: không vượt maxPx và co lại khi bàn phím làm cửa sổ thấp đi. */
    private static final class Column extends LinearLayout {
        private final int maxPx;

        Column(Context c, int maxPx) {
            super(c);
            this.maxPx = maxPx;
            setOrientation(VERTICAL);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int mode = MeasureSpec.getMode(heightSpec);
            int size = MeasureSpec.getSize(heightSpec);
            int h = mode == MeasureSpec.UNSPECIFIED ? maxPx : Math.min(maxPx, size);
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
    }

    private static final class Ui {
        final Activity act;
        final Context ctx;
        final float d;
        final String current;
        final String autoTitle;
        final String autoSub;
        final Listener listener;
        final AlertDialog.Builder builder;

        List<LangCatalog.Row> rows;
        AlertDialog dialog;
        EditText query;
        ImageView clear;
        ListView list;
        TextView empty;
        Adapter adapter;

        Ui(Activity act, String current, String detected, Listener l) {
            this.act = act;
            this.builder = new AlertDialog.Builder(act);
            this.ctx = builder.getContext();
            this.d = act.getResources().getDisplayMetrics().density;
            this.current = current;
            this.listener = l;
            this.autoTitle = act.getString(R.string.lang_auto);
            this.autoSub = detected != null ? act.getString(R.string.lang_auto_now, detected)
                    : act.getString(R.string.lang_auto_plain);
            this.rows = LangCatalog.rows("", true);
        }

        int dp(float v) {
            return Math.round(v * d);
        }

        void open() {
            int screenH = act.getResources().getDisplayMetrics().heightPixels;
            Column root = new Column(ctx, Math.round(Math.min(480 * d, screenH * 0.66f)));
            root.setFocusable(true);
            root.setFocusableInTouchMode(true); // giữ tiêu điểm đầu tiên ở đây để bàn phím không tự bật

            root.addView(buildSearchBar(), searchLp());

            FrameLayout body = new FrameLayout(ctx);
            list = new ListView(ctx);
            list.setDivider(null);
            list.setDividerHeight(0);
            adapter = new Adapter();
            list.setAdapter(adapter);
            list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
                @Override
                public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                    if (position < 0 || position >= rows.size()) return;
                    LangCatalog.Row r = rows.get(position);
                    if (r.kind == LangCatalog.ROW_AUTO) finish(null);
                    else if (r.kind == LangCatalog.ROW_LANG) finish(r.entry.name);
                }
            });
            body.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            empty = new TextView(ctx);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            empty.setGravity(Gravity.CENTER);
            empty.setAlpha(0.65f);
            empty.setPadding(dp(24), dp(24), dp(24), dp(24));
            body.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
            list.setEmptyView(empty);
            root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            dialog = builder.setTitle(R.string.lang_pick).setView(root).setNegativeButton(R.string.cancel, null).create();
            dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(DialogInterface di) {
                    hideKeyboard();
                }
            });
            if (dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
                        | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
            dialog.show();

            // Cuộn tới ngôn ngữ đang chọn (chừa hai dòng phía trên cho dễ nhìn).
            final int at = Math.max(0, LangCatalog.indexOfLang(rows, current) - 2);
            if (at > 0) {
                list.post(new Runnable() {
                    @Override
                    public void run() {
                        list.setSelection(at);
                    }
                });
            }
        }

        LinearLayout.LayoutParams searchLp() {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
            lp.setMargins(dp(16), dp(4), dp(16), dp(8));
            return lp;
        }

        View buildSearchBar() {
            LinearLayout bar = new LinearLayout(ctx);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(FAINT);
            bg.setCornerRadius(dp(22));
            bar.setBackground(bg);

            ImageView icon = new ImageView(ctx);
            icon.setImageResource(R.drawable.ic_search);
            icon.setColorFilter(GRAY, PorterDuff.Mode.SRC_IN);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(20), dp(20));
            ip.leftMargin = dp(14);
            bar.addView(icon, ip);

            query = new EditText(ctx);
            query.setBackground(null);
            query.setHint(R.string.lang_search_hint);
            query.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            query.setSingleLine(true);
            query.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            query.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            query.setPadding(dp(10), 0, dp(4), 0);
            LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            bar.addView(query, qp);
            query.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) { }

                @Override
                public void afterTextChanged(Editable s) {
                    refresh(s.toString());
                }
            });
            query.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override
                public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                    // Enter: chọn ngay kết quả đầu tiên (nếu có), không thì chỉ hạ bàn phím.
                    for (LangCatalog.Row r : rows) {
                        if (r.kind == LangCatalog.ROW_LANG) {
                            finish(r.entry.name);
                            return true;
                        }
                    }
                    hideKeyboard();
                    return true;
                }
            });

            clear = new ImageView(ctx);
            clear.setImageResource(R.drawable.ic_close);
            clear.setColorFilter(GRAY, PorterDuff.Mode.SRC_IN);
            clear.setPadding(dp(12), dp(12), dp(12), dp(12));
            clear.setContentDescription(act.getString(R.string.lang_clear));
            clear.setVisibility(View.GONE);
            clear.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    query.setText("");
                }
            });
            bar.addView(clear, new LinearLayout.LayoutParams(dp(44), dp(44)));
            return bar;
        }

        /** AUTO còn hiện khi gõ nếu nhãn của nó khớp (cần ≥ 2 chữ để một chữ cái lẻ không kéo AUTO vào mọi kết quả). */
        boolean autoMatches(String q) {
            if (q.length() < 2) return false;
            return "auto".startsWith(q) || autoTitle.toLowerCase(Locale.getDefault()).contains(q);
        }

        void refresh(String text) {
            String q = LangCatalog.normalize(text);
            clear.setVisibility(text.length() > 0 ? View.VISIBLE : View.GONE);
            rows = LangCatalog.rows(q, autoMatches(q));
            empty.setText(act.getString(R.string.lang_no_match, text.trim()));
            adapter.notifyDataSetChanged();
            list.setSelection(0);
        }

        void finish(String name) {
            hideKeyboard();
            dialog.dismiss();
            listener.onPick(name);
        }

        void hideKeyboard() {
            try {
                InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null && query != null) imm.hideSoftInputFromWindow(query.getWindowToken(), 0);
            } catch (RuntimeException ignored) {
                // không có bàn phím để hạ — bỏ qua
            }
        }

        // -----------------------------------------------------------------------------------------
        // Adapter: ba kiểu dòng (AUTO, tiêu đề nhóm, ngôn ngữ) dùng lại view khi cuộn.
        // -----------------------------------------------------------------------------------------

        final class Adapter extends BaseAdapter {
            @Override
            public int getCount() {
                return rows.size();
            }

            @Override
            public Object getItem(int position) {
                return rows.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public int getViewTypeCount() {
                return 3;
            }

            @Override
            public int getItemViewType(int position) {
                int k = rows.get(position).kind;
                return k == LangCatalog.ROW_AUTO ? TYPE_AUTO : k == LangCatalog.ROW_LANG ? TYPE_LANG : TYPE_HEADER;
            }

            @Override
            public boolean areAllItemsEnabled() {
                return false;
            }

            @Override
            public boolean isEnabled(int position) {
                return rows.get(position).kind == LangCatalog.ROW_AUTO || rows.get(position).kind == LangCatalog.ROW_LANG;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                LangCatalog.Row r = rows.get(position);
                switch (getItemViewType(position)) {
                    case TYPE_AUTO:
                        return bindAuto(convertView);
                    case TYPE_HEADER:
                        return bindHeader(convertView, r.kind == LangCatalog.ROW_HDR_ALL);
                    default:
                        return bindLang(convertView, r.entry);
                }
            }
        }

        // ---- hàng AUTO ----

        final class AutoHolder {
            TextView sub;
            ImageView check;
        }

        View bindAuto(View v) {
            AutoHolder h;
            if (v == null) {
                LinearLayout row = newRow(9);
                h = new AutoHolder();
                row.addView(autoBadge(), new LinearLayout.LayoutParams(dp(40), dp(40)));
                LinearLayout col = new LinearLayout(ctx);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cp.leftMargin = dp(14);
                row.addView(col, cp);
                TextView t = new TextView(ctx);
                t.setText(autoTitle);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                t.setSingleLine(true);
                col.addView(t);
                h.sub = new TextView(ctx);
                h.sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                h.sub.setAlpha(0.65f);
                h.sub.setSingleLine(true);
                h.sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                h.sub.setPadding(0, dp(2), 0, 0);
                col.addView(h.sub);
                h.check = checkIcon();
                row.addView(h.check, new LinearLayout.LayoutParams(dp(22), dp(22)));
                row.setTag(h);
                v = row;
            } else {
                h = (AutoHolder) v.getTag();
            }
            h.sub.setText(autoSub);
            h.check.setVisibility(current == null ? View.VISIBLE : View.INVISIBLE);
            return v;
        }

        View autoBadge() {
            LinearLayout b = new LinearLayout(ctx);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            GradientDrawable g = new GradientDrawable();
            g.setColor(TEAL);
            g.setCornerRadius(40 * 0.22f * d);
            b.setBackground(g);
            ImageView bolt = new ImageView(ctx);
            bolt.setImageResource(R.drawable.ic_mn_bolt);
            b.addView(bolt, new LinearLayout.LayoutParams(dp(17), dp(17)));
            TextView t = new TextView(ctx);
            t.setText("AUTO");
            t.setTextColor(Color.WHITE);
            t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 8.5f);
            t.setIncludeFontPadding(false);
            t.setSingleLine(true);
            b.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            return b;
        }

        // ---- tiêu đề nhóm ----

        final class HeaderHolder {
            View line;
            TextView text;
        }

        View bindHeader(View v, boolean all) {
            HeaderHolder h;
            if (v == null) {
                LinearLayout box = new LinearLayout(ctx);
                box.setOrientation(LinearLayout.VERTICAL);
                h = new HeaderHolder();
                h.line = new View(ctx);
                h.line.setBackgroundColor(FAINT);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
                lp.setMargins(dp(16), dp(6), dp(16), 0);
                box.addView(h.line, lp);
                h.text = new TextView(ctx);
                h.text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                h.text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                h.text.setAlpha(0.6f);
                h.text.setPadding(dp(20), dp(10), dp(20), dp(4));
                box.addView(h.text);
                box.setTag(h);
                v = box;
            } else {
                h = (HeaderHolder) v.getTag();
            }
            h.line.setVisibility(all ? View.VISIBLE : View.GONE);
            h.text.setText(act.getString(all ? R.string.lang_hdr_all : R.string.lang_hdr_popular)
                    .toUpperCase(Locale.getDefault()));
            return v;
        }

        // ---- ngôn ngữ ----

        final class LangHolder {
            TextView badge;
            TextView title;
            ImageView check;
        }

        View bindLang(View v, LangCatalog.Entry e) {
            LangHolder h;
            if (v == null) {
                LinearLayout row = newRow(7);
                h = new LangHolder();
                h.badge = new TextView(ctx);
                h.badge.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                h.badge.setGravity(Gravity.CENTER);
                h.badge.setSingleLine(true);
                h.badge.setIncludeFontPadding(false);
                row.addView(h.badge, new LinearLayout.LayoutParams(dp(34), dp(34)));
                h.title = new TextView(ctx);
                h.title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                h.title.setSingleLine(true);
                h.title.setEllipsize(android.text.TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                tp.leftMargin = dp(14);
                row.addView(h.title, tp);
                h.check = checkIcon();
                row.addView(h.check, new LinearLayout.LayoutParams(dp(22), dp(22)));
                row.setTag(h);
                v = row;
            } else {
                h = (LangHolder) v.getTag();
            }
            boolean cur = e.name.equals(current);
            LangBadge.apply(h.badge, e.badge, 34);
            h.title.setText(e.title);
            h.title.setTypeface(Typeface.DEFAULT, cur ? Typeface.BOLD : Typeface.NORMAL);
            h.check.setVisibility(cur ? View.VISIBLE : View.INVISIBLE);
            return v;
        }

        // ---- dùng chung ----

        LinearLayout newRow(int padV) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(20), dp(padV), dp(16), dp(padV));
            TypedValue ripple = new TypedValue();
            ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            if (ripple.resourceId != 0) row.setBackgroundResource(ripple.resourceId);
            return row;
        }

        ImageView checkIcon() {
            ImageView ck = new ImageView(ctx);
            ck.setImageResource(R.drawable.ic_check);
            ck.setColorFilter(TEAL, PorterDuff.Mode.SRC_IN);
            return ck;
        }
    }
}
