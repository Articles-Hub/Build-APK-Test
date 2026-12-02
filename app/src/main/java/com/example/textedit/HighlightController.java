package com.example.textedit;

import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Layout;
import android.text.Spannable;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;

import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tô màu cú pháp mà không làm chậm file lớn: phân tích token ở luồng nền (có debounce),
 * nhưng chỉ gắn span cho vùng đang hiển thị (cộng thêm một màn hình trên và dưới).
 */
final class HighlightController {

    private final LineNumberEditText ed;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService ex = Executors.newSingleThreadExecutor();
    private final ArrayList<ForegroundColorSpan> applied = new ArrayList<>();

    private Lang lang;
    private boolean enabled = true;
    private int[] palette = palette(false);
    private int version;
    private Lexer.Tokens toks;

    private final Runnable computeTask = new Runnable() {
        @Override
        public void run() {
            startCompute();
        }
    };
    private final Runnable applyTask = new Runnable() {
        @Override
        public void run() {
            applyWindow();
        }
    };

    HighlightController(LineNumberEditText editor) {
        this.ed = editor;
        ed.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void afterTextChanged(Editable s) {
                version++;
                if (enabled && lang != null) {
                    h.removeCallbacks(computeTask);
                    h.postDelayed(computeTask, 120); // 120ms sau khi ngừng gõ
                }
            }
        });
    }

    static int[] palette(boolean dark) {
        int[] p = new int[Lexer.CLASS_COUNT];
        if (dark) {
            // Màu dễ đọc trên nền #1E1E1E / đen tuyền (độ tương phản >= 4.5:1).
            // 4 nhóm chuẩn VS Code / QuickEdit Dark để mắt quét code nhanh hơn.
            p[Lexer.KW] = 0xFF569CD6;     // khai báo: local, function, not, and, or
            p[Lexer.CTRL] = 0xFFC586C0;   // điều khiển: if, then, else, end, return
            p[Lexer.FUNC] = 0xFFDCDCAA;   // hàm / phương thức: GetService, WaitForChild, pcall
            p[Lexer.STR] = 0xFFCE9178;    // chuỗi ký tự
            p[Lexer.COM] = 0xFF6A9955;
            p[Lexer.NUM] = 0xFFB5CEA8;
            p[Lexer.TAG] = 0xFF569CD6;
            p[Lexer.ATTR] = 0xFF9CDCFE;
            p[Lexer.META] = 0xFFC586C0;
            p[Lexer.HEAD] = 0xFF4FC1FF;
            p[Lexer.TYPE] = 0xFF4EC9B0;
            p[Lexer.ADD] = 0xFF6FCF6F;
            p[Lexer.DEL] = 0xFFF48771;
        } else {
            p[Lexer.KW] = 0xFF0000FF;
            p[Lexer.CTRL] = 0xFFAF00DB;
            p[Lexer.FUNC] = 0xFF795E26;
            p[Lexer.STR] = 0xFFA31515;
            p[Lexer.COM] = 0xFF007A00;
            p[Lexer.NUM] = 0xFF098658;
            p[Lexer.TAG] = 0xFF800000;
            p[Lexer.ATTR] = 0xFFC50000;
            p[Lexer.META] = 0xFFAF00DB;
            p[Lexer.HEAD] = 0xFF0451A5;
            p[Lexer.TYPE] = 0xFF267F99;
            p[Lexer.ADD] = 0xFF098658;
            p[Lexer.DEL] = 0xFFA31515;
        }
        return p;
    }

    /** Gọi khi đổi tài liệu (Editable mới) hoặc đổi ngôn ngữ/cài đặt. */
    void configure(Lang l, boolean on, boolean dark) {
        h.removeCallbacks(computeTask);
        h.removeCallbacks(applyTask);
        applied.clear(); // Editable cũ đã bị thay nên không cần gỡ span
        toks = null;
        lang = l;
        enabled = on;
        palette = palette(dark);
        version++;
        if (enabled && lang != null) {
            h.postDelayed(computeTask, 60);
        } else {
            removeApplied();
        }
    }

    void onScroll() {
        if (toks == null) return;
        h.removeCallbacks(applyTask);
        h.postDelayed(applyTask, 40); // 40ms khi đang vuốt nhanh
    }

    private void startCompute() {
        if (!enabled || lang == null) return;
        final int v = version;
        final Lang l = lang;
        final String snapshot = ed.getText().toString();
        ex.execute(new Runnable() {
            @Override
            public void run() {
                final Lexer.Tokens t;
                try {
                    t = Lexer.lex(snapshot, l);
                } catch (Throwable e) {
                    return;
                }
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        if (v != version || l != lang || !enabled) return;
                        toks = t;
                        applyWindow();
                    }
                });
            }
        });
    }

    private void removeApplied() {
        Editable e = ed.getText();
        for (ForegroundColorSpan o : applied) e.removeSpan(o);
        applied.clear();
    }

    // Mảng dùng lại giữa các lần áp dụng để không cấp phát liên tục khi cuộn.
    private int[] exS = new int[256];
    private int[] exE = new int[256];
    private int[] exC = new int[256];
    private int[] wnS = new int[256];
    private int[] wnE = new int[256];
    private int[] wnC = new int[256];
    private boolean[] keepFlags = new boolean[256];
    private boolean[] addFlags = new boolean[256];

    private void applyWindow() {
        Layout lay = ed.getLayout();
        Lexer.Tokens t = toks;
        if (lay == null || t == null || !enabled) return;
        Editable e = ed.getText();
        int len = e.length();
        if (len == 0) return;

        int height = Math.max(ed.getHeight(), 1);
        int sy = ed.getScrollY();
        int top = Math.max(0, sy - height);
        int bottom = sy + 2 * height;
        int firstLine = lay.getLineForVertical(top);
        int lastLine = lay.getLineForVertical(bottom);
        int from = lay.getLineStart(firstLine);
        int to = Math.min(len, lay.getLineEnd(lastLine));

        int n = t.count();
        int lo = 0;
        int hi = n;
        while (lo < hi) { // token đầu tiên có điểm kết thúc > from
            int mid = (lo + hi) >>> 1;
            if (t.a[mid * 3 + 1] > from) hi = mid;
            else lo = mid + 1;
        }

        // Các token cần có trong cửa sổ nhìn thấy.
        int wn = 0;
        for (int k = lo; k < n; k++) {
            int s = t.a[k * 3];
            int en = t.a[k * 3 + 1];
            if (s >= to || en > len) break;
            int color = palette[t.a[k * 3 + 2]];
            if (color == 0) continue;
            if (wn == wnS.length) {
                wnS = java.util.Arrays.copyOf(wnS, wn * 2);
                wnE = java.util.Arrays.copyOf(wnE, wn * 2);
                wnC = java.util.Arrays.copyOf(wnC, wn * 2);
            }
            wnS[wn] = s;
            wnE[wn] = en;
            wnC[wn] = color;
            wn++;
        }

        // Các span đang gắn (vị trí hiện tại đã tự xê dịch theo chữ vừa gõ).
        int exN = applied.size();
        if (exN > exS.length) {
            int cap = Math.max(exN, exS.length * 2);
            exS = new int[cap];
            exE = new int[cap];
            exC = new int[cap];
        }
        for (int i = 0; i < exN; i++) {
            ForegroundColorSpan sp = applied.get(i);
            exS[i] = e.getSpanStart(sp);
            exE[i] = e.getSpanEnd(sp);
            exC[i] = sp.getForegroundColor();
        }
        if (exN > keepFlags.length) keepFlags = new boolean[Math.max(exN, keepFlags.length * 2)];
        if (wn > addFlags.length) addFlags = new boolean[Math.max(wn, addFlags.length * 2)];

        SpanDiff.diff(exS, exE, exC, exN, wnS, wnE, wnC, wn, keepFlags, addFlags);

        ArrayList<ForegroundColorSpan> next = new ArrayList<>(wn + 16);
        for (int i = 0; i < exN; i++) {
            ForegroundColorSpan sp = applied.get(i);
            if (keepFlags[i]) next.add(sp);
            else e.removeSpan(sp);
        }
        for (int j = 0; j < wn; j++) {
            if (!addFlags[j]) continue;
            ForegroundColorSpan span = new ForegroundColorSpan(wnC[j]);
            e.setSpan(span, wnS[j], wnE[j], Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            next.add(span);
        }
        applied.clear();
        applied.addAll(next);
    }

    /** Màu cho các thành phần khác (ví dụ cột số dòng) dựa theo giao diện. */
    static int dim(int color) {
        return (color & 0x00FFFFFF) | 0x99000000;
    }

    static boolean isLight(int c) {
        double lum = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0;
        return lum > 0.5;
    }
}
