package com.example.textedit;

import java.util.Arrays;

/**
 * Lập kế hoạch gắn/gỡ span màu theo thứ tự rẻ nhất cho SpannableStringBuilder.
 *
 * Vì sao phải có thứ tự: SpannableStringBuilder giữ mọi span trong một mảng xếp theo vị trí đầu và sau MỖI lần
 * setSpan/removeSpan nó dựng lại chỉ mục của tất cả span đứng sau vị trí vừa đổi (mỗi span một lần put vào bảng băm có
 * đóng hộp Integer). Gỡ một span ở ĐẦU mảng hay chèn một span trước các span khác tốn công tỉ lệ với số span đứng sau; gỡ
 * hoặc thêm ở CUỐI mảng thì gần như miễn phí. Bản cũ gỡ hàng trăm span theo thứ tự xuôi rồi gắn hàng trăm span khác ngay
 * trong một lần gọi, nên một cú vuốt qua nửa màn hình chặn luồng giao diện 30–60 ms: đúng chỗ người dùng thấy "giật khi nạp màu".
 *
 * Hai kiểu thứ tự (việc thực thi được HighlightController chia nhỏ theo khung hình nên mỗi khung chỉ tốn vài ms):
 * - Cuộn từ từ (đa số span được giữ): gỡ span cũ đang chồng lên vùng nhìn thấy, gắn token đang nhìn thấy (nếu còn thiếu), gỡ các
 *   span cũ ở xa theo vị trí giảm dần (khi mảng còn ít span nhất nên mỗi lần gỡ rẻ nhất), rồi mới gắn phần đệm bên dưới và bên trên
 *   để lần cuộn sau không lộ chữ trắng.
 * - Nhảy xa / đổi cả tập token (quá nửa span cũ bị bỏ): gỡ HẾT trước, theo vị trí giảm dần — gỡ từ cuối mảng về đầu gần như
 *   miễn phí — rồi gắn vào mảng đã (gần) trống, cũng chỉ là nối đuôi. Gắn trước rồi mới gỡ sẽ khiến mỗi lần gỡ/chèn phải dựng
 *   lại chỉ mục của cả loạt span vừa gắn.
 * Cả hai kiểu đều đổi sang "gỡ hết trước" khi tổng số span sắp vượt trần. Lớp này là Java thuần để kiểm thử được bằng JVM.
 */
final class SlicePlanner {

    private SlicePlanner() { }

    /** Mã thao tác: +(j+1) = gắn token thứ j; -(i+1) = gỡ span thứ i trong danh sách đang có. */
    static int addOp(int j) {
        return j + 1;
    }

    static int removeOp(int i) {
        return -(i + 1);
    }

    static boolean isAdd(int op) {
        return op > 0;
    }

    static int indexOf(int op) {
        return op > 0 ? op - 1 : -op - 1;
    }

    private static final int NEAR = 0;
    private static final int FAR = 1;
    private static final int ANY = 2;

