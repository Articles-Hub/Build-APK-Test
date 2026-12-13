package com.example.textedit;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.os.Parcelable;
import android.os.SystemClock;
import android.text.Layout;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.AbsSavedState;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.EditText;
import android.widget.OverScroller;

/**
 * EditText có cột số dòng (đánh số theo dòng thật, không theo dòng bị cắt) và một chỉ mục dòng
 * dựng lười, dùng chung cho thanh trạng thái, nhảy tới dòng và vẽ số dòng — nên file hàng chục
 * nghìn dòng vẫn vẽ nhanh.
 */
public class LineNumberEditText extends EditText {

    interface Listener {
        void onScroll();

        void onSelection(int selStart, int selEnd);
    }

    private boolean showNumbers;
    private int digits = 2;
    private int gutterColor = 0xFFF2F2F2;
    private int basePadLeft;
    private Paint paint;
    private float density = 1f;
    private Listener listener;

    // Thanh cuộn nhanh (kéo nút bên mép phải để trượt hết file)
    private static final int THUMB_COLOR = 0x009688; // xanh ngọc
    private boolean fastScroll = true;
    private boolean draggingThumb;
    private float dragOffset;
    private long thumbUntil;
    private final RectF thumbRect = new RectF();
    private Paint bubblePaint;

    // Hiện ký tự ẩn (dấu cách, Tab)
    private boolean showWhitespace;
    private Paint wsPaint;
    private Paint wsDotPaint;
    private Paint wsTabPaint;
    private static final int WS_MAX_DOTS = 4000;
    private static final int WS_MAX_TABS = 600;
    private final float[] wsPts = new float[WS_MAX_DOTS * 2];
    private final float[] wsTabPts = new float[WS_MAX_TABS * 12];

    // Dùng cho MainActivity: mỗi tài liệu có MỘT ô soạn thảo riêng nên đổi thẻ chỉ là ẩn/hiện, không nạp lại chữ,
    // giữ nguyên dàn chữ, màu cú pháp, vị trí cuộn và con trỏ.
    Doc doc;
    HighlightController hl;
    SearchHighlighter sh;
    String hlKey = "";
    int kbMode = -1;
    long lastUsed;

    // Cuộn có quán tính: EditText tự cuộn theo ngón tay nhưng thả tay là dừng ngay, nên tự thêm "fling".
    private OverScroller flinger;
    private VelocityTracker velocity;
    private int minFling;
    private int maxFling;
    private float downScrollX;
    private float downScrollY;
    private boolean swallowGesture; // chạm để dừng một cú trượt đang chạy: nuốt cả lượt chạm đó

    // Khoá trục thông minh: vuốt gần thẳng đứng thì chỉ cuộn dọc (không lắc ngang), vuốt gần ngang thì chỉ cuộn
    // ngang, vuốt chéo thì cuộn tự do cả hai chiều. Quyết định một lần khi ngón tay vượt ngưỡng chạm.
    static final int LOCK_NONE = 0, LOCK_VERTICAL = 1, LOCK_HORIZONTAL = 2, LOCK_FREE = 3;
    static final float RELOCK_RATIO = 0.5f; // lệch sang trục kia bằng nửa quãng trục chính (khoảng 27 độ) thì nhả khoá
    static final float AXIS_RATIO = 2.2f; // trục chính phải hơn trục kia 2,2 lần mới khoá (lệch dưới khoảng 24 độ)
    private int axisLock = LOCK_NONE;
    private boolean fingerDown;
    private float lockDownX;
    private float lockDownY;
    private int touchSlop;

    private final LineIndex index = new LineIndex();
    private char[] buf = new char[0];

    // Dòng đang đặt con trỏ: nền bo góc + vành viền sáng + vạch nhấn ở đầu dòng
    private boolean highlightLine = true;
    private int currentLineColor = 0x14FFFFFF;
    private int currentLineBorder = 0x7700E5FF;
    private int currentLineAccent = 0xFF00E5FF;
    private Paint linePaint;
    private Paint lineBorderPaint;
    private final RectF lineBox = new RectF();

    // Dòng lỗi do bộ kiểm tra tìm ra: khung đỏ bo góc quanh cả số dòng lẫn hàng code, số dòng to hơn, đậm, màu đỏ.
    // Mất đi ngay khi người dùng sửa văn bản (số dòng đã đổi thì dấu cũ không còn đáng tin).
    static final int ERROR_COLOR = 0xFFFF1744;
    private int errorLine = -1;            // chỉ số dòng thật (từ 0), -1 = không có
    private Runnable onErrorCleared;
    private Paint errorPaint;
    private final RectF errorBox = new RectF();

    public LineNumberEditText(Context c) {
        super(c);
        init();
    }

    public LineNumberEditText(Context c, AttributeSet a) {
        super(c, a);
        init();
    }

    public LineNumberEditText(Context c, AttributeSet a, int style) {
        super(c, a, style);
        init();
    }

