package com.example.textedit;

import java.io.IOException;

/**
 * Lỗi khi nói chuyện với GitHub/GitLab. code = mã HTTP; 0 = lỗi mạng hoặc lỗi khác không có mã HTTP.
 * retryAfterSec > 0 khi máy chủ bảo chờ rồi thử lại (giới hạn tốc độ).
 */
final class GitException extends IOException {
    final int code;
    final int retryAfterSec;

    GitException(int code, String message) {
        this(code, message, 0);
    }

    GitException(int code, String message, int retryAfterSec) {
        super(message == null || message.isEmpty() ? "HTTP " + code : message);
        this.code = code;
        this.retryAfterSec = retryAfterSec;
    }

    /** Lỗi nặng khiến cả đợt phải dừng (mạng, sai token, hết quyền, bị giới hạn, máy chủ hỏng) — không thử tiếp file khác. */
    boolean fatal() {
        return code == 0 || code == 401 || code == 403 || code == 429 || code >= 500;
    }
}
