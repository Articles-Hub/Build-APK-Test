package com.example.textedit;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Trang web ảo (Virtual Web Sandbox): chạy HTML/CSS ngay trong ứng dụng, toàn màn hình. Có thanh địa chỉ ảo
 * http://localhost:8080/... với nút tải lại, ba khung nhìn một chạm (điện thoại 390 / máy tính bảng 768 / máy tính 1280
 * điểm ảnh CSS) và bảng Console ở đáy bắt lỗi JS, CSS kèm nút "Đến dòng N" nhảy thẳng về dòng đó trong trình soạn thảo.
 *
 * Trang được phục vụ bởi {@link VirtualSite} (trong bộ nhớ, không mở cổng mạng); mọi địa chỉ khác (CDN, ảnh trên mạng...)
 * WebView tự tải như bình thường.
 */
final class WebSandboxDialog {

    interface Listener {
        /** Người dùng bấm "Đến dòng N": hộp thoại đã đóng. file là đường dẫn tương đối trong máy chủ ảo. */
        void onJump(String file, int line, String message);
    }

    static void show(Activity act, VirtualSite site, Listener l) {
        try {
            new WebSandboxDialog(act, site, l).open();
        } catch (RuntimeException e) {
            // Máy không có WebView (đang cập nhật / bị tắt): báo lỗi chứ không để cả ứng dụng văng.
            Toast.makeText(act, String.valueOf(e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    // Màu theo đặc tả (khung gốc #181A1F, thanh trình duyệt #21252B, địa chỉ #00E676, thanh lỗi #2C1518, nút nhảy #FF1744).
    private static final int C_ROOT = 0xFF181A1F;
    private static final int C_BAR = 0xFF21252B;
    private static final int C_STAGE = 0xFF0F1115;
    private static final int C_URL = 0xFF00E676;
    private static final int C_ERR_BG = 0xFF2C1518;
    private static final int C_ERR_TXT = 0xFFFF8A80;
    private static final int C_ERR_DOT = 0xFFFF5252;
    private static final int C_WARN_BG = 0xFF2A2414;
    private static final int C_WARN_TXT = 0xFFFFD180;
    private static final int C_WARN_DOT = 0xFFFFB300;
    private static final int C_JUMP = 0xFFFF1744;
    private static final int C_ICON = 0xFFC9D1D9;
    private static final int C_DIM = 0xFF9AA4B2;
    private static final int C_LOG = 0xFFC9D1D9;
    private static final int C_SEL = 0xFF2D333B;

    private static final int MAX_PIXELS = 8000;     // khung ảo cao nhất (px) để WebView không phải dựng bề mặt quá lớn

    private final Activity act;
    private final VirtualSite site;
    private final Listener listener;
    private final float d;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final WebConsole console = new WebConsole();
    private final AtomicInteger own404 = new AtomicInteger();   // số 404 do máy chủ ảo trả mà trình duyệt chưa kịp báo ra Console

    private Dialog dialog;
    private WebView web;
    private FrameLayout stage;
    private TextView urlText;
    private TextView scaleText;
    private Bar progress;
    private final LinearLayout[] vpButtons = new LinearLayout[3];
    private int viewport;

    private LinearLayout consoleBox;
    private LinearLayout chips;
    private ImageView chevron;
    private TextView focusText;
    private TextView jumpBtn;
    private TextView clearBtn;
    private MaxScroll listScroll;
    private LinearLayout list;
    private boolean expanded;
    private boolean refreshPending;
    private boolean dismissed;

    private WebSandboxDialog(Activity act, VirtualSite site, Listener l) {
        this.act = act;
        this.site = site;
        this.listener = l;
        this.d = act.getResources().getDisplayMetrics().density;
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Dựng giao diện
    // ---------------------------------------------------------------------------------------------------------------

    private void open() {
        viewport = Math.max(0, Math.min(2, Prefs.get(act).getInt(Prefs.WEB_VIEWPORT, 0)));

        dialog = new Dialog(act, android.R.style.Theme_Material_NoActionBar_Fullscreen) {
            @Override
            public void onBackPressed() {
                if (web != null && web.canGoBack()) web.goBack();
                else dismiss();
            }
        };
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_ROOT);
        root.addView(browserBar());
        root.addView(deviceBar());
        progress = new Bar(act, C_URL);
        root.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        stage = new FrameLayout(act);
        stage.setBackgroundColor(C_STAGE);
        web = makeWebView();
        stage.addView(web, new FrameLayout.LayoutParams(dp(VirtualSite.WIDTHS[viewport]), ViewGroup.LayoutParams.MATCH_PARENT));
        stage.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol || b - t != ob - ot) applyViewport();
            }
        });
        root.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(consolePanel());

        seedStaticFindings();
        refreshViewportButtons();
        refreshUi();

        dialog.setContentView(root);
        dialog.setOnDismissListener(di -> cleanup());
        dialog.show();
        applyViewport();
        showUrl(site.entryUrl());
        web.loadUrl(site.entryUrl());
    }

