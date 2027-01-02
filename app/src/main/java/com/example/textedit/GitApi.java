package com.example.textedit;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Nói chuyện với GitHub (REST "contents" + "git/trees") và GitLab (REST v4 "repository/files" + "repository/tree").
 * Mỗi lần ghi là một commit trên nhánh đã chọn. Bot chỉ ĐẨY lên (không kéo về, không xoá file lạ trên remote).
 */
final class GitApi {
    private GitApi() { }

    static final String GITHUB = "github";
    static final String GITLAB = "gitlab";
    static final String GITLAB_DEFAULT = "https://gitlab.com";
    private static final String GH_API = "https://api.github.com";
    private static final int MAX_REPO_PAGES = 5;
    private static final int MAX_TREE_PAGES = 100;

    static GitHost host(String provider, String base, String token) {
        return host(provider, base, token, new GitHttpImpl());
    }

    static GitHost host(String provider, String base, String token, GitHttp http) {
        if (GITLAB.equals(provider)) {
            String b = normalizeBase(base == null || base.isEmpty() ? GITLAB_DEFAULT : base);
            if (b == null) throw new IllegalArgumentException("bad server address");
            return new GitLabHost(b, token, http);
        }
        return new GitHubHost(token, http);
    }

    // ---------- kiểm tra dữ liệu người dùng nhập ----------

