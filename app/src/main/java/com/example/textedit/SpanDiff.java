package com.example.textedit;

import java.util.HashMap;

/**
 * So khớp các span màu đang gắn trong văn bản với các token mới, để chỉ gỡ/gắn phần khác nhau.
 * Gắn hay gỡ span trên Editable đều phát sự kiện cho TextView, nên làm lại cả nghìn span mỗi lần cuộn
 * hoặc gõ chữ sẽ gây giật; còn so khớp thì chỉ đụng tới vài chục span thay đổi.
 */
final class SpanDiff {

    private SpanDiff() { }

    private static long key(int start, int end) {
        return ((long) start << 32) | (end & 0xFFFFFFFFL);
    }

    /**
     * @param exStart,exEnd,exColor  các span đang có (vị trí hiện tại, đã tự xê dịch theo văn bản)
     * @param wantStart,wantEnd,wantColor  các token cần có
     * @param keep  (ra) keep[i] = true nếu span đang có thứ i vẫn đúng và được giữ
     * @param add   (ra) add[j] = true nếu token thứ j cần gắn span mới
     */
    static void diff(int[] exStart, int[] exEnd, int[] exColor, int exN,
                     int[] wantStart, int[] wantEnd, int[] wantColor, int wantN,
                     boolean[] keep, boolean[] add) {
        HashMap<Long, Integer> byRange = new HashMap<>(Math.max(16, exN * 2));
        for (int i = 0; i < exN; i++) {
            keep[i] = false;
            if (exStart[i] < 0 || exEnd[i] <= exStart[i]) continue; // span đã bị gỡ hoặc rỗng
            Long k = key(exStart[i], exEnd[i]);
            if (!byRange.containsKey(k)) byRange.put(k, i); // trùng vị trí: chỉ giữ cái đầu
        }
        for (int j = 0; j < wantN; j++) {
            add[j] = true;
            Integer i = byRange.get(key(wantStart[j], wantEnd[j]));
            if (i != null && !keep[i] && exColor[i] == wantColor[j]) {
                keep[i] = true;
                add[j] = false;
            }
        }
    }
}
