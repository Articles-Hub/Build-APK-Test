package com.example.textedit;

import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Layout;
import android.text.Spannable;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.View;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tô màu cú pháp mà không làm chậm file lớn: phân tích token ở luồng nền (có debounce), nhưng chỉ gắn span cho vùng đang
 * hiển thị (một màn hình phía trên, hai màn hình phía dưới) và tối đa WINDOW_CAP span.
 *
 * Việc gắn/gỡ span được chia nhỏ theo khung hình (xem SlicePlanner): mỗi lượt chỉ làm trong khoảng 3,5–5 ms rồi hẹn lượt
 * kế tiếp ở khung sau, nhóm token đang nhìn thấy làm trước. Bản cũ gắn/gỡ cả nghìn span trong MỘT lần gọi, chặn luồng giao
 * diện hàng chục ms mỗi khi cuộn chạm mép vùng đã có màu: chữ khựng lại, ngón tay đã đi tiếp mà chữ chưa kịp chạy theo.
 */
final class HighlightController {

    /** Một luồng nền dùng chung cho mọi ô soạn thảo (mỗi thẻ có ô riêng nên không tạo luồng riêng cho từng ô). */
    private static final ExecutorService EX = Executors.newSingleThreadExecutor();

    /** Số span mong muốn giữ quanh vùng nhìn thấy; token đang nhìn thấy luôn được giữ đủ dù vượt mức này. */
    static final int WINDOW_CAP = 700;
    /** Trần tổng số span trong lúc một kế hoạch đang chạy dở (các span cũ ở xa được dọn sớm nếu sắp vượt). */
    static final int HARD_CAP = 1100;
    private static final long FIRST_SLICE_NANOS = 3_500_000L;
    private static final long SLICE_NANOS = 5_000_000L;

