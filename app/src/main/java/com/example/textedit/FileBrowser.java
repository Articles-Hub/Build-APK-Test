package com.example.textedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * Trình duyệt file riêng của app: thanh đường dẫn (breadcrumb), thư mục màu cam, file văn bản theo giao diện,
 * chọn nhiều file bằng cách nhấn giữ, và chế độ "Lưu thành" có ô nhập tên file.
 */
final class FileBrowser {

    interface OpenListener {
        void onOpen(List<File> files);
    }

    interface SaveListener {
        void onSave(File file);
    }

    private static final int TEAL = 0xFF009688;
    private static final int FOLDER_ORANGE = 0xFFFFA726;

    private static final class Entry {
        File file;
        String name;
        boolean dir;
        long size;
        long modified;
    }

    /**
     * systemPicker: chạy khi người dùng chọn "Bộ chọn tệp hệ thống" (SAF) trong menu ⋮; có thể null.
     * cloudMenu: chạy khi chạm tab "Đám mây / Git" (trình duyệt tự đóng trước); có thể null.
     */
    static void showOpen(Activity a, File start, OpenListener l, Runnable systemPicker, Runnable cloudMenu) {
        new FileBrowser(a, false, start, null, l, null, systemPicker, cloudMenu).show();
    }

    static void showSave(Activity a, File start, String name, SaveListener l, Runnable systemPicker,
                         Runnable cloudMenu) {
        new FileBrowser(a, true, start, name, null, l, systemPicker, cloudMenu).show();
    }

    private final Activity act;
    private final boolean saveMode;
    private final OpenListener openListener;
    private final SaveListener saveListener;
    private final String suggestedName;
    private final Dialog dialog;
    private final Runnable systemPicker;
    private final Runnable cloudMenu;

    private final boolean dark;
    private final boolean black;
    private final int bg;
    private final int fg;
    private final int sub;
    private final int headerBg;
    private final int crumbBg;

