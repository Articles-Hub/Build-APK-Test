package com.example.textedit;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.HorizontalScrollView;
import android.widget.OverScroller;

/**
 * Thanh cuộn ngang "lướt tự do" cho thanh thẻ, hàng nút nhanh và Mini Bar: chỉ cần đặt tay lên và kéo ngang là thanh đi
 * theo ngay (ngưỡng ~5dp, không cần nhấn giữ), thả tay thì trượt tiếp bằng quán tính mạnh hơn mặc định, chạm vào khi
 * đang trượt thì dừng lại. Tự xử lý cử chỉ thay cho lớp gốc nên không bao giờ giành focus của khung soạn thảo
 * (HorizontalScrollView.fling gốc gọi requestFocus làm bàn phím ảo nhấp nháy).
 */
public class FlowScrollView extends HorizontalScrollView {

    /** Hệ số nhân vận tốc thả tay: lướt xa hơn mặc định một chút để duyệt hết thanh dài bằng một cú vuốt. */
    private static final float FLING_GAIN = 1.35f;

    private final OverScroller flinger;
    private final int slop;
    private final int minFling;
    private final int maxFling;

    private VelocityTracker tracker;
    private int activePointer = -1;
    private float downX;
    private float downY;
    private float lastX;
    private float remainder;
    private boolean dragging;

    public FlowScrollView(Context c) {
        this(c, null);
    }

    public FlowScrollView(Context c, AttributeSet a) {
        super(c, a);
        float density = c.getResources().getDisplayMetrics().density;
        slop = Math.max(2, Math.round(5 * density));
        ViewConfiguration vc = ViewConfiguration.get(c);
        minFling = vc.getScaledMinimumFlingVelocity();
        maxFling = vc.getScaledMaximumFlingVelocity();
        flinger = new OverScroller(c);
        setFocusable(false); // không bao giờ lấy focus từ khung soạn thảo
        setOverScrollMode(OVER_SCROLL_NEVER);
    }

    private int maxScrollX() {
        if (getChildCount() == 0) return 0;
        View child = getChildAt(0);
        return Math.max(0, child.getWidth() - (getWidth() - getPaddingLeft() - getPaddingRight()));
    }

    private boolean canScrollX() {
        return maxScrollX() > 0;
    }

    // ---------- cử chỉ ----------

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (tracker == null) tracker = VelocityTracker.obtain();
            else tracker.clear();
            // Thanh đủ dài để cuộn thì cha (ngăn kéo bên trái) không được chặn cử chỉ ngang ngay từ đầu.
            if (canScrollX() && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        }
        if (tracker != null) tracker.addMovement(ev);
        boolean handled = super.dispatchTouchEvent(ev);
        if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && tracker != null) {
            tracker.recycle();
            tracker = null;
        }
        return handled;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                activePointer = ev.getPointerId(0);
                downX = lastX = ev.getX();
                downY = ev.getY();
                remainder = 0f;
                dragging = false;
                if (!flinger.isFinished()) {
                    // Chạm vào khi đang trượt: dừng lại và giữ luôn cú chạm này (không bấm nhầm nút bên dưới).
                    flinger.abortAnimation();
                    dragging = true;
                    return true;
                }
                return false;
            case MotionEvent.ACTION_MOVE:
                if (dragging) return true;
                return startDragIfMoved(ev);
            default:
                return false;
        }
    }

    /** Kéo ngang quá ngưỡng và nghiêng về phương ngang hơn phương dọc thì nhận cử chỉ. */
    private boolean startDragIfMoved(MotionEvent ev) {
        if (!canScrollX()) return false;
        int i = ev.findPointerIndex(activePointer);
        if (i < 0) return false;
        float dx = Math.abs(ev.getX(i) - downX);
        float dy = Math.abs(ev.getY(i) - downY);
        if (dx > slop && dx > dy) {
            dragging = true;
            lastX = downX; // bù phần đã đi để nội dung bám sát ngón tay ngay từ chỗ đặt xuống
            remainder = 0f;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // Chạm vào vùng trống (không có nút nào nhận cú chạm): tự nhận để kéo được từ bất kỳ chỗ nào.
                activePointer = ev.getPointerId(0);
                downX = lastX = ev.getX();
                downY = ev.getY();
                remainder = 0f;
                if (!flinger.isFinished()) {
                    flinger.abortAnimation();
                    dragging = true;
                } else {
                    dragging = false;
                }
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!dragging && !startDragIfMoved(ev)) return true;
                int i = ev.findPointerIndex(activePointer);
                if (i < 0) return true;
                float x = ev.getX(i);
                float want = lastX - x + remainder;
                int step = (int) want;       // phần lẻ dưới 1px cộng dồn sang lần sau, kéo chậm vẫn mượt
                remainder = want - step;
                lastX = x;
                if (step != 0) scrollBy(step, 0);
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                return true;
            case MotionEvent.ACTION_POINTER_UP: {
                // Ngón đang dẫn nhấc lên thì chuyển sang ngón còn lại, không để thanh nhảy.
                int up = ev.getActionIndex();
                if (ev.getPointerId(up) == activePointer) {
                    int next = up == 0 ? 1 : 0;
                    activePointer = ev.getPointerId(next);
                    lastX = ev.getX(next);
                    remainder = 0f;
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (dragging && tracker != null) {
                    tracker.computeCurrentVelocity(1000, maxFling);
                    float vx = -tracker.getXVelocity(activePointer) * FLING_GAIN;
                    if (Math.abs(vx) >= minFling) startFling(Math.round(vx));
                }
                dragging = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                return true;
            default:
                return true;
        }
    }

    // ---------- quán tính ----------

    private void startFling(int velocityX) {
        int max = maxScrollX();
        if (max <= 0) return;
        flinger.fling(getScrollX(), 0, velocityX, 0, 0, max, 0, 0);
        postInvalidateOnAnimation();
    }

    /** Mọi nơi khác gọi fling() cũng đi qua bộ trượt này, không đụng tới focus. */
    @Override
    public void fling(int velocityX) {
        startFling(velocityX);
    }

    @Override
    public void computeScroll() {
        super.computeScroll();
        if (flinger.computeScrollOffset()) {
            scrollTo(flinger.getCurrX(), 0);
            if (!flinger.isFinished()) postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (tracker != null) {
            tracker.recycle();
            tracker = null;
        }
        flinger.abortAnimation();
        dragging = false;
    }
}