    private final LineNumberEditText ed;
    private final Handler h = new Handler(Looper.getMainLooper());
    /** Các span màu đang gắn; có thể có null tạm thời trong lúc một kế hoạch đang chạy dở. */
    private final ArrayList<ForegroundColorSpan> applied = new ArrayList<>();
    private boolean released;
    private int retries;
    // Vùng dọc (px trong ô soạn thảo) đã được (hoặc sắp được) gắn màu ở lần lập kế hoạch gần nhất.
    private int coveredTop = Integer.MAX_VALUE;
    private int coveredBottom = Integer.MIN_VALUE;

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
    private boolean sliceQueued;
    private final Runnable sliceTask = new Runnable() {
        @Override
        public void run() {
            sliceQueued = false;
            runSlice(SLICE_NANOS);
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
                // Vị trí của mọi token (kể cả trong kế hoạch đang chạy dở) đã cũ so với văn bản mới: bỏ, chờ phân tích lại.
                // Các span đang gắn tự xê dịch theo văn bản nên chữ đã có màu vẫn đúng chỗ trong lúc chờ.
                if (opPos < opN) cancelPlan();
                toks = null;
                coveredTop = Integer.MAX_VALUE;
                coveredBottom = Integer.MIN_VALUE;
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

    /**
     * Gọi khi đổi ngôn ngữ / bảng màu / bật-tắt tô màu. Màu của lần trước được gỡ khỏi CHÍNH văn bản này trước
     * (trước đây danh sách span bị xóa mà span vẫn nằm trong văn bản nên màu của ngôn ngữ cũ cứ ở lại).
     */
    void configure(Lang l, boolean on, boolean dark) {
        h.removeCallbacks(computeTask);
        h.removeCallbacks(applyTask);
        removeApplied();
        toks = null;
        lang = l;
        enabled = on;
        palette = palette(dark);
        version++;
        retries = 0;
        if (enabled && lang != null) {
            h.post(computeTask); // bắt đầu phân tích ngay, không chờ
        }
    }

    /** Ô soạn thảo bị bỏ (thẻ đóng / nhường chỗ): dừng mọi việc đang chờ. */
    void release() {
        released = true;
        h.removeCallbacks(computeTask);
        h.removeCallbacks(applyTask);
        ed.removeCallbacks(sliceTask);
        sliceQueued = false;
        opN = 0;
        opPos = 0;
        toks = null;
        applied.clear();
    }

    /** Ô vừa được hiện lại (đổi thẻ): gắn lại màu cho vùng đang nhìn thấy nếu cần, không phân tích lại. */
    void refresh() {
        if (toks != null) applyWindow();
    }

    /**
     * Cuộn: nếu vùng đang nhìn thấy sắp chạm mép vùng đã có màu thì lập kế hoạch và chạy lượt đầu NGAY (không chữ trắng lộ ra
     * khi vuốt nhanh), còn không thì chờ một chút cho khỏi làm việc thừa.
     */
    void onScroll() {
        if (toks == null) return;
        int sy = ed.getScrollY();
        int hgt = Math.max(ed.getHeight(), 1);
        if (sy - hgt / 2 < coveredTop || sy + hgt + hgt / 2 > coveredBottom) {
            h.removeCallbacks(applyTask);
            applyWindow();
            return;
        }
        h.removeCallbacks(applyTask);
        h.postDelayed(applyTask, 80);
    }

    private void startCompute() {
        if (released || !enabled || lang == null) return;
        final int v = version;
        final Lang l = lang;
        final String snapshot = ed.getText().toString();
        EX.execute(new Runnable() {
            @Override
            public void run() {
                if (released) return;
                final Lexer.Tokens t;
                try {
                    t = Lexer.lex(snapshot, l);
                } catch (Throwable e) {
                    return;
                }
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        if (released || v != version || l != lang || !enabled) return;
                        toks = t;
                        applyWindow();
                    }
                });
            }
        });
    }

    /** Gỡ mọi span màu đang gắn, từ cuối mảng của Editable về đầu (gỡ ở cuối rẻ hơn nhiều so với gỡ ở đầu). */
    private void removeApplied() {
        cancelPlan();
        Editable e = ed.getText();
        int n = applied.size();
        if (n > 0) {
            long[] keys = new long[n];
            for (int i = 0; i < n; i++) {
                ForegroundColorSpan sp = applied.get(i);
                keys[i] = ((long) Math.max(0, e.getSpanStart(sp)) << 32) | (i & 0xFFFFFFFFL);
            }
            Arrays.sort(keys);
            for (int q = n - 1; q >= 0; q--) e.removeSpan(applied.get((int) (keys[q] & 0xFFFFFFFFL)));
        }
        applied.clear();
        coveredTop = Integer.MAX_VALUE;
        coveredBottom = Integer.MIN_VALUE;
    }

    // Mảng dùng lại giữa các lần lập kế hoạch để không cấp phát liên tục khi cuộn.
    private int[] exS = new int[256];
    private int[] exE = new int[256];
    private int[] exC = new int[256];
    private int[] wnS = new int[256];
    private int[] wnE = new int[256];
    private int[] wnC = new int[256];
    private boolean[] keepFlags = new boolean[256];
    private boolean[] addFlags = new boolean[256];
    private int[] ops = new int[512];
    private long[] tmp = new long[256];
    private final int[] range = new int[2];
    // Kế hoạch đang chạy dở: ops[opPos..opN) còn phải làm; chỉ số +j là token wn*[j], -i là applied[i].
    private int opN;
    private int opPos;

    private void applyWindow() {
        Layout lay = ed.getLayout();
        Lexer.Tokens t = toks;
        if (released || t == null || !enabled) return;
        if (lay == null || ed.getHeight() <= 0) {
            // Ô soạn thảo chưa dàn xong (vừa nạp file lớn hoặc đang ẩn): thử lại sau, không bỏ qua im lặng.
            if (retries++ < 60) {
                h.removeCallbacks(applyTask);
                h.postDelayed(applyTask, 50);
            }
            return;
        }
        retries = 0;
        cancelPlan();
        Editable e = ed.getText();
        int len = e.length();
        if (len == 0) return;

        int height = Math.max(ed.getHeight(), 1);
        int sy = ed.getScrollY();
        int visFrom = lay.getLineStart(lay.getLineForVertical(sy));
        int visTo = Math.min(len, lay.getLineEnd(lay.getLineForVertical(sy + height)));
        int firstLine = lay.getLineForVertical(Math.max(0, sy - height));
        int lastLine = lay.getLineForVertical(sy + 3 * height);
        int from = lay.getLineStart(firstLine);
        int to = Math.min(len, lay.getLineEnd(lastLine));
        int covTop = lay.getLineTop(firstLine);
        int covBottom = lay.getLineBottom(lastLine);

        int n = t.count();
        int lo = 0;
        int hi = n;
        while (lo < hi) { // token đầu tiên có điểm kết thúc > from
            int mid = (lo + hi) >>> 1;
            if (t.a[mid * 3 + 1] > from) hi = mid;
            else lo = mid + 1;
        }

        // Các token cần có trong cửa sổ.
        int wn = 0;
        for (int k = lo; k < n; k++) {
            int s = t.a[k * 3];
            int en = t.a[k * 3 + 1];
            if (s >= to || en > len) break;
            int color = palette[t.a[k * 3 + 2]];
            if (color == 0) continue;
            if (wn == wnS.length) {
                wnS = Arrays.copyOf(wnS, wn * 2);
                wnE = Arrays.copyOf(wnE, wn * 2);
                wnC = Arrays.copyOf(wnC, wn * 2);
            }
            wnS[wn] = s;
            wnE[wn] = en;
            wnC[wn] = color;
            wn++;
        }

        // Quá nhiều token (mã dày đặc): chỉ giữ quanh vùng nhìn thấy để mỗi lần gắn/gỡ vẫn rẻ.
        if (wn > WINDOW_CAP) {
            SlicePlanner.trim(wnS, wnE, wn, visFrom, visTo, WINDOW_CAP, range);
            int a = range[0];
            int b = range[1];
            int wn0 = wn;
            if (a > 0) {
                System.arraycopy(wnS, a, wnS, 0, b - a);
                System.arraycopy(wnE, a, wnE, 0, b - a);
                System.arraycopy(wnC, a, wnC, 0, b - a);
            }
            wn = b - a;
            if (wn > 0) {
                if (a > 0) covTop = Math.max(covTop, lay.getLineTop(lay.getLineForOffset(wnS[0])));
                if (b < wn0) {
                    covBottom = Math.min(covBottom, lay.getLineBottom(lay.getLineForOffset(Math.max(0, wnE[wn - 1] - 1))));
                }
            }
        }
        coveredTop = covTop;
        coveredBottom = covBottom;

        int exN = applied.size();
        if (exN > exS.length) {
            int cap = Math.max(exN, exS.length * 2);
            exS = new int[cap];
            exE = new int[cap];
            exC = new int[cap];
            keepFlags = new boolean[cap];
            tmp = new long[cap];
        }
        if (wn > addFlags.length) addFlags = new boolean[Math.max(wn, addFlags.length * 2)];
        if (exN + wn > ops.length) ops = new int[Math.max(exN + wn, ops.length * 2)];
        for (int i = 0; i < exN; i++) {
            ForegroundColorSpan sp = applied.get(i);
            exS[i] = e.getSpanStart(sp);
            exE[i] = e.getSpanEnd(sp);
            exC[i] = sp.getForegroundColor();
        }

        opN = SlicePlanner.plan(exS, exE, exC, exN, wnS, wnE, wnC, wn, visFrom, visTo, HARD_CAP,
                keepFlags, addFlags, ops, tmp);
        opPos = 0;
        if (opN > 0) runSlice(FIRST_SLICE_NANOS);
    }

    /** Làm các thao tác của kế hoạch cho tới khi hết hạn mức thời gian; còn dở thì hẹn tiếp ở khung hình sau. */
    private void runSlice(long budgetNanos) {
        if (released || !enabled || opPos >= opN) {
            finishPlan();
            return;
        }
        if (ed.getVisibility() != View.VISIBLE) { // ô đang ẩn: bỏ kế hoạch, refresh() sẽ lập lại khi ô hiện ra
            cancelPlan();
            coveredTop = Integer.MAX_VALUE;
            coveredBottom = Integer.MIN_VALUE;
            return;
        }
        Editable e = ed.getText();
        int len = e.length();
        long t0 = System.nanoTime();
        while (opPos < opN) {
            int op = ops[opPos++];
            int idx = SlicePlanner.indexOf(op);
            if (SlicePlanner.isAdd(op)) {
                int s = wnS[idx];
                int en = wnE[idx];
                if (s < en && en <= len) {
                    ForegroundColorSpan span = new ForegroundColorSpan(wnC[idx]);
                    e.setSpan(span, s, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    applied.add(span);
                }
            } else {
                ForegroundColorSpan sp = applied.get(idx);
                if (sp != null) {
                    e.removeSpan(sp);
                    applied.set(idx, null);
                }
            }
            if (System.nanoTime() - t0 > budgetNanos) break;
        }
        if (opPos < opN) {
            if (!sliceQueued) {
                sliceQueued = true;
                ed.postOnAnimation(sliceTask);
            }
        } else {
            finishPlan();
        }
    }

    private void finishPlan() {
        opN = 0;
        opPos = 0;
        compactApplied();
    }

    /** Bỏ phần còn lại của kế hoạch đang chạy dở; các span đã gắn/gỡ được giữ nguyên và danh sách vẫn khớp với văn bản. */
    private void cancelPlan() {
        if (sliceQueued) {
            ed.removeCallbacks(sliceTask);
            sliceQueued = false;
        }
        opN = 0;
        opPos = 0;
        compactApplied();
    }

    /** Gom danh sách lại: bỏ chỗ trống do kế hoạch để lại và các span đã tự rời văn bản (xóa chữ làm span rỗng thì Editable gỡ nó). */
    private void compactApplied() {
        Editable e = ed.getText();
        int w = 0;
        int n = applied.size();
        for (int i = 0; i < n; i++) {
            ForegroundColorSpan sp = applied.get(i);
            if (sp != null && e.getSpanStart(sp) >= 0) applied.set(w++, sp);
        }
        while (applied.size() > w) applied.remove(applied.size() - 1);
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
