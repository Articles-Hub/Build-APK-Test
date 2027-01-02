package com.example.textedit;

import java.io.IOException;
import java.util.Collections;
import java.util.Map;

/** Tầng HTTP của bot, tách riêng để kiểm thử bằng máy chủ giả (không cần mạng). */
interface GitHttp {
    final class Resp {
        final int code;
        final byte[] body;
        /** Tên header viết thường -> giá trị đầu tiên. */
        final Map<String, String> headers;

        Resp(int code, byte[] body, Map<String, String> headers) {
            this.code = code;
            this.body = body == null ? new byte[0] : body;
            this.headers = headers == null ? Collections.<String, String>emptyMap() : headers;
        }

        String text() {
            try {
                return new String(body, "UTF-8");
            } catch (java.io.UnsupportedEncodingException e) {
                return "";
            }
        }

        String header(String name) {
            return headers.get(name.toLowerCase(java.util.Locale.US));
        }
    }

    Resp request(String method, String url, Map<String, String> headers, byte[] body) throws IOException;

    /** Ngắt mọi yêu cầu đang chạy và từ chối yêu cầu mới (dùng cho nút Dừng). */
    void abort();
}