    private final ArrayList<Entry> entries = new ArrayList<>();
    private final LinkedHashSet<String> selected = new LinkedHashSet<>();
    private final DateFormat dateFormat = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);

    private File dir;
    private int loadToken;
    private LinearLayout crumbRow;
    private HorizontalScrollView crumbScroll;
    private LinearLayout quickRow;           // hàng lối tắt thư mục (null nếu không có thư mục nào)
    private final ArrayList<File> quickDirs = new ArrayList<>();
    private ListView listView;
    private TextView emptyView;
    private Button actionButton;
    private EditText nameInput;
    private EditText extInput;
    private LinearLayout upRow;
    private String autoBase = "";        // phần tên do chương trình điền sẵn (gợi ý hoặc file vừa chạm)
    private boolean extTouched;          // người dùng đã tự sửa ô đuôi
    private boolean fieldsBusy;          // đang điền ô tên/đuôi bằng code, không tính là người dùng sửa
    private BaseAdapter adapter;
    private File start;

    private FileBrowser(Activity a, boolean saveMode, File start, String name, OpenListener ol, SaveListener sl,
                        Runnable systemPicker, Runnable cloudMenu) {
        this.act = a;
        this.systemPicker = systemPicker;
        this.cloudMenu = cloudMenu;
        this.saveMode = saveMode;
        this.openListener = ol;
        this.saveListener = sl;
        this.suggestedName = name == null ? "" : name;
        this.start = start;
        this.dark = Prefs.isDark(a);
        this.black = Prefs.isBlack(a);
        this.bg = black ? 0xFF000000 : dark ? 0xFF1E1E1E : 0xFFFFFFFF;
        this.fg = dark ? 0xFFE0E0E0 : 0xFF212121;
        this.sub = dark ? 0xFF9E9E9E : 0xFF757575;
        this.headerBg = black ? 0xFF000000 : 0xFF2B3A42;
        this.crumbBg = black ? 0xFF0D0D0D : dark ? 0xFF252526 : 0xFFECEFF1;
        this.dialog = new Dialog(a, dark ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);
    }

    private int dp(int v) {
        return (int) (v * act.getResources().getDisplayMetrics().density);
    }

    private void show() {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        // --- thanh tiêu đề ---
        LinearLayout header = new LinearLayout(act);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(headerBg);
        header.setPadding(dp(16), 0, dp(4), 0);
        header.setElevation(dp(4));

        TextView title = new TextView(act);
        title.setText(saveMode ? R.string.fb_save_title : R.string.fb_open_title);
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Ba biểu tượng bên phải: thư mục mới, sắp xếp, menu ⋮ (hiện file ẩn / bộ chọn hệ thống).
        header.addView(headerButton("📁+", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                newFolder();
            }
        }));
        header.addView(headerButton("⇅", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSortMenu(v);
            }
        }));
        header.addView(headerButton("⋮", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showMoreMenu(v);
            }
        }));
        root.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        // --- thanh chuyển nhanh: Workspace | Bộ nhớ máy | Đám mây / Git ---
        LinearLayout tabs = new LinearLayout(act);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackgroundColor(crumbBg);
        tabViews[0] = quickTab("\u2B50  " + act.getString(R.string.fb_tab_workspace), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                File w = LocalFiles.workspace();
                if (w == null) Toast.makeText(act, R.string.fb_unreadable, Toast.LENGTH_SHORT).show();
                else load(w);
            }
        });
        tabViews[1] = quickTab("\uD83D\uDCF1  " + act.getString(R.string.fb_tab_device), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                load(LocalFiles.primary());
            }
        });
        tabViews[2] = quickTab("\u2601  " + act.getString(R.string.fb_tab_cloud), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                if (cloudMenu != null) cloudMenu.run();
            }
        });
        for (TextView t : tabViews) tabs.addView(t, new LinearLayout.LayoutParams(0, dp(44), 1f));
        root.addView(tabs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        // --- thanh đường dẫn: các cấp thư mục chạm được (lướt ngang tự do) + nút Ngôi nhà về bộ nhớ gốc ---
        LinearLayout crumbBar = new LinearLayout(act);
        crumbBar.setOrientation(LinearLayout.HORIZONTAL);
        crumbBar.setGravity(Gravity.CENTER_VERTICAL);
        crumbBar.setBackgroundColor(crumbBg);
        crumbScroll = new FlowScrollView(act);
        crumbScroll.setHorizontalScrollBarEnabled(false);
        crumbRow = new LinearLayout(act);
        crumbRow.setOrientation(LinearLayout.HORIZONTAL);
        crumbRow.setGravity(Gravity.CENTER_VERTICAL);
        crumbScroll.addView(crumbRow, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        crumbBar.addView(crumbScroll, new LinearLayout.LayoutParams(0, dp(40), 1f));
        ImageView home = new ImageView(act);
        home.setImageResource(R.drawable.ic_home);
        home.setColorFilter(TEAL, PorterDuff.Mode.SRC_IN);
        home.setScaleType(ImageView.ScaleType.FIT_CENTER);
        home.setPadding(dp(12), dp(8), dp(12), dp(8));
        home.setContentDescription(act.getString(R.string.fb_tab_device));
        TypedValue homeRipple = new TypedValue();
        if (act.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, homeRipple, true)) {
            home.setBackgroundResource(homeRipple.resourceId);
        }
        home.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                load(LocalFiles.primary());
            }
        });
        crumbBar.addView(home, new LinearLayout.LayoutParams(dp(48), dp(40)));
        root.addView(crumbBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        // --- lối tắt: TextEditWorkspace, Delta, Fluxus, Download (chỉ những thư mục đang có), lướt ngang tự do ---
        quickDirs.clear();
        quickDirs.addAll(LocalFiles.quickPlaces(act, true));
        if (!quickDirs.isEmpty()) {
            HorizontalScrollView qs = new FlowScrollView(act);
            qs.setHorizontalScrollBarEnabled(false);
            qs.setBackgroundColor(crumbBg);
            quickRow = new LinearLayout(act);
            quickRow.setOrientation(LinearLayout.HORIZONTAL);
            quickRow.setGravity(Gravity.CENTER_VERTICAL);
            quickRow.setPadding(dp(10), dp(1), dp(6), dp(5));
            for (final File f : quickDirs) {
                TextView chip = new TextView(act);
                chip.setText(f.getName());
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                chip.setSingleLine(true);
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(dp(12), 0, dp(12), 0);
                chip.setTag(f);
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        load(f);
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
                lp.rightMargin = dp(8);
                quickRow.addView(chip, lp);
            }
            qs.addView(quickRow, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
            root.addView(qs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));
        }

        // --- hàng "← .." lùi ra thư mục cha (chỉ ở hộp thoại Lưu) ---
        if (saveMode) {
            upRow = new LinearLayout(act);
            upRow.setOrientation(LinearLayout.HORIZONTAL);
            upRow.setGravity(Gravity.CENTER_VERTICAL);
            upRow.setPadding(dp(16), 0, dp(16), 0);
            TypedValue upRipple = new TypedValue();
            if (act.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, upRipple, true)) {
                upRow.setBackgroundResource(upRipple.resourceId);
            }
            ImageView arrow = new ImageView(act);
            arrow.setImageResource(R.drawable.ic_arrow_left);
            arrow.setColorFilter(0xFF29B6F6, PorterDuff.Mode.SRC_IN);
            upRow.addView(arrow, new LinearLayout.LayoutParams(dp(28), dp(28)));
            TextView dots = new TextView(act);
            dots.setText("  ..");
            dots.setTextColor(fg);
            dots.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            upRow.addView(dots);
            upRow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (dir != null && dir.getParentFile() != null) load(dir.getParentFile());
                }
            });
            root.addView(upRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        }

        // --- danh sách ---
        listView = new ListView(act);
        listView.setDivider(null);
        listView.setFastScrollEnabled(true);
        adapter = new Adapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                onTap(position);
            }
        });
        listView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                return onLongTap(position);
            }
        });

        emptyView = new TextView(act);
        emptyView.setTextColor(sub);
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(24), dp(48), dp(24), dp(24));
        emptyView.setVisibility(View.GONE);

        android.widget.FrameLayout body = new android.widget.FrameLayout(act);
        body.addView(listView, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        body.addView(emptyView, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // --- thanh dưới ---
        LinearLayout footer = new LinearLayout(act);
        footer.setBackgroundColor(crumbBg);
        footer.setPadding(dp(12), dp(4), dp(12), dp(4));
        footer.setElevation(dp(4));

        // Hộp thoại Lưu dùng nút phẳng chữ HOA xanh ngọc (HỦY BỎ / LƯU LẠI); hộp thoại Mở giữ nút "Mở N file".
        actionButton = saveMode ? new Button(act, null, android.R.attr.borderlessButtonStyle) : new Button(act);
        actionButton.setAllCaps(saveMode);
        if (saveMode) {
            actionButton.setTextColor(TEAL);
            actionButton.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        }
        actionButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onAction();
            }
        });

        if (saveMode) {
            footer.setOrientation(LinearLayout.VERTICAL);

            // Hàng 1: "Tên tập tin:  [ tên ] . [ đuôi ]" — tên và đuôi tách thành hai ô riêng.
            LinearLayout nameRow = new LinearLayout(act);
            nameRow.setOrientation(LinearLayout.HORIZONTAL);
            nameRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = new TextView(act);
            label.setText(act.getString(R.string.file_name) + ":");
            label.setTextColor(sub);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            nameRow.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            String[] parts = FileNames.split(suggestedName);
            autoBase = parts[0].trim();
            nameInput = new EditText(act);
            nameInput.setSingleLine(true);
            nameInput.setHint(R.string.file_name);
            nameInput.setText(parts[0]);
            nameInput.setTextColor(fg);
            nameInput.setHintTextColor(sub);
            nameInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nlp.leftMargin = dp(8);
            nameRow.addView(nameInput, nlp);

            TextView dot = new TextView(act);
            dot.setText(" . ");
            dot.setTextColor(fg);
            dot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            dot.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            nameRow.addView(dot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            extInput = new EditText(act);
            extInput.setSingleLine(true);
            extInput.setHint("txt");
            extInput.setText(parts[1]);
            extInput.setTextColor(fg);
            extInput.setHintTextColor(sub);
            extInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            extInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            extInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override
                public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                    onAction();
                    return true;
                }
            });
            extInput.addTextChangedListener(new android.text.TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int st, int c, int af) { }

                @Override
                public void onTextChanged(CharSequence s, int st, int b, int c) { }

                @Override
                public void afterTextChanged(android.text.Editable s) {
                    if (!fieldsBusy) extTouched = true; // người dùng tự sửa đuôi: nghe theo đúng ô đuôi
                }
            });
            nameRow.addView(extInput, new LinearLayout.LayoutParams(dp(72), ViewGroup.LayoutParams.WRAP_CONTENT));
            footer.addView(nameRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            // Hàng 2: HỦY BỎ | LƯU LẠI, căn phải.
            LinearLayout buttons = new LinearLayout(act);
            buttons.setOrientation(LinearLayout.HORIZONTAL);
            buttons.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            Button cancel = new Button(act, null, android.R.attr.borderlessButtonStyle);
            cancel.setAllCaps(true);
            cancel.setText(R.string.cancel);
            cancel.setTextColor(sub);
            cancel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                }
            });
            buttons.addView(cancel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            buttons.addView(actionButton, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            footer.addView(buttons, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setGravity(Gravity.CENTER_VERTICAL);
            View filler = new View(act);
            footer.addView(filler, new LinearLayout.LayoutParams(0, 1, 1f));
            footer.addView(actionButton, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        root.addView(footer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(bg));
        }
        dialog.setOnKeyListener(new Dialog.OnKeyListener() {
            @Override
            public boolean onKey(android.content.DialogInterface d, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    if (!selected.isEmpty()) {
                        selected.clear();
                        refreshAll();
                    } else if (dir != null && dir.getParentFile() != null) {
                        load(dir.getParentFile());
                    } else {
                        dialog.dismiss();
                    }
                    return true;
                }
                return false;
            }
        });
        updateFooter();
        dialog.show();

        File first = start;
        if (first == null || !first.isDirectory()) first = LocalFiles.primary();
        load(first);
    }

    private final TextView[] tabViews = new TextView[3];

    private TextView quickTab(String text, View.OnClickListener l) {
        TextView t = new TextView(act);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(4), 0, dp(4), 0);
        TypedValue tv = new TypedValue();
        if (act.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            t.setBackgroundResource(tv.resourceId);
        }
        t.setOnClickListener(l);
        return t;
    }

    /** Tab đang đứng: chữ xanh ngọc đậm. Workspace sáng khi đường dẫn nằm trong Documents/TextEditWorkspace. */
    private void updateTabs() {
        if (tabViews[0] == null) return;
        File w = LocalFiles.workspace();
        boolean inWorkspace = false;
        if (dir != null && w != null) {
            String d = dir.getAbsolutePath();
            String ws = w.getAbsolutePath();
            inWorkspace = d.equals(ws) || d.startsWith(ws + File.separator);
        }
        for (int i = 0; i < 3; i++) {
            boolean on = (i == 0 && inWorkspace) || (i == 1 && !inWorkspace);
            tabViews[i].setTextColor(on ? TEAL : sub);
            tabViews[i].setTypeface(on ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
        }
    }

    private TextView headerButton(String text, View.OnClickListener l) {
        TextView t = new TextView(act);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        t.setGravity(Gravity.CENTER);
        t.setMinimumWidth(dp(48));
        t.setPadding(dp(8), dp(8), dp(8), dp(8));
        TypedValue tv = new TypedValue();
        if (act.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            t.setBackgroundResource(tv.resourceId);
        }
        t.setOnClickListener(l);
        return t;
    }

    // ---------- tải thư mục ----------

    private void load(final File d) {
        final int token = ++loadToken;
        final String sortBy = Prefs.get(act).getString(Prefs.SORT, "name");
        final boolean showHidden = Prefs.get(act).getBoolean(Prefs.HIDDEN, false);
        final boolean textOnly = Prefs.get(act).getBoolean(Prefs.TEXT_ONLY, true);
        Net.run(new Net.Task<ArrayList<Entry>>() {
            @Override
            public ArrayList<Entry> call() {
                File[] fs = d.listFiles();
                if (fs == null) return null;
                ArrayList<Entry> out = new ArrayList<>(fs.length);
                for (File f : fs) {
                    Entry e = new Entry();
                    e.file = f;
                    e.name = f.getName();
                    if (!showHidden && e.name.startsWith(".")) continue;
                    e.dir = f.isDirectory();
                    if (textOnly && (e.dir ? FileFilters.isJunkDir(e.name) : !FileFilters.showFile(f, e.name))) continue;
                    e.modified = f.lastModified();
                    if (!e.dir) e.size = f.length();
                    out.add(e);
                }
                Collections.sort(out, new Comparator<Entry>() {
                    @Override
                    public int compare(Entry x, Entry y) {
                        if (x.dir != y.dir) return x.dir ? -1 : 1; // thư mục luôn ở trên
                        int c;
                        if ("date".equals(sortBy)) c = x.modified == y.modified ? 0 : x.modified > y.modified ? -1 : 1;
                        else if ("size".equals(sortBy)) c = x.size == y.size ? 0 : x.size > y.size ? -1 : 1;
                        else if ("type".equals(sortBy)) c = extOf(x.name).compareTo(extOf(y.name));
                        else c = 0;
                        return c != 0 ? c : x.name.compareToIgnoreCase(y.name);
                    }
                });
                return out;
            }
        }, new Net.Done<ArrayList<Entry>>() {
            @Override
            public void done(ArrayList<Entry> list, Exception err) {
                if (token != loadToken || !dialog.isShowing()) return;
                if (list == null) {
                    Toast.makeText(act, R.string.fb_unreadable, Toast.LENGTH_SHORT).show();
                    if (dir == null) { // lần tải đầu tiên thất bại: vẫn hiện đường dẫn để người dùng đi lên
                        dir = d;
                        entries.clear();
                        selected.clear();
                        refreshAll();
                    }
                    return;
                }
                dir = d;
                entries.clear();
                entries.addAll(list);
                selected.clear();
                refreshAll();
                listView.setSelection(0);
            }
        });
    }

    private static String extOf(String name) {
        int i = name.lastIndexOf('.');
        return i <= 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    private void showSortMenu(View anchor) {
        PopupMenu pm = new PopupMenu(act, anchor);
        String cur = Prefs.get(act).getString(Prefs.SORT, "name");
        final String[] keys = {"name", "date", "size", "type"};
        int[] labels = {R.string.fb_sort_name, R.string.fb_sort_date, R.string.fb_sort_size, R.string.fb_sort_type};
        for (int i = 0; i < keys.length; i++) {
            MenuItem it = pm.getMenu().add(1, i, i, labels[i]);
            it.setCheckable(true);
            it.setChecked(keys[i].equals(cur));
        }
        pm.getMenu().setGroupCheckable(1, true, true);
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                Prefs.get(act).edit().putString(Prefs.SORT, keys[item.getItemId()]).apply();
                if (dir != null) load(dir);
                return true;
            }
        });
        pm.show();
    }

    private void showMoreMenu(View anchor) {
        PopupMenu pm = new PopupMenu(act, anchor);
        MenuItem hid = pm.getMenu().add(0, 1, 0, R.string.fb_hidden);
        hid.setCheckable(true);
        hid.setChecked(Prefs.get(act).getBoolean(Prefs.HIDDEN, false));
        MenuItem txt = pm.getMenu().add(0, 4, 1, R.string.fb_text_only);
        txt.setCheckable(true);
        txt.setChecked(Prefs.get(act).getBoolean(Prefs.TEXT_ONLY, true));
        if (systemPicker != null) pm.getMenu().add(0, 2, 2, R.string.fb_system_picker);
        pm.getMenu().add(0, 3, 3, R.string.close);
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                if (item.getItemId() == 1) {
                    boolean on = !Prefs.get(act).getBoolean(Prefs.HIDDEN, false);
                    Prefs.get(act).edit().putBoolean(Prefs.HIDDEN, on).apply();
                    if (dir != null) load(dir);
                } else if (item.getItemId() == 4) {
                    boolean on = !Prefs.get(act).getBoolean(Prefs.TEXT_ONLY, true);
                    Prefs.get(act).edit().putBoolean(Prefs.TEXT_ONLY, on).apply();
                    if (dir != null) load(dir);
                } else if (item.getItemId() == 2) {
                    dialog.dismiss();
                    systemPicker.run();
                } else {
                    dialog.dismiss();
                }
                return true;
            }
        });
        pm.show();
    }

    /** Tô nổi lối tắt của thư mục đang xem (hoặc thư mục cha của nó). */
    private void markQuick() {
        if (quickRow == null) return;
        String cur = dir == null ? "" : dir.getAbsolutePath();
        for (int i = 0; i < quickRow.getChildCount(); i++) {
            TextView chip = (TextView) quickRow.getChildAt(i);
            String p = ((File) chip.getTag()).getAbsolutePath();
            boolean here = cur.equals(p) || cur.startsWith(p + "/");
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setCornerRadius(dp(15));
            g.setColor(here ? 0x3326A69A : 0x00000000);
            g.setStroke(Math.max(1, dp(1)), here ? TEAL : (dark ? 0x55FFFFFF : 0x33000000));
            chip.setBackground(g);
            chip.setTextColor(here ? TEAL : fg);
            chip.setTypeface(here ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
        }
    }

    private void refreshAll() {
        adapter.notifyDataSetChanged();
        buildCrumbs();
        markQuick();
        updateTabs();
        updateFooter();
        if (upRow != null) upRow.setVisibility(dir != null && dir.getParentFile() != null ? View.VISIBLE : View.GONE);
        if (entries.isEmpty()) {
            emptyView.setText(R.string.fb_empty);
            emptyView.setVisibility(View.VISIBLE);
        } else {
            emptyView.setVisibility(View.GONE);
        }
    }

    private void buildCrumbs() {
        crumbRow.removeAllViews();
        if (dir == null) return;
        ArrayList<File> chain = new ArrayList<>();
        for (File f = dir; f != null; f = f.getParentFile()) chain.add(0, f);
        for (int i = 0; i < chain.size(); i++) {
            final File f = chain.get(i);
            boolean last = i == chain.size() - 1;
            String label = f.getParentFile() == null ? "/" : f.getName();
            TextView t = new TextView(act);
            t.setText(i == 0 ? label : "›  " + label);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            t.setTextColor(last ? TEAL : fg);
            t.setTypeface(last ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
            t.setSingleLine(true);
            t.setPadding(dp(i == 0 ? 14 : 4), dp(10), dp(8), dp(10));
            if (!last) {
                t.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        load(f);
                    }
                });
            }
            crumbRow.addView(t);
        }
        crumbScroll.post(new Runnable() {
            @Override
            public void run() {
                crumbScroll.fullScroll(View.FOCUS_RIGHT);
            }
        });
    }

    // ---------- thao tác ----------

    private void onTap(int position) {
        if (position < 0 || position >= entries.size()) return;
        Entry e = entries.get(position);
        if (!saveMode && !selected.isEmpty()) {
            if (!e.dir) toggle(e);
            return;
        }
        if (e.dir) {
            load(e.file);
        } else if (saveMode) {
            setNameFields(e.name);
        } else {
            ArrayList<File> one = new ArrayList<>();
            one.add(e.file);
            dialog.dismiss();
            openListener.onOpen(one);
        }
    }

    /** Điền một tên file có sẵn vào hai ô: phần trước dấu chấm cuối vào ô tên, phần sau vào ô đuôi. */
    private void setNameFields(String full) {
        String[] parts = FileNames.split(full);
        fieldsBusy = true;
        nameInput.setText(parts[0]);
        extInput.setText(parts[1]);
        fieldsBusy = false;
        autoBase = parts[0].trim();
        extTouched = false;
        nameInput.setSelection(nameInput.length());
    }

    /**
     * Tên file đầy đủ theo hai ô. Nếu người dùng gõ cả đuôi vào ô tên (vd "Door.lua") mà không đụng tới ô đuôi thì lấy
     * đúng ô tên, tránh thành "Door.lua.txt"; tên gợi ý hoặc file vừa chạm (có thể "a.tar" + "gz") luôn ghép nguyên vẹn.
     */
    private String currentSaveName() {
        String base = nameInput.getText().toString().trim();
        String ext = extInput.getText().toString().trim();
        if (!extTouched && !base.equals(autoBase) && FileNames.looksComplete(base)) return base;
        return FileNames.join(base, ext);
    }

    private boolean onLongTap(int position) {
        if (saveMode || position < 0 || position >= entries.size()) return false;
        Entry e = entries.get(position);
        if (e.dir) return false;
        toggle(e);
        return true;
    }

    private void toggle(Entry e) {
        String key = e.file.getAbsolutePath();
        if (!selected.remove(key)) selected.add(key);
        adapter.notifyDataSetChanged();
        updateFooter();
    }

    private void updateFooter() {
        if (saveMode) {
            actionButton.setText(R.string.action_save);
            actionButton.setVisibility(View.VISIBLE);
        } else if (selected.isEmpty()) {
            actionButton.setVisibility(View.GONE);
        } else {
            actionButton.setText(act.getString(R.string.fb_open_n, selected.size()));
            actionButton.setVisibility(View.VISIBLE);
        }
    }

    private void onAction() {
        if (saveMode) {
            String n = currentSaveName();
            if (n.isEmpty() || n.indexOf('/') >= 0) {
                Toast.makeText(act, R.string.fb_bad_name, Toast.LENGTH_SHORT).show();
                return;
            }
            if (dir == null || !dir.canWrite()) {
                Toast.makeText(act, R.string.fb_not_writable, Toast.LENGTH_LONG).show();
                return;
            }
            final File f = new File(dir, n);
            if (f.isDirectory()) {
                Toast.makeText(act, R.string.fb_bad_name, Toast.LENGTH_SHORT).show();
                return;
            }
            if (f.exists()) {
                new AlertDialog.Builder(act)
                        .setTitle(R.string.fb_overwrite_title)
                        .setMessage(act.getString(R.string.fb_overwrite_msg, f.getName()))
                        .setPositiveButton(R.string.fb_overwrite, new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int w) {
                                finishSave(f);
                            }
                        })
                        .setNegativeButton(R.string.cancel, null)
                        .show();
            } else {
                finishSave(f);
            }
        } else {
            ArrayList<File> files = new ArrayList<>();
            for (String p : selected) files.add(new File(p));
            dialog.dismiss();
            if (!files.isEmpty()) openListener.onOpen(files);
        }
    }

    private void finishSave(File f) {
        dialog.dismiss();
        saveListener.onSave(f);
    }

    private void newFolder() {
        if (dir == null) return;
        final EditText in = new EditText(act);
        in.setSingleLine(true);
        in.setHint(R.string.fb_folder_name);
        new AlertDialog.Builder(act)
                .setTitle(R.string.fb_new_folder)
                .setView(in)
                .setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        String n = in.getText().toString().trim();
                        if (n.isEmpty() || n.indexOf('/') >= 0) return;
                        File f = new File(dir, n);
                        if (f.mkdirs() || f.isDirectory()) load(dir);
                        else Toast.makeText(act, R.string.fb_not_writable, Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ---------- adapter ----------

    private final class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return entries.size();
        }

        @Override
        public Object getItem(int position) {
            return entries.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convert, ViewGroup parent) {
            Holder h;
            if (convert == null) {
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(10), dp(16), dp(10));
                ImageView icon = new ImageView(act);
                row.addView(icon, new LinearLayout.LayoutParams(dp(28), dp(28)));
                LinearLayout col = new LinearLayout(act);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cp.leftMargin = dp(16);
                row.addView(col, cp);
                TextView name = new TextView(act);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                col.addView(name);
                TextView meta = new TextView(act);
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                meta.setSingleLine(true);
                col.addView(meta);
                h = new Holder();
                h.row = row;
                h.icon = icon;
                h.name = name;
                h.meta = meta;
                row.setTag(h);
                convert = row;
            } else {
                h = (Holder) convert.getTag();
            }
            Entry e = entries.get(position);
            boolean sel = selected.contains(e.file.getAbsolutePath());
            h.row.setBackgroundColor(sel ? 0x33009688 : Color.TRANSPARENT);
            h.name.setText(e.name);
            h.name.setTextColor(fg);
            if (e.dir) {
                h.icon.setImageResource(R.drawable.ic_dir);
                h.icon.clearColorFilter();
                // Thư mục hiện ngày sửa đổi ngay dưới tên, như trong hộp thoại Lưu của QuickEdit.
                h.meta.setVisibility(View.VISIBLE);
                h.meta.setTextColor(sub);
                h.meta.setText(dateFormat.format(new Date(e.modified)));
            } else {
                h.icon.setImageResource(R.drawable.ic_file);
                // Tệp Roblox Luau (.lua / .luau) có icon xanh Roblox #00A2FF, các tệp khác xám xanh.
                String lowerName = e.name.toLowerCase(java.util.Locale.ROOT);
                boolean luau = lowerName.endsWith(".lua") || lowerName.endsWith(".luau");
                h.icon.setColorFilter(luau ? 0xFF00A2FF : dark ? 0xFFB0BEC5 : 0xFF607D8B, PorterDuff.Mode.SRC_IN);
                h.meta.setVisibility(View.VISIBLE);
                h.meta.setTextColor(sub);
                h.meta.setText(Formatter.formatShortFileSize(act, e.size) + "  ·  "
                        + dateFormat.format(new Date(e.modified)));
            }
            return convert;
        }
    }

    private static final class Holder {
        LinearLayout row;
        ImageView icon;
        TextView name;
        TextView meta;
    }
}