    /** Địa chỉ máy chủ GitLab: chỉ HTTPS, không tài khoản/mật khẩu trong URL. Trả về null nếu không hợp lệ. */
    static String normalizeBase(String s) {
        if (s == null) return null;
        s = s.trim();
        if (s.isEmpty()) return null;
        if (!s.contains("://")) s = "https://" + s;
        if (!s.regionMatches(true, 0, "https://", 0, 8)) return null;
        String rest = s.substring(8);
        while (rest.endsWith("/")) rest = rest.substring(0, rest.length() - 1);
        if (rest.toLowerCase(Locale.US).endsWith("/api/v4")) rest = rest.substring(0, rest.length() - 7);
        while (rest.endsWith("/")) rest = rest.substring(0, rest.length() - 1);
        if (rest.isEmpty()) return null;
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            if (c <= 32 || c == '?' || c == '#' || c == '@' || c == '\\' || c == 127) return null;
        }
        int slash = rest.indexOf('/');
        String hostPart = slash < 0 ? rest : rest.substring(0, slash);
        String tail = slash < 0 ? "" : rest.substring(slash);
        if (!hostPart.matches("[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?(:[0-9]{1,5})?")) return null;
        if (tail.contains("//")) return null;
        return "https://" + hostPart.toLowerCase(Locale.US) + tail;
    }

    private static boolean noDots(String[] parts) {
        for (String p : parts) {
            if (p.isEmpty() || p.equals(".") || p.equals("..")) return false;
        }
        return true;
    }

    /** "chủ/tên" của GitHub. */
    static boolean validGithubRepo(String s) {
        if (s == null || !s.matches("[A-Za-z0-9._-]+/[A-Za-z0-9._-]+")) return false;
        return noDots(s.split("/"));
    }

    /** "nhóm/[nhóm con/]dự-án" của GitLab. */
    static boolean validGitlabProject(String s) {
        if (s == null || !s.matches("[A-Za-z0-9._-]+(/[A-Za-z0-9._-]+)+")) return false;
        return noDots(s.split("/"));
    }

    static boolean validRepo(String provider, String s) {
        return GITLAB.equals(provider) ? validGitlabProject(s) : validGithubRepo(s);
    }

    /** Tên nhánh Git: quy tắc rút gọn, đủ an toàn để đưa vào URL và JSON. */
    static boolean validBranch(String b) {
        if (b == null || b.isEmpty() || b.length() > 200) return false;
        if (b.startsWith("/") || b.endsWith("/") || b.startsWith(".") || b.endsWith(".") || b.startsWith("-")) return false;
        if (b.contains("..") || b.contains("//") || b.contains("@{") || b.endsWith(".lock") || b.equals("@")) return false;
        for (int i = 0; i < b.length(); i++) {
            char c = b.charAt(i);
            if (c <= 32 || c == 127 || c == '~' || c == '^' || c == ':' || c == '?' || c == '*' || c == '[' || c == '\\') return false;
        }
        return true;
    }

    /** Tên repo mới (phần sau "chủ/"). */
    static boolean validNewRepoName(String s) {
        return s != null && s.length() <= 100 && s.matches("[A-Za-z0-9._-]+") && noDots(new String[]{s});
    }

    // ---------- lỗi ----------

    /** Đổi phản hồi lỗi HTTP thành GitException, kèm thời gian chờ nếu máy chủ yêu cầu. */
    static GitException error(String who, GitHttp.Resp r) {
        String msg = "";
        String raw = r.text();
        try {
            Object o = MiniJson.parse(raw);
            Object m = MiniJson.get(o, "message");
            if (m instanceof String) {
                msg = (String) m;
            } else if (m != null) {
                msg = String.valueOf(m);
            } else {
                msg = MiniJson.str(MiniJson.get(o, "error"));
            }
        } catch (MiniJson.JsonException e) {
            String t = raw.trim();
            if (!t.startsWith("<") && t.length() <= 200) msg = t;
        }
        if (msg.length() > 300) msg = msg.substring(0, 300);
        int retry = 0;
        String ra = r.header("retry-after");
        if (ra != null) {
            try {
                retry = Math.max(0, Integer.parseInt(ra.trim()));
            } catch (NumberFormatException ignored) {
                retry = 0;
            }
        }
        if (retry == 0) {
            String rem = r.header("x-ratelimit-remaining");
            if (rem == null) rem = r.header("ratelimit-remaining");
            String reset = r.header("x-ratelimit-reset");
            if (reset == null) reset = r.header("ratelimit-reset");
            if ("0".equals(rem == null ? null : rem.trim()) && reset != null) {
                try {
                    long wait = Long.parseLong(reset.trim()) - System.currentTimeMillis() / 1000L;
                    retry = (int) Math.max(1, Math.min(3600, wait));
                } catch (NumberFormatException ignored) {
                    retry = 0;
                }
            }
        }
        return new GitException(r.code, msg.isEmpty() ? who + " HTTP " + r.code : who + ": " + msg, retry);
    }

    private static IOException wrap(IOException e) {
        return e instanceof GitException ? e : new GitException(0, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
    }

    private static String seg(String path) {
        return GitUtil.pct(path, true);
    }

    private static String jsonBody(String... kv) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (kv[i + 1] == null) continue;
            if (sb.length() > 1) sb.append(',');
            sb.append(MiniJson.quote(kv[i])).append(':');
            String v = kv[i + 1];
            // giá trị bắt đầu bằng \u0001 là literal JSON thô (true/false/số)
            if (v.startsWith("\u0001")) sb.append(v.substring(1));
            else sb.append(MiniJson.quote(v));
        }
        return sb.append('}').toString();
    }

    private static String raw(boolean b) {
        return "\u0001" + (b ? "true" : "false");
    }

    private static String cleanPrefix(String prefix) {
        String p = GitUtil.cleanPath(prefix);
        if (p == null) throw new IllegalArgumentException("bad folder in repo");
        return p;
    }

    private static String relOf(String full, String prefix) {
        if (prefix.isEmpty()) return full;
        return full.startsWith(prefix + "/") ? full.substring(prefix.length() + 1) : null;
    }

    // ================= GitHub =================

    private static final class GitHubHost implements GitHost {
        final String token;
        final GitHttp http;

        GitHubHost(String token, GitHttp http) {
            this.token = token == null ? "" : token.trim();
            this.http = http;
        }

        Map<String, String> hdr(boolean json) {
            Map<String, String> h = new HashMap<>();
            h.put("Authorization", "Bearer " + token);
            h.put("Accept", "application/vnd.github+json");
            h.put("X-GitHub-Api-Version", "2022-11-28");
            if (json) h.put("Content-Type", "application/json; charset=utf-8");
            return h;
        }

        GitHttp.Resp call(String method, String url, byte[] body) throws IOException {
            try {
                return http.request(method, url, hdr(body != null), body);
            } catch (IOException e) {
                throw wrap(e);
            }
        }

        @Override
        public String verify() throws IOException {
            GitHttp.Resp r = call("GET", GH_API + "/user", null);
            if (r.code != 200) throw error("GitHub", r);
            try {
                return MiniJson.str(MiniJson.get(MiniJson.parse(r.text()), "login"));
            } catch (MiniJson.JsonException e) {
                throw new GitException(0, "GitHub: bad reply");
            }
        }

        @Override
        public List<Repo> repos() throws IOException {
            List<Repo> out = new ArrayList<>();
            for (int page = 1; page <= MAX_REPO_PAGES; page++) {
                GitHttp.Resp r = call("GET", GH_API + "/user/repos?per_page=100&sort=pushed&page=" + page
                        + "&affiliation=owner,collaborator,organization_member", null);
                if (r.code != 200) throw error("GitHub", r);
                List<Object> list;
                try {
                    list = MiniJson.arr(MiniJson.parse(r.text()));
                } catch (MiniJson.JsonException e) {
                    throw new GitException(0, "GitHub: bad reply");
                }
                for (Object o : list) {
                    String name = MiniJson.str(MiniJson.get(o, "full_name"));
                    if (name.isEmpty() || MiniJson.bool(MiniJson.get(o, "archived"))) continue;
                    Object perms = MiniJson.get(o, "permissions");
                    if (perms instanceof Map && !MiniJson.bool(MiniJson.get(perms, "push"))) continue;
                    out.add(new Repo(name, MiniJson.str(MiniJson.get(o, "default_branch")), MiniJson.bool(MiniJson.get(o, "private"))));
                }
                if (list.size() < 100) break;
            }
            return out;
        }

        @Override
        public Repo create(String name, boolean priv) throws IOException {
            if (!validNewRepoName(name)) throw new GitException(422, "bad repository name");
            String body = jsonBody("name", name, "private", raw(priv), "auto_init", raw(true), "description", "Created by TextEdit");
            GitHttp.Resp r = call("POST", GH_API + "/user/repos", GitUtil.utf8(body));
            if (r.code != 201) throw error("GitHub", r);
            try {
                Object o = MiniJson.parse(r.text());
                return new Repo(MiniJson.str(MiniJson.get(o, "full_name")), MiniJson.str(MiniJson.get(o, "default_branch")),
                        MiniJson.bool(MiniJson.get(o, "private")));
            } catch (MiniJson.JsonException e) {
                throw new GitException(0, "GitHub: bad reply");
            }
        }

        @Override
        public GitRemote remote(String repo, String branch, String prefix) {
            if (!validGithubRepo(repo) || !validBranch(branch)) throw new IllegalArgumentException("bad repo or branch");
            return new GitHubRemote(this, repo, branch, cleanPrefix(prefix));
        }

        @Override
        public String tokenUrl() {
            return "https://github.com/settings/tokens/new?scopes=repo&description=TextEdit";
        }

        @Override
        public void abort() {
            http.abort();
        }
    }

    private static final class GitHubRemote implements GitRemote {
        final GitHubHost h;
        final String repo;
        final String branch;
        final String prefix;

        GitHubRemote(GitHubHost h, String repo, String branch, String prefix) {
            this.h = h;
            this.repo = repo;
            this.branch = branch;
            this.prefix = prefix;
        }

        String repoUrl() {
            int i = repo.indexOf('/');
            return GH_API + "/repos/" + GitUtil.pct(repo.substring(0, i), false) + "/" + GitUtil.pct(repo.substring(i + 1), false);
        }

        String full(String rel) {
            return GitUtil.join(prefix, rel);
        }

        @Override
        public Tree tree() throws IOException {
            GitHttp.Resp r = h.call("GET", repoUrl() + "/git/trees/" + GitUtil.pct(branch, false) + "?recursive=1", null);
            Tree t = new Tree();
            if (r.code == 409) return t; // repo chưa có commit nào
            if (r.code != 200) throw error("GitHub", r);
            try {
                Object o = MiniJson.parse(r.text());
                t.truncated = MiniJson.bool(MiniJson.get(o, "truncated"));
                for (Object e : MiniJson.arr(MiniJson.get(o, "tree"))) {
                    if (!"blob".equals(MiniJson.str(MiniJson.get(e, "type")))) continue;
                    String rel = relOf(MiniJson.str(MiniJson.get(e, "path")), prefix);
                    String sha = MiniJson.str(MiniJson.get(e, "sha"));
                    if (rel != null && !rel.isEmpty() && !sha.isEmpty()) t.files.put(rel, sha);
                }
            } catch (MiniJson.JsonException e) {
                throw new GitException(0, "GitHub: bad reply");
            }
            return t;
        }

        /** Mã SHA hiện tại của file trên nhánh; "" nếu chưa có. */
        String currentSha(String rel) throws IOException {
            GitHttp.Resp r = h.call("GET", repoUrl() + "/contents/" + seg(full(rel)) + "?ref=" + GitUtil.pct(branch, false), null);
            if (r.code == 404) return "";
            if (r.code != 200) throw error("GitHub", r);
            try {
                Object o = MiniJson.parse(r.text());
                if (o instanceof List) throw new GitException(422, "GitHub: " + rel + " is a folder on the repository");
                return MiniJson.str(MiniJson.get(o, "sha"));
            } catch (MiniJson.JsonException e) {
                throw new GitException(0, "GitHub: bad reply");
            }
        }

        @Override
        public void put(String path, byte[] data, String message, String known) throws IOException {
            String sha = known == null ? currentSha(path) : known;
            String body = jsonBody("message", message, "content", GitUtil.base64(data), "branch", branch,
                    "sha", sha.isEmpty() ? null : sha);
            GitHttp.Resp r = h.call("PUT", repoUrl() + "/contents/" + seg(full(path)), GitUtil.utf8(body));
            if (r.code == 200 || r.code == 201) return;
            throw error("GitHub", r);
        }

        @Override
        public void delete(String path, String message, String known) throws IOException {
            String sha = known == null ? currentSha(path) : known;
            if (sha.isEmpty()) return; // đã vắng mặt
            String body = jsonBody("message", message, "sha", sha, "branch", branch);
            GitHttp.Resp r = h.call("DELETE", repoUrl() + "/contents/" + seg(full(path)), GitUtil.utf8(body));
            if (r.code == 200 || r.code == 404) return;
            throw error("GitHub", r);
        }

        @Override
        public int pacingMs() {
            return 1000;
        }

        @Override
        public void abort() {
            h.abort();
        }

        @Override
        public String describe() {
            return repo + "@" + branch + (prefix.isEmpty() ? "" : "/" + prefix);
        }
    }

    // ================= GitLab =================

    private static final class GitLabHost implements GitHost {
        final String base;
        final String token;
        final GitHttp http;

        GitLabHost(String base, String token, GitHttp http) {
            this.base = base;
            this.token = token == null ? "" : token.trim();
            this.http = http;
        }

        String api() {
            return base + "/api/v4";
        }

        Map<String, String> hdr(boolean json) {
            Map<String, String> h = new HashMap<>();
            h.put("PRIVATE-TOKEN", token);
            h.put("Accept", "application/json");
            if (json) h.put("Content-Type", "application/json; charset=utf-8");
            return h;
        }

        GitHttp.Resp call(String method, String url, byte[] body) throws IOException {
            try {
                return http.request(method, url, hdr(body != null), body);
            } catch (IOException e) {
                throw wrap(e);
            }
        }

        @Override
        public String verify() throws IOException {
            GitHttp.Resp r = call("GET", api() + "/user", null);
            if (r.code != 200) throw error("GitLab", r);
            try {
                return MiniJson.str(MiniJson.get(MiniJson.parse(r.text()), "username"));
            } catch (MiniJson.JsonException e) {
                throw new GitException(0, "GitLab: bad reply");
            }
        }

        @Override
        public List<Repo> repos() throws IOException {
            List<Repo> out = new ArrayList<>();
            int page = 1;
            for (int n = 0; n < MAX_REPO_PAGES; n++) {
                GitHttp.Resp r = call("GET", api() + "/projects?membership=true&simple=true&archived=false&per_page=100"
                        + "&order_by=last_activity_at&min_access_level=30&page=" + page, null);
                if (r.code != 200) throw error("GitLab", r);
                try {
                    for (Object o : MiniJson.arr(MiniJson.parse(r.text()))) {
                        String name = MiniJson.str(MiniJson.get(o, "path_with_namespace"));
                        if (name.isEmpty()) continue;
                        String vis = MiniJson.str(MiniJson.get(o, "visibility"));
                        out.add(new Repo(name, MiniJson.str(MiniJson.get(o, "default_branch")), !"public".equals(vis)));
                    }
                } catch (MiniJson.JsonException e) {
                    throw new GitException(0, "GitLab: bad reply");
                }
                String next = r.header("x-next-page");
                if (next == null || next.trim().isEmpty()) break;
                try {
                    page = Integer.parseInt(next.trim());
                } catch (NumberFormatException e) {
                    break;
                }
            }
            return out;
        }

        @Override
        public Repo create(String name, boolean priv) throws IOException {
            if (!validNewRepoName(name)) throw new GitException(422, "bad repository name");
            String body = jsonBody("name", name, "path", name, "visibility", priv ? "private" : "public",
                    "initialize_with_readme", raw(true));
            GitHttp.Resp r = call("POST", api() + "/projects", GitUtil.utf8(body));
            if (r.code != 201) throw error("GitLab", r);
            try {
                Object o = MiniJson.parse(r.text());
                return new Repo(MiniJson.str(MiniJson.get(o, "path_with_namespace")), MiniJson.str(MiniJson.get(o, "default_branch")),
                        !"public".equals(MiniJson.str(MiniJson.get(o, "visibility"))));
            } catch (MiniJson.JsonException e) {
                throw new GitException(0, "GitLab: bad reply");
            }
        }

        @Override
        public GitRemote remote(String repo, String branch, String prefix) {
            if (!validGitlabProject(repo) || !validBranch(branch)) throw new IllegalArgumentException("bad project or branch");
            return new GitLabRemote(this, repo, branch, cleanPrefix(prefix));
        }

        @Override
        public String tokenUrl() {
            return base + "/-/user_settings/personal_access_tokens?name=TextEdit&scopes=api";
        }

        @Override
        public void abort() {
            http.abort();
        }
    }

    private static final class GitLabRemote implements GitRemote {
        final GitLabHost h;
        final String project;
        final String branch;
        final String prefix;

        GitLabRemote(GitLabHost h, String project, String branch, String prefix) {
            this.h = h;
            this.project = project;
            this.branch = branch;
            this.prefix = prefix;
        }

        String projectUrl() {
            return h.api() + "/projects/" + GitUtil.pct(project, false);
        }

        String fileUrl(String rel) {
            return projectUrl() + "/repository/files/" + GitUtil.pct(GitUtil.join(prefix, rel), false);
        }

        @Override
        public Tree tree() throws IOException {
            Tree t = new Tree();
            int page = 1;
            for (int n = 0; n < MAX_TREE_PAGES; n++) {
                GitHttp.Resp r = h.call("GET", projectUrl() + "/repository/tree?recursive=true&per_page=100&ref="
                        + GitUtil.pct(branch, false) + "&page=" + page, null);
                if (r.code != 200) throw error("GitLab", r);
                try {
                    for (Object e : MiniJson.arr(MiniJson.parse(r.text()))) {
                        if (!"blob".equals(MiniJson.str(MiniJson.get(e, "type")))) continue;
                        String rel = relOf(MiniJson.str(MiniJson.get(e, "path")), prefix);
                        String sha = MiniJson.str(MiniJson.get(e, "id"));
                        if (rel != null && !rel.isEmpty() && !sha.isEmpty()) t.files.put(rel, sha);
                    }
                } catch (MiniJson.JsonException e) {
                    throw new GitException(0, "GitLab: bad reply");
                }
                String next = r.header("x-next-page");
                if (next == null || next.trim().isEmpty()) return t;
                try {
                    page = Integer.parseInt(next.trim());
                } catch (NumberFormatException e) {
                    return t;
                }
            }
            t.truncated = true;
            return t;
        }

        private static boolean says(GitHttp.Resp r, String... needles) {
            String t = r.text().toLowerCase(Locale.US).replace('\u2019', '\'');
            for (String n : needles) {
                if (t.contains(n)) return true;
            }
            return false;
        }

        @Override
        public void put(String path, byte[] data, String message, String known) throws IOException {
            String body = jsonBody("branch", branch, "content", GitUtil.base64(data), "encoding", "base64", "commit_message", message);
            byte[] b = GitUtil.utf8(body);
            String method = "".equals(known) ? "POST" : "PUT";
            GitHttp.Resp r = h.call(method, fileUrl(path), b);
            if (r.code == 400 && method.equals("PUT") && says(r, "doesn't exist", "does not exist")) {
                r = h.call("POST", fileUrl(path), b);
            } else if (r.code == 400 && method.equals("POST") && says(r, "already exists")) {
                r = h.call("PUT", fileUrl(path), b);
            }
            if (r.code == 200 || r.code == 201) return;
            throw error("GitLab", r);
        }

        @Override
        public void delete(String path, String message, String known) throws IOException {
            if ("".equals(known)) return; // đã vắng mặt
            GitHttp.Resp r = h.call("DELETE", fileUrl(path) + "?branch=" + GitUtil.pct(branch, false)
                    + "&commit_message=" + GitUtil.pct(message, false), null);
            if (r.code == 204 || r.code == 200 || r.code == 404) return;
            if (r.code == 400 && says(r, "doesn't exist", "does not exist")) return;
            throw error("GitLab", r);
        }

        @Override
        public int pacingMs() {
            return 250;
        }

        @Override
        public void abort() {
            h.abort();
        }

        @Override
        public String describe() {
            return project + "@" + branch + (prefix.isEmpty() ? "" : "/" + prefix);
        }
    }
}
