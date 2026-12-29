package com.example.textedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.Formatter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * Trình duyệt file riêng của app, làm theo QuickEdit: banner chàm + xanh lơ có tiêu đề và đường dẫn (breadcrumb),
 * thư mục xanh nhạt, ô tìm kiếm lọc tức thì (bỏ dấu, nhiều từ), chế độ Mini Drawer — ngăn kéo trượt từ mép phải chiếm
 * ~78% bề rộng, phía sau là mã nguồn mờ đi — và chế độ toàn màn hình, thanh hành động dưới đáy (File mới / Thư mục / Chọn
 * nhiều → Mở (n)), chọn nhiều file bằng cách nhấn giữ, và chế độ "Lưu thành" có ô nhập tên file.
 */
final class FileBrowser {

    interface OpenListener {
        void onOpen(List<File> files);
    }

    interface SaveListener {
        void onSave(File file);
    }

    private static final int TEAL = 0xFF009688;
    private static final int NAVY = 0xFF1B245D;      // thanh trạng thái phía trên banner

    private static final class Entry {
        File file;
        String name;
        String fold;   // tên đã bỏ dấu, chữ thường — để lọc nhanh
        boolean dir;
        long size;
        long modified;
    }

    /**
     * systemPicker: chạy khi người dùng chọn "Bộ chọn tệp hệ thống" (SAF) trong menu ⋮; có thể null.
     * cloudMenu: chạy khi chạm tab "Đám mây / Git" (trình duyệt tự đóng trước); có thể null.
     */
    static void showOpen(Activity a, File start, OpenListener l, Runnable systemPicker, Runnable cloudMenu) {
        showOpen(a, start, null, l, systemPicker, cloudMenu);
    }

    /** current: tệp đang mở trong ô soạn thảo (nếu có) — được tô nổi và cuộn tới khi thư mục của nó hiện ra. */
    static void showOpen(Activity a, File start, File current, OpenListener l, Runnable systemPicker,
                         Runnable cloudMenu) {
        new FileBrowser(a, false, start, current, null, l, null, systemPicker, cloudMenu, true).show();
    }

    static void showSave(Activity a, File start, String name, SaveListener l, Runnable systemPicker,
                         Runnable cloudMenu) {
        new FileBrowser(a, true, start, null, name, null, l, systemPicker, cloudMenu, true).show();
    }

    private final Activity act;
    private final boolean saveMode;
    private final boolean mini;              // ngăn kéo trượt gọn (chỉ khi mở file); false = toàn màn hình
    private final boolean animate;           // có hiệu ứng trượt khi mở không (tắt khi đổi chế độ)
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
    private final int crumbBg;

    private final ArrayList<Entry> entries = new ArrayList<>();   // toàn bộ thư mục đang xem
    private final ArrayList<Entry> shown = new ArrayList<>();     // sau khi lọc theo ô tìm kiếm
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
    private Button actionButton;             // chỉ ở hộp thoại Lưu
    private EditText nameInput;
    private EditText extInput;
    private LinearLayout upRow;
    private String autoBase = "";        // phần tên do chương trình điền sẵn (gợi ý hoặc file vừa chạm)
    private boolean extTouched;          // người dùng đã tự sửa ô đuôi
    private boolean fieldsBusy;          // đang điền ô tên/đuôi bằng code, không tính là người dùng sửa
    private BaseAdapter adapter;
    private File start;
    private final File current;          // tệp đang mở trong ô soạn thảo (có thể null)

    // Tìm kiếm lọc tức thì
    private LinearLayout searchBar;
    private EditText searchInput;
    private ImageView searchClear;
    private boolean searchOn;
    private boolean searchBusy;          // đang xoá ô tìm kiếm bằng code (khi đổi thư mục)
    private String query = "";

    // Thanh hành động dưới đáy (hộp thoại Mở)
    private boolean multiMode;           // đang ở chế độ "Chọn nhiều"
    private LinearLayout multiBtn;
    private int rippleRes;

    private final TextView[] tabViews = new TextView[3];