    /**
     * @param exS,exE,exC   các span đang có (vị trí hiện tại; exS < 0 = đã rời văn bản, bỏ qua)
     * @param wnS,wnE,wnC   các token cần có, đã xếp theo vị trí tăng dần, không chồng nhau
     * @param visFrom,visTo khoảng ký tự đang nhìn thấy [visFrom, visTo)
     * @param hardCap       tổng số span tối đa được phép tồn tại trong lúc thực thi kế hoạch
     * @param keep,add      mảng tạm (độ dài >= exN / wn); sau khi gọi: span nào giữ, token nào cần gắn
     * @param ops           (ra) các thao tác theo thứ tự thực thi, độ dài >= exN + wn
     * @param tmp           mảng tạm độ dài >= exN
     * @return số thao tác trong ops
     */
    static int plan(int[] exS, int[] exE, int[] exC, int exN,
                    int[] wnS, int[] wnE, int[] wnC, int wn,
                    int visFrom, int visTo, int hardCap,
                    boolean[] keep, boolean[] add, int[] ops, long[] tmp) {
        SpanDiff.diff(exS, exE, exC, exN, wnS, wnE, wnC, wn, keep, add);

        int live = 0;
        int kept = 0;
        int addAll = 0;
        for (int i = 0; i < exN; i++) {
            if (exS[i] >= 0) live++;
            if (keep[i]) kept++;
        }
        for (int j = 0; j < wn; j++) if (add[j]) addAll++;
        int removeAll = live - kept;
        boolean removeFirst = kept * 2 < live
                || live - removeAll + addAll > hardCap
                || live + addAll > hardCap * 2;

        int n = 0;
        if (removeFirst) {
            n = emitRemovals(exS, exE, exN, keep, visFrom, visTo, ANY, ops, n, tmp);
        } else {
            n = emitRemovals(exS, exE, exN, keep, visFrom, visTo, NEAR, ops, n, tmp);
        }

        // Token đang nhìn thấy (vị trí tăng dần) ...
        for (int j = 0; j < wn; j++) {
            if (add[j] && wnE[j] > visFrom && wnS[j] < visTo) ops[n++] = addOp(j);
        }
        // ... rồi dọn span xa (nếu chưa dọn) ...
        if (!removeFirst) n = emitRemovals(exS, exE, exN, keep, visFrom, visTo, FAR, ops, n, tmp);
        // ... rồi phần đệm: bên dưới, bên trên.
        for (int j = 0; j < wn; j++) {
            if (add[j] && wnS[j] >= visTo) ops[n++] = addOp(j);
        }
        for (int j = 0; j < wn; j++) {
            if (add[j] && wnE[j] <= visFrom) ops[n++] = addOp(j);
        }
        return n;
    }

    /** Ghi các thao tác gỡ (nhóm gần = đang giao với vùng nhìn thấy, nhóm xa, hoặc cả hai) theo vị trí đầu giảm dần. */
    private static int emitRemovals(int[] exS, int[] exE, int exN, boolean[] keep, int visFrom, int visTo,
                                    int group, int[] ops, int n, long[] tmp) {
        int k = 0;
        for (int i = 0; i < exN; i++) {
            if (keep[i] || exS[i] < 0) continue;
            if (group != ANY) {
                boolean overlaps = exE[i] > visFrom && exS[i] < visTo;
                if (overlaps != (group == NEAR)) continue;
            }
            tmp[k++] = ((long) exS[i] << 32) | (i & 0xFFFFFFFFL);
        }
        Arrays.sort(tmp, 0, k);
        for (int q = k - 1; q >= 0; q--) ops[n++] = removeOp((int) (tmp[q] & 0xFFFFFFFFL));
        return n;
    }

    /**
     * Giữ tối đa cap token quanh vùng nhìn thấy: toàn bộ token nhìn thấy luôn được giữ (kể cả khi vượt cap), phần còn
     * lại của cap chia khoảng 1/3 cho phía trên, 2/3 cho phía dưới (cuộn xuống thường gặp hơn). Token nằm trong mảng
     * theo vị trí tăng dần; trả về {đầu, cuối} (cuối không gồm) của đoạn được giữ.
     */
    static void trim(int[] wnS, int[] wnE, int wn, int visFrom, int visTo, int cap, int[] outRange) {
        int v0 = lowerByEnd(wnE, wn, visFrom);   // token đầu tiên kết thúc sau visFrom
        int v1 = lowerByStart(wnS, wn, visTo);   // token đầu tiên bắt đầu từ visTo trở đi
        if (v1 < v0) v1 = v0;
        if (wn <= cap) {
            outRange[0] = 0;
            outRange[1] = wn;
            return;
        }
        int budget = Math.max(0, cap - (v1 - v0));
        int upAvail = v0;
        int downAvail = wn - v1;
        int up = Math.min(upAvail, budget / 3);
        int down = Math.min(downAvail, budget - up);
        if (down < budget - up) up = Math.min(upAvail, budget - down); // phía dưới hết chỗ: dành phần dư cho phía trên
        outRange[0] = v0 - up;
        outRange[1] = v1 + down;
    }

    private static int lowerByEnd(int[] e, int n, int pos) {
        int lo = 0;
        int hi = n;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (e[mid] > pos) hi = mid;
            else lo = mid + 1;
        }
        return lo;
    }

    private static int lowerByStart(int[] s, int n, int pos) {
        int lo = 0;
        int hi = n;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (s[mid] >= pos) hi = mid;
            else lo = mid + 1;
        }
        return lo;
    }
}
