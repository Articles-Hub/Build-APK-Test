package com.example.textedit;

import android.app.ActionBar;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.Layout;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.ActionMode;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ListView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.ToggleButton;
import android.widget.Toast;
import android.widget.VideoView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Trình soạn thảo văn bản nhiều thẻ: hoàn tác không giới hạn, tìm/thay thế, nhiều bảng mã,
 * tô màu cú pháp, xem trước, chạy mã, kết nối máy chủ/Git/root.
 */
public class MainActivity extends Activity {

    private static final int REQ_OPEN = 1;
    private static final int REQ_SAVE_AS = 2;
    private static final int MENU_INDENT = 9001;
    private static final int MENU_OUTDENT = 9002;
    private static final int MAX_FILE = 12 * 1024 * 1024;

    /** Các tài liệu sống sót qua recreate() khi đổi giao diện hoặc ngôn ngữ. */
    private static final ArrayList<Doc> sDocs = new ArrayList<>();
    private static int sCur = 0;

    /** Ô soạn thảo của thẻ đang mở (bí danh trỏ vào một phần tử của editors). */
    private LineNumberEditText editor;
    /**
     * Mỗi tài liệu đang mở có MỘT ô soạn thảo riêng; đổi thẻ chỉ ẩn/hiện ô nên giữ nguyên dàn chữ, màu cú pháp, vị trí cuộn,
     * con trỏ — không nạp lại cả file (file 1MB/22 nghìn dòng nạp lại mất vài giây và làm app đứng hình).
     */
    private final ArrayList<LineNumberEditText> editors = new ArrayList<>();
    private static final int MAX_EDITORS = 5;
    private static final long MAX_EDITOR_CHARS = 4L * 1024 * 1024;
    private ActionMode.Callback selectionCb;
    private FrameLayout bgRoot;
    private ImageView bgImage;
    private VideoView bgVideo;
    private HorizontalScrollView tabScroll;
    private LinearLayout tabRow;
    private View searchPanel;
    private EditText findInput;
    private EditText replaceInput;
    private CheckBox tgCase;
    private CheckBox tgRegex;
    private View bgDim;
    private View toolbar;
    private View statusBar;
    private TextView statusPos;
    private TextView statusLang;
    private TextView statusEnc;
    private HighlightController hl;
    private SearchHighlighter sh;
    private SideDrawer drawer;
    private CheckBox tgWord;
    private View replaceRow;
    private LinearLayout drawerList;
    private HorizontalScrollView miniBarScroll;
    private LinearLayout miniBarContainer;
    private LinearLayout rootCol;

    // Thanh lỗi nổi + nút Chạy / Kiểm tra
    private View errorBar;
    private TextView errorText;
    private TextView errorGo;
    private LinearLayout runBtn;          // nút Chạy trong hàng nút nhanh (đổi thành Kiểm tra với mã Luau)
    private boolean runIsCheck;           // tài liệu hiện tại là Luau/Roblox: Chạy = Kiểm tra

    private static final int REQ_STORAGE = 3;
    private static final int REQ_STORAGE_SETTINGS = 4;
    private Runnable afterStorageGrant;

    // Chỉ chuyển ô soạn thảo thành chuỗi khi chữ thật sự đã đổi (tránh sao chép cả file mỗi lần đổi thẻ / lưu phiên).
    private int textVersion;
    private int stashedVersion = -1;
    private String appliedSig = "";
    private Typeface customFont;
    private long customFontStamp = -1;

    private boolean black;
    private boolean autoPair = true;
    private boolean tabSpaces = true;
    private boolean restoreEnabled = true;
    private boolean backUndo;             // Cài đặt → "Hoàn tác bằng nút quay lại": phím Back = Undo khi còn gì để hoàn tác
    private String miniBuiltSig;          // cấu hình Mini Bar đã dựng (để dựng lại khi đổi ở màn hình Cài đặt)
    private boolean autoSave;
    private int undoState = -1;
    private int pendingCaret = -1;
    private int pendingDeleteAt = -1;
    private char pendingDeleteChar;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable caretTask = new Runnable() {
        @Override
        public void run() {
            if (pendingCaret >= 0 && pendingCaret <= editor.length()) editor.setSelection(pendingCaret);
            pendingCaret = -1;
        }
    };
    private final Runnable deleteTask = new Runnable() {
        @Override
        public void run() {
            int at = pendingDeleteAt;
            pendingDeleteAt = -1;
            Editable e = editor.getText();
            if (at >= 0 && at < e.length() && e.charAt(at) == pendingDeleteChar) edit(at, at + 1, "");
        }
    };
    private final Runnable sessionTask = new Runnable() {
        @Override
        public void run() {
            saveSession();
        }
    };

