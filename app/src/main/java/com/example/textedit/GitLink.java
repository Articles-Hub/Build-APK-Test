package com.example.textedit;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Một "liên kết" giữa một thư mục trên máy và một repo GitHub/GitLab (nhánh + thư mục con), kèm token truy cập.
 * Lưu trong SharedPreferences riêng tư của app (không sao lưu lên đám mây) dưới dạng JSON.
 */
final class GitLink {
    String id = "";
    String provider = GitApi.GITHUB;
    /** Địa chỉ máy chủ GitLab (GitHub bỏ trống). */
    String base = "";
    String repo = "";
    String branch = "main";
    /** Thư mục con trong repo ("" = gốc). */
    String prefix = "";
    String localDir = "";
    String token = "";
    /** Hỏi "có cập nhật lên repo không?" mỗi khi lưu file trong thư mục này. */
    boolean ask = true;
    long lastSync;

    static String newId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    boolean isGitlab() {
        return GitApi.GITLAB.equals(provider);
    }

    File dir() {
        return new File(localDir);
    }

    GitHost host() {
        return GitApi.host(provider, base, token);
    }

    /** Tên hiển thị: "chủ/repo · nhánh". */
    String title() {
        return repo + " · " + branch;
    }

    private static String canon(File f) {
        try {
            return f.getCanonicalPath();
        } catch (IOException e) {
            return f.getAbsolutePath();
        }
    }

    /** File (hoặc thư mục) nằm trong thư mục được liên kết. */
    boolean contains(File f) {
        if (f == null || localDir.isEmpty()) return false;
        String root = canon(dir());
        String p = canon(f);
        if (!root.endsWith(File.separator)) root += File.separator;
        return p.startsWith(root);
    }

    GitLink copy() {
        GitLink c = new GitLink();
        c.id = id;
        c.provider = provider;
        c.base = base;
        c.repo = repo;
        c.branch = branch;
        c.prefix = prefix;
        c.localDir = localDir;
        c.token = token;
        c.ask = ask;
        c.lastSync = lastSync;
        return c;
    }

    String toJson() {
        return "{\"id\":" + MiniJson.quote(id)
                + ",\"provider\":" + MiniJson.quote(provider)
                + ",\"base\":" + MiniJson.quote(base)
                + ",\"repo\":" + MiniJson.quote(repo)
                + ",\"branch\":" + MiniJson.quote(branch)
                + ",\"prefix\":" + MiniJson.quote(prefix)
                + ",\"dir\":" + MiniJson.quote(localDir)
                + ",\"token\":" + MiniJson.quote(token)
                + ",\"ask\":" + (ask ? "true" : "false")
                + ",\"last\":" + lastSync + "}";
    }

    /** Đọc một đối tượng đã parse; trả về null nếu thiếu trường bắt buộc hoặc giá trị không hợp lệ. */
    static GitLink fromJson(Object o) {
        if (!(o instanceof java.util.Map)) return null;
        GitLink l = new GitLink();
        l.id = MiniJson.str(MiniJson.get(o, "id"));
        l.provider = GitApi.GITLAB.equals(MiniJson.str(MiniJson.get(o, "provider"))) ? GitApi.GITLAB : GitApi.GITHUB;
        l.base = MiniJson.str(MiniJson.get(o, "base"));
        l.repo = MiniJson.str(MiniJson.get(o, "repo"));
        l.branch = MiniJson.str(MiniJson.get(o, "branch"));
        l.prefix = MiniJson.str(MiniJson.get(o, "prefix"));
        l.localDir = MiniJson.str(MiniJson.get(o, "dir"));
        l.token = MiniJson.str(MiniJson.get(o, "token"));
        Object ask = MiniJson.get(o, "ask");
        l.ask = !(ask instanceof Boolean) || (Boolean) ask;
        l.lastSync = MiniJson.num(MiniJson.get(o, "last"), 0);
        if (l.id.isEmpty() || l.localDir.isEmpty() || l.token.isEmpty()) return null;
        if (!GitApi.validRepo(l.provider, l.repo) || !GitApi.validBranch(l.branch)) return null;
        if (GitUtil.cleanPath(l.prefix) == null) return null;
        if (l.isGitlab() && GitApi.normalizeBase(l.base.isEmpty() ? GitApi.GITLAB_DEFAULT : l.base) == null) return null;
        return l;
    }

    static String encodeAll(List<GitLink> list) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i).toJson());
        }
        return sb.append(']').toString();
    }

    static List<GitLink> decodeAll(String s) {
        List<GitLink> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        try {
            for (Object o : MiniJson.arr(MiniJson.parse(s))) {
                GitLink l = fromJson(o);
                if (l != null) out.add(l);
            }
        } catch (MiniJson.JsonException e) {
            return new ArrayList<>();
        }
        return out;
    }
}
