package com.example.textedit;

import java.io.IOException;
import java.util.List;

/** Một tài khoản GitHub hoặc GitLab (đã có token): kiểm tra token, liệt kê / tạo repo, mở một repo để đẩy file. */
interface GitHost {
    final class Repo {
        /** GitHub: "chủ/tên"; GitLab: "nhóm/.../tên". */
        final String name;
        final String branch;
        final boolean priv;

        Repo(String name, String branch, boolean priv) {
            this.name = name;
            this.branch = branch == null || branch.isEmpty() ? "main" : branch;
            this.priv = priv;
        }
    }

    /** Kiểm tra token và trả về tên đăng nhập. */
    String verify() throws IOException;

    /** Các repo mà token được phép ghi. */
    List<Repo> repos() throws IOException;

    /** Tạo repo mới (có sẵn README để nhánh mặc định tồn tại). */
    Repo create(String name, boolean priv) throws IOException;

    GitRemote remote(String repo, String branch, String prefix);

    /** Địa chỉ trang tạo token đã điền sẵn tên và quyền. */
    String tokenUrl();

    void abort();
}