    private boolean dark;
    private String cfgAtCreate = "";
    private boolean loading;
    private boolean restoring;
    private boolean programmatic;
    private boolean lastDirty;
    private boolean autoIndent = true;
    private int tabSize = Prefs.DEF_TAB_SIZE;
    private String lastStdin = "";

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Prefs.wrap(base));
    }

    // =====================================================================
    // Vòng đời
    // =====================================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Prefs.applyTheme(this);
        super.onCreate(savedInstanceState);
        cfgAtCreate = Prefs.configKey(this);
        dark = Prefs.isDark(this);
        black = Prefs.isBlack(this);
        setContentView(R.layout.activity_main);
        drawer = (SideDrawer) findViewById(R.id.drawer);
        drawerList = (LinearLayout) findViewById(R.id.drawer_list);
        tgWord = (CheckBox) findViewById(R.id.tg_word);
        replaceRow = findViewById(R.id.replace_row);

        bgRoot = (FrameLayout) findViewById(R.id.bg_root);
        bgImage = (ImageView) findViewById(R.id.bg_image);
        bgVideo = (VideoView) findViewById(R.id.bg_video);
        tabScroll = (HorizontalScrollView) findViewById(R.id.tab_scroll);
        tabRow = (LinearLayout) findViewById(R.id.tab_row);
        searchPanel = findViewById(R.id.search_panel);
        findInput = (EditText) findViewById(R.id.find_input);
        replaceInput = (EditText) findViewById(R.id.replace_input);
        tgCase = (CheckBox) findViewById(R.id.tg_case);
        tgRegex = (CheckBox) findViewById(R.id.tg_regex);
        bgDim = findViewById(R.id.bg_dim);
        toolbar = findViewById(R.id.toolbar);
        miniBarScroll = (HorizontalScrollView) findViewById(R.id.mini_bar_scroll);
        miniBarContainer = (LinearLayout) findViewById(R.id.mini_bar_container);
        statusBar = findViewById(R.id.status_bar);
        statusPos = (TextView) findViewById(R.id.status_pos);
        statusLang = (TextView) findViewById(R.id.status_lang);
        statusEnc = (TextView) findViewById(R.id.status_enc);
        rootCol = (LinearLayout) findViewById(R.id.root);
        errorBar = findViewById(R.id.error_bar);
        errorText = (TextView) findViewById(R.id.error_text);
        errorGo = (TextView) findViewById(R.id.error_go);
        ((ImageView) findViewById(R.id.error_close)).setColorFilter(0xFFFFFFFF);
        errorBar.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (v.getVisibility() == View.VISIBLE && (b - t) != (ob - ot)) { // chữ lỗi dài ngắn khác nhau
                    v.post(new Runnable() {
                        @Override
                        public void run() {
                            syncErrorInset();
                        }
                    });
                }
            }
        });
        findViewById(R.id.error_close).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clearIssue();
            }
        });
        installKeyboardGuard();

        installSelectionMenu();
        // Ô soạn thảo đầu tiên (chưa gắn tài liệu); showDoc() gắn tài liệu vào đó. Mỗi thẻ khác có ô riêng (createEditor).
        editor = createEditor();
        hl = editor.hl;
        sh = editor.sh;

        buildToolbar();
        buildMiniBar();
        setupSearchPanel();
        buildDrawer();
        // Có quyền bộ nhớ rồi thì tạo sẵn Documents/TextEditWorkspace (không có quyền thì bỏ qua, không báo lỗi).
        if (LocalFiles.hasAccess(this)) LocalFiles.workspace();
        ActionBar ab = getActionBar();
        if (ab != null) {
            ab.setDisplayHomeAsUpEnabled(true);
            ab.setHomeAsUpIndicator(R.drawable.ic_menu);
            if (black) ab.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        }
        if (black) getWindow().setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        statusPos.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                gotoLineDialog();
            }
        });
        statusLang.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                chooseLanguage();
            }
        });
        statusEnc.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showEncodingDialog();
            }
        });

        restoreEnabled = Prefs.get(this).getBoolean(Prefs.RESTORE, true);
        if (sDocs.isEmpty() && restoreEnabled) {
            int[] curOut = new int[1];
            ArrayList<Doc> restored = Session.load(this, curOut);
            if (restored != null) {
                sDocs.addAll(restored);
                sCur = curOut[0];
            } else {
                // Bộ nhớ riêng của app trống (vừa gỡ cài lại / xóa dữ liệu): lấy lại bản nháp đã sao lưu ở Workspace.
                ArrayList<Doc> drafts = Session.loadDrafts(this);
                if (drafts != null) {
                    sDocs.addAll(drafts);
                    sCur = 0;
                    Toast.makeText(this, getString(R.string.drafts_restored, drafts.size()), Toast.LENGTH_LONG).show();
                }
            }
        }
        if (sDocs.isEmpty()) {
            sDocs.add(newDoc());
            sCur = 0;
        }
        sCur = Math.max(0, Math.min(sCur, sDocs.size() - 1));
        showDoc(cur());
        if (savedInstanceState == null) handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if ((Intent.ACTION_VIEW.equals(action) || Intent.ACTION_EDIT.equals(action)) && intent.getData() != null) {
            openBackend(new Backends.Saf(this, intent.getData()));
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        // Vào app (hoặc quay lại từ app khác): kiểm tra ngầm bản mới; quy tắc hỏi lại / thôi hỏi nằm trong UpdatePolicy.
        Updater.autoCheck(this);
    }

    /** Ghi phiên làm việc ngay và chờ ghi xong — Updater gọi trước khi hệ thống cài đè app (app bị tắt ngay sau đó). */
    void flushSession() {
        saveSession();
        Session.flush(2500);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!cfgAtCreate.equals(Prefs.configKey(this))) {
            stashCurrent();
            recreate();
            return;
        }
        applySettings();
        if (bgVideo.getVisibility() == View.VISIBLE && !bgVideo.isPlaying()) bgVideo.start();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (!cfgAtCreate.equals(Prefs.configKey(this))) {
            stashCurrent();
            recreate();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stashCurrent();
        if (autoSave) autoSaveFiles();
        uiHandler.removeCallbacks(sessionTask);
        saveSession();
        if (bgVideo.isPlaying()) bgVideo.pause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Vừa rời app (chuyển sang game, Zalo, trình duyệt...) máy có thể giết tiến trình rất nhanh:
        // chờ lần ghi phiên cuối cùng hoàn tất trước khi app bị đóng băng.
        Session.flush(2500);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacks(sessionTask);
        uiHandler.removeCallbacks(caretTask);
        uiHandler.removeCallbacks(deleteTask);
        uiHandler.removeCallbacks(statusTask);
        for (LineNumberEditText e : editors) {
            e.hl.release();
            e.sh.clear();
        }
        if (isFinishing()) {
            sDocs.clear();
            sCur = 0;
            if (!restoreEnabled) Session.clearAsync(getApplicationContext());
        }
    }

    // =====================================================================
    // Menu
    // =====================================================================

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main, menu);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        Doc d = cur();
        MenuItem u = menu.findItem(R.id.action_undo);
        MenuItem r = menu.findItem(R.id.action_redo);
        if (u != null) {
            u.setEnabled(d.undo.canUndo());
            if (u.getIcon() != null) u.getIcon().mutate().setAlpha(d.undo.canUndo() ? 255 : 90);
        }
        if (r != null) {
            r.setEnabled(d.undo.canRedo());
            if (r.getIcon() != null) r.getIcon().mutate().setAlpha(d.undo.canRedo() ? 255 : 90);
        }
        MenuItem pen = menu.findItem(R.id.action_edit_lock);
        if (pen != null) {
            // Bút chì = đang soạn thảo; ổ khóa vàng = chỉ đọc. Chạm để chuyển tức thì giữa hai chế độ.
            pen.setIcon(d.readOnly ? R.drawable.ic_lock : R.drawable.ic_edit);
            if (d.readOnly && pen.getIcon() != null) pen.getIcon().mutate().setTint(0xFFFFB300);
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home) {
            refreshDrawer();
            drawer.toggle();
        } else if (id == R.id.action_undo) {
            undo();
        } else if (id == R.id.action_redo) {
            redo();
        } else if (id == R.id.action_open) {
            showFileMenu();
        } else if (id == R.id.action_edit_lock) {
            toggleReadOnly();
        } else if (id == R.id.action_more) {
            showMoreMenu();
        } else {
            return super.onOptionsItemSelected(item);
        }
        return true;
    }

    /** Biểu tượng thư mục: Mới / Mở / Lưu / Lưu như… */
    private void showFileMenu() {
        View anchor = findViewById(R.id.action_open);
        if (anchor == null) anchor = drawer;
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, R.string.action_new_tab);
        pm.getMenu().add(0, 2, 1, R.string.action_open);
        pm.getMenu().add(0, 3, 2, R.string.action_save);
        pm.getMenu().add(0, 4, 3, R.string.action_save_as);
        pm.getMenu().add(0, 5, 4, R.string.action_bot_update);
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem it) {
                switch (it.getItemId()) {
                    case 1:
                        newTab();
                        break;
                    case 2:
                        pickFile();
                        break;
                    case 3:
                        save();
                        break;
                    case 5:
                        updateRepository();
                        break;
                    default:
                        saveAs();
                        break;
                }
                return true;
            }
        });
        pm.show();
    }

    // =====================================================================
    // Mini Bar luôn nổi TRÊN bàn phím, kể cả khi hệ thống không tự co cửa sổ (adjustResize bị bỏ qua)
    // =====================================================================

    private final ViewTreeObserver.OnGlobalLayoutListener imeGuard = new ViewTreeObserver.OnGlobalLayoutListener() {
        @Override
        public void onGlobalLayout() {
            liftAboveKeyboard();
        }
    };

    private void installKeyboardGuard() {
        // Android 11+ báo chiều cao bàn phím qua WindowInsets; từ Android 10 trở xuống adjustResize luôn hoạt động chuẩn.
        if (Build.VERSION.SDK_INT < 30) return;
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(imeGuard);
    }

    /**
     * So đáy thật của cột nội dung với mép trên thật của bàn phím: nếu bàn phím còn che thì đệm thêm đúng phần bị che
     * (Mini Bar là phần tử cuối nên được đẩy lên trên bàn phím). Hệ thống đã tự co nội dung rồi thì phần che = 0, không đệm đôi.
     */
    @android.annotation.TargetApi(30)
    private void liftAboveKeyboard() {
        if (rootCol == null) return;
        View decor = getWindow().getDecorView();
        WindowInsets wi = decor.getRootWindowInsets();
        if (wi == null) return;
        int ime = wi.isVisible(WindowInsets.Type.ime()) ? wi.getInsets(WindowInsets.Type.ime()).bottom : 0;
        int need = 0;
        if (ime > 0) {
            int[] dl = new int[2];
            decor.getLocationOnScreen(dl);
            int keyboardTop = dl[1] + decor.getHeight() - ime;
            int[] rl = new int[2];
            rootCol.getLocationOnScreen(rl);
            need = Math.max(0, rl[1] + rootCol.getHeight() - keyboardTop);
        }
        if (need != rootCol.getPaddingBottom()) rootCol.setPadding(0, 0, 0, need);
    }

    // =====================================================================
    // Menu ⋮: khung rộng cố định 240dp, chữ cách ô chọn 12dp nên không bao giờ đâm vào ô vuông bên phải
    // =====================================================================

    private PopupWindow morePopup;

    private void showMoreMenu() {
        if (morePopup != null && morePopup.isShowing()) {
            morePopup.dismiss();
            return;
        }
        final Doc d = cur();
        boolean wrap = Prefs.get(this).getBoolean(Prefs.WRAP, Prefs.DEF_WRAP);
        Lang l = d.lang();
        String lang = l == null ? getString(R.string.plain_text) : l.name;

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dp(6), 0, dp(6));

        // Icon vector nét 1.8dp (res/drawable/ic_mn_*), một màu cho cả menu; riêng nút chạy nổi màu nhấn xanh lơ.
        int ink = dark ? 0xFFB0BEC5 : 0xFF546E7A;
        int accent = dark ? 0xFF00E5FF : 0xFF00838F;
        boolean web = isWebLang(l, d.fileName());
        int runIcon = runIsCheck ? R.drawable.ic_mn_luau : web ? R.drawable.ic_mn_web : R.drawable.ic_mn_run;
        int runInk = runIsCheck || web ? accent : ink;

        // Nhóm 1: việc dùng thường xuyên nhất
        addMenuRow(col, R.drawable.ic_mn_search, ink, getString(R.string.action_find), null, -1, () -> showSearch(false));
        addMenuRow(col, runIcon, runInk, getString(runIsCheck ? R.string.tbs_check : R.string.action_run_menu), null, -1,
                () -> runFile());
        addMenuRow(col, R.drawable.ic_mn_runas, ink, getString(R.string.run_as_menu), null, -1, () -> showRunAs());
        addMenuRow(col, R.drawable.ic_mn_goto, ink, getString(R.string.action_goto), null, -1, () -> gotoLineDialog());
        addMenuDivider(col);
        // Nhóm 2: chế độ hiển thị / khoá (tên khớp với màn hình Cài đặt)
        addMenuRow(col, R.drawable.ic_mn_wrap, ink, getString(R.string.action_wrap), null, wrap ? 1 : 0, () -> toggleWrap());
        addMenuRow(col, R.drawable.ic_mn_lock, ink, getString(R.string.action_readonly), null, d.readOnly ? 1 : 0,
                () -> toggleReadOnly());
        addMenuDivider(col);
        // Nhóm 3: ngôn ngữ và bảng mã hiện tại là thẻ nhỏ ở lề phải
        addMenuRow(col, R.drawable.ic_mn_syntax, ink, getString(R.string.action_syntax), lang, -1, () -> chooseLanguage());
        addMenuRow(col, R.drawable.ic_mn_globe, ink, getString(R.string.action_encoding), d.charsetLabel(), -1,
                () -> showEncodingDialog());
        addMenuDivider(col);
        // Nhóm 4: chèn và tiện ích
        addMenuRow(col, R.drawable.ic_mn_palette, ink, getString(R.string.action_color), null, -1, () -> pickColor());
        addMenuRow(col, R.drawable.ic_mn_clock, ink, getString(R.string.action_timestamp), null, -1, () -> insertTimestamp());
        addMenuRow(col, R.drawable.ic_mn_stats, ink, getString(R.string.action_stats), null, -1, () -> showStats());
        addMenuRow(col, R.drawable.ic_mn_share, ink, getString(R.string.action_share), null, -1, () -> shareText());

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col);
        int w = dp(240);
        col.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int maxH = getResources().getDisplayMetrics().heightPixels - dp(96);
        int h = Math.min(col.getMeasuredHeight(), maxH);

        PopupWindow pw = new PopupWindow(sv, w, h, true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(black ? 0xFF1A1A1A : dark ? 0xFF2D2D2D : 0xFFFFFFFF);
        bg.setCornerRadius(dp(4));
        pw.setBackgroundDrawable(bg);
        pw.setElevation(dp(8));
        pw.setOutsideTouchable(true);
        morePopup = pw;
        View anchor = findViewById(R.id.action_more);
        if (anchor != null) pw.showAsDropDown(anchor, 0, 0, Gravity.END);
        else pw.showAtLocation(drawer, Gravity.TOP | Gravity.END, dp(8), dp(80));
    }

    /** Tệp web: HTML (không phải XML thường, trừ SVG) hoặc CSS; nút chạy của chúng mở trang web ảo. */
    private static boolean isWebLang(Lang l, String fileName) {
        if (l == null) return false;
        return l.kind == Lang.CSS || (l.kind == Lang.HTML && (!l.xml || ext(fileName).equals("svg")));
    }

    /**
     * Một dòng menu: icon vector bên trái, tên ở giữa, bên phải là thẻ giá trị nhỏ (tag, có thể null) hoặc ô chọn.
     * checked = -1: không có ô chọn, 0: chưa chọn, 1: đã chọn.
     */
    private void addMenuRow(LinearLayout col, int iconRes, int iconColor, CharSequence label, CharSequence tag,
                            int checked, final Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(44));
        row.setPadding(dp(16), 0, dp(10), 0);
        TypedValue ripple = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        if (ripple.resourceId != 0) row.setBackgroundResource(ripple.resourceId);

        ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes);
        ic.setColorFilter(iconColor);
        row.addView(ic, new LinearLayout.LayoutParams(dp(20), dp(20)));

        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(dark ? 0xFFE6E6E6 : 0xFF212121);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(14), 0, dp(10), 0); // cách icon 14dp, cách thẻ / ô chọn bên phải 10dp
        row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (tag != null && tag.length() > 0) {
            TextView chip = new TextView(this);
            chip.setText(tag);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            chip.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            chip.setTextColor(dark ? 0xFF80DEEA : 0xFF00796B);
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setMaxWidth(dp(104));
            chip.setPadding(dp(8), dp(2), dp(8), dp(2));
            GradientDrawable chipBg = new GradientDrawable();
            chipBg.setColor(dark ? 0x3326A69A : 0x1A009688);
            chipBg.setCornerRadius(dp(5));
            chipBg.setStroke(Math.max(1, dp(1)), dark ? 0x5526A69A : 0x33009688);
            chip.setBackground(chipBg);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            cp.rightMargin = dp(2);
            row.addView(chip, cp);
        }

        if (checked >= 0) {
            CheckBox cb = new CheckBox(this);
            cb.setChecked(checked == 1);
            cb.setClickable(false);
            cb.setFocusable(false);
            cb.setButtonTintList(new ColorStateList(
                    new int[][]{{android.R.attr.state_checked}, {}},
                    new int[]{0xFF009688, dark ? 0xFF9E9E9E : 0xFF757575}));
            row.addView(cb, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (morePopup != null) morePopup.dismiss();
                action.run();
            }
        });
        col.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private void addMenuDivider(LinearLayout col) {
        View v = new View(this);
        v.setBackgroundColor(dark ? 0x33FFFFFF : 0x1F000000);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                Math.max(1, dp(1)));
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(4);
        col.addView(v, lp);
    }

    private void toggleWrap() {
        SharedPreferences p = Prefs.get(this);
        p.edit().putBoolean(Prefs.WRAP, !p.getBoolean(Prefs.WRAP, Prefs.DEF_WRAP)).apply();
        applySettings();
        invalidateOptionsMenu();
    }

    private void shareText() {
        CharSequence t = editor.getText();
        if (t.length() > 300000) {
            Toast.makeText(this, R.string.share_too_big, Toast.LENGTH_LONG).show();
            return;
        }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, cur().title(getString(R.string.untitled)));
        i.putExtra(Intent.EXTRA_TEXT, t.toString());
        startActivity(Intent.createChooser(i, getString(R.string.share_chooser)));
    }

    @Override
    public void onBackPressed() {
        if (drawer.isOpen()) {
            drawer.close();
            return;
        }
        if (searchPanel.getVisibility() == View.VISIBLE) {
            hideSearch();
            return;
        }
        // Công tắc "Hoàn tác bằng nút quay lại": mỗi lần nhấn lùi một bước; hết bước để lùi (hoặc tệp chỉ đọc) thì Back làm
        // việc bình thường là thoát / hỏi lưu.
        if (backUndo && !sDocs.isEmpty() && !cur().readOnly && cur().undo.canUndo()) {
            undo();
            return;
        }
        if (restoreEnabled) {
            // Các thẻ (kể cả phần chưa lưu) được giữ lại và mở lại ở lần vào app sau.
            finish();
            return;
        }
        int dirtyCount = 0;
        for (Doc d : sDocs) if (d.dirty()) dirtyCount++;
        if (dirtyCount == 0) {
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.unsaved_title)
                .setMessage(getString(R.string.unsaved_exit, dirtyCount))
                .setPositiveButton(R.string.discard, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        finish();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // =====================================================================
    // Bàn phím vật lý
    // =====================================================================

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            int k = e.getKeyCode();
            boolean shift = e.isShiftPressed();
            boolean inEditor = getCurrentFocus() == editor;
            if (e.isCtrlPressed()) {
                switch (k) {
                    case KeyEvent.KEYCODE_S:
                        if (shift) saveAs();
                        else save();
                        return true;
                    case KeyEvent.KEYCODE_O:
                        pickFile();
                        return true;
                    case KeyEvent.KEYCODE_N:
                        newTab();
                        return true;
                    case KeyEvent.KEYCODE_W:
                        closeTab(sCur);
                        return true;
                    case KeyEvent.KEYCODE_F:
                        showSearch(false);
                        return true;
                    case KeyEvent.KEYCODE_H:
                        showSearch(true);
                        return true;
                    case KeyEvent.KEYCODE_G:
                        gotoLineDialog();
                        return true;
                    case KeyEvent.KEYCODE_Z:
                        if (inEditor) {
                            if (shift) redo();
                            else undo();
                            return true;
                        }
                        break;
                    case KeyEvent.KEYCODE_Y:
                        if (inEditor) {
                            redo();
                            return true;
                        }
                        break;
                    case KeyEvent.KEYCODE_TAB:
                    case KeyEvent.KEYCODE_PAGE_DOWN:
                        switchTo((sCur + (shift ? sDocs.size() - 1 : 1)) % sDocs.size());
                        return true;
                    case KeyEvent.KEYCODE_PAGE_UP:
                        switchTo((sCur + sDocs.size() - 1) % sDocs.size());
                        return true;
                    default:
                        break;
                }
            } else if (k == KeyEvent.KEYCODE_TAB && inEditor) {
                tabKey(shift);
                return true;
            } else if (k == KeyEvent.KEYCODE_F3) {
                findNext(!shift);
                return true;
            } else if (k == KeyEvent.KEYCODE_ESCAPE && searchPanel.getVisibility() == View.VISIBLE) {
                hideSearch();
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    private void tabKey(boolean shift) {
        int a = Math.max(0, Math.min(editor.getSelectionStart(), editor.getSelectionEnd()));
        int b = Math.max(0, Math.max(editor.getSelectionStart(), editor.getSelectionEnd()));
        String text = editor.getText().toString();
        boolean multi = text.substring(a, b).indexOf('\n') >= 0;
        if (shift || multi) {
            shiftIndent(!shift);
            return;
        }
        if (!tabSpaces) {
            edit(a, b, "\t");
            return;
        }
        int ls = text.lastIndexOf('\n', a - 1) + 1;
        int n = tabSize - ((a - ls) % tabSize);
        edit(a, b, spaces(n));
    }

    // =====================================================================
    // Tài liệu và thẻ
    // =====================================================================

    private Doc cur() {
        return sDocs.get(sCur);
    }

    private String textOf(Doc d) {
        if (d != cur()) return d.text;
        if (stashedVersion != textVersion) {
            d.text = editor.getText().toString();
            stashedVersion = textVersion;
        }
        return d.text;
    }

    private void stashCurrent() {
        if (sDocs.isEmpty() || editor == null) return;
        Doc d = cur();
        textOf(d);
        d.selStart = editor.getSelectionStart();
        d.selEnd = editor.getSelectionEnd();
        d.scrollX = editor.getScrollX();
        d.scrollY = editor.getScrollY();
    }

    private LineNumberEditText editorOf(Doc d) {
        for (LineNumberEditText e : editors) if (e.doc == d) return e;
        return null;
    }

    /** Đưa tài liệu vào ô soạn thảo của nó (tạo ô nếu chưa có). */
    private void showDoc(final Doc d) {
        showDoc(d, false);
    }

    /**
     * Hiện tài liệu d. Đã có ô riêng thì chỉ ẩn ô cũ, hiện ô này (tức thì, kể cả file hàng chục nghìn dòng); chưa có thì
     * tạo ô và nạp chữ. reload = nạp lại chữ từ d.text (ví dụ vừa đọc lại file với bảng mã khác).
     */
    private void showDoc(final Doc d, boolean reload) {
        clearIssue();
        textVersion++; // mọi kết quả kiểm tra lỗi chạy nền của tài liệu trước không còn đúng
        final LineNumberEditText prev = editor;
        LineNumberEditText ed = editorOf(d);
        LineNumberEditText stale = null;
        if (ed != null && reload) {
            stale = ed;
            ed = null;
        }
        final boolean fresh = ed == null;
        if (fresh) {
            for (LineNumberEditText e : editors) { // dùng lại ô còn trống (chưa gắn tài liệu) nếu có
                if (e.doc == null && e != stale) {
                    ed = e;
                    break;
                }
            }
            if (ed == null) ed = createEditor();
            ed.doc = d;
        }
        ed.lastUsed = SystemClock.uptimeMillis();
        editor = ed;
        hl = ed.hl;
        sh = ed.sh;
        if (fresh) {
            configureForLargeFile(ed, d.text.length());
            loading = true;
            try {
                ed.setText(d.text);
            } finally {
                loading = false;
            }
        }
        stashedVersion = textVersion;
        ed.setShowSoftInputOnFocus(!d.readOnly);
        // Hiện ô mới TRƯỚC rồi mới ẩn ô cũ; ô cũ đang giữ tiêu điểm (bàn phím) thì chuyển tiêu điểm sang ô mới để bàn phím không đóng.
        ed.setVisibility(View.VISIBLE);
        if (prev != null && prev != ed) {
            if (prev.hasFocus()) ed.requestFocus();
            prev.setVisibility(View.GONE);
        }
        if (fresh) {
            // Đặt con trỏ và vị trí cuộn SAU khi chuyển tiêu điểm: ô chưa dàn chữ mà nhận tiêu điểm sẽ bị đưa con trỏ về cuối văn bản.
            int len = ed.length();
            ed.setSelection(Math.max(0, Math.min(d.selStart, len)), Math.max(0, Math.min(d.selEnd, len)));
            ed.restoreScroll(d.scrollX, d.scrollY); // áp dụng ngay trước khung hình đầu tiên, không nhảy tới con trỏ rồi mới về
        }
        if (stale != null) removeEditor(stale);
        configureHighlight(ed, d, fresh);
        if (!fresh) ed.hl.refresh();
        lastDirty = d.dirty();
        undoState = -1;
        invalidateOptionsMenu();
        updateTitle();
        updateStatus();
        renderTabs();
        updateSearchHighlight();
        scheduleSession();
        updateRunButton();
        pruneEditors();
    }

    /**
     * Tạo một ô soạn thảo mới (đang ẩn, chưa gắn tài liệu) và chèn vào khung ngay dưới thanh lỗi nổi.
     * Kiểu dáng lấy từ Cài đặt hiện tại; mỗi ô có bộ tô màu cú pháp và bộ tô kết quả tìm kiếm riêng.
     */
    private LineNumberEditText createEditor() {
        final LineNumberEditText e = (LineNumberEditText) getLayoutInflater().inflate(R.layout.editor_view, bgRoot, false);
        e.setVisibility(View.GONE);
        e.hl = new HighlightController(e);
        e.sh = new SearchHighlighter(e);
        e.setListener(new LineNumberEditText.Listener() {
            @Override
            public void onScroll() {
                e.hl.onScroll();
                e.sh.onScrollChanged();
            }

            @Override
            public void onSelection(int selStart, int selEnd) {
                if (e == editor) scheduleStatus();
            }
        });
        e.setFilters(new InputFilter[]{readOnlyFilter, autoPairFilter, autoIndentFilter});
        if (selectionCb != null) {
            e.setCustomSelectionActionModeCallback(selectionCb);
            if (Build.VERSION.SDK_INT >= 23) e.setCustomInsertionActionModeCallback(selectionCb);
        }
        e.addTextChangedListener(watcher);
        e.setOnErrorCleared(new Runnable() {
            @Override
            public void run() {
                if (e == editor) { // văn bản vừa bị sửa: dấu lỗi trong ô soạn thảo đã tự mất
                    errorBar.setVisibility(View.GONE);
                    syncErrorInset();
                }
            }
        });
        styleEditor(e, Prefs.get(this));
        applyKeyboardMode(e, prefSuggest);
        e.setBottomInset(errorInset);
        int at = errorBar == null ? -1 : bgRoot.indexOfChild(errorBar);
        if (at < 0) bgRoot.addView(e);
        else bgRoot.addView(e, at);
        editors.add(e);
        return e;
    }

    /** Bỏ một ô soạn thảo (thẻ đã đóng / nhường chỗ). Chữ vẫn còn trong Doc.text nên mở lại thẻ chỉ cần dựng ô mới. */
    private void removeEditor(LineNumberEditText e) {
        e.hl.release();
        e.sh.clear();
        e.setListener(null);
        e.setOnErrorCleared(null);
        e.doc = null;
        bgRoot.removeView(e);
        editors.remove(e);
    }

    /** Bỏ ô của thẻ đã đóng và giữ số ô / dung lượng chữ trong giới hạn (bỏ ô lâu chưa dùng nhất, không bao giờ bỏ ô đang hiện). */
    private void pruneEditors() {
        for (int i = editors.size() - 1; i >= 0; i--) {
            LineNumberEditText e = editors.get(i);
            if (e != editor && (e.doc == null || !sDocs.contains(e.doc))) removeEditor(e);
        }
        while (true) {
            long chars = 0;
            for (LineNumberEditText e : editors) chars += e.length();
            if (editors.size() <= MAX_EDITORS && chars <= MAX_EDITOR_CHARS) break;
            LineNumberEditText victim = null;
            for (LineNumberEditText e : editors) {
                if (e != editor && (victim == null || e.lastUsed < victim.lastUsed)) victim = e;
            }
            if (victim == null) break;
            removeEditor(victim);
        }
    }

    /** Thẻ trống mới, dùng bảng mã và kiểu xuống dòng mặc định trong Cài đặt. */
    private Doc newDoc() {
        SharedPreferences p = Prefs.get(this);
        Doc d = new Doc();
        d.charset = Encodings.forName(p.getString(Prefs.DEFAULT_ENC, "UTF-8"));
        d.eol = Eol.fromKey(p.getString(Prefs.DEFAULT_EOL, "lf"));
        return d;
    }

    private void newTab() {
        addDoc(newDoc());
    }

    private void addDoc(Doc d) {
        // Thay thế thẻ trống chưa sửa thay vì thêm thẻ mới.
        Doc c = cur();
        if (sDocs.size() == 1 && c.backend == null && !c.dirty() && textOf(c).isEmpty() && !d.text.isEmpty()) {
            sDocs.set(0, d);
            sCur = 0;
            showDoc(d);
            return;
        }
        stashCurrent();
        sDocs.add(d);
        sCur = sDocs.size() - 1;
        showDoc(d);
    }

    private void switchTo(int i) {
        if (i == sCur || i < 0 || i >= sDocs.size()) return;
        stashCurrent();
        sCur = i;
        showDoc(cur());
    }

    private void closeTab(final int idx) {
        final Doc d = sDocs.get(idx);
        if (autoSave && d.dirty() && d.backend != null && !d.readOnly && !d.backend.wantsMessage()) {
            // Tự lưu rồi mới đóng; nếu lưu lỗi thì giữ thẻ lại để không mất chữ.
            doSave(d, d.backend, null, false, new Runnable() {
                @Override
                public void run() {
                    int i = sDocs.indexOf(d);
                    if (i >= 0) removeTab(i);
                }
            });
            return;
        }
        confirmDiscard(d, new Runnable() {
            @Override
            public void run() {
                removeTab(idx);
            }
        });
    }

    private void removeTab(int idx) {
        boolean wasCur = idx == sCur;
        sDocs.remove(idx);
        if (sDocs.isEmpty()) {
            sDocs.add(newDoc());
            sCur = 0;
            showDoc(cur());
            return;
        }
        scheduleSession();
        if (idx < sCur) {
            sCur--;
        } else if (wasCur) {
            sCur = Math.min(sCur, sDocs.size() - 1);
            showDoc(cur());
            return;
        }
        renderTabs();
        pruneEditors();
    }

    private void confirmDiscard(Doc d, final Runnable action) {
        if (!d.dirty()) {
            action.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.unsaved_title)
                .setMessage(R.string.unsaved_message)
                .setPositiveButton(R.string.discard, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int w) {
                        action.run();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void renderTabs() {
        tabRow.removeAllViews();
        // Thẻ đang mở: chữ sáng nổi bật + vạch xanh ngọc #009688 dày 3dp ở đáy; thẻ còn lại: chữ xám mờ.
        int fgOn = dark ? 0xFFFFFFFF : 0xFF000000;
        int fgOff = dark ? 0xFF8E8E8E : 0xFF6E6E6E;
        int selBg = black ? 0xFF1A1A1A : dark ? 0xFF3C3F41 : 0xFFDDDDDD;
        tabScroll.setBackgroundColor(black ? 0xFF000000 : dark ? 0xFF2B2B2B : 0xFFF2F2F2);
        View selected = null;
        for (int i = 0; i < sDocs.size(); i++) {
            final int idx = i;
            final boolean on = i == sCur;
            final int fg = on ? fgOn : fgOff;
            Doc d = sDocs.get(i);

            // Mỗi thẻ cao đủ 38dp: hàng chữ ở trên, vạch chỉ báo 3dp ở đáy.
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            tab.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 0, 1f));
            View underline = new View(this);
            underline.setBackgroundColor(on ? 0xFF009688 : Color.TRANSPARENT);
            tab.addView(underline, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(3)));
            if (on) {
                tab.setBackgroundColor(selBg);
                selected = tab;
            }
            TextView t = new TextView(this);
            t.setText((d.dirty() ? "*" : "") + (d.readOnly ? "🔒 " : "") + d.title(getString(R.string.untitled)));
            t.setTextColor(fg);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setMaxWidth(dp(150));
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(dp(12), 0, dp(4), 0);
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (idx == sCur) showTabMenu(v, idx);
                    else switchTo(idx);
                }
            });
            t.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    showTabMenu(v, idx);
                    return true;
                }
            });
            TextView x = new TextView(this);
            x.setText("✕");
            x.setTextColor(fg);
            x.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            x.setGravity(Gravity.CENTER_VERTICAL);
            x.setPadding(dp(6), 0, dp(12), 0);
            x.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    closeTab(idx);
                }
            });
            // Cả hai phần tử cao bằng hàng chữ để vùng chạm đủ lớn (không có nút "+": tạo thẻ mới nằm trong menu 📁).
            line.addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT));
            line.addView(x, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT));
            tabRow.addView(tab, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT));
            View sep = new View(this); // vạch chia giữa các thẻ
            sep.setBackgroundColor(dark ? 0x33FFFFFF : 0x22000000);
            tabRow.addView(sep, new LinearLayout.LayoutParams(Math.max(1, dp(1)),
                    LinearLayout.LayoutParams.MATCH_PARENT));
        }
        final View sel = selected;
        if (sel != null) {
            tabScroll.post(new Runnable() {
                @Override
                public void run() {
                    tabScroll.smoothScrollTo(Math.max(0, sel.getLeft() - dp(40)), 0);
                }
            });
        }
    }

    private void showTabMenu(View anchor, final int idx) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 4, 0, R.string.action_save);
        pm.getMenu().add(0, 5, 1, R.string.action_save_as);
        pm.getMenu().add(0, 1, 2, R.string.tab_close);
        pm.getMenu().add(0, 2, 3, R.string.tab_close_others).setEnabled(sDocs.size() > 1);
        pm.getMenu().add(0, 3, 4, R.string.tab_close_all);
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                int what = item.getItemId();
                if (what == 4 || what == 5) {
                    if (idx != sCur) switchTo(idx);
                    if (what == 4) save();
                    else saveAs();
                } else if (what == 1) closeTab(idx);
                else if (what == 2) closeMany(idx);
                else closeMany(-1);
                return true;
            }
        });
        pm.show();
    }

    /** Đóng mọi thẻ trừ thẻ keepIdx (hoặc đóng tất cả nếu keepIdx < 0), có hỏi nếu có thẻ chưa lưu. */
    private void closeMany(int keepIdx) {
        final Doc keep = keepIdx >= 0 && keepIdx < sDocs.size() ? sDocs.get(keepIdx) : null;
        int dirty = 0;
        for (Doc d : sDocs) if (d != keep && d.dirty()) dirty++;
        final Runnable go = new Runnable() {
            @Override
            public void run() {
                stashCurrent();
                sDocs.clear();
                if (keep != null) {
                    sDocs.add(keep);
                } else {
                    sDocs.add(newDoc());
                }
                sCur = 0;
                showDoc(cur());
            }
        };
        if (dirty == 0) {
            go.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.unsaved_title)
                .setMessage(getString(R.string.unsaved_exit, dirty))
                .setPositiveButton(R.string.discard, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int w) {
                        go.run();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void refreshDirty() {
        Doc c = cur();
        c.updateSame(editor.getText()); // gõ rồi xoá về đúng bản đã lưu thì dấu * tự mất
        boolean d = c.dirty();
        if (d != lastDirty) {
            lastDirty = d;
            renderTabs();
            updateTitle();
        }
        int us = (c.undo.canUndo() ? 1 : 0) | (c.undo.canRedo() ? 2 : 0);
        if (us != undoState) {
            undoState = us;
            invalidateOptionsMenu();
        }
    }

    private void updateTitle() {
        Doc d = cur();
        // Trạng thái chỉ đọc đã có ổ khóa vàng trên thanh trên, không chiếm chỗ của tên file nữa.
        setTitle((d.dirty() ? "* " : "") + d.title(getString(R.string.untitled)));
    }

    private void updateStatus() {
        if (statusPos == null || sDocs.isEmpty()) return;
        if (statusBar.getVisibility() != View.VISIBLE) return; // thanh trạng thái ẩn: đỡ tốn việc ở mỗi lần gõ
        int sel = Math.max(0, editor.getSelectionStart());
        int line = editor.lineOfOffset(sel);
        int col = sel - editor.offsetOfLine(line) + 1;
        setIfChanged(statusPos, getString(R.string.status_pos, line + 1, editor.totalLines(), col));
        Lang l = cur().lang();
        setIfChanged(statusLang, l == null ? getString(R.string.plain_text) : l.name);
        setIfChanged(statusEnc, cur().encodingLabel());
    }

    /** setText tự yêu cầu dàn lại cả giao diện (các ô chữ rộng theo nội dung) nên bỏ qua khi chữ không đổi. */
    private static void setIfChanged(TextView tv, CharSequence text) {
        if (!TextUtils.equals(tv.getText(), text)) tv.setText(text);
    }

    // Kéo con trỏ / vùng chọn bắn sự kiện chọn liên tục: cập nhật thanh trạng thái ngay lần đầu rồi gom các lần kế tiếp.
    private boolean statusCooling;
    private boolean statusDirty;
    private final Runnable statusTask = new Runnable() {
        @Override
        public void run() {
            statusCooling = false;
            if (statusDirty) {
                statusDirty = false;
                scheduleStatus();
            }
        }
    };

    private void scheduleStatus() {
        if (statusCooling) {
            statusDirty = true;
            return;
        }
        updateStatus();
        statusCooling = true;
        uiHandler.postDelayed(statusTask, 50);
    }

    // =====================================================================
    // Theo dõi thay đổi và hoàn tác không giới hạn
    // =====================================================================

    private final TextWatcher watcher = new TextWatcher() {
        private int pStart;
        private String pOld = "";
        private String pNew = "";

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            if (loading || restoring) return;
            pStart = start;
            pOld = count == 0 ? "" : s.subSequence(start, start + count).toString();
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
            if (loading || restoring) return;
            pNew = count == 0 ? "" : s.subSequence(start, start + count).toString();
        }

        @Override
        public void afterTextChanged(Editable s) {
            textVersion++;
            if (loading || restoring) return;
            cur().undo.record(pStart, pOld, pNew, SystemClock.uptimeMillis());
            refreshDirty();
            scheduleSession();
            if (searchPanel.getVisibility() == View.VISIBLE) sh.schedule();
        }
    };

    private boolean blockedByReadOnly() {
        if (!cur().readOnly) return false;
        Toast.makeText(this, R.string.readonly_blocked, Toast.LENGTH_SHORT).show();
        return true;
    }

    private void undo() {
        if (blockedByReadOnly()) return;
        UndoStack.Op op = cur().undo.undo();
        if (op != null) applyOp(op.start, op.newText.length(), op.oldText);
    }

    private void redo() {
        if (blockedByReadOnly()) return;
        UndoStack.Op op = cur().undo.redo();
        if (op != null) applyOp(op.start, op.oldText.length(), op.newText);
    }

    private void applyOp(int start, int removeLen, String insert) {
        Editable e = editor.getText();
        if (start < 0 || start + removeLen > e.length()) return;
        restoring = true;
        try {
            e.replace(start, start + removeLen, insert);
            editor.setSelection(start + insert.length());
        } finally {
            restoring = false;
        }
        scrollIntoView(start + insert.length());
        refreshDirty();
        scheduleSession();
        if (searchPanel.getVisibility() == View.VISIBLE) sh.schedule();
    }

    /** Sửa văn bản bằng mã (vẫn được ghi vào lịch sử hoàn tác, nhưng không tự thụt lề). */
    private void edit(int a, int b, CharSequence replacement) {
        if (blockedByReadOnly()) return;
        programmatic = true;
        try {
            editor.getText().replace(Math.min(a, b), Math.max(a, b), replacement);
        } finally {
            programmatic = false;
        }
    }

    // =====================================================================
    // Tự động thụt lề và định dạng
    // =====================================================================

    private final InputFilter readOnlyFilter = new InputFilter() {
        @Override
        public CharSequence filter(CharSequence source, int start, int end, Spanned dest, int dstart, int dend) {
            if (loading || sDocs.isEmpty() || !cur().readOnly) return null;
            return dest.subSequence(dstart, dend); // giữ nguyên văn bản
        }
    };

    /** Tự đóng cặp ( [ { " ' ` — quy tắc nằm trong AutoPair. */
    private final InputFilter autoPairFilter = new InputFilter() {
        @Override
        public CharSequence filter(CharSequence source, int start, int end, Spanned dest, int dstart, int dend) {
            if (!autoPair || loading || restoring || programmatic) return null;
            if (end - start == 1) {
                char c = source.charAt(start);
                int act = AutoPair.onType(dest, dstart, dend, c, cur().lang() != null);
                if (act == AutoPair.PAIR) {
                    pendingCaret = dstart + 1;
                    uiHandler.post(caretTask);
                    return String.valueOf(c) + AutoPair.closer(c);
                }
                if (act == AutoPair.SKIP) {
                    pendingCaret = dend + 1;
                    uiHandler.post(caretTask);
                    return "";
                }
                return null;
            }
            if (end == start && AutoPair.deletesEmptyPair(dest, dstart, dend)) {
                pendingDeleteAt = dstart;
                pendingDeleteChar = AutoPair.closer(dest.charAt(dstart));
                uiHandler.post(deleteTask);
            }
            return null;
        }
    };

    private String indentUnit() {
        return tabSpaces ? spaces(tabSize) : "\t";
    }

    private final InputFilter autoIndentFilter = new InputFilter() {
        @Override
        public CharSequence filter(CharSequence source, int start, int end, Spanned dest, int dstart, int dend) {
            if (!autoIndent || loading || restoring || programmatic) return null;
            if (end - start != 1 || source.charAt(start) != '\n') return null;
            int ls = dstart;
            while (ls > 0 && dest.charAt(ls - 1) != '\n') ls--;
            int k = ls;
            while (k < dstart && (dest.charAt(k) == ' ' || dest.charAt(k) == '\t')) k++;
            String base = dest.subSequence(ls, k).toString();
            StringBuilder indent = new StringBuilder("\n");
            indent.append(base);
            int p = dstart - 1;
            while (p >= ls && (dest.charAt(p) == ' ' || dest.charAt(p) == '\t')) p--;
            if (p >= ls) {
                char last = dest.charAt(p);
                boolean extra = last == '{' || last == '(' || last == '[';
                if (last == ':') {
                    Lang l = cur().lang();
                    String n = l == null ? "" : l.name;
                    extra = n.equals("Python") || n.equals("YAML") || n.equals("Nim") || n.equals("CoffeeScript")
                            || n.equals("Cython") || n.equals("Elm");
                }
                if (extra) {
                    String unit = indentUnit();
                    boolean between = AutoPair.isBracketOpen(last) && p == dstart - 1
                            && dend < dest.length() && dest.charAt(dend) == AutoPair.closer(last);
                    indent.append(unit);
                    if (between) {
                        // Enter giữa { } : đưa dấu đóng xuống dòng riêng, con trỏ ở dòng thụt vào.
                        pendingCaret = dstart + indent.length();
                        uiHandler.post(caretTask);
                        indent.append('\n').append(base);
                    }
                }
            }
            return indent.toString();
        }
    };

    /** Menu nổi khi chọn chữ (tay cầm giọt nước, kính lúp là của Android): thêm Thụt vào / Thụt ra. */
    private void installSelectionMenu() {
        selectionCb = new ActionMode.Callback() {
            @Override
            public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                menu.add(0, MENU_INDENT, 100, R.string.pp_indent);
                menu.add(0, MENU_OUTDENT, 101, R.string.pp_outdent);
                return true;
            }

            @Override
            public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                return false;
            }

            @Override
            public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                if (item.getItemId() == MENU_INDENT) {
                    shiftIndent(true);
                    return true;
                }
                if (item.getItemId() == MENU_OUTDENT) {
                    shiftIndent(false);
                    return true;
                }
                return false;
            }

            @Override
            public void onDestroyActionMode(ActionMode mode) {
                // không cần dọn gì
            }
        };
    }

    private static String spaces(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(' ');
        return sb.toString();
    }

    /**
     * Tăng hoặc giảm thụt lề cho các dòng đang chọn (hoặc dòng đang có con trỏ). Thụt vào chạy cả trên dòng trống;
     * quy tắc nằm trong IndentOps để kiểm thử được.
     */
    private void shiftIndent(boolean indent) {
        if (blockedByReadOnly()) return;
        Editable ed = editor.getText();
        IndentOps.Result r = IndentOps.shift(ed, editor.getSelectionStart(), editor.getSelectionEnd(), indent,
                indentUnit(), tabSize);
        if (!TextUtils.equals(ed.subSequence(r.start, r.end), r.replacement)) {
            edit(r.start, r.end, r.replacement);
        }
        editor.setSelection(r.selStart, r.selEnd);
    }

    // =====================================================================
    // Áp dụng cài đặt
    // =====================================================================

    private void applySettings() {
        SharedPreferences p = Prefs.get(this);
        // Không có gì đổi thì không áp dụng lại (tránh dàn lại chữ, dựng lại thẻ, tải lại ảnh nền mỗi lần quay lại app).
        String sig = p.getAll().toString();
        if (sig.equals(appliedSig)) return;
        appliedSig = sig;

        getWindow().setFlags(p.getBoolean(Prefs.FULLSCREEN, false)
                        ? android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN : 0,
                android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        boolean suggest = p.getBoolean(Prefs.SUGGEST, false);
        prefSuggest = suggest;
        for (LineNumberEditText e : editors) {
            styleEditor(e, p);
            applyKeyboardMode(e, suggest);
        }

        int textColor = p.getInt(Prefs.TEXT_COLOR, Prefs.defaultTextColor(this));
        boolean lightText = HighlightController.isLight(textColor);
        int base = lightText ? (black ? Color.BLACK : 0xFF1E1E1E) : 0xFFFAFAFA;
        String bgType = p.getString(Prefs.BG_TYPE, "none");
        boolean bgMedia = ("image".equals(bgType) || "video".equals(bgType)) && !p.getString(Prefs.BG_VALUE, "").isEmpty();
        // Có ảnh/video nền: nền bên ngoài được làm mờ, còn khung chữ bên trong có lớp nền đặc hơn để dễ đọc.
        if (bgMedia) {
            bgDim.setBackgroundColor(Color.argb(0x66, Color.red(base), Color.green(base), Color.blue(base)));
            bgDim.setVisibility(View.VISIBLE);
        } else {
            bgDim.setVisibility(View.GONE);
        }

        autoIndent = p.getBoolean(Prefs.AUTOINDENT, true);
        autoPair = p.getBoolean(Prefs.AUTOPAIR, true);
        tabSpaces = p.getBoolean(Prefs.TAB_SPACES, Prefs.DEF_TAB_SPACES);
        Backends.backupBeforeWrite = p.getBoolean(Prefs.BACKUP, false);
        autoSave = p.getBoolean(Prefs.AUTOSAVE, false);
        restoreEnabled = p.getBoolean(Prefs.RESTORE, true);
        backUndo = p.getBoolean(Prefs.BACK_UNDO, false);
        tabSize = Math.max(1, p.getInt(Prefs.TAB_SIZE, Prefs.DEF_TAB_SIZE));

        // Màu các thanh theo giao diện sáng/tối.
        int barBg = black ? 0xFF000000 : dark ? 0xFF2B2B2B : 0xFFF2F2F2;
        int barFg = dark ? 0xFFE0E0E0 : 0xFF212121;
        toolbar.setBackgroundColor(barBg);
        statusBar.setBackgroundColor(barBg);
        searchPanel.setBackgroundColor(barBg);
        statusPos.setTextColor(barFg);
        statusLang.setTextColor(barFg);
        statusEnc.setTextColor(barFg);
        tintToolbar(barFg);
        toolbar.setVisibility(p.getBoolean(Prefs.ACTIONS, false) ? View.VISIBLE : View.GONE);
        miniBarScroll.setBackgroundColor(black ? 0xFF000000 : dark ? 0xFF252526 : 0xFFECEFF1);
        // Đã đổi thứ tự / ẩn hiện nút ở Cài đặt → Thanh công cụ Mini thì dựng lại thanh trước khi tô màu.
        if (!java.util.Objects.equals(p.getString(Prefs.MINIBAR, null), miniBuiltSig)) buildMiniBar();
        tintMiniBar(barFg);
        miniBarScroll.setVisibility(p.getBoolean(Prefs.ACCESSORY, true) ? View.VISIBLE : View.GONE);
        statusBar.setVisibility(p.getBoolean(Prefs.STATUSBAR, false) ? View.VISIBLE : View.GONE);
        updateStatus();

        // Ô đang ẩn: cấu hình lại bộ tô màu khi được hiện (không tốn công phân tích nền cho ô chưa ai nhìn).
        for (LineNumberEditText e : editors) if (e != editor) e.hlKey = "";
        configureHighlight(false);
        renderTabs();
        refreshDrawer();

        // Hình nền
        String type = p.getString(Prefs.BG_TYPE, "none");
        String value = p.getString(Prefs.BG_VALUE, "");
        bgImage.setVisibility(View.GONE);
        bgImage.setImageDrawable(null);
        if (bgVideo.isPlaying()) bgVideo.stopPlayback();
        bgVideo.setVisibility(View.GONE);
        int rootColor = base;
        if ("color".equals(type)) {
            try {
                rootColor = Integer.parseInt(value);
            } catch (NumberFormatException ignored) {
                // giữ màu mặc định
            }
        } else if ("image".equals(type) && !value.isEmpty()) {
            bgImage.setVisibility(View.VISIBLE);
            showBgImage(value);
        } else if ("video".equals(type) && !value.isEmpty()) {
            bgVideo.setVisibility(View.VISIBLE);
            playBgVideo(value);
        }
        bgRoot.setBackgroundColor(rootColor);
    }

    /** Áp kiểu hiển thị trong Cài đặt (font, cỡ chữ, màu, nền khung chữ, cột số dòng...) lên MỘT ô soạn thảo. */
    private void styleEditor(LineNumberEditText e, SharedPreferences p) {
        e.setTypeface(loadTypeface(p));
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, p.getInt(Prefs.FONT_SIZE, Prefs.DEFAULT_FONT_SIZE));
        e.setLineSpacing(0f, Math.max(10, Math.min(20, p.getInt(Prefs.LINE_SPACING, Prefs.DEFAULT_SPACING))) / 10f);
        e.setShowWhitespace(p.getBoolean(Prefs.SHOW_WS, false));

        int textColor = p.getInt(Prefs.TEXT_COLOR, Prefs.defaultTextColor(this));
        e.setTextColor(textColor);
        boolean lightText = HighlightController.isLight(textColor);
        int base = lightText ? (black ? Color.BLACK : 0xFF1E1E1E) : 0xFFFAFAFA;

        String bgType = p.getString(Prefs.BG_TYPE, "none");
        boolean bgMedia = ("image".equals(bgType) || "video".equals(bgType)) && !p.getString(Prefs.BG_VALUE, "").isEmpty();
        int overlayPct = Math.max(0, Math.min(100, p.getInt(Prefs.OVERLAY, bgMedia ? Prefs.MEDIA_OVERLAY : 0)));
        int alpha = overlayPct * 255 / 100;
        int panel = Color.argb(alpha, Color.red(base), Color.green(base), Color.blue(base));
        ViewGroup.LayoutParams lp = e.getLayoutParams();
        if (lp instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams elp = (FrameLayout.LayoutParams) lp;
            int m = 0; // khung chữ sát mép: không còn "viền" dày quanh vùng code khi bật ảnh/video nền
            if (elp.leftMargin != m) {
                elp.setMargins(m, m, m, m);
                e.setLayoutParams(elp);
            }
        }
        if (bgMedia) {
            GradientDrawable card = new GradientDrawable();
            card.setColor(panel);
            card.setCornerRadius(0f);
            e.setBackground(card);
        } else {
            e.setBackgroundColor(panel);
        }
        e.setGutterColor(lightText ? (black ? 0xFF0A0A0A : 0xFF262626) : 0xFFF2F2F2);
        // Dòng hiện tại: nền #16FFFFFF + vành viền sáng + vạch nhấn (xanh lơ ở nền tối, xanh ngọc ở nền sáng).
        e.setHighlightCurrentLine(p.getBoolean(Prefs.CUR_LINE, true),
                lightText ? 0x16FFFFFF : 0x16000000,
                lightText ? 0x7700E5FF : 0x77009688,
                lightText ? 0xFF00E5FF : 0xFF009688);

        e.setHorizontallyScrolling(!p.getBoolean(Prefs.WRAP, Prefs.DEF_WRAP));
        e.setShowLineNumbers(p.getBoolean(Prefs.LINES, Prefs.DEF_LINES));
        e.refreshGutter();
    }

    /** Cấu hình lại bộ tô màu của ô đang hiện khi đổi tài liệu, ngôn ngữ hoặc cài đặt. */
    private void configureHighlight(boolean force) {
        configureHighlight(editor, cur(), force);
    }

    private void configureHighlight(LineNumberEditText e, Doc d, boolean force) {
        SharedPreferences p = Prefs.get(this);
        boolean on = p.getBoolean(Prefs.HIGHLIGHT, true);
        int textColor = p.getInt(Prefs.TEXT_COLOR, Prefs.defaultTextColor(this));
        boolean darkPalette = HighlightController.isLight(textColor);
        Lang l = d.lang();
        String key = (l == null ? "-" : l.name) + "|" + on + "|" + darkPalette;
        if (!force && key.equals(e.hlKey)) return;
        e.hlKey = key;
        e.hl.configure(l, on, darkPalette);
    }

    private Typeface loadTypeface(SharedPreferences p) {
        String f = p.getString(Prefs.FONT, "monospace");
        switch (f) {
            case "sans":
                return Typeface.SANS_SERIF;
            case "serif":
                return Typeface.SERIF;
            case "casual":
                return Typeface.create("casual", Typeface.NORMAL);
            case "cursive":
                return Typeface.create("cursive", Typeface.NORMAL);
            case "custom":
                try {
                    File file = new File(getFilesDir(), "custom_font");
                    if (file.exists()) {
                        if (customFont == null || customFontStamp != file.lastModified()) {
                            customFont = Typeface.createFromFile(file);
                            customFontStamp = file.lastModified();
                        }
                        return customFont;
                    }
                } catch (Exception ignored) {
                    // rơi về monospace
                }
                return Typeface.MONOSPACE;
            default:
                return Typeface.MONOSPACE;
        }
    }

    private void showBgImage(final String uriStr) {
        final DisplayMetrics dm = getResources().getDisplayMetrics();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Bitmap bmp = decodeSampled(Uri.parse(uriStr), dm.widthPixels, dm.heightPixels);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (bmp != null) bgImage.setImageBitmap(blurred(bmp));
                    }
                });
            }
        }).start();
    }

    /**
     * Làm mờ ảnh nền: thu nhỏ rất nhiều rồi phóng to lại có lọc mượt (rẻ, chạy mọi đời máy, không cần thư viện).
     * Ảnh nền chỉ là phông mờ phía sau, chữ nằm trên khung nền riêng nên vẫn dễ đọc.
     */
    private static Bitmap blurred(Bitmap src) {
        try {
            int w = Math.max(1, src.getWidth() / 24);
            int h = Math.max(1, src.getHeight() / 24);
            Bitmap small = Bitmap.createScaledBitmap(src, w, h, true);
            Bitmap tiny = Bitmap.createScaledBitmap(small, Math.max(1, w / 2), Math.max(1, h / 2), true);
            return Bitmap.createScaledBitmap(tiny, src.getWidth() / 2, src.getHeight() / 2, true);
        } catch (Throwable t) {
            return src;
        }
    }

    private boolean prefSuggest;

    /** Từ ngưỡng này (ký tự, xấp xỉ 150KB) tự bật chế độ tệp lớn. */
    private static final int LARGE_FILE_CHARS = 150 * 1024;

    /**
     * Tệp lớn: tắt gợi ý bàn phím, không dùng lớp phần cứng; làm lặng lẽ, không hiện thông báo và không đổi cài đặt
     * tự xuống dòng của người dùng. Gọi trước khi đổ chữ vào ô soạn thảo.
     * Cố ý KHÔNG dùng kiểu nhập "mật khẩu hiển thị" để tắt dò chính tả vì nó làm hỏng gõ tiếng Việt (Telex/VNI).
     */
    private void configureForLargeFile(LineNumberEditText e, int length) {
        boolean large = length >= LARGE_FILE_CHARS;
        if (large == e.isLargeFileMode()) return;
        e.setLargeFileMode(large);
        applyKeyboardMode(e, prefSuggest);
    }

    /**
     * Đề xuất bàn phím TẮT (mặc định): bàn phím không gạch chân đỏ, không tự sửa từ, không dò chính tả khi gõ code
     * nên nhẹ hơn. Cố ý không dùng kiểu "mật khẩu hiển thị" vì nó làm hỏng gõ tiếng Việt (Telex/VNI) trên nhiều bàn phím.
     */
    private void applyKeyboardMode(LineNumberEditText e, boolean suggestions) {
        // Tệp lớn: luôn tắt gợi ý/chính tả, nếu không bàn phím đọc lại cả chuỗi mỗi lần gõ.
        boolean effective = suggestions && !e.isLargeFileMode();
        int mode = effective ? 1 : 0;
        if (mode == e.kbMode) return;
        e.kbMode = mode;
        int type = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        if (!effective) type |= InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        e.setInputType(type);
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && e.hasFocus()) imm.restartInput(e);
    }

    private Bitmap decodeSampled(Uri uri, int w, int h) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in = getContentResolver().openInputStream(uri);
            BitmapFactory.decodeStream(in, null, o);
            in.close();
            int sample = 1;
            while (o.outWidth / (sample * 2) >= w && o.outHeight / (sample * 2) >= h) sample *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            in = getContentResolver().openInputStream(uri);
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            in.close();
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    private void playBgVideo(String uriStr) {
        try {
            bgVideo.setVideoURI(Uri.parse(uriStr));
            bgVideo.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(android.media.MediaPlayer mp) {
                    mp.setLooping(true);
                    mp.setVolume(0f, 0f);
                }
            });
            bgVideo.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(android.media.MediaPlayer mp, int what, int extra) {
                    return true;
                }
            });
            bgVideo.start();
        } catch (Exception ignored) {
            bgVideo.setVisibility(View.GONE);
        }
    }

    // =====================================================================
    // Thanh công cụ mini
    // =====================================================================

    /**
     * Hàng nút nhanh giống QuickEdit gốc: 11 nút (Mở, Dán, Chép, Lùi, Tiến, Tìm, ← Trái, Lưu, → Phải, Chạy, ✕ Đóng),
     * mỗi nút một icon vector ở trên và nhãn ngắn ở dưới. Hàng lướt ngang tự do (FlowScrollView); màn hình rộng thì
     * các nút chia đều chiều ngang, chữ không bao giờ bị cắt.
     */
    private void buildToolbar() {
        LinearLayout row = (LinearLayout) findViewById(R.id.toolbar_row);
        row.removeAllViews();
        tbButton(row, R.drawable.ic_folder, R.string.tbs_open, false, new Runnable() { public void run() { pickFile(); } });
        tbButton(row, R.drawable.ic_paste, R.string.tbs_paste, false, new Runnable() { public void run() { pasteText(); } });
        tbButton(row, R.drawable.ic_copy, R.string.tbs_copy, false, new Runnable() { public void run() { copyText(); } });
        tbButton(row, R.drawable.ic_undo, R.string.tbs_undo, false, new Runnable() { public void run() { undo(); } });
        tbButton(row, R.drawable.ic_redo, R.string.tbs_redo, false, new Runnable() { public void run() { redo(); } });
        tbButton(row, R.drawable.ic_search, R.string.tbs_search, false, new Runnable() { public void run() { showSearch(false); } });
        tbButton(row, R.drawable.ic_arrow_left, R.string.tbs_left, false, new Runnable() { public void run() { moveCursor(-1); } });
        tbButton(row, R.drawable.ic_save, R.string.tbs_save, false, new Runnable() { public void run() { save(); } });
        tbButton(row, R.drawable.ic_arrow_right, R.string.tbs_right, false, new Runnable() { public void run() { moveCursor(1); } });
        runBtn = tbButton(row, R.drawable.ic_play, R.string.tbs_run, true, new Runnable() { public void run() { runFile(); } });
        tbButton(row, R.drawable.ic_close, R.string.close, false, new Runnable() { public void run() { closeCurrentTab(); } });
    }

    /** Nút ← / →: dịch con trỏ một ký tự; đang bôi đen thì thu vùng chọn về đầu/cuối như phím mũi tên. */
    private void moveCursor(int delta) {
        if (!editor.hasFocus()) editor.requestFocus();
        Editable t = editor.getText();
        int a = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
        int b = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
        int pos;
        if (a != b) {
            pos = delta < 0 ? a : b;
        } else {
            pos = a + delta;
            // Không để con trỏ nằm giữa hai nửa của một cặp thay thế (emoji): nhảy qua cả cặp.
            boolean mid = pos > 0 && pos < t.length() && Character.isHighSurrogate(t.charAt(pos - 1))
                    && Character.isLowSurrogate(t.charAt(pos));
            if (mid) pos += delta < 0 ? -1 : 1;
        }
        editor.setSelection(Math.max(0, Math.min(t.length(), pos)));
    }

    /** Nút ✕: đóng thẻ đang mở (hỏi lưu nếu có thay đổi chưa lưu, như bấm ✕ trên thẻ). */
    private void closeCurrentTab() {
        if (sDocs.isEmpty()) return;
        closeTab(sCur);
    }

    private LinearLayout tbButton(LinearLayout row, int iconRes, int labelRes, boolean accent, final Runnable action) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(4), dp(4), dp(4), dp(4));
        b.setTag(accent ? "accent" : "plain");
        TypedValue ripple = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        if (ripple.resourceId != 0) b.setBackgroundResource(ripple.resourceId);

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.addView(icon, new LinearLayout.LayoutParams(dp(22), dp(22)));

        TextView label = new TextView(this);
        label.setText(labelRes);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        label.setSingleLine(true);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, dp(2), 0, 0);
        b.addView(label, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        b.setContentDescription(getString(labelRes));
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                action.run();
            }
        });
        // WRAP_CONTENT + trọng số 1: mỗi nút luôn đủ rộng cho nhãn của nó (không cắt chữ "Chạy"), phần thừa của chiều
        // ngang chia đều cho các nút; nếu tổng chiều rộng vẫn lớn hơn màn hình thì cả hàng cuộn ngang.
        b.setMinimumWidth(dp(44));
        row.addView(b, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(48), 1f));
        return b;
    }

    /** Màu nhấn của nút Chạy; nút Kiểm tra (khiên) dùng xanh lơ sáng #00E5FF trên nền tối. */
    private int runAccent() {
        if (runIsCheck) return dark ? 0xFF00E5FF : 0xFF00838F;
        return dark ? 0xFF26A69A : 0xFF00796B;
    }

    /** Tài liệu Luau / Roblox: nút Chạy đổi thành nút Kiểm tra (khiên) ở hàng nút nhanh và trong Mini Bar. */
    private void updateRunButton() {
        boolean check = !sDocs.isEmpty() && isLuauDoc();
        boolean changed = check != runIsCheck;
        runIsCheck = check;
        if (runBtn != null) {
            ((ImageView) runBtn.getChildAt(0)).setImageResource(check ? R.drawable.ic_shield : R.drawable.ic_play);
            ((TextView) runBtn.getChildAt(1)).setText(check ? R.string.tbs_check : R.string.tbs_run);
            runBtn.setContentDescription(getString(check ? R.string.tbs_check : R.string.tbs_run));
            ((ImageView) runBtn.getChildAt(0)).setColorFilter(runAccent());
            ((TextView) runBtn.getChildAt(1)).setTextColor(runAccent());
        }
        if (changed) {
            buildMiniBar();
            tintMiniBar(miniBarColor);
        }
    }

    /** Tô màu icon và nhãn; riêng nút Chạy dùng màu nhấn xanh ngọc để nổi bật. */
    private void tintToolbar(int color) {
        LinearLayout row = (LinearLayout) findViewById(R.id.toolbar_row);
        int accent = runAccent();
        for (int i = 0; i < row.getChildCount(); i++) {
            View v = row.getChildAt(i);
            if (!(v instanceof LinearLayout)) continue;
            int c = "accent".equals(v.getTag()) ? accent : color;
            LinearLayout b = (LinearLayout) v;
            for (int k = 0; k < b.getChildCount(); k++) {
                View c2 = b.getChildAt(k);
                if (c2 instanceof ImageView) ((ImageView) c2).setColorFilter(c);
                else if (c2 instanceof TextView) ((TextView) c2).setTextColor(c);
            }
        }
    }

    // =====================================================================
    // Clipboard
    // =====================================================================

    private void pasteText() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null
                || cm.getPrimaryClip().getItemCount() == 0) return;
        CharSequence s = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
        if (s == null) return;
        int a = editor.getSelectionStart();
        int b = editor.getSelectionEnd();
        if (a < 0 || b < 0) {
            a = editor.length();
            b = a;
        }
        edit(a, b, s);
    }

    /** Sao chép phần đang chọn; nếu chưa chọn gì thì sao chép toàn bộ văn bản. */
    private void copyText() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm == null) return;
        int a = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
        int b = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
        CharSequence text = (a < 0 || a == b) ? editor.getText() : editor.getText().subSequence(a, b);
        cm.setPrimaryClip(ClipData.newPlainText("text", text.toString()));
    }

    private void cutText() {
        int a = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
        int b = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
        if (a < 0 || a == b) return;
        copyText();
        edit(a, b, "");
    }

    // =====================================================================
    // Tìm kiếm, thay thế, nhảy tới dòng
    // =====================================================================

    private void setupSearchPanel() {
        findInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent ev) {
                findNext(true);
                return true;
            }
        });
        findViewById(R.id.btn_next).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                findNext(true);
            }
        });
        findViewById(R.id.btn_prev).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                findNext(false);
            }
        });
        findViewById(R.id.btn_replace).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                replaceCurrent();
            }
        });
        findViewById(R.id.btn_replace_all).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                replaceAll();
            }
        });
        findViewById(R.id.btn_search_close).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideSearch();
            }
        });
        findViewById(R.id.btn_expand).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                replaceRow.setVisibility(replaceRow.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            }
        });
        // Tô sáng mọi kết quả ngay khi gõ hoặc khi đổi tùy chọn.
        findInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int a) { }

            @Override
            public void onTextChanged(CharSequence s, int st, int b, int c) { }

            @Override
            public void afterTextChanged(Editable e) {
                updateSearchHighlight();
            }
        });
        android.widget.CompoundButton.OnCheckedChangeListener opt = new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                updateSearchHighlight();
            }
        };
        tgCase.setOnCheckedChangeListener(opt);
        tgRegex.setOnCheckedChangeListener(opt);
        tgWord.setOnCheckedChangeListener(opt);
    }

    private void hideSearch() {
        searchPanel.setVisibility(View.GONE);
        sh.clear();
    }

    private void updateSearchHighlight() {
        if (sh == null) return;
        if (searchPanel.getVisibility() != View.VISIBLE) {
            sh.clear();
            return;
        }
        sh.setPattern(buildPattern(true));
    }

    private void showSearch(boolean focusReplace) {
        searchPanel.setVisibility(View.VISIBLE);
        if (focusReplace) replaceRow.setVisibility(View.VISIBLE);
        int a = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
        int b = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
        if (a >= 0 && b > a && b - a < 200 && editor.getText().subSequence(a, b).toString().indexOf('\n') < 0) {
            findInput.setText(editor.getText().subSequence(a, b).toString());
        }
        (focusReplace ? replaceInput : findInput).requestFocus();
        updateSearchHighlight();
    }

    private Pattern buildPattern() {
        return buildPattern(false);
    }

    private Pattern buildPattern(boolean quiet) {
        try {
            return Finder.build(findInput.getText().toString(), tgCase.isChecked(), tgRegex.isChecked(),
                    tgWord.isChecked());
        } catch (PatternSyntaxException e) {
            if (!quiet) Toast.makeText(this, String.valueOf(e.getDescription()), Toast.LENGTH_SHORT).show();
            return null;
        }
    }

    private void selectRange(int s, int e) {
        editor.requestFocus();
        editor.setSelection(s, e);
        scrollIntoView(s);
    }

    private void findNext(boolean forward) {
        Pattern p = buildPattern();
        if (p == null) return;
        String text = editor.getText().toString();
        Matcher m = p.matcher(text);
        int selS = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
        int selE = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
        if (selS < 0) {
            selS = 0;
            selE = 0;
        }
        if (forward) {
            if (m.find(Math.min(selE, text.length()))) {
                selectRange(m.start(), m.end());
                return;
            }
            if (m.find(0)) {
                selectRange(m.start(), m.end());
                Toast.makeText(this, R.string.search_wrapped, Toast.LENGTH_SHORT).show();
                return;
            }
        } else {
            int beforeS = -1;
            int beforeE = -1;
            int lastS = -1;
            int lastE = -1;
            int pos = 0;
            while (pos <= text.length() && m.find(pos)) {
                lastS = m.start();
                lastE = m.end();
                if (m.start() < selS) {
                    beforeS = m.start();
                    beforeE = m.end();
                }
                pos = Math.max(m.end(), m.start() + 1);
            }
            if (beforeS >= 0) {
                selectRange(beforeS, beforeE);
                return;
            }
            if (lastS >= 0) {
                selectRange(lastS, lastE);
                Toast.makeText(this, R.string.search_wrapped, Toast.LENGTH_SHORT).show();
                return;
            }
        }
        Toast.makeText(this, R.string.search_not_found, Toast.LENGTH_SHORT).show();
    }

    private String replacementString() {
        String r = replaceInput.getText().toString();
        return tgRegex.isChecked() ? r : Matcher.quoteReplacement(r);
    }

    private void replaceCurrent() {
        Pattern p = buildPattern();
        if (p == null) return;
        int a = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
        int b = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
        if (a >= 0 && b > a) {
            String sel = editor.getText().subSequence(a, b).toString();
            if (p.matcher(sel).matches()) {
                try {
                    String rep = p.matcher(sel).replaceFirst(replacementString());
                    edit(a, b, rep);
                    editor.setSelection(a + rep.length());
                } catch (RuntimeException e) {
                    Toast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_SHORT).show();
                    return;
                }
            }
        }
        findNext(true);
    }

    private void replaceAll() {
        Pattern p = buildPattern();
        if (p == null) return;
        String text = editor.getText().toString();
        String out;
        int count = 0;
        try {
            Matcher m = p.matcher(text);
            while (m.find()) count++;
            out = p.matcher(text).replaceAll(replacementString());
        } catch (RuntimeException e) {
            Toast.makeText(this, String.valueOf(e.getMessage()), Toast.LENGTH_SHORT).show();
            return;
        }
        if (count > 0 && !out.equals(text)) {
            // Chỉ thay đoạn khác biệt để lịch sử hoàn tác gọn và con trỏ ít bị xê dịch.
            int len1 = text.length();
            int len2 = out.length();
            int max = Math.min(len1, len2);
            int pre = 0;
            while (pre < max && text.charAt(pre) == out.charAt(pre)) pre++;
            int suf = 0;
            while (suf < max - pre && text.charAt(len1 - 1 - suf) == out.charAt(len2 - 1 - suf)) suf++;
            edit(pre, len1 - suf, out.substring(pre, len2 - suf));
        }
        Toast.makeText(this, getString(R.string.replace_done, count), Toast.LENGTH_SHORT).show();
    }

    private void gotoLineDialog() {
        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_TEXT);
        in.setHint(getString(R.string.goto_hint, editor.totalLines()));
        in.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle(R.string.action_goto)
                .setView(in)
                .setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        String[] parts = in.getText().toString().trim().split("[:,\\s]+");
                        try {
                            int line = Integer.parseInt(parts[0]);
                            int col = parts.length > 1 ? Integer.parseInt(parts[1]) : 1;
                            gotoLine(line, col);
                        } catch (NumberFormatException e) {
                            Toast.makeText(MainActivity.this, R.string.goto_invalid, Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void gotoLine(int line, int col) {
        int total = editor.totalLines();
        int idx = Math.max(1, Math.min(line, total)) - 1;
        int start = editor.offsetOfLine(idx);
        int end = idx + 1 < total ? editor.offsetOfLine(idx + 1) - 1 : editor.length();
        int off = Math.min(end, start + Math.max(0, col - 1));
        editor.requestFocus();
        editor.setSelection(off);
        scrollIntoView(off);
    }

    /** Cuộn để vị trí off nằm ở khoảng một phần ba màn hình tính từ trên xuống. */
    private void scrollIntoView(final int off) {
        editor.post(new Runnable() {
            @Override
            public void run() {
                Layout l = editor.getLayout();
                if (l == null) return;
                int o = Math.max(0, Math.min(off, editor.length()));
                int lineIdx = l.getLineForOffset(o);
                int y = l.getLineTop(lineIdx) - editor.getHeight() / 3;
                int max = Math.max(0, l.getHeight() + editor.getTotalPaddingTop()
                        + editor.getTotalPaddingBottom() - editor.getHeight());
                editor.scrollTo(editor.getScrollX(), Math.max(0, Math.min(y, max)));
            }
        });
    }

    // =====================================================================
    // Mở và lưu file
    // =====================================================================

    /** Mở bằng trình duyệt file riêng của app (cần quyền truy cập bộ nhớ). */
    private void pickFile() {
        browseLocal(null);
    }

    /** Tệp đang mở ở thẻ hiện tại nếu nó nằm trên bộ nhớ máy (không phải SAF / máy chủ / Git), không thì null. */
    private File activeFile() {
        if (sDocs.isEmpty()) return null;
        Backend b = cur().backend;
        return b instanceof Backends.Local ? ((Backends.Local) b).file : null;
    }

    /**
     * Thư mục bắt đầu của hộp thoại Mở: thư mục chứa tệp đang sửa (như QuickEdit), không có thì thư mục duyệt lần
     * trước, không có nữa thì Workspace.
     */
    private File openStartDir() {
        File here = LocalFiles.dirOf(activeFile());
        return here != null ? here : LocalFiles.startDir(this);
    }

    private void browseLocal(final File start) {
        withStorageAccess(new Runnable() {
            @Override
            public void run() {
                FileBrowser.showOpen(MainActivity.this, start != null ? start : openStartDir(), activeFile(),
                        new FileBrowser.OpenListener() {
                            @Override
                            public void onOpen(List<File> files) {
                                for (File f : files) openBackend(new Backends.Local(f));
                            }
                        }, new Runnable() {
                            @Override
                            public void run() {
                                pickFileAt(null);
                            }
                        }, new Runnable() {
                            @Override
                            public void run() {
                                showCloudMenu();
                            }
                        });
            }
        });
    }

    /** Tab "Đám mây / Git" của trình duyệt file: máy chủ FTP/SFTP, GitHub, GitLab, Drive, Dropbox, OneDrive. */
    private void showCloudMenu() {
        final String[] names = {getString(R.string.drawer_ftp), getString(R.string.drawer_sftp),
                getString(R.string.drawer_github), getString(R.string.drawer_gitlab), getString(R.string.drawer_drive),
                getString(R.string.drawer_dropbox), getString(R.string.drawer_onedrive),
                getString(R.string.drawer_system_picker)};
        final Runnable[] acts = {server(0), server(2), server(3), server(4),
                cloud("com.google.android.apps.docs", R.string.drawer_drive),
                cloud("com.dropbox.android", R.string.drawer_dropbox),
                cloud("com.microsoft.skydrive", R.string.drawer_onedrive),
                new Runnable() {
                    @Override
                    public void run() {
                        pickFileAt(null);
                    }
                }};
        new AlertDialog.Builder(this)
                .setTitle(R.string.fb_tab_cloud)
                .setItems(names, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        acts[which].run();
                    }
                })
                .show();
    }

    /** Chạy then khi đã có quyền bộ nhớ; chưa có thì giải thích rồi xin quyền. */
    private void withStorageAccess(final Runnable then) {
        if (LocalFiles.hasAccess(this)) {
            then.run();
            return;
        }
        afterStorageGrant = then;
        new AlertDialog.Builder(this)
                .setTitle(R.string.storage_perm_title)
                .setMessage(R.string.storage_perm_msg)
                .setPositiveButton(R.string.grant, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int w) {
                        LocalFiles.request(MainActivity.this,
                                Build.VERSION.SDK_INT >= 30 ? REQ_STORAGE_SETTINGS : REQ_STORAGE);
                    }
                })
                .setNeutralButton(R.string.use_system_picker, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int w) {
                        afterStorageGrant = null;
                        pickFileAt(null);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void storageResult() {
        Runnable r = afterStorageGrant;
        afterStorageGrant = null;
        if (LocalFiles.hasAccess(this)) {
            LocalFiles.workspace();
            if (r != null) r.run();
        } else {
            Toast.makeText(this, R.string.storage_perm_denied, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE) storageResult();
    }

    /** Mở trình chọn file của Android, bắt đầu từ vị trí initial (Android 8+; máy cũ bỏ qua). */
    private void pickFileAt(Uri initial) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        if (initial != null && Build.VERSION.SDK_INT >= 26) {
            i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initial);
        }
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_OPEN);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_STORAGE_SETTINGS) { // trang cấp quyền luôn trả về "hủy", nên kiểm tra quyền thực tế
            storageResult();
            return;
        }
        if (requestCode == REQ_MINI_ICON) { // cả khi huỷ cũng phải mở lại hộp thoại sửa nút
            miniIconPicked(resultCode, data);
            return;
        }
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == REQ_OPEN) {
            ArrayList<Uri> uris = new ArrayList<>();
            if (data.getClipData() != null) {
                ClipData cd = data.getClipData();
                for (int i = 0; i < cd.getItemCount(); i++) uris.add(cd.getItemAt(i).getUri());
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            for (Uri u : uris) {
                persist(u);
                openBackend(new Backends.Saf(this, u));
            }
        } else if (requestCode == REQ_SAVE_AS && data.getData() != null) {
            Uri u = data.getData();
            persist(u);
            doSave(cur(), new Backends.Saf(this, u), null);
        }
    }

    private void persist(Uri uri) {
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignored) {
            // Một số provider không hỗ trợ quyền lâu dài.
        }
    }

    private static final class Loaded {
        String text;
        Encodings.Result enc;
        String eol; // kiểu xuống dòng gốc của file (null nếu file không có dòng nào)
    }

    // ---------- vòng xoay "Đang tải tệp…" ----------

    private View loadingBox;
    private int loadingCount;

    private void showLoading() {
        loadingCount++;
        if (loadingBox == null) {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.HORIZONTAL);
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.setPadding(dp(18), dp(14), dp(22), dp(14));
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(0xEE263238);
            shape.setCornerRadius(dp(14));
            box.setBackground(shape);
            box.setElevation(dp(10));
            android.widget.ProgressBar pb = new android.widget.ProgressBar(this);
            pb.setIndeterminate(true);
            box.addView(pb, new LinearLayout.LayoutParams(dp(28), dp(28)));
            TextView t = new TextView(this);
            t.setText(R.string.loading_file);
            t.setTextColor(Color.WHITE);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            t.setPadding(dp(14), 0, 0, 0);
            box.addView(t);
            loadingBox = box;
            bgRoot.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        }
        loadingBox.setVisibility(View.VISIBLE);
        loadingBox.bringToFront();
    }

    private void hideLoading() {
        loadingCount = Math.max(0, loadingCount - 1);
        if (loadingCount == 0 && loadingBox != null) loadingBox.setVisibility(View.GONE);
    }

    /** Đọc file ở luồng nền, nhận diện bảng mã, rồi mở trong một thẻ mới. */
    private void openBackend(final Backend b) {
        openBackend(b, null);
    }

    /** Như trên; afterOpen chạy (ở luồng giao diện) khi tệp đã hiện trong ô soạn thảo, kể cả khi nó vốn đã mở sẵn. */
    private void openBackend(final Backend b, final Runnable afterOpen) {
        for (int i = 0; i < sDocs.size(); i++) {
            Backend ob = sDocs.get(i).backend;
            if (ob instanceof Backends.Saf && b instanceof Backends.Saf
                    && ((Backends.Saf) ob).uri.equals(((Backends.Saf) b).uri)) {
                switchTo(i);
                if (afterOpen != null) afterOpen.run();
                return;
            }
            if (ob instanceof Backends.Local && b instanceof Backends.Local
                    && ((Backends.Local) ob).file.equals(((Backends.Local) b).file)) {
                switchTo(i);
                if (afterOpen != null) afterOpen.run();
                return;
            }
        }
        showLoading();
        Net.run(new Net.Task<Loaded>() {
            @Override
            public Loaded call() throws Exception {
                byte[] data = b.read();
                if (data.length > MAX_FILE) throw new IOException(getString(R.string.too_large));
                Loaded l = new Loaded();
                l.enc = Encodings.detect(data);
                String raw = Encodings.decode(data, l.enc.charset, l.enc.bomLength);
                l.eol = Eol.detect(raw);
                l.text = Eol.normalize(raw);
                return l;
            }
        }, new Net.Done<Loaded>() {
            @Override
            public void done(Loaded l, Exception err) {
                if (err != null) {
                    hideLoading();
                    Toast.makeText(MainActivity.this,
                            getString(R.string.open_failed) + ": " + err.getMessage(), Toast.LENGTH_LONG).show();
                    return;
                }
                final Doc d = newDoc();
                d.backend = b;
                d.text = l.text;
                d.markBaseline(l.text);
                d.charset = l.enc.charset;
                d.bom = l.enc.bomLength > 0;
                if (l.eol != null) d.eol = l.eol;
                Recent.add(MainActivity.this, b);
                // Đọc và giải mã đã xong ở luồng nền; phần nặng còn lại (dựng chữ vào ô) chạy ở khung hình kế tiếp để vòng
                // xoay "Đang tải tệp…" kịp hiện thay vì màn hình đứng im.
                uiHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed()) return;
                        try {
                            addDoc(d);
                            refreshDrawer();
                        } finally {
                            hideLoading();
                        }
                        if (afterOpen != null) afterOpen.run();
                    }
                });
            }
        });
    }

    private void save() {
        Doc d = cur();
        if (d.backend == null) {
            saveAs();
        } else {
            saveAskingBot(d, d.backend);
        }
    }

    /**
     * Lưu; nếu tệp nằm trong thư mục đã kết nối với GitHub/GitLab (và đang bật "hỏi khi lưu") thì hỏi trước:
     * Lưu và cập nhật / Chỉ lưu / Huỷ. Chọn cập nhật thì sau khi lưu xong con bot tự đẩy đúng tệp này lên repo.
     */
    private void saveAskingBot(final Doc d, final Backend b) {
        final File f = b instanceof Backends.Local ? ((Backends.Local) b).file : null;
        final GitLink link = f == null ? null : GitLinks.askFor(this, f);
        if (link == null) {
            doSave(d, b, null);
            return;
        }
        GitBotDialog.askOnSave(this, link, f.getName(), new GitBotDialog.Choice() {
            @Override
            public void save(boolean update) {
                if (!update) {
                    doSave(d, b, null);
                    return;
                }
                final String rel = GitChangesDialog.relativeTo(link, f);
                doSave(d, b, null, false, new Runnable() {
                    @Override
                    public void run() {
                        if (!isDestroyed()) GitChangesDialog.show(MainActivity.this, link, rel, true, null);
                    }
                });
            }
        });
    }

    /** Thư mục gợi ý khi kết nối repo: thư mục của tệp đang sửa, không có thì Workspace. */
    private File botDefaultDir() {
        File here = LocalFiles.dirOf(activeFile());
        return here != null ? here : LocalFiles.workspace();
    }

    /** Mở màn hình con bot GitHub / GitLab (ngăn kéo, trang hướng dẫn, trình kết nối đều vào đây). */
    void openBot() {
        withStorageAccess(new Runnable() {
            @Override
            public void run() {
                GitBotDialog.show(MainActivity.this, botDefaultDir());
            }
        });
    }

    /** Menu Tệp → "Cập nhật repo": quét thư mục của tệp đang sửa nếu đã kết nối, không thì mở màn hình bot. */
    private void updateRepository() {
        withStorageAccess(new Runnable() {
            @Override
            public void run() {
                File f = activeFile();
                GitLink link = f == null ? null : GitLinks.forFile(MainActivity.this, f);
                if (link != null) GitChangesDialog.show(MainActivity.this, link, null, false, null);
                else GitBotDialog.show(MainActivity.this, botDefaultDir());
            }
        });
    }

    private void doSave(final Doc d, final Backend b, String message) {
        doSave(d, b, message, false);
    }

    private void doSave(final Doc d, final Backend b, String message, final boolean silent) {
        doSave(d, b, message, silent, null);
    }

    private void doSave(final Doc d, final Backend b, String message, final boolean silent, final Runnable onSaved) {
        if (b.wantsMessage() && message == null) {
            if (silent) return; // Git cần lời nhắn commit nên không tự lưu
            final EditText in = new EditText(this);
            in.setText(getString(R.string.commit_default, d.title(getString(R.string.untitled))));
            new AlertDialog.Builder(this)
                    .setTitle(R.string.commit_message)
                    .setView(in)
                    .setPositiveButton(R.string.action_save, new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface di, int w) {
                            doSave(d, b, in.getText().toString());
                        }
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return;
        }
        // Chụp nội dung ngay bây giờ; đổi kiểu xuống dòng và mã hóa làm ở luồng nền để không làm đơ khi lưu file lớn.
        final String plain = textOf(d);
        final String eol = d.eol;
        final java.nio.charset.Charset cs = d.charset;
        final boolean withBom = d.bom;
        final Object token = d.undo.token();
        final String msg = message;
        Net.run(new Net.Task<Boolean>() {
            @Override
            public Boolean call() throws Exception {
                byte[] data = Encodings.encode(Eol.apply(plain, eol), cs, withBom);
                b.write(data, msg);
                return Boolean.TRUE;
            }
        }, new Net.Done<Boolean>() {
            @Override
            public void done(Boolean ok, Exception err) {
                if (err != null) {
                    if (silent) return;
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle(R.string.save_failed)
                            .setMessage(String.valueOf(err.getMessage()))
                            .setPositiveButton(R.string.close, null)
                            .show();
                    return;
                }
                d.backend = b;
                d.undo.markSavedAt(token);
                d.encodingChanged = false;
                d.forceDirty = false;
                d.markBaseline(plain);
                d.updateSame(textOf(d)); // đã gõ thêm trong lúc lưu thì vẫn là "chưa lưu"
                Recent.add(MainActivity.this, b);
                if (isDestroyed()) return;
                if (!silent) Toast.makeText(MainActivity.this, R.string.saved, Toast.LENGTH_SHORT).show();
                if (sDocs.contains(d) && d == cur()) {
                    lastDirty = d.dirty();
                    configureHighlight(true);
                    updateTitle();
                    updateStatus();
                    updateRunButton();
                }
                renderTabs();
                refreshDrawer();
                scheduleSession();
                if (onSaved != null) onSaved.run();
            }
        });
    }

    /**
     * Lưu thành: mở thẳng hộp thoại duyệt thư mục có hai ô Tên + Đuôi tệp (như QuickEdit gốc), không còn bảng chọn 4
     * dòng. Máy chủ, Git, Drive/Dropbox/OneDrive và file hệ thống vẫn dùng được qua tab "Đám mây / Git" trong hộp thoại.
     */
    private void saveAs() {
        saveAsLocal();
    }

    /** Đuôi tệp gợi ý theo ngôn ngữ của tài liệu (Lua → lua, Python → py…); không rõ thì txt. */
    private String defaultExt(Doc d) {
        Lang l = d.lang();
        return l != null && !l.defaultExt.isEmpty() ? l.defaultExt : "txt";
    }

    /** Tên không dấu cho máy chủ, trình chọn hệ thống và đường dẫn root. */
    private String suggestedName() {
        Doc d = cur();
        String n = d.fileName();
        return n.isEmpty() ? "untitled." + defaultExt(d) : n;
    }

    /** Tên gợi ý trong hộp thoại Lưu: tên file hiện tại, hoặc "Chưa đặt tên.<đuôi theo ngôn ngữ>" cho thẻ mới. */
    private String suggestedLocalName() {
        Doc d = cur();
        String n = d.fileName();
        return n.isEmpty() ? getString(R.string.untitled) + "." + defaultExt(d) : n;
    }

    /** Lưu thành bằng trình duyệt file riêng (hai ô Tên + Đuôi, nút Ngôi nhà, hàng ".." và danh sách thư mục). */
    private void saveAsLocal() {
        final String name = suggestedLocalName();
        final boolean untitled = cur().backend == null;
        withStorageAccess(new Runnable() {
            @Override
            public void run() {
                // Thẻ "Chưa đặt tên" lưu nhanh sẽ trỏ thẳng vào Workspace (Documents/TextEditWorkspace).
                File ws = untitled ? LocalFiles.workspace() : null;
                FileBrowser.showSave(MainActivity.this, ws != null ? ws : LocalFiles.startDir(MainActivity.this), name,
                        new FileBrowser.SaveListener() {
                            @Override
                            public void onSave(File f) {
                                saveAskingBot(cur(), new Backends.Local(f));
                            }
                        }, new Runnable() {
                            @Override
                            public void run() {
                                saveAsDevice();
                            }
                        }, new Runnable() {
                            @Override
                            public void run() {
                                showSaveCloudMenu();
                            }
                        });
            }
        });
    }

    /** Tab "Đám mây / Git" khi lưu: máy chủ và Git đi qua màn hình kết nối, còn Drive/Dropbox/OneDrive qua bộ chọn hệ thống. */
    private void showSaveCloudMenu() {
        // File hệ thống (root) chỉ hiện khi người dùng đã bật root trong Cài đặt.
        final boolean root = Prefs.get(this).getBoolean(Prefs.ROOT, false);
        String[] items = root
                ? new String[]{getString(R.string.save_where_remote), getString(R.string.save_where_system),
                        getString(R.string.save_where_root)}
                : new String[]{getString(R.string.save_where_remote), getString(R.string.save_where_system)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.fb_tab_cloud)
                .setItems(items, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        if (which == 0) saveAsRemote();
                        else if (which == 1) saveAsDevice();
                        else saveAsRoot();
                    }
                })
                .show();
    }

    /** Lưu thành bằng trình chọn của hệ thống (dùng cho Drive, Dropbox, OneDrive). */
    private void saveAsDevice() {
        String name = suggestedName();
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(name.endsWith(".txt") ? "text/plain" : "application/octet-stream");
        i.putExtra(Intent.EXTRA_TITLE, name);
        startActivityForResult(i, REQ_SAVE_AS);
    }

    private void saveAsRemote() {
        RemoteUi.connect(this, true, new RemoteUi.ConnectListener() {
            @Override
            public void onFile(RemoteFs fs, String path) {
                // không dùng: chỉ chọn thư mục
            }

            @Override
            public void onFolder(final RemoteFs fs, final String dir) {
                final EditText in = new EditText(MainActivity.this);
                in.setText(suggestedName());
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(R.string.file_name)
                        .setView(in)
                        .setPositiveButton(R.string.action_save, new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface di, int w) {
                                String n = in.getText().toString().trim();
                                if (n.isEmpty()) return;
                                doSave(cur(), new Backends.Remote(fs, RemoteFsImpl.join(dir, n)), null);
                            }
                        })
                        .setNegativeButton(R.string.cancel, null)
                        .show();
            }
        });
    }

    private void saveAsRoot() {
        final EditText in = new EditText(this);
        in.setText("/" + suggestedName());
        new AlertDialog.Builder(this)
                .setTitle(R.string.root_path_title)
                .setView(in)
                .setPositiveButton(R.string.action_save, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int w) {
                        final String path = in.getText().toString().trim();
                        if (path.isEmpty()) return;
                        withRoot(new Runnable() {
                            @Override
                            public void run() {
                                doSave(cur(), new Backends.Root(path), null);
                            }
                        });
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // =====================================================================
    // Máy chủ từ xa, Git và root
    // =====================================================================

    /** Mở file từ máy chủ: 0 FTP, 1 FTPS, 2 SFTP, 3 GitHub, 4 GitLab. */
    private void openRemoteType(int type) {
        RemoteUi.connect(this, false, type, new RemoteUi.ConnectListener() {
            @Override
            public void onFile(RemoteFs fs, String path) {
                openBackend(new Backends.Remote(fs, path));
            }

            @Override
            public void onFolder(RemoteFs fs, String dir) {
                // không dùng khi mở file
            }
        });
    }

    private void withRoot(final Runnable then) {
        if (!Prefs.get(this).getBoolean(Prefs.ROOT, false)) {
            Toast.makeText(this, R.string.root_disabled, Toast.LENGTH_LONG).show();
            return;
        }
        Net.run(new Net.Task<Boolean>() {
            @Override
            public Boolean call() {
                return Backends.Root.available();
            }
        }, new Net.Done<Boolean>() {
            @Override
            public void done(Boolean ok, Exception err) {
                if (ok != null && ok) then.run();
                else Toast.makeText(MainActivity.this, R.string.root_unavailable, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void openRoot() {
        withRoot(new Runnable() {
            @Override
            public void run() {
                RemoteUi.browse(MainActivity.this, "/", null, false, new RemoteUi.Lister() {
                    @Override
                    public List<RemoteEntry> list(String dir) throws Exception {
                        return Backends.Root.list(dir);
                    }
                }, new RemoteUi.BrowseListener() {
                    @Override
                    public void onFile(String path) {
                        openBackend(new Backends.Root(path));
                    }

                    @Override
                    public void onFolder(String dir) {
                        // không dùng khi mở file
                    }
                });
            }
        });
    }

    // =====================================================================
    // Bảng mã
    // =====================================================================

    /** Danh sách bảng mã (chấm tròn đánh dấu bảng mã hiện tại); chọn bảng mã khác thì hỏi Tải lại hay Chuyển đổi. */
    private void showEncodingDialog() {
        final Doc d = cur();
        final List<String> names = Encodings.choices();
        int checked = -1;
        for (int i = 0; i < names.size(); i++) {
            try {
                if (Encodings.forName(names.get(i)).equals(d.charset)) {
                    checked = i;
                    break;
                }
            } catch (RuntimeException ignored) {
                // tên không dùng được trên máy này
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.action_encoding) + ": " + d.encodingLabel())
                .setSingleChoiceItems(names.toArray(new String[0]), checked,
                        new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface di, int which) {
                                di.dismiss();
                                chooseEncoding(names.get(which));
                            }
                        })
                .setPositiveButton(getString(R.string.enc_bom, d.bom ? "ON" : "OFF"),
                        new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface di, int w) {
                                d.bom = !d.bom;
                                d.encodingChanged = true;
                                afterEncodingChange();
                            }
                        })
                .setNeutralButton(getString(R.string.enc_eol, Eol.label(d.eol)),
                        new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface di, int w) {
                                pickEol();
                            }
                        })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void chooseEncoding(String name) {
        final Charset cs = Encodings.forName(name);
        final Doc d = cur();
        if (cs.equals(d.charset)) return;
        final Runnable convert = new Runnable() {
            @Override
            public void run() {
                d.charset = cs;
                d.bom = false;
                d.encodingChanged = true;
                afterEncodingChange();
            }
        };
        if (d.backend == null) {
            convert.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(cs.name())
                .setItems(new String[]{getString(R.string.enc_reload, cs.name()),
                                getString(R.string.enc_convert, cs.name())},
                        new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface di, int which) {
                                if (which == 0) reopenWith(cs);
                                else convert.run();
                            }
                        })
                .show();
    }

    private void pickEol() {
        final String[] values = {Eol.LF, Eol.CRLF, Eol.CR};
        String[] items = {"LF (Unix, Android, macOS)", "CRLF (Windows)", "CR (Mac cũ)"};
        new AlertDialog.Builder(this)
                .setTitle(R.string.eol_pick)
                .setItems(items, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int which) {
                        Doc d = cur();
                        if (!values[which].equals(d.eol)) {
                            d.eol = values[which];
                            d.encodingChanged = true;
                        }
                        afterEncodingChange();
                    }
                })
                .show();
    }

    private void afterEncodingChange() {
        lastDirty = cur().dirty();
        updateTitle();
        updateStatus();
        renderTabs();
    }

    /** Đọc lại file từ nguồn và giải mã bằng bảng mã đã chọn. */
    private void reopenWith(final Charset cs) {
        final Doc d = cur();
        if (d.backend == null) {
            Toast.makeText(this, R.string.enc_need_file, Toast.LENGTH_SHORT).show();
            return;
        }
        confirmDiscard(d, new Runnable() {
            @Override
            public void run() {
                Net.run(new Net.Task<Loaded>() {
                    @Override
                    public Loaded call() throws Exception {
                        byte[] data = d.backend.read();
                        Encodings.Result det = Encodings.detect(data);
                        int skip = det.bomLength > 0 && det.charset.equals(cs) ? det.bomLength : 0;
                        Loaded l = new Loaded();
                        l.enc = new Encodings.Result(cs, skip);
                        String raw = Encodings.decode(data, cs, skip);
                        l.eol = Eol.detect(raw);
                        l.text = Eol.normalize(raw);
                        return l;
                    }
                }, new Net.Done<Loaded>() {
                    @Override
                    public void done(Loaded l, Exception err) {
                        if (err != null) {
                            Toast.makeText(MainActivity.this, String.valueOf(err.getMessage()), Toast.LENGTH_LONG).show();
                            return;
                        }
                        d.charset = cs;
                        d.bom = l.enc.bomLength > 0;
                        if (l.eol != null) d.eol = l.eol;
                        d.encodingChanged = false;
                        d.forceDirty = false;
                        d.undo.clear();
                        d.text = l.text;
                        d.markBaseline(l.text);
                        d.selStart = 0;
                        d.selEnd = 0;
                        d.scrollX = 0;
                        d.scrollY = 0;
                        if (d == cur()) {
                            showDoc(d, true);
                        } else {
                            LineNumberEditText old = editorOf(d); // không phải thẻ đang mở: bỏ ô cũ để lần mở sau nạp chữ mới
                            if (old != null) removeEditor(old);
                        }
                    }
                });
            }
        });
    }

    private void chooseLanguage() {
        // Hộp thoại có ô tìm nhanh, hàng AUTO, nhóm phổ biến và huy hiệu màu cho từng ngôn ngữ (LangDialog).
        Lang auto = Langs.forFile(cur().fileName());
        LangDialog.show(this, cur().langOverride, auto == null ? null : auto.name, new LangDialog.Listener() {
            @Override
            public void onPick(String name) {
                cur().langOverride = name;
                configureHighlight(true);
                updateStatus();
                updateRunButton();
            }
        });
    }

    // =====================================================================
    // Chọn màu
    // =====================================================================

    /**
     * Mở bảng chọn màu. Con trỏ (hoặc vùng chọn) đang nằm trên một mã màu có sẵn — #RGB, #RRGGBB, 0xRRGGBB,
     * Color3.fromRGB(...) / new(...) / fromHSV(...) / fromHex("..."), rgb(...) / rgba(...) — thì nạp đúng màu đó và khi bấm OK
     * thay chính xác đoạn mã đó (giữ kiểu viết); nếu không thì chèn #RRGGBB vào chỗ con trỏ / thay vùng chọn.
     */
    private void pickColor() {
        Editable text = editor.getText();
        int n = text.length();
        int a = Math.max(0, Math.min(n, Math.min(editor.getSelectionStart(), editor.getSelectionEnd())));
        int b = Math.max(0, Math.min(n, Math.max(editor.getSelectionStart(), editor.getSelectionEnd())));
        // Chỉ xét dòng chứa vùng chọn (tối đa 400 ký tự mỗi bên) nên file lớn vẫn tức thì, không sao chép cả văn bản.
        int ls = a;
        while (ls > 0 && a - ls < 400 && text.charAt(ls - 1) != '\n') ls--;
        int le = b;
        while (le < n && le - b < 400 && text.charAt(le) != '\n') le++;
        String line = text.subSequence(ls, le).toString();
        final ColorUtil.Literal lit = ColorUtil.find(line, a - ls, b - ls);
        final int fa = lit != null ? ls + lit.start : a;
        final int fb = lit != null ? ls + lit.end : b;
        int initial = lit != null ? 0xFF000000 | lit.rgb : 0xFF2196F3;
        ColorPickerDialog.show(this, initial, new ColorPickerDialog.Callback() {
            @Override
            public void onColor(int rgb) {
                String rep = lit != null ? lit.replacement(rgb) : "#" + ColorUtil.toHex(rgb);
                edit(fa, fb, rep);
                editor.setSelection(Math.min(editor.length(), fa + rep.length()));
            }
        });
    }

    // =====================================================================
    // Xem trước và chạy
    // =====================================================================

    private static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    private boolean canPreview() {
        Lang l = cur().lang();
        if (l == null) return false;
        String e = ext(cur().fileName());
        return (l.kind == Lang.HTML && (!l.xml || e.equals("svg")))
                || l.kind == Lang.CSS
                || l.kind == Lang.MARKDOWN;
    }

    private void preview() {
        if (!canPreview()) {
            Toast.makeText(this, R.string.not_previewable, Toast.LENGTH_SHORT).show();
            return;
        }
        Lang l = cur().lang();
        String text = editor.getText().toString();
        if (l.kind == Lang.HTML && !ext(cur().fileName()).equals("svg")) runWebSandbox();   // trang web ảo: localhost, 3 khung, Console
        else if (l.kind == Lang.CSS) runWebSandbox();
        else if (l.kind == Lang.HTML) PreviewDialog.showHtml(this, text, dark);              // SVG: chỉ xem hình
        else PreviewDialog.showAsset(this, l.adoc ? "adoc" : "md", text, dark);
    }

    /**
     * Tài liệu Luau / Roblox: đuôi .lua / .luau (hoặc ngôn ngữ chọn thủ công là Lua), hoặc văn bản chưa rõ ngôn ngữ
     * nhưng có dấu hiệu Roblox (game:GetService, Instance.new, task.wait...). Với chúng, "Chạy" thành "Kiểm tra".
     */
    private boolean isLuauDoc() {
        Doc d = cur();
        Lang l = d.lang();
        if (l != null) return "Lua".equals(l.name);
        CharSequence t = editor.getText();
        return CodeChecker.looksRoblox(t.length() > 100000 ? t.subSequence(0, 100000).toString() : t.toString());
    }

    /** "Thực hiện": kiểm tra nếu là Luau, xem trước nếu là HTML/CSS/Markdown/AsciiDoc, chạy cục bộ nếu là JS, còn lại chạy online. */
    private void runFile() {
        if (isLuauDoc()) {
            checkLuau();
            return;
        }
        if (canPreview()) {
            preview();
            return;
        }
        String e = ext(cur().fileName());
        if (e.equals("js") || e.equals("mjs")) {
            PreviewDialog.runJs(this, editor.getText().toString());
            return;
        }
        runOnline();
    }

    private void runOnline() {
        Lang l = cur().lang();
        final String name = l == null ? null : l.name;
        if (OnlineCompiler.supports(name)) {
            confirmCompiler(name);
            return;
        }
        showRunAs();
    }

    /** "Chạy như…": chọn cách chạy tài liệu hiện tại — kiểm tra Luau, xem như trang web, hoặc một ngôn ngữ chạy online. */
    private void showRunAs() {
        Lang l = cur().lang();
        RunAsDialog.show(this, OnlineCompiler.supportedNames(), l == null ? null : l.name, new RunAsDialog.Listener() {
            @Override
            public void onLuau() {
                checkLuau();
            }

            @Override
            public void onWeb() {
                runAsWeb();
            }

            @Override
            public void onCompiler(String langName) {
                confirmCompiler(langName);
            }
        });
    }

    /** Chạy tài liệu như HTML / CSS / JS: JS chạy trong khung riêng, còn HTML và CSS mở trong trang web ảo. */
    private void runAsWeb() {
        String e = ext(cur().fileName());
        if (e.equals("js") || e.equals("mjs")) PreviewDialog.runJs(this, editor.getText().toString());
        else runWebSandbox();
    }

    /**
     * Mở trang web ảo (http://localhost:8080/...) cho tài liệu hiện tại. Nội dung đang soạn — kể cả chưa lưu — và các thẻ
     * khác cùng thư mục được phục vụ từ bộ nhớ; tệp đi kèm (css, js, ảnh) đọc từ thư mục chứa tệp.
     */
    private void runWebSandbox() {
        final Doc doc = cur();
        Lang l = doc.lang();
        final String name = doc.fileName();
        final boolean css = (l != null && l.kind == Lang.CSS) || ext(name).equals("css");
        final String text = textOf(doc);
        final File file = doc.backend instanceof Backends.Local ? ((Backends.Local) doc.backend).file : null;
        final Map<File, String> open = new HashMap<File, String>();
        for (Doc o : sDocs) {
            if (o != doc && o.backend instanceof Backends.Local && o.text != null) {
                open.put(((Backends.Local) o.backend).file, o.text);
            }
        }
        Net.run(new Net.Task<VirtualSite>() {
            @Override
            public VirtualSite call() throws Exception {
                return css ? VirtualSite.css(file, name, text, open) : VirtualSite.html(file, name, text, open);
            }
        }, new Net.Done<VirtualSite>() {
            @Override
            public void done(final VirtualSite site, Exception err) {
                if (isDestroyed() || isFinishing()) return;
                if (err != null || site == null) {
                    Toast.makeText(MainActivity.this, String.valueOf(err == null ? "?" : err.getMessage()), Toast.LENGTH_LONG).show();
                    return;
                }
                WebSandboxDialog.show(MainActivity.this, site, new WebSandboxDialog.Listener() {
                    @Override
                    public void onJump(String rel, int line, String message) {
                        jumpToWebError(site, doc, rel, line, message);
                    }
                });
            }
        });
    }

    /** Từ Console của trang web ảo nhảy về dòng lỗi: tài liệu đang chạy, thẻ khác đang mở, hoặc tệp cùng thư mục. */
    private void jumpToWebError(VirtualSite site, Doc origin, String rel, int line, final String message) {
        final int ln = Math.max(1, line);
        final String text = getString(R.string.err_raw, message, ln);
        if (rel == null || rel.equals(site.selfRel)) {
            int i = sDocs.indexOf(origin);
            if (i >= 0) switchTo(i);
            showIssueText(text, ln);
            return;
        }
        // Tệp khác trong thư mục (script.js, style.css...): đang mở thì chuyển tới, chưa mở thì mở rồi mới nhảy.
        File f = site.resolve(rel);
        if (f == null || !f.isFile()) {
            Toast.makeText(this, R.string.web_jump_failed, Toast.LENGTH_LONG).show();
            return;
        }
        for (int i = 0; i < sDocs.size(); i++) {
            Backend b = sDocs.get(i).backend;
            if (b instanceof Backends.Local && sameFile(((Backends.Local) b).file, f)) {
                switchTo(i);
                showIssueText(text, ln);
                return;
            }
        }
        openBackend(new Backends.Local(f), new Runnable() {
            @Override
            public void run() {
                showIssueText(text, ln);
            }
        });
    }

    /** Hai đường dẫn cùng trỏ tới một tệp (kể cả qua liên kết như /sdcard -> /storage/emulated/0). */
    private static boolean sameFile(File a, File b) {
        try {
            return a.getCanonicalFile().equals(b.getCanonicalFile());
        } catch (IOException e) {
            return a.equals(b);
        }
    }

    // ---------- Kiểm tra lỗi ----------

    /** Kiểm tra cấu trúc mã Luau ngay trên máy: không cần mạng và không gửi mã đi đâu. */
    private void checkLuau() {
        final String code = editor.getText().toString();
        final int ver = textVersion;
        Net.run(new Net.Task<CodeChecker.Issue>() {
            @Override
            public CodeChecker.Issue call() throws Exception {
                try {
                    return CodeChecker.checkLuau(code);
                } catch (StackOverflowError e) {
                    throw new Exception("The code is nested too deeply to check");
                }
            }
        }, new Net.Done<CodeChecker.Issue>() {
            @Override
            public void done(CodeChecker.Issue issue, Exception err) {
                if (isDestroyed() || ver != textVersion) return; // văn bản đã đổi trong lúc kiểm tra: kết quả cũ không còn đúng
                if (err != null) {
                    Toast.makeText(MainActivity.this, String.valueOf(err.getMessage()), Toast.LENGTH_LONG).show();
                } else if (issue == null) {
                    clearIssue();
                    Toast.makeText(MainActivity.this, R.string.check_ok, Toast.LENGTH_LONG).show();
                } else {
                    showIssue(issue);
                }
            }
        });
    }

    /** Hiện lỗi: đánh dấu đỏ dòng lỗi trong ô soạn thảo, mở thanh lỗi nổi và đưa con trỏ cùng màn hình tới dòng đó. */
    private void showIssue(CodeChecker.Issue is) {
        showIssueText(issueText(is), is.line);
    }

    /** Như trên nhưng cho một lỗi bất kỳ (chữ + số dòng), dùng cho cả lỗi từ Console của trang web ảo. */
    private void showIssueText(String text, int rawLine) {
        final int line = Math.max(1, Math.min(rawLine, editor.totalLines()));
        errorText.setText(text);
        errorGo.setText(getString(R.string.err_go_line, line));
        errorGo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                gotoLine(line, 1);
            }
        });
        errorBar.setVisibility(View.VISIBLE);
        syncErrorInset();
        editor.setErrorLine(line - 1);
        gotoLine(line, 1);
    }

    private void clearIssue() {
        if (errorBar != null) errorBar.setVisibility(View.GONE);
        if (editor != null) editor.setErrorLine(-1);
        syncErrorInset();
    }

    /** Thanh lỗi nổi đè lên đáy ô soạn thảo: khi nó hiện thì chừa chỗ để dòng cuối cuộn lên trên được; ẩn thì trả về 0. */
    private int errorInset;

    private void syncErrorInset() {
        int inset = errorBar != null && errorBar.getVisibility() == View.VISIBLE ? errorBar.getHeight() + dp(16) : 0;
        errorInset = inset;
        for (LineNumberEditText e : editors) e.setBottomInset(inset);
    }

    private String issueText(CodeChecker.Issue is) {
        switch (is.kind) {
            case CodeChecker.MISSING_END:
                return getString(R.string.err_missing_end, is.a, is.line);
            case CodeChecker.MISSING_KW:
                return getString(R.string.err_missing_kw, is.a, is.b, is.line);
            case CodeChecker.UNEXPECTED:
                return "end".equals(is.a) ? getString(R.string.err_extra_end, is.line)
                        : getString(R.string.err_unexpected, is.a, is.line);
            case CodeChecker.UNCLOSED_BRACKET:
                return getString(R.string.err_bracket_open, is.a, is.line);
            case CodeChecker.BRACKET_MISMATCH:
                return getString(R.string.err_bracket_mismatch, is.a, is.line, is.b, is.n);
            case CodeChecker.UNCLOSED_STRING:
                return getString(R.string.err_unclosed_string, is.line);
            case CodeChecker.UNCLOSED_COMMENT:
                return getString(R.string.err_unclosed_comment, is.line);
            case CodeChecker.RETURN_LAST:
                return getString(R.string.err_return_last, is.line, is.n);
            default:
                return getString(R.string.err_raw, is.a, is.line);
        }
    }

    private void confirmCompiler(final String langName) {
        final SharedPreferences p = Prefs.get(this);
        final String base = p.getString(Prefs.COMPILER_URL, Prefs.DEFAULT_COMPILER);
        if (base.equals(p.getString(Prefs.COMPILER_OK, ""))) {
            askStdin(langName, base);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.action_run_online)
                .setMessage(getString(R.string.compiler_consent, base))
                .setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int w) {
                        p.edit().putString(Prefs.COMPILER_OK, base).apply();
                        askStdin(langName, base);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void askStdin(final String langName, final String base) {
        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setMinLines(3);
        in.setGravity(Gravity.TOP | Gravity.START);
        in.setText(lastStdin);
        in.setHint(R.string.run_stdin);
        new AlertDialog.Builder(this)
                .setTitle(langName)
                .setView(in)
                .setPositiveButton(R.string.tb_run, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int w) {
                        lastStdin = in.getText().toString();
                        runOnServer(langName, base, lastStdin);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void runOnServer(final String langName, final String base, final String stdin) {
        final String code = editor.getText().toString();
        final int ver = textVersion;
        final String token = Prefs.get(this).getString(Prefs.COMPILER_TOKEN, "");
        Toast.makeText(this, R.string.running, Toast.LENGTH_SHORT).show();
        Net.run(new Net.Task<String>() {
            @Override
            public String call() throws Exception {
                return OnlineCompiler.execute(base, token, langName, code, stdin);
            }
        }, new Net.Done<String>() {
            @Override
            public void done(String report, Exception err) {
                String body = err != null ? String.valueOf(err.getMessage()) : report;
                TextView tv = new TextView(MainActivity.this);
                tv.setText(body);
                tv.setTypeface(Typeface.MONOSPACE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                tv.setTextIsSelectable(true);
                tv.setPadding(dp(16), dp(12), dp(16), dp(12));
                ScrollView sv = new ScrollView(MainActivity.this);
                sv.addView(tv);
                AlertDialog.Builder box = new AlertDialog.Builder(MainActivity.this)
                        .setTitle(err != null ? getString(R.string.error) : getString(R.string.run_output))
                        .setView(sv)
                        .setPositiveButton(R.string.close, null);
                // Lỗi biên dịch / chạy có số dòng: đánh dấu đỏ dòng đó ngay (chỉ khi văn bản chưa bị sửa kể từ lúc gửi đi).
                final CodeChecker.Issue issue = err == null && ver == textVersion && !isDestroyed()
                        ? CodeChecker.fromReport(report, editor.totalLines()) : null;
                if (issue != null) {
                    showIssue(issue);
                    box.setNeutralButton(getString(R.string.err_go_line, issue.line),
                            new android.content.DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(android.content.DialogInterface di, int w) {
                                    gotoLine(issue.line, 1);
                                }
                            });
                }
                box.show();
            }
        });
    }

    // =====================================================================
    // Thống kê, thời gian, chỉ đọc
    // =====================================================================

    private void showStats() {
        final Doc d = cur();
        final String all = editor.getText().toString();
        int a = Math.max(0, Math.min(editor.getSelectionStart(), editor.getSelectionEnd()));
        int b = Math.max(0, Math.max(editor.getSelectionStart(), editor.getSelectionEnd()));
        final String sel = b > a ? all.substring(a, b) : null;
        final int caret = Math.max(0, editor.getSelectionStart());
        final int caretLine = editor.lineOfOffset(caret) + 1;
        final int caretCol = caret - editor.offsetOfLine(caretLine - 1) + 1;
        final int totalLines = editor.totalLines();
        Net.run(new Net.Task<Object[]>() {
            @Override
            public Object[] call() {
                TextStats all1 = TextStats.of(all);
                int bytes = Encodings.encode(Eol.apply(all, d.eol), d.charset, d.bom).length;
                return new Object[]{all1, bytes, sel == null ? null : TextStats.of(sel)};
            }
        }, new Net.Done<Object[]>() {
            @Override
            public void done(Object[] r, Exception err) {
                if (err != null || r == null || isDestroyed()) return;
                TextStats st = (TextStats) r[0];
                int bytes = (Integer) r[1];
                TextStats ss = (TextStats) r[2];
                StringBuilder sb = new StringBuilder();
                String path;
                if (d.backend == null) path = getString(R.string.prop_no_path);
                else if (d.backend instanceof Backends.Local) path = ((Backends.Local) d.backend).file.getAbsolutePath();
                else if (d.backend instanceof Backends.Root) path = ((Backends.Root) d.backend).path;
                else path = String.valueOf(d.backend.name());
                sb.append(getString(R.string.props_body, path, d.charset.name() + (d.bom ? " BOM" : ""),
                        Eol.label(d.eol), st.lines, st.words, st.chars,
                        android.text.format.Formatter.formatShortFileSize(MainActivity.this, bytes), bytes));
                sb.append("\n\n").append(getString(R.string.stats_cursor, caretLine, totalLines, caretCol));
                if (ss != null) {
                    sb.append("\n\n").append(getString(R.string.stats_selection, ss.chars, ss.words, ss.lines));
                }
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(R.string.action_props)
                        .setMessage(sb.toString())
                        .setPositiveButton(R.string.close, null)
                        .show();
            }
        });
    }

    /** Hộp thoại chọn kiểu ngày giờ (hiện sẵn giá trị tại thời điểm bấm), chọn dòng nào chèn dòng đó. */
    private void insertTimestamp() {
        final Date now = new Date();
        final String[] pats = {"yyyy-MM-dd", "HH:mm:ss", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ssZ", "dd/MM/yyyy",
                "MM/dd/yyyy", "dd/MM/yyyy HH:mm", "EEEE, d MMMM yyyy", "yyyyMMdd_HHmmss", "@epoch"};
        final String[] vals = new String[pats.length];
        for (int i = 0; i < pats.length; i++) {
            vals[i] = pats[i].equals("@epoch") ? String.valueOf(now.getTime() / 1000)
                    : new SimpleDateFormat(pats[i], Locale.getDefault()).format(now);
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.dt_title)
                .setItems(vals, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int which) {
                        if (blockedByReadOnly()) return;
                        int a = Math.max(0, Math.min(editor.getSelectionStart(), editor.getSelectionEnd()));
                        int b = Math.max(0, Math.max(editor.getSelectionStart(), editor.getSelectionEnd()));
                        edit(a, b, vals[which]);
                        editor.setSelection(a + vals[which].length());
                    }
                })
                .show();
    }

    private void toggleReadOnly() {
        Doc d = cur();
        d.readOnly = !d.readOnly;
        editor.setShowSoftInputOnFocus(!d.readOnly);
        if (d.readOnly) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(editor.getWindowToken(), 0);
        }
        updateTitle();
        renderTabs();
        invalidateOptionsMenu();
        scheduleSession();
        Toast.makeText(this, d.readOnly ? R.string.readonly_on : R.string.readonly_off, Toast.LENGTH_SHORT).show();
    }

    // =====================================================================
    // Lưu / khôi phục phiên làm việc và tự lưu
    // =====================================================================

    /** Lưu phiên sau khi ngừng gõ vài giây (để mất điện hay bị tắt đột ngột vẫn còn bản sửa dở). */
    private void scheduleSession() {
        if (!restoreEnabled) return;
        uiHandler.removeCallbacks(sessionTask);
        uiHandler.postDelayed(sessionTask, 1500); // ngừng gõ 1,5 giây là lưu nháp
    }

    private void saveSession() {
        if (sDocs.isEmpty() || editor == null) return;
        Context app = getApplicationContext();
        if (!restoreEnabled) {
            Session.clearAsync(app);
            return;
        }
        stashCurrent();
        Session.saveAsync(app, Session.capture(sDocs, sCur));
    }

    /** Tự lưu các file đã mở từ thiết bị/đám mây/root khi rời app (máy chủ và Git cần xác nhận nên bỏ qua). */
    private void autoSaveFiles() {
        for (Doc d : new ArrayList<>(sDocs)) {
            if (!d.dirty() || d.backend == null || d.readOnly) continue;
            if (d.backend instanceof Backends.Saf || d.backend instanceof Backends.Root) {
                doSave(d, d.backend, null, true);
            }
        }
    }

    // =====================================================================
    // Ngăn kéo bên trái
    // =====================================================================

    private void buildDrawer() {
        refreshDrawer();
    }

    private void refreshDrawer() {
        if (drawerList == null) return;
        int fg = dark ? 0xFFE0E0E0 : 0xFF212121;
        int bg = black ? 0xFF000000 : dark ? 0xFF2B2B2B : 0xFFFFFFFF;
        findViewById(R.id.drawer_panel).setBackgroundColor(bg);
        drawerList.removeAllViews();

        // Đầu ngăn kéo: nền #2B3A42, cây bút chì trắng và tên app.
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setBackgroundColor(black ? 0xFF000000 : 0xFF2B3A42);
        head.setPadding(dp(20), dp(40), dp(20), dp(18));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_pencil);
        head.addView(logo, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, dp(10), 0, 0);
        head.addView(title);
        drawerList.addView(head);

        // Nhóm 1
        drawerItem(R.drawable.ic_dr_recent, getString(R.string.drawer_recent), fg, new Runnable() {
            @Override
            public void run() {
                showRecentDialog();
            }
        });
        drawerDivider();

        // Nhóm 2: chỉ giữ Workspace và Thẻ nhớ (Delta / Fluxus / Download / Bộ nhớ trong / root đã bỏ: đã có tab "Bộ nhớ
        // máy" và các lối tắt thư mục ngay trong hộp thoại Mở).
        drawerItem(R.drawable.ic_dr_workspace, getString(R.string.drawer_workspace), fg, new Runnable() {
            @Override
            public void run() {
                // Đang sửa một tệp trên máy thì "Workspace" mở thẳng thư mục của tệp đó; chưa có thì mới tới TextEditWorkspace.
                File here = LocalFiles.dirOf(activeFile());
                File w = LocalFiles.hasAccess(MainActivity.this) ? LocalFiles.workspace() : null;
                browseLocal(here != null ? here : w != null ? w : LocalFiles.primary());
            }
        });
        drawerItem(R.drawable.ic_dr_sd, getString(R.string.drawer_sd), fg, new Runnable() {
            @Override
            public void run() {
                openSdCard();
            }
        });
        drawerDivider();

        // Nhóm 3: mạng và đám mây
        drawerItem(R.drawable.ic_dr_ftp, getString(R.string.drawer_ftp), fg, server(0));
        drawerItem(R.drawable.ic_dr_sftp, getString(R.string.drawer_sftp), fg, server(2));
        drawerItem(R.drawable.ic_dr_github, getString(R.string.drawer_github), fg, server(3));
        drawerItem(R.drawable.ic_dr_gitlab, getString(R.string.drawer_gitlab), fg, server(4));
        drawerItem(R.drawable.ic_dr_bot, getString(R.string.drawer_bot), fg, new Runnable() {
            @Override
            public void run() {
                openBot();
            }
        });
        drawerItem(R.drawable.ic_dr_drive, getString(R.string.drawer_drive), fg, cloud("com.google.android.apps.docs", R.string.drawer_drive));
        drawerItem(R.drawable.ic_dr_dropbox, getString(R.string.drawer_dropbox), fg, cloud("com.dropbox.android", R.string.drawer_dropbox));
        drawerItem(R.drawable.ic_dr_onedrive, getString(R.string.drawer_onedrive), fg, cloud("com.microsoft.skydrive", R.string.drawer_onedrive));
        drawerItem(R.drawable.ic_dr_picker, getString(R.string.drawer_system_picker), fg, new Runnable() {
            @Override
            public void run() {
                pickFileAt(null);
            }
        });
        drawerDivider();

        // Nhóm 4
        drawerItem(R.drawable.ic_dr_guide, getString(R.string.drawer_guide), fg, new Runnable() {
            @Override
            public void run() {
                GuideDialog.showList(MainActivity.this);
            }
        });
        drawerItem(R.drawable.ic_dr_settings, getString(R.string.action_settings), fg, new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        drawerItem(R.drawable.ic_dr_about, getString(R.string.drawer_about), fg, new Runnable() {
            @Override
            public void run() {
                showAbout();
            }
        });
    }

    /** Trang Giới thiệu toàn màn hình có hoạt ảnh và nút mở thẳng GitHub (xem AboutDialog). */
    private void showAbout() {
        AboutDialog.show(this);
    }

    /** Danh sách file gần đây: tên file chữ to, đường dẫn chữ nhỏ màu xám, biểu tượng thùng rác để xóa sạch. */
    private void showRecentDialog() {
        final List<Recent.Entry> recents = Recent.list(this);
        final int fg = dark ? 0xFFE0E0E0 : 0xFF212121;
        final int sub = dark ? 0xFF9E9E9E : 0xFF757575;
        final AlertDialog[] dlg = new AlertDialog[1];

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(dp(24), dp(12), dp(8), dp(8));
        TextView tt = new TextView(this);
        tt.setText(R.string.recent_title);
        tt.setTextColor(fg);
        tt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        titleRow.addView(tt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView trash = new TextView(this);
        trash.setText("\uD83D\uDDD1");
        trash.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        trash.setGravity(Gravity.CENTER);
        trash.setPadding(dp(12), dp(8), dp(12), dp(8));
        trash.setContentDescription(getString(R.string.drawer_clear));
        trash.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Recent.clear(MainActivity.this);
                if (dlg[0] != null) dlg[0].dismiss();
            }
        });
        titleRow.addView(trash);

        View body;
        if (recents.isEmpty()) {
            TextView none = new TextView(this);
            none.setText(R.string.drawer_recent_empty);
            none.setTextColor(sub);
            none.setPadding(dp(24), dp(16), dp(24), dp(16));
            body = none;
        } else {
            ListView lv = new ListView(this);
            lv.setAdapter(new BaseAdapter() {
                @Override
                public int getCount() {
                    return recents.size();
                }

                @Override
                public Object getItem(int position) {
                    return recents.get(position);
                }

                @Override
                public long getItemId(int position) {
                    return position;
                }

                @Override
                public View getView(int position, View convert, android.view.ViewGroup parent) {
                    Recent.Entry e = recents.get(position);
                    LinearLayout row = new LinearLayout(MainActivity.this);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setPadding(dp(24), dp(10), dp(24), dp(10));
                    TextView n = new TextView(MainActivity.this);
                    n.setText(e.name);
                    n.setTextColor(fg);
                    n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                    n.setSingleLine(true);
                    n.setEllipsize(TextUtils.TruncateAt.END);
                    TextView p = new TextView(MainActivity.this);
                    p.setText(recentPath(e));
                    p.setTextColor(sub);
                    p.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    p.setSingleLine(true);
                    p.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                    row.addView(n);
                    row.addView(p);
                    return row;
                }
            });
            lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
                @Override
                public void onItemClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                    if (dlg[0] != null) dlg[0].dismiss();
                    openRecent(recents.get(position));
                }
            });
            body = lv;
        }
        dlg[0] = new AlertDialog.Builder(this)
                .setCustomTitle(titleRow)
                .setView(body)
                .setNegativeButton(R.string.close, null)
                .create();
        dlg[0].show();
    }

    private static String recentPath(Recent.Entry e) {
        try {
            if ("saf".equals(e.type)) return Uri.decode(e.ref);
            File parent = new File(e.ref).getParentFile();
            return parent == null ? e.ref : parent.getPath();
        } catch (RuntimeException ex) {
            return e.ref;
        }
    }

    private Runnable server(final int type) {
        return new Runnable() {
            @Override
            public void run() {
                openRemoteType(type);
            }
        };
    }

    private Runnable cloud(final String pkg, final int nameRes) {
        return new Runnable() {
            @Override
            public void run() {
                String name = getString(nameRes);
                try {
                    getPackageManager().getPackageInfo(pkg, 0);
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, getString(R.string.cloud_not_installed, name),
                            Toast.LENGTH_LONG).show();
                    return;
                }
                Toast.makeText(MainActivity.this, getString(R.string.cloud_hint, name), Toast.LENGTH_LONG).show();
                pickFile();
            }
        };
    }

    private void drawerDivider() {
        View v = new View(this);
        v.setBackgroundColor(dark ? 0x33FFFFFF : 0x1F000000);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.topMargin = dp(6);
        lp.bottomMargin = dp(6);
        drawerList.addView(v, lp);
    }

    private void drawerItem(int iconRes, String text, int color, final Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(10), dp(20), dp(10));
        row.setBackgroundResource(android.R.drawable.list_selector_background);
        ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes); // icon vector gốc (res/drawable/ic_dr_*), không dùng emoji
        ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        row.addView(ic, new LinearLayout.LayoutParams(dp(32), dp(32)));
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        t.setPadding(dp(16), 0, 0, 0);
        row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                drawer.close();
                action.run();
            }
        });
        drawerList.addView(row);
    }

    private void openRecent(Recent.Entry e) {
        if (e.type.equals("root") && !Prefs.get(this).getBoolean(Prefs.ROOT, false)) {
            Toast.makeText(this, R.string.root_disabled, Toast.LENGTH_LONG).show();
            return;
        }
        Backend b = Recent.make(this, e.type, e.ref);
        if (b != null) openBackend(b);
    }

    private void openSdCard() {
        List<File> cards = LocalFiles.sdCards(this);
        if (cards.isEmpty()) {
            Toast.makeText(this, R.string.no_sd, Toast.LENGTH_LONG).show();
            return;
        }
        browseLocal(cards.get(0));
    }

    // =====================================================================
    // Mini Bar tuỳ chỉnh: cụm icon nhanh + 32 ký hiệu + nút ⊕. Nhấn giữ một nút để đổi chữ, gắn ảnh PNG,
    // viết đoạn code mẫu hoặc xóa nút; cấu hình lưu trong Cài đặt (MiniBar.encode).
    // =====================================================================

    private static final String MB_SEP = "mb-sep";
    private static final String MB_TINT = "mb-tint";   // icon có sẵn: tô màu xanh ngọc để tách khỏi cụm ký hiệu
    private static final String MB_RAW = "mb-raw";     // ảnh người dùng chọn: giữ nguyên màu gốc
    private static final String MB_PLUS = "mb-plus";
    private static final int REQ_MINI_ICON = 5;
    private static final int MINI_ICON_PX = 128;

    private List<MiniBar.Item> miniItems = new ArrayList<>();
    private int miniBarColor = 0xFFE0E0E0;
    private int miniEditIndex = -1;       // vị trí nút đang sửa (-1: nút mới, sẽ thêm vào cuối thanh)
    private MiniBar.Item miniDraft;       // bản nháp đang sửa, giữ lại trong lúc mở trình chọn ảnh

    private void buildMiniBar() {
        miniBuiltSig = Prefs.get(this).getString(Prefs.MINIBAR, null);
        miniItems = MiniBar.load(Prefs.get(this));
        miniBarContainer.removeAllViews();
        TypedValue ripple = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        for (int i = 0; i < miniItems.size(); i++) {
            final int idx = i;
            final MiniBar.Item it = miniItems.get(i);
            if (it.kind == MiniBar.SEP) {
                // Vạch ngăn cụm mảnh 1dp nhưng vùng chạm rộng 9dp để nhấn giữ xóa được.
                View div = new View(this);
                div.setTag(MB_SEP);
                div.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                        showMiniBarEditor(idx, it.copy());
                        return true;
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(9), dp(20));
                lp.gravity = Gravity.CENTER_VERTICAL;
                miniBarContainer.addView(div, lp);
                continue;
            }
            miniBarContainer.addView(miniButton(idx, it, ripple),
                    new LinearLayout.LayoutParams(dp(44), LinearLayout.LayoutParams.MATCH_PARENT));
        }

        ImageView plus = new ImageView(this);
        plus.setTag(MB_PLUS);
        plus.setImageResource(R.drawable.ic_add_circle);
        plus.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (ripple.resourceId != 0) plus.setBackgroundResource(ripple.resourceId);
        plus.setPadding(dp(11), dp(9), dp(11), dp(9));
        plus.setContentDescription(getString(R.string.mb_add_title));
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showMiniBarAddMenu();
            }
        });
        miniBarContainer.addView(plus, new LinearLayout.LayoutParams(dp(44), LinearLayout.LayoutParams.MATCH_PARENT));
    }

    private View miniButton(final int idx, final MiniBar.Item it, TypedValue ripple) {
        String spec = MiniBar.effectiveIcon(it);
        if (runIsCheck && it.kind == MiniBar.ACTION && MiniBar.RUN.equals(it.value) && it.icon.isEmpty()) {
            spec = MiniBar.ICON_RES + "ic_shield"; // mã Luau: nút Chạy trong Mini Bar cũng thành nút Kiểm tra
        }
        Drawable icon = spec.isEmpty() ? null : miniIcon(spec);
        View v;
        if (icon != null) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(icon);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setTag(spec.startsWith(MiniBar.ICON_FILE) ? MB_RAW : MB_TINT);
            v = iv;
        } else {
            TextView t = new TextView(this);
            String label = MiniBar.displayLabel(it);
            t.setText(label);
            t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, label.codePointCount(0, label.length()) > 2 ? 12 : 15);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            v = t;
        }
        if (ripple.resourceId != 0) v.setBackgroundResource(ripple.resourceId);
        if (icon != null) v.setPadding(dp(11), dp(9), dp(11), dp(9)); // đặt sau nền để nền không ghi đè khoảng đệm
        boolean runCheck = runIsCheck && it.kind == MiniBar.ACTION && MiniBar.RUN.equals(it.value);
        v.setContentDescription(runCheck ? getString(R.string.tbs_check)
                : it.kind == MiniBar.ACTION ? miniActionName(it.value) : MiniBar.displayLabel(it));
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View c) {
                c.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                runMiniItem(it);
            }
        });
        v.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View c) {
                c.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                showMiniBarEditor(idx, it.copy());
                return true;
            }
        });
        return v;
    }

    private Drawable miniIcon(String spec) {
        try {
            if (spec.startsWith(MiniBar.ICON_RES)) {
                int id = getResources().getIdentifier(spec.substring(MiniBar.ICON_RES.length()), "drawable",
                        getPackageName());
                return id == 0 ? null : getResources().getDrawable(id, getTheme());
            }
            if (spec.startsWith(MiniBar.ICON_FILE)) {
                File f = new File(spec.substring(MiniBar.ICON_FILE.length()));
                if (!f.isFile()) return null;
                Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath());
                return bm == null ? null : new BitmapDrawable(getResources(), bm);
            }
        } catch (Exception | OutOfMemoryError ignored) {
            // ảnh hỏng: rơi về nút chữ
        }
        return null;
    }

    private Drawable miniSepDrawable(int color) {
        return new InsetDrawable(new ColorDrawable(color), dp(4), 0, dp(4), 0);
    }

    private void tintMiniBar(int color) {
        miniBarColor = color;
        int accent = dark ? 0xFF26A69A : 0xFF00796B;
        for (int i = 0; i < miniBarContainer.getChildCount(); i++) {
            View v = miniBarContainer.getChildAt(i);
            Object tag = v.getTag();
            if (v instanceof TextView) {
                ((TextView) v).setTextColor(color);
            } else if (MB_SEP.equals(tag)) {
                v.setBackground(miniSepDrawable((color & 0x00FFFFFF) | 0x55000000));
            } else if (v instanceof ImageView) {
                ImageView iv = (ImageView) v;
                if (MB_TINT.equals(tag)) iv.setColorFilter(accent);
                else if (MB_PLUS.equals(tag)) iv.setColorFilter((color & 0x00FFFFFF) | 0xAA000000);
                else iv.clearColorFilter();
            }
        }
    }

    private void saveMiniBar() {
        MiniBar.save(Prefs.get(this), miniItems);
        buildMiniBar();
        tintMiniBar(miniBarColor);
    }

    private String miniActionName(String code) {
        switch (code) {
            case MiniBar.TAB:
                return getString(R.string.mb_act_tab);
            case MiniBar.UNTAB:
                return getString(R.string.mb_act_untab);
            case MiniBar.INDENT:
                return getString(R.string.pp_indent);
            case MiniBar.OUTDENT:
                return getString(R.string.pp_outdent);
            case MiniBar.PASTE:
                return getString(R.string.mb_act_paste);
            case MiniBar.COPY:
                return getString(R.string.mb_act_copy);
            case MiniBar.UNDO:
                return getString(R.string.mb_act_undo);
            case MiniBar.REDO:
                return getString(R.string.mb_act_redo);
            case MiniBar.FIND:
                return getString(R.string.mb_act_find);
            case MiniBar.RUN:
                return getString(R.string.mb_act_run);
            case MiniBar.SAVE:
                return getString(R.string.mb_act_save);
            case MiniBar.OPEN:
                return getString(R.string.tbs_open);
            case MiniBar.LEFT:
                return getString(R.string.tbs_left);
            case MiniBar.RIGHT:
                return getString(R.string.tbs_right);
            case MiniBar.CLOSE:
                return getString(R.string.close);
            default:
                return code;
        }
    }

    // ---------- Chạy một nút ----------

    private void runMiniItem(MiniBar.Item it) {
        if (it.kind == MiniBar.ACTION) {
            String a = it.value;
            if (MiniBar.TAB.equals(a) || MiniBar.UNTAB.equals(a)) {
                if (blockedByReadOnly()) return;
                if (!editor.hasFocus()) editor.requestFocus();
                tabKey(MiniBar.UNTAB.equals(a));
            } else if (MiniBar.INDENT.equals(a) || MiniBar.OUTDENT.equals(a)) {
                if (blockedByReadOnly()) return;
                if (!editor.hasFocus()) editor.requestFocus();
                shiftIndent(MiniBar.INDENT.equals(a));
            } else if (MiniBar.PASTE.equals(a)) {
                if (!blockedByReadOnly()) pasteText();
            } else if (MiniBar.COPY.equals(a)) {
                copyText();
            } else if (MiniBar.UNDO.equals(a)) {
                undo();
            } else if (MiniBar.REDO.equals(a)) {
                redo();
            } else if (MiniBar.FIND.equals(a)) {
                showSearch(false);
            } else if (MiniBar.RUN.equals(a)) {
                runFile();
            } else if (MiniBar.SAVE.equals(a)) {
                save();
            } else if (MiniBar.OPEN.equals(a)) {
                pickFile();
            } else if (MiniBar.LEFT.equals(a)) {
                moveCursor(-1);
            } else if (MiniBar.RIGHT.equals(a)) {
                moveCursor(1);
            } else if (MiniBar.CLOSE.equals(a)) {
                closeCurrentTab();
            }
        } else if (it.isSingleSymbol()) {
            insertSymbolSmart(it.value);
        } else if (it.kind == MiniBar.TEXT) {
            insertSnippet(it.value);
        }
    }

    /** Chèn đoạn code mẫu: $0 là nơi đặt con trỏ, các dòng sau được thụt bằng đúng dòng đang gõ. */
    private void insertSnippet(String value) {
        if (blockedByReadOnly()) return;
        if (!editor.hasFocus()) editor.requestFocus();
        int a = Math.max(0, Math.min(editor.getSelectionStart(), editor.getSelectionEnd()));
        int b = Math.max(0, Math.max(editor.getSelectionStart(), editor.getSelectionEnd()));
        Editable text = editor.getText();
        int ls = a;
        while (ls > 0 && text.charAt(ls - 1) != '\n') ls--;
        int e = ls;
        while (e < a && (text.charAt(e) == ' ' || text.charAt(e) == '\t')) e++;
        MiniBar.Expansion x = MiniBar.expand(value, text.subSequence(ls, e).toString());
        edit(a, b, x.text);
        editor.setSelection(Math.min(editor.length(), a + x.caret));
    }

    // ---------- Thêm nút / khôi phục ----------

    private void showMiniBarAddMenu() {
        String[] items = {getString(R.string.mb_add_text), getString(R.string.mb_add_action),
                getString(R.string.mb_add_sep), getString(R.string.mb_reset)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.mb_add_title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            showMiniBarEditor(-1, MiniBar.text(""));
                        } else if (which == 1) {
                            chooseMiniAction();
                        } else if (which == 2) {
                            miniItems.add(MiniBar.sep());
                            saveMiniBar();
                            scrollMiniBarToEnd();
                        } else {
                            confirmResetMiniBar();
                        }
                    }
                })
                .show();
    }

    private void chooseMiniAction() {
        final String[] codes = MiniBar.ACTIONS;
        String[] names = new String[codes.length];
        for (int i = 0; i < codes.length; i++) names[i] = miniActionName(codes[i]);
        new AlertDialog.Builder(this)
                .setTitle(R.string.mb_add_action)
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        miniItems.add(MiniBar.action(codes[which]));
                        saveMiniBar();
                        scrollMiniBarToEnd();
                    }
                })
                .show();
    }

    private void scrollMiniBarToEnd() {
        miniBarScroll.post(new Runnable() {
            @Override
            public void run() {
                miniBarScroll.fullScroll(View.FOCUS_RIGHT);
            }
        });
    }

    private void confirmResetMiniBar() {
        new AlertDialog.Builder(this)
                .setMessage(R.string.mb_reset_confirm)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        File dir = new File(getFilesDir(), "minibar");
                        File[] files = dir.listFiles();
                        if (files != null) for (File f : files) f.delete();
                        MiniBar.reset(Prefs.get(MainActivity.this));
                        buildMiniBar();
                        tintMiniBar(miniBarColor);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ---------- Hộp thoại sửa nút ----------

    private static String miniIconFile(MiniBar.Item it) {
        return it != null && it.icon.startsWith(MiniBar.ICON_FILE) ? it.icon.substring(MiniBar.ICON_FILE.length()) : null;
    }

    /** Xóa tệp ảnh của bản nháp nếu nó là ảnh mới chọn mà chưa được lưu (khác với ảnh đang dùng của nút). */
    private void discardDraftIcon(int index, MiniBar.Item draft) {
        String mine = miniIconFile(draft);
        if (mine == null) return;
        String saved = index >= 0 && index < miniItems.size() ? miniIconFile(miniItems.get(index)) : null;
        if (!mine.equals(saved)) new File(mine).delete();
    }

    private void showMiniBarEditor(final int index, final MiniBar.Item draft) {
        miniEditIndex = index;
        miniDraft = draft;
        if (draft.kind == MiniBar.SEP) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.mb_edit_title)
                    .setMessage(R.string.mb_sep_message)
                    .setPositiveButton(R.string.mb_delete, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            deleteMiniItem(index);
                        }
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return;
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        EditText valueField = null;
        EditText labelField = null;
        if (draft.kind == MiniBar.TEXT) {
            valueField = new EditText(this);
            valueField.setHint(R.string.mb_value_hint);
            valueField.setText(draft.value);
            valueField.setTypeface(Typeface.MONOSPACE);
            valueField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            valueField.setGravity(Gravity.TOP | Gravity.START);
            valueField.setMinLines(2);
            valueField.setMaxLines(6);
            box.addView(valueField);
            labelField = new EditText(this);
            labelField.setHint(R.string.mb_label_hint);
            labelField.setText(draft.label);
            labelField.setSingleLine(true);
            box.addView(labelField);
        } else {
            TextView info = new TextView(this);
            info.setText(getString(R.string.mb_action_label, miniActionName(draft.value)));
            info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            info.setPadding(0, dp(8), 0, dp(8));
            box.addView(info);
        }

        final EditText fValue = valueField;
        final EditText fLabel = labelField;
        TextView iconInfo = new TextView(this);
        iconInfo.setText(draft.icon.startsWith(MiniBar.ICON_FILE) ? R.string.mb_icon_custom : R.string.mb_icon_default);
        iconInfo.setPadding(0, dp(14), 0, dp(4));
        box.addView(iconInfo);
        LinearLayout iconRow = new LinearLayout(this);
        iconRow.setOrientation(LinearLayout.HORIZONTAL);
        Button pick = new Button(this);
        pick.setText(R.string.mb_pick_icon);
        Button clear = new Button(this);
        clear.setText(R.string.mb_clear_icon);
        clear.setEnabled(draft.icon.startsWith(MiniBar.ICON_FILE));
        iconRow.addView(pick, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        iconRow.addView(clear, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(iconRow);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(index < 0 ? R.string.mb_add_title : R.string.mb_edit_title)
                .setView(sv)
                .setPositiveButton(R.string.action_save, null)
                .setNegativeButton(R.string.cancel, null);
        if (index >= 0) {
            b.setNeutralButton(R.string.mb_delete, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int w) {
                    discardDraftIcon(index, draft);
                    deleteMiniItem(index);
                }
            });
        }
        final AlertDialog dlg = b.create();
        final boolean[] keep = {false}; // true: đã lưu hoặc đang mở trình chọn ảnh, đừng xóa ảnh nháp khi đóng
        dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                if (!keep[0]) discardDraftIcon(index, draft);
            }
        });
        dlg.show();

        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                captureMiniFields(draft, fValue, fLabel);
                keep[0] = true;
                dlg.dismiss();
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                try {
                    startActivityForResult(i, REQ_MINI_ICON);
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, R.string.mb_icon_failed, Toast.LENGTH_SHORT).show();
                    showMiniBarEditor(index, draft);
                }
            }
        });
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                captureMiniFields(draft, fValue, fLabel);
                discardDraftIcon(index, draft);
                draft.icon = "";
                keep[0] = true;
                dlg.dismiss();
                showMiniBarEditor(index, draft);
            }
        });
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                captureMiniFields(draft, fValue, fLabel);
                if (draft.kind == MiniBar.TEXT) {
                    if (draft.value.isEmpty()) {
                        Toast.makeText(MainActivity.this, R.string.mb_empty_value, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (draft.value.length() > MiniBar.MAX_VALUE) draft.value = draft.value.substring(0, MiniBar.MAX_VALUE);
                }
                String oldFile = index >= 0 && index < miniItems.size() ? miniIconFile(miniItems.get(index)) : null;
                if (oldFile != null && !oldFile.equals(miniIconFile(draft))) new File(oldFile).delete();
                if (index >= 0 && index < miniItems.size()) miniItems.set(index, draft);
                else miniItems.add(draft);
                keep[0] = true;
                dlg.dismiss();
                saveMiniBar();
                if (index < 0) scrollMiniBarToEnd();
            }
        });
    }

    private static void captureMiniFields(MiniBar.Item draft, EditText value, EditText label) {
        if (value != null) draft.value = value.getText().toString();
        if (label != null) draft.label = label.getText().toString().trim();
    }

    private void deleteMiniItem(int index) {
        if (index < 0 || index >= miniItems.size()) return;
        String f = miniIconFile(miniItems.get(index));
        if (f != null) new File(f).delete();
        miniItems.remove(index);
        saveMiniBar();
    }

    /** Chép ảnh người dùng chọn vào bộ nhớ riêng của app (thu nhỏ còn tối đa 128px, PNG); trả về đường dẫn hoặc null. */
    private String saveMiniIcon(Uri uri) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) return null;
            try {
                BitmapFactory.decodeStream(in, null, o);
            } finally {
                in.close();
            }
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= MINI_ICON_PX) sample *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            Bitmap bm;
            in = getContentResolver().openInputStream(uri);
            if (in == null) return null;
            try {
                bm = BitmapFactory.decodeStream(in, null, o);
            } finally {
                in.close();
            }
            if (bm == null) return null;
            int max = Math.max(bm.getWidth(), bm.getHeight());
            if (max > MINI_ICON_PX) {
                float f = MINI_ICON_PX / (float) max;
                bm = Bitmap.createScaledBitmap(bm, Math.max(1, Math.round(bm.getWidth() * f)),
                        Math.max(1, Math.round(bm.getHeight() * f)), true);
            }
            File dir = new File(getFilesDir(), "minibar");
            if (!dir.isDirectory() && !dir.mkdirs()) return null;
            File out = new File(dir, "ic_" + System.currentTimeMillis() + ".png");
            FileOutputStream fo = new FileOutputStream(out);
            try {
                bm.compress(Bitmap.CompressFormat.PNG, 100, fo);
            } finally {
                fo.close();
            }
            return out.getAbsolutePath();
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    /** Kết quả chọn ảnh icon: gắn vào bản nháp rồi mở lại hộp thoại sửa nút. */
    private void miniIconPicked(int resultCode, Intent data) {
        MiniBar.Item d = miniDraft;
        if (d == null) return;
        if (resultCode == RESULT_OK && data != null && data.getData() != null) {
            String path = saveMiniIcon(data.getData());
            if (path != null) {
                discardDraftIcon(miniEditIndex, d);
                d.icon = MiniBar.ICON_FILE + path;
            } else {
                Toast.makeText(this, R.string.mb_icon_failed, Toast.LENGTH_SHORT).show();
            }
        }
        showMiniBarEditor(miniEditIndex, d);
    }

    /**
     * Chèn một ký hiệu từ Mini Bar. Ngoặc/nháy: đang bôi đen thì bọc đoạn đó thay vì xóa; không bôi đen thì tự đóng cặp, ký tự đóng thì nhảy qua.
     */
    private void insertSymbolSmart(String sym) {
        if (blockedByReadOnly()) return;
        if (!editor.hasFocus()) editor.requestFocus();
        char c = sym.charAt(0);
        int a = Math.max(0, Math.min(editor.getSelectionStart(), editor.getSelectionEnd()));
        int b = Math.max(0, Math.max(editor.getSelectionStart(), editor.getSelectionEnd()));
        Editable text = editor.getText();
        boolean opener = AutoPair.isBracketOpen(c) || c == '"' || c == '\'';
        if (opener && b > a) {
            String inner = text.subSequence(a, b).toString();
            edit(a, b, c + inner + AutoPair.closer(c));
            editor.setSelection(a + 1, a + 1 + inner.length());
            return;
        }
        int act = autoPair ? AutoPair.onType(text, a, b, c, cur().lang() != null) : AutoPair.NONE;
        if (act == AutoPair.PAIR) {
            edit(a, b, "" + c + AutoPair.closer(c));
            editor.setSelection(a + 1);
        } else if (act == AutoPair.SKIP) {
            editor.setSelection(b + 1);
        } else {
            edit(a, b, sym);
            editor.setSelection(a + sym.length());
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