    private View browserBar() {
        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(C_BAR);
        bar.setPadding(dp(10), dp(8), dp(4), dp(4));

        // Thanh địa chỉ ảo
        LinearLayout pill = new LinearLayout(act);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(10), dp(7), dp(10), dp(7));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(C_ROOT);
        pillBg.setCornerRadius(dp(6));
        pill.setBackground(pillBg);
        ImageView globe = new ImageView(act);
        globe.setImageResource(R.drawable.ic_wb_globe);
        globe.setColorFilter(C_URL);
        pill.addView(globe, new LinearLayout.LayoutParams(dp(16), dp(16)));
        urlText = new TextView(act);
        urlText.setTextColor(C_URL);
        urlText.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        urlText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        urlText.setSingleLine(true);
        urlText.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        up.leftMargin = dp(8);
        pill.addView(urlText, up);
        bar.addView(pill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        bar.addView(iconButton(R.drawable.ic_wb_reload, C_ICON, act.getString(R.string.web_reload), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                console.clearRuntime();
                own404.set(0);
                refreshUi();
                web.reload();
            }
        }));
        bar.addView(iconButton(R.drawable.ic_wb_close, C_ERR_DOT, act.getString(R.string.close), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        }));
        return bar;
    }

    private View deviceBar() {
        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(C_BAR);
        bar.setPadding(dp(8), 0, dp(12), dp(6));
        int[] icons = {R.drawable.ic_wb_phone, R.drawable.ic_wb_tablet, R.drawable.ic_wb_desktop};
        int[] names = {R.string.web_vp_phone, R.string.web_vp_tablet, R.string.web_vp_desktop};
        for (int i = 0; i < 3; i++) {
            final int index = i;
            LinearLayout b = new LinearLayout(act);
            b.setOrientation(LinearLayout.HORIZONTAL);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(10), dp(6), dp(12), dp(6));
            ImageView ic = new ImageView(act);
            ic.setImageResource(icons[i]);
            b.addView(ic, new LinearLayout.LayoutParams(dp(18), dp(18)));
            TextView t = new TextView(act);
            t.setText(String.valueOf(VirtualSite.WIDTHS[i]));
            t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.leftMargin = dp(5);
            b.addView(t, tp);
            b.setContentDescription(act.getString(names[i]) + " " + VirtualSite.WIDTHS[i]);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectViewport(index);
                }
            });
            vpButtons[i] = b;
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.rightMargin = dp(4);
            bar.addView(b, bp);
        }
        View spacer = new View(act);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        scaleText = new TextView(act);
        scaleText.setTextColor(C_DIM);
        scaleText.setTypeface(Typeface.MONOSPACE);
        scaleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        bar.addView(scaleText);
        return bar;
    }

    private ImageView iconButton(int res, int tint, String desc, View.OnClickListener click) {
        ImageView v = new ImageView(act);
        v.setImageResource(res);
        v.setColorFilter(tint);
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        v.setPadding(dp(10), dp(10), dp(10), dp(10));
        v.setContentDescription(desc);
        TypedValue ripple = new TypedValue();
        act.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);
        if (ripple.resourceId != 0) v.setBackgroundResource(ripple.resourceId);
        v.setOnClickListener(click);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        return v;
    }

    private WebView makeWebView() {
        WebView w = new WebView(act);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(false);       // bề rộng bố cục = bề rộng khung (390 / 768 / 1280), đúng như đặc tả
        s.setLoadWithOverviewMode(false);
        s.setTextZoom(100);
        w.setBackgroundColor(Color.WHITE);
        w.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                return serve(req);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                String sch = req.getUrl().getScheme();
                // mailto:, tel:, intent:... không có ứng dụng nào mở trong khung này: bỏ qua thay vì hiện trang lỗi.
                return sch != null && !(sch.equals("http") || sch.equals("https") || sch.equals("about")
                        || sch.equals("data") || sch.equals("blob") || sch.equals("javascript"));
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                showUrl(url);
                progress.set(5);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                showUrl(url);
                progress.set(100);
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                showUrl(url);
            }

            /** Tiến trình dựng trang bị hệ thống dừng (thường do hết bộ nhớ): đóng trang ảo, không để cả ứng dụng văng. */
            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dismissed) return;
                        Toast.makeText(act, R.string.web_crashed, Toast.LENGTH_LONG).show();
                        dialog.dismiss();
                    }
                });
                return true;
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage cm) {
                onConsole(cm);
                return true;
            }

            @Override
            public void onProgressChanged(WebView view, int p) {
                progress.set(p);
            }
        });
        return w;
    }

    private View consolePanel() {
        consoleBox = new LinearLayout(act);
        consoleBox.setOrientation(LinearLayout.VERTICAL);

        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(10), dp(4), dp(10), dp(4));
        TypedValue ripple = new TypedValue();
        act.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        if (ripple.resourceId != 0) head.setBackgroundResource(ripple.resourceId);
        head.setMinimumHeight(dp(40));
        head.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                expanded = !expanded;
                refreshUi();
            }
        });

        chevron = new ImageView(act);
        chevron.setColorFilter(C_DIM);
        head.addView(chevron, new LinearLayout.LayoutParams(dp(18), dp(18)));
        ImageView ic = new ImageView(act);
        ic.setImageResource(R.drawable.ic_wb_console);
        ic.setColorFilter(C_DIM);
        LinearLayout.LayoutParams icp = new LinearLayout.LayoutParams(dp(16), dp(16));
        icp.leftMargin = dp(6);
        head.addView(ic, icp);
        TextView title = new TextView(act);
        title.setText(R.string.web_console);
        title.setTextColor(C_DIM);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.leftMargin = dp(6);
        head.addView(title, tp);

        chips = new LinearLayout(act);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cp.leftMargin = dp(10);
        head.addView(chips, cp);

        clearBtn = new TextView(act);
        clearBtn.setText(R.string.web_clear);
        clearBtn.setTextColor(C_DIM);
        clearBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        clearBtn.setPadding(dp(10), dp(6), dp(10), dp(6));
        clearBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                console.clearRuntime();
                own404.set(0);
                refreshUi();
            }
        });
        head.addView(clearBtn);

        jumpBtn = new TextView(act);
        jumpBtn.setTextColor(Color.WHITE);
        jumpBtn.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        jumpBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        jumpBtn.setSingleLine(true);
        jumpBtn.setPadding(dp(10), dp(5), dp(10), dp(5));
        GradientDrawable jb = new GradientDrawable();
        jb.setColor(C_JUMP);
        jb.setCornerRadius(dp(5));
        jumpBtn.setBackground(jb);
        head.addView(jumpBtn);
        consoleBox.addView(head);

        focusText = new TextView(act);
        focusText.setTypeface(Typeface.MONOSPACE);
        focusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        focusText.setMaxLines(3);
        focusText.setEllipsize(TextUtils.TruncateAt.END);
        focusText.setPadding(dp(12), 0, dp(12), dp(8));
        consoleBox.addView(focusText);

        int maxH = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.38f);
        listScroll = new MaxScroll(act, maxH);
        list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        consoleBox.addView(listScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return consoleBox;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Khung nhìn
    // ---------------------------------------------------------------------------------------------------------------

    private void selectViewport(int index) {
        if (index == viewport) return;
        viewport = index;
        Prefs.get(act).edit().putInt(Prefs.WEB_VIEWPORT, index).apply();
        refreshViewportButtons();
        applyViewport();
    }

    private void refreshViewportButtons() {
        for (int i = 0; i < 3; i++) {
            LinearLayout b = vpButtons[i];
            boolean on = i == viewport;
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(8));
            g.setColor(on ? C_SEL : Color.TRANSPARENT);
            b.setBackground(g);
            int color = on ? C_URL : C_DIM;
            ((ImageView) b.getChildAt(0)).setColorFilter(color);
            ((TextView) b.getChildAt(1)).setTextColor(color);
        }
    }

    /**
     * Đặt WebView rộng đúng 390 / 768 / 1280 điểm ảnh CSS rồi thu nhỏ cho vừa chiều ngang màn hình (không phóng to quá 1),
     * cao thêm tương ứng để vẫn phủ kín chiều cao. Nhờ vậy @media, vw, 100vh trong trang chạy như trên thiết bị thật.
     */
    private void applyViewport() {
        if (stage == null || web == null) return;
        int w = stage.getWidth();
        int h = stage.getHeight();
        if (w <= 0 || h <= 0) return;
        int css = VirtualSite.WIDTHS[viewport];
        float scale = VirtualSite.scale(w / d, css);
        int vh = VirtualSite.virtualHeight(h / d, scale);
        int pxW = dp(css);
        int pxH = Math.min(dp(vh), MAX_PIXELS);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) web.getLayoutParams();
        if (lp.width != pxW || lp.height != pxH) {
            lp.width = pxW;
            lp.height = pxH;
            web.setLayoutParams(lp);
        }
        web.setPivotX(0);
        web.setPivotY(0);
        web.setScaleX(scale);
        web.setScaleY(scale);
        web.setTranslationX(Math.max(0f, (w - pxW * scale) / 2f));
        scaleText.setText(Math.round(scale * 100) + "%");
    }

    private void showUrl(String url) {
        if (urlText != null && url != null) urlText.setText(VirtualSite.displayUrl(url));
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Máy chủ ảo
    // ---------------------------------------------------------------------------------------------------------------

    /** Chạy ở luồng nền của WebView. Trả null cho địa chỉ ngoài để WebView tự tải. */
    private WebResourceResponse serve(WebResourceRequest req) {
        VirtualSite.Reply r = site.serve(req.getMethod(), req.getUrl().toString());
        if (r == null) return null;
        InputStream in;
        int status = r.status;
        String reason = r.reason;
        try {
            in = r.body != null ? new ByteArrayInputStream(r.body) : new FileInputStream(r.file);
        } catch (IOException e) {
            in = new ByteArrayInputStream(new byte[0]);
            status = 404;
            reason = "Not Found";
        }
        if (status == 404) noteMissing(req.getUrl().toString(), req.getRequestHeaders());
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Access-Control-Allow-Origin", "*");
        headers.put("Cache-Control", "no-store");
        return new WebResourceResponse(r.mime, r.text() ? "UTF-8" : null, status, reason, headers, in);
    }

    /** Tệp đi kèm bị thiếu: ghi vào Console, chỉ đúng dòng đã nhắc tới nó (nếu tìm được) trong trang/tệp đã yêu cầu nó. */
    private void noteMissing(String url, Map<String, String> headers) {
        String missing = VirtualSite.relOf(url);
        if (missing == null || missing == VirtualSite.BAD || missing.isEmpty()) return;
        String referer = null;
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if ("referer".equalsIgnoreCase(e.getKey())) referer = e.getValue();
            }
        }
        String from = VirtualSite.relOf(referer);
        if (from == null || from == VirtualSite.BAD || from.isEmpty()) from = site.entryRel;
        String text = site.textOf(from);
        final int line = text == null ? 0 : VirtualSite.referenceLine(text, missing);
        final String file = line > 0 ? from : null;
        final String msg = act.getString(R.string.web_missing, missing);
        own404.incrementAndGet();
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (dismissed) return;
                console.add(WebConsole.ERROR, msg, file, line, false);
                scheduleRefresh();
            }
        });
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Console
    // ---------------------------------------------------------------------------------------------------------------

    private void onConsole(ConsoleMessage cm) {
        int level = cm.messageLevel() == ConsoleMessage.MessageLevel.ERROR ? WebConsole.ERROR
                : cm.messageLevel() == ConsoleMessage.MessageLevel.WARNING ? WebConsole.WARN : WebConsole.LOG;
        String msg = cm.message() == null ? "" : cm.message();
        // Trình duyệt tự báo "Failed to load resource ... 404" cho tệp thiếu; máy chủ ảo đã ghi một dòng chi tiết hơn.
        if (level == WebConsole.ERROR && msg.startsWith("Failed to load resource") && msg.contains("404")
                && own404.get() > 0) {
            own404.decrementAndGet();
            return;
        }
        String src = cm.sourceId();
        String rel = VirtualSite.relOf(src);
        String file = (rel == null || rel == VirtualSite.BAD || rel.isEmpty()) ? null : rel;
        int line = Math.max(0, cm.lineNumber());
        if (file == null && src != null && !src.isEmpty() && line > 0) {
            msg = msg + "  (" + shortSource(src) + ":" + line + ")";   // nguồn ngoài (CDN...): chỉ để tham khảo, không nhảy tới được
        }
        console.add(level, msg, file, line, false);
        scheduleRefresh();
    }

    private static String shortSource(String src) {
        Uri u = Uri.parse(src);
        String host = u.getHost() == null ? "" : u.getHost();
        String path = u.getPath() == null ? "" : u.getPath();
        String s = host + path;
        return s.isEmpty() ? src : s;
    }

    /** Kết quả kiểm tĩnh (CSS sai cú pháp, thiếu meta viewport) đưa vào Console ngay khi mở. */
    private void seedStaticFindings() {
        for (VirtualSite.Found f : site.cssFound) {
            console.add(f.issue.warning() ? WebConsole.WARN : WebConsole.ERROR, cssText(f.issue), f.file, f.issue.line, true);
        }
        if (!site.cssMode && site.noViewport) {
            console.add(WebConsole.WARN, act.getString(R.string.web_no_viewport), site.selfRel, site.viewportLine, true);
        }
    }

    private String cssText(CssChecker.Issue is) {
        switch (is.kind) {
            case CssChecker.UNCLOSED_COMMENT:
                return act.getString(R.string.css_err_comment);
            case CssChecker.UNCLOSED_STRING:
                return act.getString(R.string.css_err_string);
            case CssChecker.EXTRA_CLOSE:
                return act.getString(R.string.css_err_close);
            case CssChecker.UNCLOSED_BLOCK:
                return act.getString(R.string.css_err_block);
            case CssChecker.UNCLOSED_PAREN:
                return act.getString(R.string.css_err_paren, is.b, is.a);
            case CssChecker.MISSING_SEMI:
                return act.getString(R.string.css_err_semi, is.a);
            case CssChecker.MISSING_COLON:
                return act.getString(R.string.css_err_colon, is.a);
            case CssChecker.SLASH_COMMENT:
                return act.getString(R.string.css_err_slash);
            case CssChecker.NESTED_COMMENT:
                return act.getString(R.string.css_err_nested);
            default:
                return act.getString(R.string.css_err_prop, is.a, is.b);
        }
    }

    private void scheduleRefresh() {
        if (refreshPending || dismissed) return;
        refreshPending = true;
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                refreshUi();
            }
        }, 80);
    }

    private static String rowText(WebConsole.Entry e) {
        StringBuilder sb = new StringBuilder();
        if (e.file != null && e.line > 0) sb.append(e.file).append(':').append(e.line).append("  ");
        sb.append(e.text);
        if (e.count > 1) sb.append("  ×").append(e.count);
        return sb.toString();
    }

    private static int textColor(int level) {
        return level == WebConsole.ERROR ? C_ERR_TXT : level == WebConsole.WARN ? C_WARN_TXT : C_LOG;
    }

    private static int dotColor(int level) {
        return level == WebConsole.ERROR ? C_ERR_DOT : level == WebConsole.WARN ? C_WARN_DOT : C_DIM;
    }

    private View dot(int color, int sizeDp) {
        View v = new View(act);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        v.setBackground(g);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return v;
    }

    private void addChip(int color, String text) {
        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.addView(dot(color, 8));
        TextView t = new TextView(act);
        t.setText(text);
        t.setTextColor(color == C_DIM ? C_DIM : textColor(color == C_ERR_DOT ? WebConsole.ERROR : WebConsole.WARN));
        t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.leftMargin = dp(4);
        c.addView(t, tp);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.rightMargin = dp(12);
        chips.addView(c, cp);
    }

    private void refreshUi() {
        refreshPending = false;
        if (dismissed || consoleBox == null) return;
        int worst = console.worst();
        consoleBox.setBackgroundColor(worst == WebConsole.ERROR ? C_ERR_BG : worst == WebConsole.WARN ? C_WARN_BG : C_BAR);

        chips.removeAllViews();
        if (console.errors + console.warnings + console.logs == 0) {
            chips.addView(dot(C_URL, 8));
            TextView ok = new TextView(act);
            ok.setText(R.string.web_console_ok);
            ok.setTextColor(C_DIM);
            ok.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            op.leftMargin = dp(6);
            chips.addView(ok, op);
        } else {
            if (console.errors > 0) addChip(C_ERR_DOT, String.valueOf(console.errors));
            if (console.warnings > 0) addChip(C_WARN_DOT, String.valueOf(console.warnings));
            if (console.logs > 0) addChip(C_DIM, String.valueOf(console.logs));
        }

        final WebConsole.Entry f = console.focus();
        if (f == null) {
            focusText.setVisibility(View.GONE);
        } else {
            focusText.setText(rowText(f));
            focusText.setTextColor(textColor(f.level));
            focusText.setVisibility(View.VISIBLE);
        }
        if (f != null && f.jumpable()) {
            jumpBtn.setText(act.getString(R.string.err_go_line, f.line));
            jumpBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    jump(f);
                }
            });
            jumpBtn.setVisibility(View.VISIBLE);
        } else {
            jumpBtn.setVisibility(View.GONE);
        }

        chevron.setImageResource(expanded ? R.drawable.ic_wb_chevron_down : R.drawable.ic_wb_chevron_up);
        listScroll.setVisibility(expanded ? View.VISIBLE : View.GONE);
        boolean hasRuntime = false;
        for (WebConsole.Entry e : console.entries) {
            if (!e.fixed) {
                hasRuntime = true;
                break;
            }
        }
        clearBtn.setVisibility(expanded && hasRuntime ? View.VISIBLE : View.GONE);
        if (expanded) rebuildList();
    }

    private void rebuildList() {
        list.removeAllViews();
        if (console.isEmpty()) {
            TextView none = new TextView(act);
            none.setText(R.string.web_log_empty);
            none.setTextColor(C_DIM);
            none.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            none.setPadding(dp(14), dp(8), dp(14), dp(12));
            list.addView(none);
            return;
        }
        TypedValue ripple = new TypedValue();
        act.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        for (final WebConsole.Entry e : console.snapshot()) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.TOP);
            row.setPadding(dp(14), dp(6), dp(12), dp(6));
            LinearLayout.LayoutParams dp0 = new LinearLayout.LayoutParams(dp(8), dp(8));
            dp0.topMargin = dp(5);
            View dt = dot(dotColor(e.level), 8);
            dt.setLayoutParams(dp0);
            row.addView(dt);
            TextView t = new TextView(act);
            t.setText(rowText(e));
            t.setTextColor(textColor(e.level));
            t.setTypeface(Typeface.MONOSPACE);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tp.leftMargin = dp(8);
            row.addView(t, tp);
            if (e.jumpable()) {
                if (ripple.resourceId != 0) row.setBackgroundResource(ripple.resourceId);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        jump(e);
                    }
                });
            }
            list.addView(row);
        }
        listScroll.post(new Runnable() {
            @Override
            public void run() {
                listScroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    private void jump(WebConsole.Entry e) {
        final String file = e.file;
        final int line = e.line;
        final String msg = e.text;
        dialog.dismiss();
        if (listener != null) listener.onJump(file, line, msg);
    }

    // ---------------------------------------------------------------------------------------------------------------

    private void cleanup() {
        dismissed = true;
        ui.removeCallbacksAndMessages(null);
        if (web != null) {
            web.stopLoading();
            stage.removeView(web);
            web.destroy();
            web = null;
        }
    }

    /** Thanh tiến trình mảnh dưới thanh địa chỉ. */
    private static final class Bar extends View {
        private final Paint paint = new Paint();
        private float frac;

        Bar(Context c, int color) {
            super(c);
            paint.setColor(color);
            setVisibility(INVISIBLE);
        }

        void set(int percent) {
            frac = Math.max(0, Math.min(100, percent)) / 100f;
            setVisibility(percent >= 100 || percent <= 0 ? INVISIBLE : VISIBLE);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawRect(0, 0, getWidth() * frac, getHeight(), paint);
        }
    }

    /** ScrollView có chiều cao tối đa (danh sách Console không được che hết trang). */
    private static final class MaxScroll extends ScrollView {
        private final int max;

        MaxScroll(Context c, int max) {
            super(c);
            this.max = max;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
        }
    }
}
