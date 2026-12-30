package com.example.textedit;

/**
 * Quy tắc hỏi cập nhật tự động khi vào app (thuần Java nên kiểm thử được, không đụng tới Android).
 *
 * <ul>
 *   <li>Mỗi lần vào app (hoặc quay lại app) có bản mới hơn là hỏi: "Cập nhật" tải và cài đè tại chỗ; "Để sau" thì
 *       lần vào app kế tiếp hỏi lại.</li>
 *   <li>Cùng một bản mới bị "Để sau" đủ {@link #MAX_DECLINES} lần thì thôi hỏi tự động (vẫn cập nhật tay được ở
 *       Giới thiệu / Cài đặt).</li>
 *   <li>Có bản MỚI HƠN bản đã từ chối thì đếm lại từ đầu.</li>
 *   <li>Hai lần kiểm tra tự động cách nhau ít nhất {@link #MIN_GAP_MS} để không dồn dập khi chuyển qua lại giữa các
 *       app, và để khỏi chạm giới hạn lượt gọi API của GitHub.</li>
 * </ul>
 */
final class UpdatePolicy {

    /** Số lần "Để sau" cho một bản trước khi app thôi hỏi (yêu cầu: khoảng 7–15 lần). */
    static final int MAX_DECLINES = 10;
    /** Khoảng cách tối thiểu giữa hai lần kiểm tra tự động (mili giây). */
    static final long MIN_GAP_MS = 3 * 60 * 1000L;

    private int declinedFor;   // số hiệu bản (versionCode) đang được đếm các lần từ chối
    private int declines;      // đã "Để sau" bao nhiêu lần cho bản đó
    private long lastCheck;    // thời điểm kiểm tra tự động gần nhất

    UpdatePolicy(int declinedFor, int declines, long lastCheck) {
        this.declinedFor = declinedFor;
        this.declines = Math.max(0, declines);
        this.lastCheck = lastCheck;
    }

    int declinedFor() {
        return declinedFor;
    }

    int declines() {
        return declines;
    }

    long lastCheck() {
        return lastCheck;
    }

    /** Đã đủ lâu kể từ lần kiểm tra trước chưa (đồng hồ bị chỉnh lùi thì coi như đủ lâu). */
    boolean due(long now) {
        return lastCheck <= 0 || now < lastCheck || now - lastCheck >= MIN_GAP_MS;
    }

    void markChecked(long now) {
        lastCheck = now;
    }

    /** Biết bản mới nhất trên GitHub là remote, máy đang chạy local: có nên hiện bảng cập nhật không. */
    boolean shouldAsk(int remote, int local) {
        if (remote <= 0 || remote <= local) return false;
        if (remote != declinedFor) return true;   // bản mới hơn (hoặc khác) bản đã từ chối: hỏi lại từ đầu
        return declines < MAX_DECLINES;
    }

    /** Số lần nhắc CÒN LẠI sau lần hỏi hiện tại nếu người dùng lại bấm "Để sau" (0 = đây là lần nhắc cuối). */
    int remindersAfterThis(int remote) {
        int used = remote == declinedFor ? declines : 0;
        return Math.max(0, MAX_DECLINES - used - 1);
    }

    /** Người dùng bấm "Để sau" (hoặc đóng bảng) cho bản remote. */
    void declined(int remote) {
        if (remote != declinedFor) {
            declinedFor = remote;
            declines = 0;
        }
        declines++;
    }
}