    private FileBrowser(Activity a, boolean saveMode, File start, File current, String name, OpenListener ol,
                        SaveListener sl, Runnable systemPicker, Runnable cloudMenu, boolean animate) {
        this.current = current;
        this.act = a;
        this.systemPicker = systemPicker;
        this.cloudMenu = cloudMenu;
        this.saveMode = saveMode;
        this.mini = !saveMode && Prefs.get(a).getBoolean(Prefs.FB_MINI, true);
        this.animate = animate;
        this.openListener = ol;
        this.saveListener = sl;
        this.suggestedName = name == null ? "" : name;
        this.start = start;
        this.dark = Prefs.isDark(a);
        this.black = Prefs.isBlack(a);
        this.bg = black ? 0xFF000000 : dark ? 0xFF303030 : 0xFFFFFFFF;
        this.fg = dark ? 0xFFF2F2F2 : 0xFF212121;
        this.sub = dark ? 0xFFB5B5B5 : 0xFF757575;
        this.crumbBg = black ? 0xFF0D0D0D : dark ? 0xFF383838 : 0xFFECEFF1;
        this.dialog = new Dialog(a, dark ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);
        TypedValue rv = new TypedValue();
        if (a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, rv, true)) rippleRes = rv.resourceId;
    }

    private int dp(int v) {
        return (int) (v * act.getResources().getDisplayMetrics().density);
    }

    private void show() {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        root.addView(buildBanner(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(buildSearchBar(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        int tabH = mini ? 40 : 44;
        root.addView(buildTabs(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(tabH)));

        View quick = buildQuickRow();
        if (quick != null) {
            root.addView(quick, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));
        }

        if (saveMode) root.addView(buildUpRow(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        root.addView(buildBody(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        if (saveMode) {
            root.addView(buildSaveFooter(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            root.addView(buildActionBar(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
        }

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.setBackgroundDrawable(new ColorDrawable(bg));
            w.setStatusBarColor(black ? 0xFF000000 : NAVY); // dải trạng thái ngay trên banner
            if (mini) {
                // Mini Drawer: cửa sổ hẹp ghim mép phải, phần còn lại của màn hình mờ đi và chạm vào là đóng.
                int screenW = act.getResources().getDisplayMetrics().widthPixels;
                w.setLayout(Math.min(Math.round(screenW * 0.78f), dp(560)), ViewGroup.LayoutParams.MATCH_PARENT);
                w.setGravity(Gravity.END);
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                w.setDimAmount(0.45f);
                dialog.setCanceledOnTouchOutside(true);
                w.setWindowAnimations(animate ? R.style.FbDrawerAnim : R.style.FbNoAnim);
            } else {
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                if (!animate) w.setWindowAnimations(R.style.FbNoAnim);
            }
        }
        dialog.setOnKeyListener(new Dialog.OnKeyListener() {
            @Override
            public boolean onKey(android.content.DialogInterface d, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    if (searchOn) {
                        setSearchOpen(false);
                    } else if (multiMode || !selected.isEmpty()) {
                        multiMode = false;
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

    // ---------- dựng giao diện ----------

    /** Banner: tiêu đề + các nút (tìm kiếm, chế độ, sắp xếp, ⋮) và đường dẫn ngay bên dưới, trên nền chàm/xanh lơ. */
    private View buildBanner() {
        LinearLayout banner = new LinearLayout(act);
        banner.setOrientation(LinearLayout.VERTICAL);
        banner.setBackground(new FbBanner(black));
        banner.setElevation(dp(4));

        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(mini ? 16 : 18), 0, dp(4), 0);

        TextView title = new TextView(act);
        title.setText(saveMode ? R.string.fb_save_title : R.string.fb_open_title);
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        top.addView(iconButton(R.drawable.ic_search, R.string.fb_search_cd, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setSearchOpen(!searchOn);
            }
        }));
        if (saveMode) {
            top.addView(iconButton(R.drawable.ic_new_folder, R.string.fb_new_folder, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    newFolder();
                }
            }));
        } else {
            // Đang ở ngăn kéo gọn thì nút mở rộng ra toàn màn hình, và ngược lại.
            top.addView(iconButton(mini ? R.drawable.ic_fullscreen : R.drawable.ic_drawer_mini,
                    mini ? R.string.fb_mode_full : R.string.fb_mode_mini, new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            switchMode();
                        }
                    }));
        }
        top.addView(iconButton(R.drawable.ic_sort, R.string.fb_sort, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSortMenu(v);
            }
        }));
        top.addView(iconButton(R.drawable.ic_more, R.string.action_more, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showMoreMenu(v);
            }
        }));
        banner.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        // Đường dẫn: các cấp thư mục chạm được, lướt ngang tự do.
        crumbScroll = new FlowScrollView(act);
        crumbScroll.setHorizontalScrollBarEnabled(false);
        crumbRow = new LinearLayout(act);
        crumbRow.setOrientation(LinearLayout.HORIZONTAL);
        crumbRow.setGravity(Gravity.CENTER_VERTICAL);
        crumbScroll.addView(crumbRow, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        banner.addView(crumbScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        banner.setPadding(0, 0, 0, dp(8));
        return banner;
    }

    private ImageView iconButton(int icon, int description, View.OnClickListener l) {
        ImageView v = new ImageView(act);
        v.setImageResource(icon);
        v.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setPadding(dp(10), dp(10), dp(10), dp(10));
        v.setContentDescription(act.getString(description));
        TypedValue tv = new TypedValue();
        if (act.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            v.setBackgroundResource(tv.resourceId);
        }
        v.setOnClickListener(l);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        return v;
    }

    /** Ô tìm kiếm (ẩn sẵn, bấm kính lúp để hiện): gõ tới đâu lọc tới đó, có nút ✕ xoá nhanh. */
    private View buildSearchBar() {
        searchBar = new LinearLayout(act);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setBackgroundColor(crumbBg);
        searchBar.setPadding(dp(12), dp(8), dp(12), dp(6));
        searchBar.setVisibility(View.GONE);

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(dark ? 0x26FFFFFF : 0x14000000);
        g.setCornerRadius(dp(20));
        box.setBackground(g);

        ImageView icon = new ImageView(act);
        icon.setImageResource(R.drawable.ic_search);
        icon.setColorFilter(sub, PorterDuff.Mode.SRC_IN);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(18), dp(18));
        ip.leftMargin = dp(12);
        box.addView(icon, ip);

        searchInput = new EditText(act);
        searchInput.setBackground(null);
        searchInput.setHint(R.string.fb_search_hint);
        searchInput.setHintTextColor(sub);
        searchInput.setTextColor(fg);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        searchInput.setSingleLine(true);
        searchInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        searchInput.setPadding(dp(10), 0, dp(4), 0);
        box.addView(searchInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int af) { }

            @Override
            public void onTextChanged(CharSequence s, int st, int b, int c) { }

            @Override
            public void afterTextChanged(Editable s) {
                if (searchBusy) return;
                query = s.toString();
                searchClear.setVisibility(query.length() > 0 ? View.VISIBLE : View.GONE);
                rebuildShown();
                adapter.notifyDataSetChanged();
                updateEmpty();
                listView.setSelection(0);
            }
        });
        searchInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                hideKeyboard();
                return true;
            }
        });

        searchClear = new ImageView(act);
        searchClear.setImageResource(R.drawable.ic_close);
        searchClear.setColorFilter(sub, PorterDuff.Mode.SRC_IN);
        searchClear.setPadding(dp(11), dp(11), dp(11), dp(11));
        searchClear.setContentDescription(act.getString(R.string.lang_clear));
        searchClear.setVisibility(View.GONE);
        searchClear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                searchInput.setText("");
            }
        });
        box.addView(searchClear, new LinearLayout.LayoutParams(dp(40), dp(40)));

        searchBar.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        return searchBar;
    }

    private void setSearchOpen(boolean on) {
        if (on == searchOn) return;
        searchOn = on;
        searchBar.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            searchInput.requestFocus();
            searchInput.post(new Runnable() {
                @Override
                public void run() {
                    InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT);
                }
            });
        } else {
            searchInput.setText(""); // bộ lắng nghe tự đặt lại danh sách đầy đủ
            hideKeyboard();
        }
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && searchInput != null) imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        } catch (RuntimeException ignored) {
            // không có bàn phím để hạ — bỏ qua
        }
    }

    /** Thanh chuyển nhanh: Workspace | Bộ nhớ máy | Đám mây / Git. */
    private View buildTabs() {
        LinearLayout tabs = new LinearLayout(act);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackgroundColor(crumbBg);
        String gap = mini ? " " : "  ";
        tabViews[0] = quickTab("\u2B50" + gap + act.getString(R.string.fb_tab_workspace), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                File w = LocalFiles.workspace();
                if (w == null) Toast.makeText(act, R.string.fb_unreadable, Toast.LENGTH_SHORT).show();
                else load(w);
            }
        });
        tabViews[1] = quickTab("\uD83D\uDCF1" + gap + act.getString(R.string.fb_tab_device), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                load(LocalFiles.primary());
            }
        });
        tabViews[2] = quickTab("\u2601" + gap + act.getString(R.string.fb_tab_cloud), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                if (cloudMenu != null) cloudMenu.run();
            }
        });
        for (TextView t : tabViews) tabs.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        return tabs;
    }

    private TextView quickTab(String text, View.OnClickListener l) {
        TextView t = new TextView(act);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, mini ? 12 : 13);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(4), 0, dp(4), 0);
        if (rippleRes != 0) t.setBackgroundResource(rippleRes);
        t.setOnClickListener(l);
        return t;
    }

    /** Lối tắt: TextEditWorkspace, Delta, Fluxus, Download (chỉ những thư mục đang có), lướt ngang tự do. */
    private View buildQuickRow() {
        quickDirs.clear();
        quickDirs.addAll(LocalFiles.quickPlaces(act, true));
        if (quickDirs.isEmpty()) return null;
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
        return qs;
    }

    /** Hàng "← .." lùi ra thư mục cha (chỉ ở hộp thoại Lưu). */
    private View buildUpRow() {
        upRow = new LinearLayout(act);
        upRow.setOrientation(LinearLayout.HORIZONTAL);
        upRow.setGravity(Gravity.CENTER_VERTICAL);
        upRow.setPadding(dp(16), 0, dp(16), 0);
        if (rippleRes != 0) upRow.setBackgroundResource(rippleRes);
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
        return upRow;
    }

    /** Danh sách file + dòng báo trống / không khớp. */
    private View buildBody() {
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
        // Vuốt danh sách thì hạ bàn phím để thấy hết kết quả lọc.
        listView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
                if (scrollState == SCROLL_STATE_TOUCH_SCROLL && searchOn) hideKeyboard();
            }

            @Override
            public void onScroll(AbsListView view, int first, int visible, int total) { }
        });

        emptyView = new TextView(act);
        emptyView.setTextColor(sub);
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(24), dp(48), dp(24), dp(24));
        emptyView.setVisibility(View.GONE);

        FrameLayout body = new FrameLayout(act);
        body.addView(listView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        body.addView(emptyView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        return body;
    }

    /** Thanh hành động ở đáy hộp thoại Mở: File mới | Thư mục | Chọn nhiều → Mở (n). */
    private View buildActionBar() {
        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(crumbBg);
        bar.setElevation(dp(4));
        bar.setPadding(dp(4), dp(2), dp(4), dp(2));

        bar.addView(barButton(R.drawable.ic_new_file, act.getString(R.string.fb_new_file), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                newFile();
            }
        }), barLp());
        bar.addView(barButton(R.drawable.ic_new_folder, act.getString(R.string.fb_new_folder),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        newFolder();
                    }
                }), barLp());
        multiBtn = barButton(R.drawable.ic_multi, act.getString(R.string.fb_multi), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onMultiButton();
            }
        });
        bar.addView(multiBtn, barLp());
        return bar;
    }

    private LinearLayout.LayoutParams barLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        return lp;
    }

    /** Nút dọc: biểu tượng trên, nhãn nhỏ dưới. Tag giữ hai view để cập nhật sau. */
    private LinearLayout barButton(int iconRes, String label, View.OnClickListener l) {
        LinearLayout b = new LinearLayout(act);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(4), dp(4), dp(4), dp(4));
        if (rippleRes != 0) b.setBackgroundResource(rippleRes);
        ImageView ic = new ImageView(act);
        ic.setImageResource(iconRes);
        ic.setColorFilter(fg, PorterDuff.Mode.SRC_IN);
        b.addView(ic, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView tv = new TextView(act);
        tv.setText(label);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, dp(2), 0, 0);
        b.addView(tv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        b.setTag(new View[]{ic, tv});
        b.setOnClickListener(l);
        return b;
    }

    /** Chân hộp thoại Lưu: ô tên + đuôi, nút HỦY BỎ / LƯU LẠI. */
    private View buildSaveFooter() {
        LinearLayout footer = new LinearLayout(act);
        footer.setBackgroundColor(crumbBg);
        footer.setPadding(dp(12), dp(4), dp(12), dp(4));
        footer.setElevation(dp(4));
        footer.setOrientation(LinearLayout.VERTICAL);

        // Nút phẳng chữ HOA xanh ngọc (HỦY BỎ / LƯU LẠI).
        actionButton = new Button(act, null, android.R.attr.borderlessButtonStyle);
        actionButton.setAllCaps(true);
        actionButton.setTextColor(TEAL);
        actionButton.setTypeface(Typeface.DEFAULT_BOLD);
        actionButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onAction();
            }
        });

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
        dot.setTypeface(Typeface.DEFAULT_BOLD);
        nameRow.addView(dot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        extInput = new EditText(act);
        extInput.setSingleLine(true);
        extInput.setHint("txt");
        extInput.setText(parts[1]);
        extInput.setTextColor(fg);
        extInput.setHintTextColor(sub);
        extInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        extInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        extInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                onAction();
                return true;
            }
        });
        extInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int af) { }

            @Override
            public void onTextChanged(CharSequence s, int st, int b, int c) { }

            @Override
            public void afterTextChanged(Editable s) {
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
        return footer;
    }

    /** Đổi qua lại giữa ngăn kéo gọn và toàn màn hình: nhớ lựa chọn, mở lại đúng thư mục đang xem, không hiệu ứng. */
    private void switchMode() {
        Prefs.get(act).edit().putBoolean(Prefs.FB_MINI, !mini).apply();
        File here = dir;
        hideKeyboard();
        dialog.dismiss();
        new FileBrowser(act, false, here, current, null, openListener, null, systemPicker, cloudMenu, false).show();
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
            tabViews[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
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
                    e.fold = FileSearch.fold(e.name);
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
                if (!multiMode) selected.clear(); // "Chọn nhiều" giữ lựa chọn khi đi qua các thư mục
                clearSearchText();               // sang thư mục khác thì bỏ bộ lọc cũ
                LocalFiles.rememberDir(act, d);  // lần sau mở file sẽ bắt đầu ở đây nếu không có tệp nào đang mở
                refreshAll();
                int at = -1;
                if (current != null) {
                    for (int i = 0; i < shown.size(); i++) {
                        if (shown.get(i).file.equals(current)) {
                            at = i;
                            break;
                        }
                    }
                }
                if (at >= 0) listView.setSelectionFromTop(at, dp(72)); // tệp đang mở nằm gần đầu danh sách
                else listView.setSelection(0);
            }
        });
    }

    private static String extOf(String name) {
        int i = name.lastIndexOf('.');
        return i <= 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    private void clearSearchText() {
        query = "";
        if (searchInput != null && searchInput.length() > 0) {
            searchBusy = true;
            searchInput.setText("");
            searchBusy = false;
            searchClear.setVisibility(View.GONE);
        }
    }

    /** Dựng lại danh sách hiển thị theo ô tìm kiếm (giữ nguyên thứ tự đã sắp xếp). */
    private void rebuildShown() {
        shown.clear();
        String[] tokens = FileSearch.tokens(query);
        if (tokens.length == 0) {
            shown.addAll(entries);
            return;
        }
        for (Entry e : entries) {
            if (FileSearch.matches(e.fold, tokens)) shown.add(e);
        }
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
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(15));
            g.setColor(here ? 0x3326A69A : 0x00000000);
            g.setStroke(Math.max(1, dp(1)), here ? TEAL : (dark ? 0x55FFFFFF : 0x33000000));
            chip.setBackground(g);
            chip.setTextColor(here ? TEAL : fg);
            chip.setTypeface(here ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private void refreshAll() {
        rebuildShown();
        adapter.notifyDataSetChanged();
        buildCrumbs();
        markQuick();
        updateTabs();
        updateFooter();
        updateEmpty();
        if (upRow != null) upRow.setVisibility(dir != null && dir.getParentFile() != null ? View.VISIBLE : View.GONE);
    }

    private void updateEmpty() {
        if (entries.isEmpty()) {
            emptyView.setText(R.string.fb_empty);
            emptyView.setVisibility(View.VISIBLE);
        } else if (shown.isEmpty()) {
            emptyView.setText(act.getString(R.string.fb_no_match, query.trim()));
            emptyView.setVisibility(View.VISIBLE);
        } else {
            emptyView.setVisibility(View.GONE);
        }
    }

    /** Đường dẫn trong banner: chữ trắng, cấp cuối đậm, dấu › mờ. */
    private void buildCrumbs() {
        crumbRow.removeAllViews();
        if (dir == null) return;
        ArrayList<File> chain = new ArrayList<>();
        for (File f = dir; f != null; f = f.getParentFile()) chain.add(0, f);
        for (int i = 0; i < chain.size(); i++) {
            final File f = chain.get(i);
            boolean last = i == chain.size() - 1;
            if (i > 0) {
                TextView sep = new TextView(act);
                sep.setText("\u203A");
                sep.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                sep.setTextColor(0x99FFFFFF);
                crumbRow.addView(sep);
            }
            String label = f.getParentFile() == null ? "/" : f.getName();
            TextView t = new TextView(act);
            t.setText(label);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            t.setTextColor(last ? Color.WHITE : 0xCCFFFFFF);
            t.setTypeface(last ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            t.setSingleLine(true);
            t.setPadding(dp(i == 0 ? (mini ? 16 : 18) : 8), dp(10), dp(8), dp(10));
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
        if (position < 0 || position >= shown.size()) return;
        Entry e = shown.get(position);
        if (searchOn) hideKeyboard();
        if (!saveMode && !multiMode && !selected.isEmpty()) { // chọn bằng nhấn giữ: chạm là bật/tắt file
            if (!e.dir) toggle(e);
            return;
        }
        if (e.dir) {
            load(e.file);
        } else if (saveMode) {
            setNameFields(e.name);
        } else if (multiMode) {
            toggle(e);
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
        if (saveMode || position < 0 || position >= shown.size()) return false;
        Entry e = shown.get(position);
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
            return;
        }
        if (multiBtn == null) return;
        // "Chọn nhiều" → "Mở (n)" khi đang chọn (nút bấm hoặc nhấn giữ), nổi màu xanh ngọc.
        int n = selected.size();
        boolean active = multiMode || n > 0;
        View[] parts = (View[]) multiBtn.getTag();
        ImageView ic = (ImageView) parts[0];
        TextView tv = (TextView) parts[1];
        tv.setText(active ? act.getString(R.string.fb_open_n, n) : act.getString(R.string.fb_multi));
        tv.setTextColor(active ? TEAL : fg);
        tv.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        ic.setImageResource(active ? R.drawable.ic_check : R.drawable.ic_multi);
        ic.setColorFilter(active ? TEAL : fg, PorterDuff.Mode.SRC_IN);
        if (active) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(0x26009688);
            g.setCornerRadius(dp(10));
            multiBtn.setBackground(g);
        } else if (rippleRes != 0) {
            multiBtn.setBackgroundResource(rippleRes);
        } else {
            multiBtn.setBackground(null);
        }
    }

    /** Nút thứ ba của thanh dưới: vào chế độ chọn nhiều → mở các file đã chọn → (không chọn gì) thoát chế độ. */
    private void onMultiButton() {
        if (!selected.isEmpty()) {
            onAction();
        } else if (multiMode) {
            multiMode = false;
            adapter.notifyDataSetChanged();
            updateFooter();
        } else {
            multiMode = true;
            updateFooter();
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

    /** Ô nhập có lề hai bên cho hộp thoại tạo mới; bàn phím tự bật. */
    private View padded(EditText in) {
        FrameLayout f = new FrameLayout(act);
        f.setPadding(dp(20), dp(8), dp(20), 0);
        f.addView(in, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return f;
    }

    private void showKeyboardFor(AlertDialog d) {
        if (d.getWindow() != null) {
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
    }

    private void newFolder() {
        if (dir == null) return;
        final EditText in = new EditText(act);
        in.setSingleLine(true);
        in.setHint(R.string.fb_folder_name);
        AlertDialog d = new AlertDialog.Builder(act)
                .setTitle(R.string.fb_new_folder)
                .setView(padded(in))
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
                .create();
        showKeyboardFor(d);
        d.show();
    }

    /** Tạo file trống trong thư mục đang xem rồi mở ngay trong trình soạn thảo. */
    private void newFile() {
        if (dir == null) return;
        final EditText in = new EditText(act);
        in.setSingleLine(true);
        in.setHint(R.string.fb_file_name);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        AlertDialog d = new AlertDialog.Builder(act)
                .setTitle(R.string.fb_new_file)
                .setView(padded(in))
                .setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int w) {
                        String n = in.getText().toString().trim();
                        if (n.isEmpty() || n.indexOf('/') >= 0) {
                            Toast.makeText(act, R.string.fb_bad_name, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        File f = new File(dir, n);
                        if (f.exists()) {
                            Toast.makeText(act, act.getString(R.string.fb_exists, n), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        boolean ok;
                        try {
                            ok = f.createNewFile();
                        } catch (IOException | SecurityException ex) {
                            ok = false;
                        }
                        if (!ok) {
                            Toast.makeText(act, R.string.fb_not_writable, Toast.LENGTH_LONG).show();
                            return;
                        }
                        ArrayList<File> one = new ArrayList<>();
                        one.add(f);
                        dialog.dismiss();
                        openListener.onOpen(one);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        showKeyboardFor(d);
        d.show();
    }

    // ---------- adapter ----------

    private final class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int position) {
            return shown.get(position);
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
                row.setPadding(dp(mini ? 14 : 16), dp(10), dp(12), dp(10));
                ImageView icon = new ImageView(act);
                row.addView(icon, new LinearLayout.LayoutParams(dp(30), dp(30)));
                LinearLayout col = new LinearLayout(act);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cp.leftMargin = dp(mini ? 14 : 16);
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
                ImageView check = new ImageView(act);
                check.setImageResource(R.drawable.ic_check);
                check.setColorFilter(TEAL, PorterDuff.Mode.SRC_IN);
                check.setVisibility(View.GONE);
                LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(dp(22), dp(22));
                kp.leftMargin = dp(8);
                row.addView(check, kp);
                h = new Holder();
                h.row = row;
                h.icon = icon;
                h.name = name;
                h.meta = meta;
                h.check = check;
                row.setTag(h);
                convert = row;
            } else {
                h = (Holder) convert.getTag();
            }
            Entry e = shown.get(position);
            boolean sel = selected.contains(e.file.getAbsolutePath());
            h.row.setBackgroundColor(sel ? 0x33009688 : Color.TRANSPARENT);
            h.check.setVisibility(sel ? View.VISIBLE : View.GONE);
            h.name.setText(e.name);
            boolean isCur = current != null && !e.dir && e.file.equals(current);
            if (isCur && !sel) h.row.setBackgroundColor(0x1F009688); // tệp đang mở: nền xanh ngọc nhạt
            h.name.setTextColor(isCur ? TEAL : fg);
            h.name.setTypeface(isCur ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            if (e.dir) {
                h.icon.setImageResource(R.drawable.ic_dir_qe);
                h.icon.clearColorFilter();
                // Thư mục hiện ngày sửa đổi ngay dưới tên, như QuickEdit.
                h.meta.setVisibility(View.VISIBLE);
                h.meta.setTextColor(sub);
                h.meta.setText(dateFormat.format(new Date(e.modified)));
            } else {
                h.icon.setImageResource(R.drawable.ic_file);
                // Tệp Roblox Luau (.lua / .luau) có icon xanh Roblox #00A2FF, các tệp khác xám xanh.
                String lowerName = e.name.toLowerCase(Locale.ROOT);
                boolean luau = lowerName.endsWith(".lua") || lowerName.endsWith(".luau");
                h.icon.setColorFilter(luau ? 0xFF00A2FF : dark ? 0xFFB0BEC5 : 0xFF607D8B, PorterDuff.Mode.SRC_IN);
                h.meta.setVisibility(View.VISIBLE);
                h.meta.setTextColor(sub);
                h.meta.setText(Formatter.formatShortFileSize(act, e.size) + "  \u00B7  "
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
        ImageView check;
    }
}
