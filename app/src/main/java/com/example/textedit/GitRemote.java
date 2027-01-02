package com.example.textedit;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Một repo (nhánh + thư mục con tuỳ chọn) trên GitHub hoặc GitLab. Mọi đường dẫn ở đây là đường dẫn TƯƠNG ĐỐI so với
 * thư mục con (prefix); phần tiền tố được thêm/bớt bên trong. Các hàm chặn (blocking) — gọi từ luồng nền.
 */
interface GitRemote {
    /** Danh sách file hiện có trên remote: đường dẫn -> mã SHA blob. */
    final class Tree {
        final Map<String, String> files = new HashMap<>();
        /** API cắt bớt danh sách (repo quá lớn): không được coi file vắng mặt là "chưa có". */
        boolean truncated;
    }

    Tree tree() throws IOException;

    /**
     * Tạo hoặc ghi đè một file (mỗi lần một commit). known = mã SHA hiện có trên remote; "" = chắc chắn chưa có;
     * null = chưa biết (tự tra trước khi ghi).
     */
    void put(String path, byte[] data, String message, String known) throws IOException;

    /** Xoá một file (một commit). known như trên. Đã vắng mặt rồi thì coi như xong. */
    void delete(String path, String message, String known) throws IOException;

    /** Nghỉ tối thiểu giữa hai lần ghi (ms) để khỏi bị giới hạn tốc độ. */
    int pacingMs();

    /** Ngắt yêu cầu đang chạy; sau khi gọi, phiên này không dùng lại được. */
    void abort();

    /** Mô tả ngắn để hiện cho người dùng, ví dụ "owner/repo@main/notes". */
    String describe();
}