    private void init() {
        paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        density = getResources().getDisplayMetrics().density;
        basePadLeft = getPaddingLeft();
        setSaveEnabled(false); // tránh nhét cả file lớn vào Bundle khi Activity bị dừng
        setVerticalScrollBarEnabled(false); // đã có thanh cuộn nhanh riêng
        bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        wsPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        lineBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        lineBorderPaint.setStyle(Paint.Style.STROKE);
        errorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ViewConfiguration vc = ViewConfiguration.get(getContext());
        minFling = vc.getScaledMinimumFlingVelocity();
        maxFling = vc.getScaledMaximumFlingVelocity();
        touchSlop = vc.getScaledTouchSlop();
        flinger = new OverScroller(getContext());

        // Bớt việc cho bộ dàn chữ và hệ thống mỗi khi gõ: không tách từ "chất lượng cao", không nối từ,
        // không phân tích văn bản để gợi ý khi chọn, không để dịch vụ tự điền quét ô soạn thảo.
        if (Build.VERSION.SDK_INT >= 23) {
            setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);
            setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        }
        if (Build.VERSION.SDK_INT >= 26) {
            setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
            setTextClassifier(android.view.textclassifier.TextClassifier.NO_OP);
        }
    }

    void setHighlightCurrentLine(boolean on, int fill, int border, int accent) {
        highlightLine = on;
        currentLineColor = fill;
        currentLineBorder = border;
        currentLineAccent = accent;
        invalidate();
    }

    /** Đánh dấu dòng lỗi (chỉ số dòng thật từ 0); -1 để bỏ đánh dấu. */
    void setErrorLine(int line0) {
        if (line0 == errorLine) return;
        errorLine = line0;
        invalidate();
    }

    int getErrorLine() {
        return errorLine;
    }

    /** Được gọi khi dấu lỗi tự mất vì văn bản bị sửa. */
    void setOnErrorCleared(Runnable r) {
        onErrorCleared = r;
    }

    void setFastScrollEnabled(boolean on) {
        fastScroll = on;
        invalidate();
    }

    void setShowWhitespace(boolean on) {
        showWhitespace = on;
        invalidate();
    }

    void setListener(Listener l) {
        listener = l;
    }

    public void setShowLineNumbers(boolean show) {
        showNumbers = show;
        refreshGutter();
    }

    public void setGutterColor(int color) {
        gutterColor = color;
        invalidate();
    }

    // ---------- Chế độ tệp lớn (>= 150KB) ----------

    private boolean largeFile;

    /**
     * Tệp lớn: không dùng lớp đệm vẽ phần cứng (texture quá lớn so với giới hạn GPU). Cài đặt tự xuống dòng của người
     * dùng được giữ nguyên, không tự ý đổi và cũng không hiện thông báo. Gọi TRƯỚC khi đổ chữ vào ô soạn thảo.
     */
    public void setLargeFileMode(boolean on) {
        if (largeFile == on) return;
        largeFile = on;
        setLayerType(LAYER_TYPE_NONE, null);
    }

    public boolean isLargeFileMode() {
        return largeFile;
    }

    // Kích thước cột số dòng theo "tỷ lệ vàng":
    // 10dp lề trái | số dòng | 8dp | vạch kẻ dọc | 10dp | ký tự code đầu tiên
    private static final float NUM_LEFT_DP = 10f;
    private static final float NUM_GAP_DP = 8f;
    private static final float TEXT_GAP_DP = 10f;

    private float numbersWidth() {
        paint.setTextSize(getTextSize());
        paint.setTypeface(getTypeface());
        return paint.measureText("0") * digits;
    }

    private int dividerWidth() {
        return Math.max(1, Math.round(density));
    }

    /** Mép phải của cột số dòng (ngay sau vạch kẻ), tính từ mép trái view. */
    private int gutterEnd() {
        return Math.round(NUM_LEFT_DP * density + numbersWidth() + NUM_GAP_DP * density) + dividerWidth();
    }

    /** Gọi lại sau khi đổi font hoặc cỡ chữ để tính lại độ rộng cột số dòng. */
    public void refreshGutter() {
        if (paint == null) return;
        int left = basePadLeft;
        if (showNumbers) left = gutterEnd() + Math.round(TEXT_GAP_DP * density);
        if (left != getPaddingLeft()) {
            setPadding(left, getPaddingTop(), getPaddingRight(), getPaddingBottom());
        }
        invalidate();
    }

    // ---------- chỉ mục dòng ----------

    private void ensureIndex() {
        if (!index.isDirty()) return;
        CharSequence t = getText();
        int n = t.length();
        if (buf.length < n) buf = new char[n + n / 4 + 16];
        TextUtils.getChars(t, 0, n, buf, 0);
        index.rebuild(buf, n);
    }

    /** Tổng số dòng thật (tính theo ký tự xuống dòng). */
    int totalLines() {
        ensureIndex();
        return index.count();
    }

    /** Chỉ số dòng (từ 0) chứa vị trí ký tự offset. */
    int lineOfOffset(int offset) {
        ensureIndex();
        return index.lineOf(offset);
    }

    /** Vị trí ký tự đầu của dòng (từ 0); kẹp vào khoảng hợp lệ. */
    int offsetOfLine(int line) {
        ensureIndex();
        return index.startOf(line);
    }

    // ---------- sự kiện ----------

    @Override
    protected void onTextChanged(CharSequence text, int start, int before, int after) {
        super.onTextChanged(text, start, before, after);
        // Hàm này bị gọi ngay trong constructor của TextView, lúc các trường của lớp này chưa được
        // khởi tạo (index còn null) — không kiểm tra thì app sập ngay khi dựng giao diện.
        if (index == null) return;
        if (errorLine >= 0) {
            errorLine = -1;
            if (onErrorCleared != null) onErrorCleared.run();
        }
        // Chỉ cập nhật phần bị đổi (không quét lại cả văn bản mỗi lần gõ).
        index.change(text, start, before, after);
        if (showNumbers && paint != null) {
            int d = Math.max(2, String.valueOf(totalLines()).length());
            if (d != digits) {
                digits = d;
                post(new Runnable() {
                    @Override
                    public void run() {
                        refreshGutter();
                    }
                });
            }
        }
    }

    // Vị trí cuộn cần đặt lại ngay sau lần dàn chữ đầu tiên (xem restoreScroll).
    private int restoreX = -1;
    private int restoreY = -1;

    /**
     * Ô vừa nạp chữ (đang mở lại một thẻ): lần dàn chữ đầu tiên TextView tự cuộn tới con trỏ, nên nếu đặt vị trí cuộn bằng
     * post() thì người dùng thấy một khung hình "nhảy tới con trỏ" rồi mới về chỗ cũ. Cách này đặt lại ngay sau bước tự cuộn
     * đó và trước khi vẽ khung hình đầu tiên.
     */
    void restoreScroll(int x, int y) {
        restoreX = Math.max(0, x);
        restoreY = Math.max(0, y);
        // Dự phòng: nếu vì lý do nào đó onPreDraw không chạy trước khung hình đầu tiên thì khung kế tiếp vẫn đặt lại vị trí.
        post(new Runnable() {
            @Override
            public void run() {
                applyRestore();
            }
        });
    }

    private void applyRestore() {
        if (restoreY >= 0 && getLayout() != null && getHeight() > 0) {
            int y = Math.min(restoreY, maxScroll());
            int x = restoreX;
            restoreX = -1;
            restoreY = -1;
            scrollTo(getScrollX(), y);
            scrollTo(clampX(x), y); // clampX tính theo các dòng đang nhìn thấy nên phải đặt y trước
        }
    }

    @Override
    public boolean onPreDraw() {
        boolean r = super.onPreDraw();
        applyRestore();
        return r;
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        // Hàm này còn bị gọi trong constructor của View, lúc các trường bên dưới chưa được khởi tạo.
        if (visibility != VISIBLE && changedView == this && flinger != null) {
            flinger.abortAnimation(); // thẻ bị ẩn khi đang trượt có quán tính: dừng hẳn để không chạy ngầm
            fingerDown = false;
            axisLock = LOCK_NONE;
            swallowGesture = false;
            draggingThumb = false;
        }
    }

    @Override
    protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        if (listener != null) listener.onSelection(selStart, selEnd);
    }

    @Override
    protected void onScrollChanged(int l, int t, int oldl, int oldt) {
        super.onScrollChanged(l, t, oldl, oldt);
        if (listener != null) listener.onScroll();
        if (t != oldt) showThumb();
        if (l != oldl) hThumbUntil = SystemClock.uptimeMillis() + 1400;
    }

    // ---------- thanh cuộn nhanh ----------

    private int maxScroll() {
        Layout layout = getLayout();
        if (layout == null) return 0;
        return Math.max(0, layout.getHeight() + getCompoundPaddingTop() + getCompoundPaddingBottom() - getHeight());
    }

    /** Chỉ dùng thanh cuộn nhanh khi nội dung dài hơn khoảng hai màn hình. */
    private boolean thumbApplicable() {
        return fastScroll && getHeight() > 0 && maxScroll() > getHeight();
    }

    private void showThumb() {
        if (!thumbApplicable()) return;
        thumbUntil = SystemClock.uptimeMillis() + 1400;
        postInvalidateOnAnimation();
    }

    private float thumbHeight() {
        return Math.min(48 * density, getHeight());
    }

    private float thumbTop() {
        float track = getHeight() - thumbHeight();
        int max = maxScroll();
        return max <= 0 ? 0 : track * Math.min(1f, Math.max(0f, getScrollY() / (float) max));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        boolean handled = flinger != null && handleFling(e) || handleTouch(e);
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            // finishFling (trong handleTouch) đã đọc axisLock xong nên mới được xoá ở đây.
            fingerDown = false;
            axisLock = LOCK_NONE;
        }
        return handled;
    }

    /**
     * Quyết định trục khoá từ chuyển động đầu tiên vượt ngưỡng chạm. Sau khi giữ lâu (đã vào chế độ chọn chữ)
     * thì không khoá để kéo vùng chọn tự cuộn được mọi hướng.
     */
    private void decideAxisLock(MotionEvent e) {
        float dx = Math.abs(e.getX() - lockDownX);
        float dy = Math.abs(e.getY() - lockDownY);
        if (Math.max(dx, dy) < touchSlop) return;
        if (e.getEventTime() - e.getDownTime() >= ViewConfiguration.getLongPressTimeout()) axisLock = LOCK_FREE;
        else axisLock = axisFor(dx, dy);
    }

    /** Trục khoá theo độ dịch tuyệt đối của ngón tay (adx, ady); hàm thuần để dễ kiểm thử. */
    static int axisFor(float adx, float ady) {
        if (ady > adx * AXIS_RATIO) return LOCK_VERTICAL;
        if (adx > ady * AXIS_RATIO) return LOCK_HORIZONTAL;
        return LOCK_FREE;
    }

    /**
     * Khoá trục chỉ để vuốt thẳng không lắc sang bên, không được biến thành "vướng": khi ngón tay (tính từ điểm chạm) đã
     * lệch sang trục còn lại tối thiểu 3 lần ngưỡng chạm và bằng nửa quãng đi theo trục đã khoá thì nhả khoá, cuộn tự do.
     * Hàm thuần để dễ kiểm thử.
     */
    static int relockFor(int lock, float adx, float ady, float slop) {
        if (lock == LOCK_VERTICAL && adx >= 3 * slop && adx >= ady * RELOCK_RATIO) return LOCK_FREE;
        if (lock == LOCK_HORIZONTAL && ady >= 3 * slop && ady >= adx * RELOCK_RATIO) return LOCK_FREE;
        return lock;
    }

    /** Chỉ lọc khi ngón tay đang kéo nội dung; cuộn bằng mã (gõ chữ, thanh cuộn nhanh, quán tính) đi qua nguyên vẹn. */
    @Override
    public void scrollTo(int x, int y) {
        if (fingerDown && !draggingThumb) {
            if (axisLock == LOCK_VERTICAL) x = getScrollX();
            else if (axisLock == LOCK_HORIZONTAL) y = getScrollY();
        }
        super.scrollTo(x, y);
    }

    /** Trả về true nếu lượt chạm đã được xử lý hoàn toàn ở đây (chỉ khi đang nuốt lượt chạm dừng trượt). */
    private boolean handleFling(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            fingerDown = true;
            axisLock = LOCK_NONE;
            lockDownX = e.getX();
            lockDownY = e.getY();
        } else if (action == MotionEvent.ACTION_MOVE && !draggingThumb) {
            if (axisLock == LOCK_NONE) {
                decideAxisLock(e);
            } else if (axisLock != LOCK_FREE) {
                // Đang khoá một trục mà ngón tay đã đi đủ xa theo trục kia: nhả khoá để vuốt chéo không bị "vướng".
                axisLock = relockFor(axisLock, Math.abs(e.getX() - lockDownX), Math.abs(e.getY() - lockDownY), touchSlop);
            }
        }
        if (action == MotionEvent.ACTION_DOWN) {
            swallowGesture = false;
            if (!flinger.isFinished()) {
                flinger.abortAnimation();
                swallowGesture = true;
            }
            downScrollX = getScrollX();
            downScrollY = getScrollY();
            if (velocity == null) velocity = VelocityTracker.obtain();
            else velocity.clear();
        }
        if (velocity != null) velocity.addMovement(e);
        if (swallowGesture) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) swallowGesture = false;
            return true;
        }
        return false;
    }

    private void finishFling(MotionEvent e) {
        if (velocity == null) return;
        boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
        if (up && (getScrollY() != downScrollY || getScrollX() != downScrollX)) {
            velocity.computeCurrentVelocity(1000, maxFling);
            int vx = (int) velocity.getXVelocity();
            int vy = (int) velocity.getYVelocity();
            if (Math.abs(vy) < minFling) vy = 0;
            if (Math.abs(vx) < minFling) vx = 0;
            // Đã khoá dọc/ngang lúc kéo thì quán tính cũng chỉ chạy theo trục đó; vuốt chéo chủ động (LOCK_FREE)
            // thì trượt cả hai chiều; chưa quyết được thì chọn hướng chính để ngón tay hơi lệch không làm chữ trôi.
            if (axisLock == LOCK_VERTICAL) vx = 0;
            else if (axisLock == LOCK_HORIZONTAL) vy = 0;
            else if (axisLock != LOCK_FREE) {
                if (Math.abs(vy) >= Math.abs(vx)) vx = 0;
                else vy = 0;
            }
            if (vx != 0 || vy != 0) {
                flinger.fling(getScrollX(), getScrollY(), -vx, -vy, 0, 1 << 22, 0, Math.max(0, maxScroll()));
                postInvalidateOnAnimation();
            }
        }
        velocity.recycle();
        velocity = null;
    }

    /** Giới hạn cuộn ngang theo độ dài các dòng đang nhìn thấy (giống cách TextView tự giới hạn khi kéo). */
    private int clampX(int x) {
        Layout layout = getLayout();
        if (layout == null || x <= 0) return 0;
        int first = layout.getLineForVertical(getScrollY());
        int last = layout.getLineForVertical(getScrollY() + getHeight());
        float right = 0;
        for (int i = first; i <= last; i++) right = Math.max(right, layout.getLineRight(i));
        int visible = getWidth() - getCompoundPaddingLeft() - getCompoundPaddingRight();
        int max = Math.max(0, (int) Math.ceil(right) - visible);
        return Math.min(x, max);
    }

    @Override
    public void computeScroll() {
        super.computeScroll();
        if (flinger != null && flinger.computeScrollOffset()) {
            int x = clampX(flinger.getCurrX());
            int y = Math.max(0, Math.min(flinger.getCurrY(), maxScroll()));
            if (x == getScrollX() && y == getScrollY() && !flinger.isFinished()
                    && (y == 0 || y == maxScroll()) && (x == 0 || x == clampX(Integer.MAX_VALUE))) {
                flinger.abortAnimation(); // đã chạm mép: không chạy tiếp vô ích
                return;
            }
            scrollTo(x, y);
            postInvalidateOnAnimation();
        }
    }

    private boolean handleTouch(MotionEvent e) {
        if (thumbApplicable()) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    float top = thumbTop();
                    float h = thumbHeight();
                    boolean inZone = e.getX() >= getWidth() - 36 * density;
                    boolean nearThumb = e.getY() >= top - 16 * density && e.getY() <= top + h + 16 * density;
                    if (inZone && nearThumb) {
                        draggingThumb = true;
                        dragOffset = Math.max(0, Math.min(h, e.getY() - top));
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                        showThumb();
                        return true;
                    }
                    break;
                }
                case MotionEvent.ACTION_MOVE:
                    if (draggingThumb) {
                        float track = Math.max(1f, getHeight() - thumbHeight());
                        float frac = (e.getY() - dragOffset) / track;
                        frac = Math.max(0f, Math.min(1f, frac));
                        scrollTo(getScrollX(), (int) (frac * maxScroll()));
                        thumbUntil = SystemClock.uptimeMillis() + 1400;
                        invalidate();
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (draggingThumb) {
                        draggingThumb = false;
                        showThumb();
                        return true;
                    }
                    break;
                default:
                    break;
            }
        }
        boolean handled = super.onTouchEvent(e);
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) finishFling(e);
        return handled;
    }

    private void drawThumb(Canvas canvas) {
        if (!thumbApplicable()) return;
        long now = SystemClock.uptimeMillis();
        long left = draggingThumb ? 1000 : thumbUntil - now;
        if (left <= 0) return;
        float alpha = Math.min(1f, left / 300f);

        int sx = getScrollX();
        int sy = getScrollY();
        float w = (draggingThumb ? 10 : 6) * density;
        float right = sx + getWidth() - 2 * density;
        float top = sy + thumbTop();
        thumbRect.set(right - w, top, right, top + thumbHeight());
        bubblePaint.setStyle(Paint.Style.FILL);
        bubblePaint.setColor(((int) (alpha * (draggingThumb ? 255 : 210)) << 24) | THUMB_COLOR);
        canvas.drawRoundRect(thumbRect, w / 2, w / 2, bubblePaint);

        if (draggingThumb) {
            Layout layout = getLayout();
            if (layout != null) {
                int line = lineOfOffset(layout.getLineStart(layout.getLineForVertical(getScrollY()))) + 1;
                String label = line + " / " + totalLines();
                bubblePaint.setTextSize(14 * density);
                bubblePaint.setTypeface(android.graphics.Typeface.DEFAULT);
                float tw = bubblePaint.measureText(label);
                float padH = 10 * density;
                float bh = 30 * density;
                float bx2 = thumbRect.left - 10 * density;
                RectF bubble = new RectF(bx2 - tw - 2 * padH, thumbRect.centerY() - bh / 2, bx2,
                        thumbRect.centerY() + bh / 2);
                bubblePaint.setColor(0xE6303030);
                canvas.drawRoundRect(bubble, 8 * density, 8 * density, bubblePaint);
                bubblePaint.setColor(0xFFFFFFFF);
                bubblePaint.setTextAlign(Paint.Align.LEFT);
                canvas.drawText(label, bubble.left + padH, bubble.centerY() + 5 * density, bubblePaint);
            }
        }
        postInvalidateOnAnimation();
    }

    // ---------- chỉ báo cuộn ngang ----------

    private static final int HTHUMB_COLOR = 0xFF0099CC;
    private long hThumbUntil;

    /**
     * Vạch xanh #0099CC dày 3dp sát đáy vùng code cho biết đang cuộn ngang tới đâu: luôn hiện khi nội dung đã cuộn sang
     * phải, còn ở mép trái thì chỉ hiện chớp 1,4 giây sau lần cuộn gần nhất rồi mờ dần. Chế độ tự xuống dòng không có
     * gì để cuộn ngang nên không vẽ.
     */
    private void drawHThumb(Canvas canvas) {
        int maxX = clampX(Integer.MAX_VALUE);
        if (maxX <= 0) return;
        int sx = getScrollX();
        float alpha = 1f;
        if (sx <= 0) {
            long left = hThumbUntil - SystemClock.uptimeMillis();
            if (left <= 0) return;
            alpha = Math.min(1f, left / 300f);
            postInvalidateOnAnimation();
        }
        float trackLeft = (showNumbers ? gutterEnd() : 0) + 4 * density;
        float trackRight = getWidth() - 12 * density;
        float track = trackRight - trackLeft;
        if (track <= 0) return;
        float visible = getWidth() - getCompoundPaddingLeft() - getCompoundPaddingRight();
        float thumbW = Math.min(track, Math.max(28 * density, track * visible / (visible + maxX)));
        float x0 = trackLeft + (track - thumbW) * Math.min(1f, Math.max(0f, sx / (float) maxX));
        float bottom = getScrollY() + getHeight() - 2 * density;
        thumbRect.set(sx + x0, bottom - 3 * density, sx + x0 + thumbW, bottom);
        bubblePaint.setStyle(Paint.Style.FILL);
        bubblePaint.setColor(((int) (alpha * 230) << 24) | (HTHUMB_COLOR & 0x00FFFFFF));
        canvas.drawRoundRect(thumbRect, 1.5f * density, 1.5f * density, bubblePaint);
    }

    // ---------- hiện ký tự ẩn ----------

    /**
     * Vẽ chấm dấu cách và mũi tên Tab. Trước đây mỗi dấu cách là một lệnh drawText (mỗi lệnh phải dàn chữ lại) và mỗi cụm
     * dấu cách gọi getPrimaryHorizontal (đo lại cả đoạn đầu dòng): tới 4000 lệnh + hàng trăm lần đo ở MỖI khung hình, đủ
     * làm kéo con trỏ / cuộn bị giật khi bật "Hiện ký tự ẩn". Giờ:
     * - font đều bề ngang (monospace): vị trí cột = lề + số cột × bề rộng ký tự, không cần đo; chỉ đo chính xác khi dòng
     *   có Tab, ký tự ngoài ASCII hoặc chữ viết phải-sang-trái;
     * - chỉ xét phần dòng đang nằm trong vùng nhìn thấy theo chiều ngang;
     * - mọi chấm gom vào MỘT lệnh drawPoints, mọi mũi tên Tab vào MỘT lệnh drawLines.
     */
    private void drawWhitespace(Canvas canvas, Layout layout, CharSequence text, int first, int last) {
        final float size = getTextSize();
        wsPaint.setTextSize(size);
        wsPaint.setTypeface(getTypeface());
        final int color = (getCurrentTextColor() & 0x00FFFFFF) | 0x55000000;
        final float adv = wsPaint.measureText(" ");
        final boolean mono = adv > 0f && Math.abs(wsPaint.measureText("W") - adv) < 0.01f
                && Math.abs(wsPaint.measureText("i") - adv) < 0.01f;
        if (wsDotPaint == null) {
            wsDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            wsDotPaint.setStyle(Paint.Style.STROKE);
            wsDotPaint.setStrokeCap(Paint.Cap.ROUND);
            wsTabPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            wsTabPaint.setStyle(Paint.Style.STROKE);
            wsTabPaint.setStrokeCap(Paint.Cap.ROUND);
        }
        wsDotPaint.setColor(color);
        wsDotPaint.setStrokeWidth(Math.max(1.6f * density, size * 0.11f));
        wsTabPaint.setColor(color);
        wsTabPaint.setStrokeWidth(Math.max(1f * density, size * 0.06f));

        final int offsetX = getCompoundPaddingLeft();
        final int offsetY = getExtendedPaddingTop();
        final float visL = getScrollX() - 2 * adv;
        final float visR = getScrollX() + getWidth() + 2 * adv;
        int dots = 0;
        int tabs = 0;
        for (int line = first; line <= last && dots < WS_MAX_DOTS; line++) {
            final int s = layout.getLineStart(line);
            final int e = layout.getLineEnd(line);
            if (e <= s) continue;
            final float baseline = layout.getLineBaseline(line) + offsetY;
            final float cy = baseline - 0.31f * size;
            final float left = layout.getLineLeft(line);
            boolean exact = !mono || layout.getParagraphDirection(line) != Layout.DIR_LEFT_TO_RIGHT;
            int limit;
            if (exact) {
                limit = Math.min(e, s + 600);
            } else {
                int cols = (int) Math.ceil((visR - offsetX - left) / adv) + 1;
                limit = Math.min(e, s + Math.max(0, cols));
            }
            int i = s;
            while (i < limit && dots < WS_MAX_DOTS) {
                final char c = text.charAt(i);
                if (c == ' ') {
                    int runEnd = i + 1;
                    while (runEnd < limit && text.charAt(runEnd) == ' ') runEnd++;
                    final float x0 = exact ? offsetX + layout.getPrimaryHorizontal(i) : offsetX + left + (i - s) * adv;
                    for (int k = 0; k < runEnd - i && dots < WS_MAX_DOTS; k++) {
                        final float cx = x0 + (k + 0.5f) * adv;
                        if (cx < visL) continue;
                        if (cx > visR) break;
                        wsPts[dots * 2] = cx;
                        wsPts[dots * 2 + 1] = cy;
                        dots++;
                    }
                    i = runEnd;
                } else if (c == '\t') {
                    if (!exact) { // sau Tab, cột không còn là bội của bề rộng một ký tự: đo chính xác phần còn lại của dòng
                        exact = true;
                        limit = Math.min(e, Math.max(limit, s + 600));
                    }
                    float x0 = offsetX + layout.getPrimaryHorizontal(i);
                    while (i < limit && text.charAt(i) == '\t' && tabs < WS_MAX_TABS) {
                        final float x1 = offsetX + layout.getPrimaryHorizontal(i + 1);
                        if (x1 >= visL && x0 <= visR) {
                            final float cell = x1 - x0;
                            final float ax0 = x0 + cell * 0.18f;
                            final float ax1 = x1 - cell * 0.18f;
                            final float hs = Math.min(0.2f * size, Math.max(0f, (ax1 - ax0) * 0.4f));
                            final int o = tabs * 12;
                            wsTabPts[o] = ax0;
                            wsTabPts[o + 1] = cy;
                            wsTabPts[o + 2] = ax1;
                            wsTabPts[o + 3] = cy;
                            wsTabPts[o + 4] = ax1 - hs;
                            wsTabPts[o + 5] = cy - hs;
                            wsTabPts[o + 6] = ax1;
                            wsTabPts[o + 7] = cy;
                            wsTabPts[o + 8] = ax1 - hs;
                            wsTabPts[o + 9] = cy + hs;
                            wsTabPts[o + 10] = ax1;
                            wsTabPts[o + 11] = cy;
                            tabs++;
                        }
                        x0 = x1;
                        i++;
                    }
                    if (i < limit && text.charAt(i) == '\t') i++; // hết chỗ chứa mũi tên: bỏ qua phần còn lại
                } else {
                    if (!exact && (c < 0x20 || c > 0x7E)) { // ký tự lạ có thể rộng khác một ô
                        exact = true;
                        limit = Math.min(e, Math.max(limit, s + 600));
                    }
                    i++;
                }
            }
        }
        if (dots > 0) canvas.drawPoints(wsPts, 0, dots * 2, wsDotPaint);
        if (tabs > 0) canvas.drawLines(wsTabPts, 0, tabs * 12, wsTabPaint);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Layout pre = getLayout();
        if (highlightLine && pre != null && !draggingThumb) {
            int sel = getSelectionStart();
            CharSequence src = pre.getText();
            if (sel >= 0 && sel == getSelectionEnd() && sel <= src.length()
                    && !(errorLine >= 0 && lineOfOffset(sel) == errorLine)) {
                // Khi tự xuống dòng, một dòng thật bị cắt thành nhiều hàng hiển thị: khung phải bao trọn cả dòng đó
                // (đi lên/xuống theo ranh giới '\n', chỉ trong vùng nhìn thấy ±1 hàng nên dòng khổng lồ không tốn công).
                int count = pre.getLineCount();
                int row = pre.getLineForOffset(sel);
                int visFirst = Math.max(0, pre.getLineForVertical(getScrollY()) - 1);
                int visLast = Math.min(count - 1, pre.getLineForVertical(getScrollY() + getHeight()) + 1);
                int r0 = row;
                while (r0 > visFirst) {
                    int s = pre.getLineStart(r0);
                    if (s <= 0 || s > src.length() || src.charAt(s - 1) == '\n') break;
                    r0--;
                }
                int r1 = row;
                while (r1 < visLast) {
                    int s = pre.getLineStart(r1 + 1);
                    if (s <= 0 || s > src.length() || src.charAt(s - 1) == '\n') break;
                    r1++;
                }
                int top = pre.getLineTop(r0) + getExtendedPaddingTop();
                int bottom = pre.getLineBottom(r1) + getExtendedPaddingTop();
                drawCurrentLine(canvas, top, bottom);
            }
        }
        super.onDraw(canvas);
        Layout layout = getLayout();
        if (layout == null) return;
        if (showWhitespace && getText().length() > 0) {
            try {
                int f = layout.getLineForVertical(getScrollY());
                int l = layout.getLineForVertical(getScrollY() + getHeight());
                drawWhitespace(canvas, layout, getText(), f, l);
            } catch (RuntimeException ex) {
                showWhitespace = false; // không vẽ được thì tự tắt, tránh làm sập ứng dụng
            }
        }
        if (showNumbers) drawGutter(canvas, layout);
        if (errorLine >= 0) drawErrorFrame(canvas, layout);
        drawThumb(canvas);
        drawHThumb(canvas);
    }

    /**
     * Khung đỏ bo góc 6dp (nền đỏ nhạt 20%, viền 2dp) bao trọn dòng lỗi: từ cột số dòng qua hết hàng code, gồm mọi hàng
     * hiển thị của dòng đó khi tự xuống dòng. Vẽ sau cùng nên phủ cả cột số dòng; nền trong suốt nên chữ vẫn đọc được.
     */
    private void drawErrorFrame(Canvas canvas, Layout layout) {
        int total = totalLines();
        CharSequence text = getText();
        if (errorLine >= total || text.length() == 0 && errorLine > 0) return;
        int start = Math.min(offsetOfLine(errorLine), text.length());
        int endOff = errorLine + 1 < total ? offsetOfLine(errorLine + 1) - 1 : text.length();
        endOff = Math.max(start, Math.min(endOff, text.length()));
        int r0 = layout.getLineForOffset(start);
        int r1 = layout.getLineForOffset(endOff);
        int off = getExtendedPaddingTop();
        int top = layout.getLineTop(r0) + off;
        int bottom = layout.getLineBottom(r1) + off;
        if (bottom < getScrollY() || top > getScrollY() + getHeight()) return; // ngoài vùng nhìn thấy
        float sx = getScrollX();
        float radius = 6 * density;
        float stroke = 2 * density;
        errorBox.set(sx + 2 * density, top + density, sx + getWidth() - 4 * density, bottom - density);
        errorPaint.setStyle(Paint.Style.FILL);
        errorPaint.setColor((ERROR_COLOR & 0x00FFFFFF) | 0x33000000);
        canvas.drawRoundRect(errorBox, radius, radius, errorPaint);
        errorPaint.setStyle(Paint.Style.STROKE);
        errorPaint.setStrokeWidth(stroke);
        errorPaint.setColor(ERROR_COLOR);
        errorBox.inset(stroke / 2f, stroke / 2f); // nét vẽ nằm trọn trong khung
        canvas.drawRoundRect(errorBox, radius, radius, errorPaint);
    }

    /** Số dòng lỗi: to hơn 1,2 lần, đậm, đỏ; có dấu "!" bên trái số nếu cột số dòng còn chỗ. */
    private void drawErrorNumber(Canvas canvas, int number, float right, float baseline, float sx) {
        paint.setTextSize(getTextSize() * 1.2f);
        paint.setFakeBoldText(true);
        paint.setColor(ERROR_COLOR);
        String num = String.valueOf(number);
        canvas.drawText(num, right, baseline, paint);
        float w = paint.measureText(num);
        float ex = paint.measureText("!");
        float exRight = right - w - density;
        if (exRight - ex >= sx + density) canvas.drawText("!", exRight, baseline, paint);
        paint.setTextSize(getTextSize());
        paint.setFakeBoldText(false);
    }

    /** Nền bo góc 6dp + vành viền 1,2dp + vạch nhấn 3,5dp sát cột số dòng; nằm dưới chữ nên không che code. */
    private void drawCurrentLine(Canvas canvas, int top, int bottom) {
        float sx = getScrollX();
        float left = sx + (showNumbers ? gutterEnd() : 0) + 2 * density;
        float right = sx + getWidth() - 4 * density;
        float radius = 6 * density;
        float stroke = 1.2f * density;
        lineBox.set(left, top + density, right, bottom - density);
        linePaint.setStyle(Paint.Style.FILL);
        linePaint.setColor(currentLineColor);
        canvas.drawRoundRect(lineBox, radius, radius, linePaint);

        lineBorderPaint.setStrokeWidth(stroke);
        lineBorderPaint.setColor(currentLineBorder);
        lineBox.inset(stroke / 2f, stroke / 2f); // nét vẽ nằm trọn trong khung
        canvas.drawRoundRect(lineBox, radius, radius, lineBorderPaint);

        linePaint.setColor(currentLineAccent);
        lineBox.set(left, top + 3 * density, left + 3.5f * density, bottom - 3 * density);
        canvas.drawRoundRect(lineBox, 2 * density, 2 * density, linePaint);
    }

    private void drawGutter(Canvas canvas, Layout layout) {
        CharSequence text = getText();

        int sx = getScrollX();
        int sy = getScrollY();
        int end = gutterEnd();
        int divW = dividerWidth();
        float numRight = sx + NUM_LEFT_DP * density + numbersWidth();

        // Nền cột số dòng (đặc, để chữ cuộn ngang không chồng lên số).
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(gutterColor);
        canvas.drawRect(sx, sy, sx + end, sy + getHeight(), paint);

        // Vạch kẻ dọc: cách số dòng đúng 8dp và cách chữ code 10dp.
        paint.setColor((getCurrentTextColor() & 0x00FFFFFF) | 0x33000000);
        canvas.drawRect(sx + end - divW, sy, sx + end, sy + getHeight(), paint);

        paint.setTextSize(getTextSize());
        paint.setTypeface(getTypeface());
        paint.setFakeBoldText(false); // số dòng hiện tại chỉ đổi MÀU, không in đậm (đậm làm lệch hàng)
        paint.setTextAlign(Paint.Align.RIGHT);

        // Chữ sáng = nền tối: số thường #858585, số dòng hiện tại #CCCCCC.
        int tc = getCurrentTextColor();
        boolean darkTheme = (Color.red(tc) * 299 + Color.green(tc) * 587 + Color.blue(tc) * 114) / 1000 > 128;
        int dim = darkTheme ? 0xFF858585 : 0xFF9A9A9A;
        int bright = darkTheme ? 0xFFCCCCCC : 0xFF303030;

        int first = layout.getLineForVertical(sy);
        int last = layout.getLineForVertical(sy + getHeight());

        int caret = getSelectionStart();
        int caretLogical = caret >= 0 && caret == getSelectionEnd()
                ? lineOfOffset(Math.min(caret, text.length())) : -1;

        int offsetY = getExtendedPaddingTop();
        for (int i = first; i <= last; i++) {
            int s = layout.getLineStart(i);
            boolean startsLogicalLine = s == 0 || text.charAt(s - 1) == '\n';
            if (startsLogicalLine) {
                int ln = lineOfOffset(s);
                if (ln == errorLine) {
                    drawErrorNumber(canvas, ln + 1, numRight, layout.getLineBaseline(i) + offsetY, sx);
                    continue;
                }
                paint.setColor(ln == caretLogical ? bright : dim);
                canvas.drawText(String.valueOf(ln + 1), numRight, layout.getLineBaseline(i) + offsetY, paint);
            }
        }
    }

    /**
     * Văn bản lớn tuyệt đối không được nhét vào Bundle của hệ thống: Binder giới hạn ~1MB cho cả ứng dụng, một chuỗi
     * 500–800KB (UTF-16) phình thành 1–1.6MB và gây TransactionTooLargeException ngay khi bấm Home hoặc xoay màn hình.
     * App đã có cơ chế lưu bản nháp riêng (Session) nên không cần Android lưu hộ.
     */
    @Override
    public Parcelable onSaveInstanceState() {
        CharSequence t = getText();
        if (t != null && t.length() > 80000) {
            super.onSaveInstanceState();
            return AbsSavedState.EMPTY_STATE;
        }
        return super.onSaveInstanceState();
    }
}
