package com.example.textedit;

import java.io.IOException;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Máy chủ GitHub / GitLab giả chạy trong bộ nhớ (không cần mạng) để kiểm thử con bot. */
final class Fakes {
    interface Hook {
        /** Trả về {mã, retryAfter} để giả lỗi, null để cho qua. Được phép ném IOException (lỗi mạng) hoặc chặn chờ. */
        int[] on(String method, String path) throws IOException;
    }

    static String b64(byte[] d) {
        return java.util.Base64.getEncoder().encodeToString(d);
    }

    static byte[] unb64(String s) {
        return java.util.Base64.getMimeDecoder().decode(s);
    }

    static String dec(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static Map<String, String> query(String q) {
        Map<String, String> m = new HashMap<>();
        if (q == null || q.isEmpty()) return m;
        for (String kv : q.split("&")) {
            int i = kv.indexOf('=');
            m.put(dec(i < 0 ? kv : kv.substring(0, i)), i < 0 ? "" : dec(kv.substring(i + 1)));
        }
        return m;
    }

    static GitHttp.Resp json(int code, String body, String... hdr) {
        Map<String, String> h = new HashMap<>();
        for (int i = 0; i + 1 < hdr.length; i += 2) h.put(hdr[i].toLowerCase(), hdr[i + 1]);
        return new GitHttp.Resp(code, GitUtil.utf8(body), h);
    }

    static String msg(String m) {
        return "{\"message\":" + MiniJson.quote(m) + "}";
    }

    abstract static class Fake implements GitHttp {
        final Map<String, byte[]> files = new TreeMap<>();
        boolean empty;
        String token = "tok";
        String branch = "main";
        final List<String> log = Collections.synchronizedList(new ArrayList<String>());
        final List<String> messages = Collections.synchronizedList(new ArrayList<String>());
        volatile boolean aborted;
        volatile Hook hook;
        volatile int commits;
        final CountDownLatch released = new CountDownLatch(1);
        final List<Map<String, String>> seenHeaders = Collections.synchronizedList(new ArrayList<Map<String, String>>());

        abstract int prefixLen();

        abstract boolean authOk(Map<String, String> headers);

        abstract Resp handle(String m, String path, String query, byte[] body) throws Exception;

        @Override
        public void abort() {
            aborted = true;
            released.countDown();
        }

        @Override
        public Resp request(String method, String url, Map<String, String> headers, byte[] body) throws IOException {
            if (aborted) throw new IOException("aborted");
            log.add(method + " " + url);
            seenHeaders.add(headers);
            if (!authOk(headers)) return json(401, msg("Bad credentials"));
            String rest = url.substring(prefixLen());
            String path = rest, q = "";
            int i = rest.indexOf('?');
            if (i >= 0) {
                path = rest.substring(0, i);
                q = rest.substring(i + 1);
            }
            Hook h = hook;
            if (h != null) {
                int[] f = h.on(method, path);
                if (aborted) throw new IOException("aborted");
                if (f != null) return f[1] > 0 ? json(f[0], msg("injected " + f[0]), "Retry-After", String.valueOf(f[1])) : json(f[0], msg("injected " + f[0]));
            }
            try {
                return handle(method, path, q, body);
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        int countLog(String prefix) {
            int n = 0;
            synchronized (log) {
                for (String l : log) {
                    if (l.startsWith(prefix)) n++;
                }
            }
            return n;
        }
    }

    // ---------------- GitHub ----------------

    static final class FakeGh extends Fake {
        final String repoFull = "tester/notes";
        final List<String> repoJson = new ArrayList<>();
        final List<String> created = new ArrayList<>();
        private static final Pattern TREE = Pattern.compile("^/repos/([^/]+)/([^/]+)/git/trees/(.+)$");
        private static final Pattern CONT = Pattern.compile("^/repos/([^/]+)/([^/]+)/contents/(.+)$");

        @Override
        int prefixLen() {
            return "https://api.github.com".length();
        }

        @Override
        boolean authOk(Map<String, String> h) {
            return ("Bearer " + token).equals(h.get("Authorization"));
        }

        String treeJson(boolean truncated) {
            StringBuilder sb = new StringBuilder("{\"sha\":\"root\",\"tree\":[");
            boolean first = true;
            java.util.Set<String> dirs = new java.util.TreeSet<>();
            for (String p : files.keySet()) {
                int i = p.indexOf('/');
                while (i >= 0) {
                    dirs.add(p.substring(0, i));
                    i = p.indexOf('/', i + 1);
                }
            }
            for (String d : dirs) {
                if (!first) sb.append(',');
                first = false;
                sb.append("{\"path\":").append(MiniJson.quote(d)).append(",\"mode\":\"040000\",\"type\":\"tree\",\"sha\":\"t").append(d.hashCode()).append("\"}");
            }
            for (Map.Entry<String, byte[]> e : files.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                sb.append("{\"path\":").append(MiniJson.quote(e.getKey())).append(",\"mode\":\"100644\",\"type\":\"blob\",\"sha\":\"")
                        .append(GitUtil.blobSha(e.getValue())).append("\",\"size\":").append(e.getValue().length).append('}');
            }
            return sb.append("],\"truncated\":").append(truncated).append('}').toString();
        }

        boolean truncateTree;

        @Override
        Resp handle(String m, String path, String query, byte[] body) throws Exception {
            if (path.equals("/user") && m.equals("GET")) return json(200, "{\"login\":\"tester\"}");
            if (path.equals("/user/repos")) {
                if (m.equals("GET")) {
                    int page = Integer.parseInt(query(query).getOrDefault("page", "1"));
                    StringBuilder sb = new StringBuilder("[");
                    int from = (page - 1) * 100, to = Math.min(repoJson.size(), page * 100);
                    for (int i = from; i < to; i++) {
                        if (i > from) sb.append(',');
                        sb.append(repoJson.get(i));
                    }
                    return json(200, sb.append(']').toString());
                }
                if (m.equals("POST")) {
                    Map<String, Object> b = MiniJson.obj(MiniJson.parse(new String(body, "UTF-8")));
                    String name = MiniJson.str(b.get("name"));
                    if (created.contains(name)) return json(422, "{\"message\":\"Repository creation failed.\",\"errors\":[{\"message\":\"name already exists on this account\"}]}");
                    created.add(name);
                    boolean priv = MiniJson.bool(b.get("private"));
                    return json(201, "{\"full_name\":\"tester/" + name + "\",\"default_branch\":\"main\",\"private\":" + priv + "}");
                }
            }
            Matcher t = TREE.matcher(path);
            if (t.matches() && m.equals("GET")) {
                if (!(dec(t.group(1)) + "/" + dec(t.group(2))).equals(repoFull)) return json(404, msg("Not Found"));
                if (empty) return json(409, msg("Git Repository is empty."));
                if (!dec(t.group(3)).equals(branch)) return json(404, msg("Not Found"));
                return json(200, treeJson(truncateTree));
            }
            Matcher c = CONT.matcher(path);
            if (c.matches()) {
                if (!(dec(c.group(1)) + "/" + dec(c.group(2))).equals(repoFull)) return json(404, msg("Not Found"));
                String p = dec(c.group(3));
                if (m.equals("GET")) {
                    if (files.containsKey(p)) return json(200, "{\"type\":\"file\",\"path\":" + MiniJson.quote(p) + ",\"sha\":\"" + GitUtil.blobSha(files.get(p)) + "\"}");
                    for (String f : files.keySet()) {
                        if (f.startsWith(p + "/")) return json(200, "[{\"type\":\"file\"}]");
                    }
                    return json(404, msg("Not Found"));
                }
                Map<String, Object> b = MiniJson.obj(MiniJson.parse(new String(body, "UTF-8")));
                String sha = MiniJson.str(b.get("sha"));
                String br = MiniJson.str(b.get("branch"));
                if (!empty && !br.equals(branch)) return json(422, msg("Branch " + br + " not found"));
                boolean exists = files.containsKey(p);
                if (m.equals("PUT")) {
                    if (exists) {
                        if (sha.isEmpty()) return json(422, msg("Invalid request.\n\n\"sha\" wasn't supplied."));
                        if (!sha.equals(GitUtil.blobSha(files.get(p)))) return json(409, msg(p + " does not match " + sha));
                    } else if (!sha.isEmpty()) {
                        return json(422, msg("sha given but file does not exist"));
                    }
                    byte[] data = unb64(MiniJson.str(b.get("content")));
                    files.put(p, data);
                    empty = false;
                    commits++;
                    messages.add(MiniJson.str(b.get("message")));
                    return json(exists ? 200 : 201, "{\"content\":{\"sha\":\"" + GitUtil.blobSha(data) + "\"}}");
                }
                if (m.equals("DELETE")) {
                    if (!exists) return json(404, msg("Not Found"));
                    if (!sha.equals(GitUtil.blobSha(files.get(p)))) return json(409, msg(p + " does not match " + sha));
                    files.remove(p);
                    commits++;
                    messages.add(MiniJson.str(b.get("message")));
                    return json(200, "{\"commit\":{}}");
                }
            }
            return json(404, msg("Not Found (fake: " + m + " " + path + ")"));
        }
    }

    // ---------------- GitLab ----------------

    static final class FakeGl extends Fake {
        final String project = "team/sub/notes";
        final List<String> repoJson = new ArrayList<>();
        final List<String> created = new ArrayList<>();
        int treePage = 3;
        int repoPage = 2;
        private static final Pattern TREE = Pattern.compile("^/projects/([^/]+)/repository/tree$");
        private static final Pattern FILE = Pattern.compile("^/projects/([^/]+)/repository/files/([^/]+)$");

        @Override
        int prefixLen() {
            return "https://gitlab.example.org/api/v4".length();
        }

        @Override
        boolean authOk(Map<String, String> h) {
            return token.equals(h.get("PRIVATE-TOKEN"));
        }

        @Override
        Resp handle(String m, String path, String query, byte[] body) throws Exception {
            Map<String, String> q = query(query);
            if (path.equals("/user") && m.equals("GET")) return json(200, "{\"username\":\"tester\"}");
            if (path.equals("/projects")) {
                if (m.equals("GET")) {
                    int page = Integer.parseInt(q.getOrDefault("page", "1"));
                    int from = (page - 1) * repoPage, to = Math.min(repoJson.size(), page * repoPage);
                    StringBuilder sb = new StringBuilder("[");
                    for (int i = from; i < to; i++) {
                        if (i > from) sb.append(',');
                        sb.append(repoJson.get(i));
                    }
                    sb.append(']');
                    return to < repoJson.size() ? json(200, sb.toString(), "X-Next-Page", String.valueOf(page + 1)) : json(200, sb.toString(), "X-Next-Page", "");
                }
                if (m.equals("POST")) {
                    Map<String, Object> b = MiniJson.obj(MiniJson.parse(new String(body, "UTF-8")));
                    String name = MiniJson.str(b.get("name"));
                    if (created.contains(name)) return json(400, "{\"message\":{\"name\":[\"has already been taken\"],\"path\":[\"has already been taken\"]}}");
                    created.add(name);
                    return json(201, "{\"path_with_namespace\":\"tester/" + name + "\",\"default_branch\":\"main\",\"visibility\":\"" + MiniJson.str(b.get("visibility")) + "\"}");
                }
            }
            Matcher t = TREE.matcher(path);
            if (t.matches() && m.equals("GET")) {
                if (!dec(t.group(1)).equals(project)) return json(404, msg("404 Project Not Found"));
                if (empty || !q.getOrDefault("ref", "").equals(branch)) return json(404, msg("404 Tree Not Found"));
                List<String> items = new ArrayList<>();
                java.util.Set<String> dirs = new java.util.TreeSet<>();
                for (String p : files.keySet()) {
                    int i = p.indexOf('/');
                    while (i >= 0) {
                        dirs.add(p.substring(0, i));
                        i = p.indexOf('/', i + 1);
                    }
                }
                for (String d : dirs) items.add("{\"id\":\"t" + d.hashCode() + "\",\"name\":\"x\",\"type\":\"tree\",\"path\":" + MiniJson.quote(d) + "}");
                for (Map.Entry<String, byte[]> e : files.entrySet()) {
                    items.add("{\"id\":\"" + GitUtil.blobSha(e.getValue()) + "\",\"name\":\"x\",\"type\":\"blob\",\"path\":" + MiniJson.quote(e.getKey()) + "}");
                }
                int page = Integer.parseInt(q.getOrDefault("page", "1"));
                int from = (page - 1) * treePage, to = Math.min(items.size(), page * treePage);
                StringBuilder sb = new StringBuilder("[");
                for (int i = from; i < to; i++) {
                    if (i > from) sb.append(',');
                    sb.append(items.get(i));
                }
                sb.append(']');
                return to < items.size() ? json(200, sb.toString(), "X-Next-Page", String.valueOf(page + 1)) : json(200, sb.toString(), "X-Next-Page", "");
            }
            Matcher f = FILE.matcher(path);
            if (f.matches()) {
                if (!dec(f.group(1)).equals(project)) return json(404, msg("404 Project Not Found"));
                String p = dec(f.group(2));
                boolean exists = files.containsKey(p);
                if (m.equals("DELETE")) {
                    if (!q.getOrDefault("branch", "").equals(branch)) return json(400, msg("You can only delete files on a branch"));
                    if (!exists) return json(400, msg("A file with this name doesn't exist"));
                    files.remove(p);
                    commits++;
                    messages.add(q.getOrDefault("commit_message", ""));
                    return new GitHttp.Resp(204, new byte[0], null);
                }
                Map<String, Object> b = MiniJson.obj(MiniJson.parse(new String(body, "UTF-8")));
                if (!MiniJson.str(b.get("branch")).equals(branch)) return json(400, msg("You can only create or edit files when you are on a branch"));
                if (!"base64".equals(MiniJson.str(b.get("encoding")))) return json(400, msg("encoding must be base64"));
                if (m.equals("POST")) {
                    if (exists) return json(400, msg("A file with this name already exists"));
                } else if (m.equals("PUT")) {
                    if (!exists) return json(400, msg("A file with this name doesn't exist"));
                } else {
                    return json(405, msg("method"));
                }
                files.put(p, unb64(MiniJson.str(b.get("content"))));
                empty = false;
                commits++;
                messages.add(MiniJson.str(b.get("commit_message")));
                return json(m.equals("POST") ? 201 : 200, "{\"file_path\":" + MiniJson.quote(p) + ",\"branch\":\"main\"}");
            }
            return json(404, msg("404 Not Found (fake: " + m + " " + path + ")"));
        }
    }
}
