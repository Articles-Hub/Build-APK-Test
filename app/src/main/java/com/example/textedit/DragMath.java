package com.example.textedit;

import java.util.List;

/** Phép tính cho danh sách kéo-thả đổi vị trí (hàng cao đều nhau). Lớp thuần Java nên kiểm thử được trên JVM. */
final class DragMath {

    private DragMath() { }

    /** Chỉ số hàng mà hàng đang kéo nên nằm ở, theo vị trí tâm của nó (tính từ đỉnh danh sách), luôn nằm trong [0, count-1]. */
    static int targetIndex(float centerY, float rowHeight, int count) {
        if (count <= 0 || rowHeight <= 0) return 0;
        int i = (int) Math.floor(centerY / rowHeight);
        return Math.max(0, Math.min(count - 1, i));
    }

    /** Chuyển phần tử ở from sang vị trí to (các phần tử giữa dồn lên hoặc xuống một bậc). Trả về true nếu có đổi. */
    static <T> boolean move(List<T> list, int from, int to) {
        if (from == to || from < 0 || to < 0 || from >= list.size() || to >= list.size()) return false;
        T x = list.remove(from);
        list.add(to, x);
        return true;
    }

    /**
     * Độ cuộn cần thêm (px mỗi khung hình) khi ngón tay kéo sát mép trên / dưới vùng nhìn thấy: âm là cuộn lên, dương là
     * cuộn xuống, 0 là không cuộn. Càng sát mép (hoặc ra ngoài) càng nhanh, tối đa maxStep.
     */
    static int autoScroll(float fingerY, float viewTop, float viewBottom, float zone, int maxStep) {
        if (zone <= 0 || viewBottom - viewTop < 2 * zone) return 0;
        if (fingerY < viewTop + zone) {
            float f = Math.min(1f, (viewTop + zone - fingerY) / zone);
            return -Math.max(1, Math.round(f * maxStep));
        }
        if (fingerY > viewBottom - zone) {
            float f = Math.min(1f, (fingerY - (viewBottom - zone)) / zone);
            return Math.max(1, Math.round(f * maxStep));
        }
        return 0;
    }
}
