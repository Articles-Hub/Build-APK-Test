package com.example.textedit;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * Cài đặt → Thanh công cụ Mini: danh sách 11 nút chức năng, mỗi hàng có tay nắm ≡ bên trái để kéo đổi vị trí, tên IN HOA
 * kèm icon ở giữa và ô tích chọn xanh bên phải (bỏ tích = ẩn nút). Nút MẶC ĐỊNH đưa 11 nút về thứ tự và trạng thái gốc.
 * Mọi thay đổi được lưu ngay vào cấu hình Mini Bar (xem {@link MiniBar#applyStandard}); các nút ký hiệu, đoạn code mẫu và
 * vạch ngăn do người dùng thêm không bị đụng tới.
 *
 * Kéo thả: hàng đang kéo bám theo ngón tay (translationY), các hàng bị nó đi qua trượt nhường chỗ; chỉ khi nhả tay mới
 * sắp lại thật sự. Nhờ vậy không có hàng nào bị gỡ khỏi cây giao diện giữa chừng (gỡ ra là Android hủy luôn cử chỉ).
 */
final class MiniBarSettingsDialog {

    static void show(Activity act, Runnable onClosed) {
        new MiniBarSettingsDialog(act, onClosed).open();
    }

    private static final int ROW_DP = 52;

    private final Activity act;
    private final SharedPreferences p;
    private final Runnable onClosed;
    private final float d;
    private final boolean dark;
    private final int rowPx;

    private List<MiniBar.Item> items;                          // thanh hiện tại (cả ký hiệu, vạch ngăn...)
    private final ArrayList<String> order = new ArrayList<>(); // thứ tự 11 nút chuẩn trong danh sách
    private final HashSet<String> shown = new HashSet<>();     // nút nào đang hiện

    private ScrollView scroll;
    private LinearLayout rows;

    // Trạng thái đang kéo
    private View dragRow;
    private int dragIndex;
    private int dragTarget;
    private float dragStartRawY;
    private int dragStartScroll;
    private float lastRawY;
    private boolean autoRunning;

    private MiniBarSettingsDialog(Activity act, Runnable onClosed) {
        this.act = act;
        this.onClosed = onClosed;
        this.p = Prefs.get(act);
        this.d = act.getResources().getDisplayMetrics().density;
        this.dark = Prefs.isDark(act);
        this.rowPx = Math.round(ROW_DP * d);
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    private void load() {
        items = MiniBar.load(p);
        order.clear();
        order.addAll(MiniBar.standardOrder(items));
        shown.clear();
        shown.addAll(MiniBar.standardShown(items));
    }

    private void persist() {
        List<MiniBar.Item> next = MiniBar.applyStandard(items, order, shown);
        if (next.isEmpty()) next.add(MiniBar.sep());   // thanh rỗng sẽ bị đọc lại thành bố cục mặc định, nên giữ một vạch ngăn
        MiniBar.save(p, next);
        items = next;
    }

    // ---------------------------------------------------------------------------------------------------------------

    private void open() {
        load();

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);

        TextView hint = new TextView(act);
        hint.setText(R.string.minibar_hint);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setTextColor(dark ? 0xFF9AA4B2 : 0xFF607D8B);
        hint.setPadding(dp(22), dp(4), dp(22), dp(10));
        root.addView(hint);

        scroll = new ScrollView(act);
        rows = new LinearLayout(act);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        buildRows();

        final AlertDialog dialog = new AlertDialog.Builder(act)
                .setTitle(R.string.set_minibar)
                .setView(root)
                .setPositiveButton(R.string.done, null)
                .setNeutralButton(R.string.minibar_default, null)
                .create();
        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface di) {
                stopAutoScroll();
                if (onClosed != null) onClosed.run();
            }
        });
        dialog.show();
        // Nút MẶC ĐỊNH không đóng hộp thoại: đặt lại rồi vẽ lại danh sách ngay trong hộp.
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                items = MiniBar.resetStandard(items);
                order.clear();
                order.addAll(MiniBar.standardOrder(items));
                shown.clear();
                shown.addAll(MiniBar.standardShown(items));
                persist();
                buildRows();
            }
        });
    }

    private void buildRows() {
        rows.removeAllViews();
        for (int i = 0; i < order.size(); i++) {
            rows.addView(makeRow(order.get(i)), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowPx));
        }
    }

    private View makeRow(final String code) {
        final int accent = dark ? 0xFF26A69A : 0xFF00796B;

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), 0, dp(14), 0);

        // Tay nắm ≡ (vùng chạm 48dp)
        ImageView handle = new ImageView(act);
        handle.setImageResource(R.drawable.ic_mn_handle);
        handle.setColorFilter(dark ? 0xFF78909C : 0xFF90A4AE);
        handle.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        handle.setPadding(dp(12), dp(12), dp(12), dp(12));
        handle.setContentDescription(nameOf(code));
        handle.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                View r = (View) v.getParent();
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        beginDrag(r, e.getRawY());
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (dragRow == r) {
                            lastRawY = e.getRawY();
                            applyDrag();
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (dragRow == r) endDrag();
                        return true;
                    default:
                        return true;
                }
            }
        });
        row.addView(handle, new LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.MATCH_PARENT));

        ImageView ic = new ImageView(act);
        int res = iconOf(code);
        if (res != 0) ic.setImageResource(res);
        ic.setColorFilter(accent);
        row.addView(ic, new LinearLayout.LayoutParams(dp(22), dp(22)));

        TextView name = new TextView(act);
        name.setText(nameOf(code));
        name.setAllCaps(true);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        name.setTextColor(dark ? 0xFFE6E6E6 : 0xFF212121);
        name.setSingleLine(true);
        name.setPadding(dp(14), 0, dp(8), 0);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final CheckBox cb = new CheckBox(act);
        cb.setChecked(shown.contains(code));
        cb.setButtonTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{0xFF009688, dark ? 0xFF9E9E9E : 0xFF757575}));
        cb.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                if (on) shown.add(code);
                else shown.remove(code);
                persist();
            }
        });
        row.addView(cb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cb.toggle();
            }
        });
        return row;
    }

    private String nameOf(String code) {
        switch (code) {
            case MiniBar.OPEN:
                return act.getString(R.string.mbs_open);
            case MiniBar.PASTE:
                return act.getString(R.string.mbs_paste);
            case MiniBar.COPY:
                return act.getString(R.string.mbs_copy);
            case MiniBar.UNDO:
                return act.getString(R.string.mbs_undo);
            case MiniBar.REDO:
                return act.getString(R.string.mbs_redo);
            case MiniBar.FIND:
                return act.getString(R.string.mbs_find);
            case MiniBar.LEFT:
                return act.getString(R.string.mbs_left);
            case MiniBar.SAVE:
                return act.getString(R.string.mbs_save);
            case MiniBar.RIGHT:
                return act.getString(R.string.mbs_right);
            case MiniBar.RUN:
                return act.getString(R.string.mbs_run);
            case MiniBar.CLOSE:
                return act.getString(R.string.mbs_close);
            case MiniBar.INDENT:
                return act.getString(R.string.pp_indent);
            case MiniBar.OUTDENT:
                return act.getString(R.string.pp_outdent);
            default:
                return code;
        }
    }

    private int iconOf(String code) {
        String n = MiniBar.defaultIcon(code);
        return n.isEmpty() ? 0 : act.getResources().getIdentifier(n, "drawable", act.getPackageName());
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Kéo thả
    // ---------------------------------------------------------------------------------------------------------------

    private void beginDrag(View row, float rawY) {
        dragRow = row;
        dragIndex = rows.indexOfChild(row);
        dragTarget = dragIndex;
        dragStartRawY = rawY;
        lastRawY = rawY;
        dragStartScroll = scroll.getScrollY();
        scroll.requestDisallowInterceptTouchEvent(true);   // kéo dọc trên tay nắm thì danh sách không được cuộn theo
        row.animate().cancel();
        row.setElevation(dp(8));
        GradientDrawable lift = new GradientDrawable();
        lift.setColor(dark ? 0xFF3A4048 : 0xFFE0F2F1);
        lift.setCornerRadius(dp(8));
        row.setBackground(lift);
        row.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        startAutoScroll();
    }

    /** Hàng đang kéo bám theo ngón tay; hàng nào nó đi qua thì trượt một bậc để nhường chỗ. */
    private void applyDrag() {
        if (dragRow == null) return;
        int n = rows.getChildCount();
        float dy = (lastRawY - dragStartRawY) + (scroll.getScrollY() - dragStartScroll);
        dy = Math.max(-dragIndex * (float) rowPx, Math.min((n - 1 - dragIndex) * (float) rowPx, dy));
        dragRow.setTranslationY(dy);
        float center = dragIndex * (float) rowPx + dy + rowPx / 2f;
        int target = DragMath.targetIndex(center, rowPx, n);
        if (target == dragTarget) return;
        dragTarget = target;
        for (int j = 0; j < n; j++) {
            if (j == dragIndex) continue;
            float want = 0f;
            if (dragIndex < dragTarget && j > dragIndex && j <= dragTarget) want = -rowPx;
            else if (dragTarget < dragIndex && j >= dragTarget && j < dragIndex) want = rowPx;
            rows.getChildAt(j).animate().translationY(want).setDuration(120).start();
        }
    }

    private void endDrag() {
        stopAutoScroll();
        final View row = dragRow;
        if (row == null) return;
        final int from = dragIndex;
        final int to = dragTarget;
        dragRow = null;
        row.animate().translationY((to - from) * (float) rowPx).setDuration(110).withEndAction(new Runnable() {
            @Override
            public void run() {
                if (from != to) {
                    DragMath.move(order, from, to);
                    persist();
                }
                buildRows();   // dựng lại đúng thứ tự mới: xóa hết dịch chuyển, độ nổi và nền của lúc kéo
            }
        }).start();
    }

    private final Runnable autoTick = new Runnable() {
        @Override
        public void run() {
            if (dragRow == null || !autoRunning) return;
            int[] loc = new int[2];
            scroll.getLocationOnScreen(loc);
            int step = DragMath.autoScroll(lastRawY, loc[1], loc[1] + scroll.getHeight(), dp(48), dp(12));
            if (step != 0) {
                int before = scroll.getScrollY();
                scroll.scrollBy(0, step);
                if (scroll.getScrollY() != before) applyDrag();
            }
            scroll.postOnAnimation(this);
        }
    };

    private void startAutoScroll() {
        if (autoRunning) return;
        autoRunning = true;
        scroll.postOnAnimation(autoTick);
    }

    private void stopAutoScroll() {
        autoRunning = false;
        if (scroll != null) scroll.removeCallbacks(autoTick);
    }
}
