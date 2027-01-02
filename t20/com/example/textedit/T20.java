package com.example.textedit;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class T20 {
    static int pass, fail;

    static void check(String name, boolean ok) {
        if (ok) pass++;
        else {
            fail++;
            System.out.println("FAIL: " + name);
        }
    }

    static void eq(String name, Object got, Object want) {
        if (Objects.equals(got, want)) pass++;
        else {
            fail++;
            System.out.println("FAIL: " + name + "\n   want <" + want + ">\n   got  <" + got + ">");
        }
    }

    static byte[] u(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    static File tmp() throws IOException {
        return Files.createTempDirectory("t20").toFile();
    }

    static void write(File root, String rel, String content) throws IOException {
        File f = new File(root, rel);
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), u(content));
    }

    static void rmrf(File f) {
        File[] k = f.listFiles();
        if (k != null && !Files.isSymbolicLink(f.toPath())) {
            for (File c : k) rmrf(c);
        }
        f.delete();
    }

    static String read(File root, String rel) throws IOException {
        return new String(Files.readAllBytes(new File(root, rel).toPath()), StandardCharsets.UTF_8);
    }

    static GitSync.Result sync(GitRemote remote, File root, GitSync.Manifest man, File manFile, String msg) throws Exception {
        GitRemote.Tree t = remote.tree();
        GitSync.Scan s = GitSync.scan(root, null);
        GitSync.Plan p = GitSync.plan(s, man, t);
        GitSync.applySilent(man, p);
        GitSync.Runner r = runner(remote, root, man, manFile, msg);
        return r.run(GitSync.selected(p), (i, n, c, st, info) -> { });
    }

    static List<Long> sleeps = Collections.synchronizedList(new ArrayList<Long>());

    static GitSync.Runner runner(GitRemote remote, File root, GitSync.Manifest man, File manFile, String msg) {
        GitSync.Runner r = new GitSync.Runner(remote, root, man, msg, () -> {
            try {
                man.save(manFile);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
        r.sleeper = ms -> sleeps.add(ms);
        return r;
    }

    static GitSync.Plan planOf(File root, GitSync.Manifest man, GitRemote.Tree t) throws Exception {
        return GitSync.plan(GitSync.scan(root, null), man, t);
    }

    static GitSync.Change find(GitSync.Plan p, String path) {
        for (GitSync.Change c : p.changes) {
            if (c.path.equals(path)) return c;
        }
        return null;
    }

    static String sha(String s) {
        return GitUtil.blobSha(u(s));
    }

    public static void main(String[] a) throws Exception {
        utilTests();
        jsonTests();
        validatorTests();
        errorMapTests();
        scanTests();
        planTests();
        manifestTests();
        linkTests();
        githubTests();
        gitlabTests();
        runnerTests();
        stopTests();
        misc();
        System.out.println("T20: " + pass + " checks, " + fail + " failures");
        System.exit(fail == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ util
    static void utilTests() throws Exception {
        eq("sha empty", GitUtil.blobSha(new byte[0]), "e69de29bb2d1d6434b8b29ae775ad8c2e48c5391");
        eq("sha const", GitUtil.EMPTY_SHA, GitUtil.blobSha(new byte[0]));
        eq("sha hello\\n", sha("hello\n"), "ce013625030ba8dba906f756967f9e9ca394464a");
        eq("sha hello world", sha("hello world"), "95d09f2b10159347eece71399a7e2e907ea3df4f");
        File d = tmp();
        write(d, "x.txt", "hello\n");
        eq("sha file == bytes", GitUtil.blobSha(new File(d, "x.txt")), sha("hello\n"));
        write(d, "e.txt", "");
        eq("sha empty file", GitUtil.blobSha(new File(d, "e.txt")), GitUtil.EMPTY_SHA);
        byte[] bin = new byte[70000];
        new java.util.Random(1).nextBytes(bin);
        Files.write(new File(d, "b.bin").toPath(), bin);
        eq("sha big file", GitUtil.blobSha(new File(d, "b.bin")), GitUtil.blobSha(bin));
        rmrf(d);
        for (String s : new String[]{"", "f", "fo", "foo", "foob", "fooba", "foobar"}) {
            eq("b64 " + s, GitUtil.base64(u(s)), Fakes.b64(u(s)));
        }
        eq("b64 random", GitUtil.base64(bin), Fakes.b64(bin));
        eq("b64 ff", GitUtil.base64(new byte[]{(byte) 255, (byte) 254, (byte) 253, (byte) 252}), Fakes.b64(new byte[]{(byte) 255, (byte) 254, (byte) 253, (byte) 252}));
        eq("pct", GitUtil.pct("a b/\u00fc+~", false), "a%20b%2F%C3%BC%2B~");
        eq("pct keep", GitUtil.pct("a b/\u00fc", true), "a%20b/%C3%BC");
        eq("pct vn", Fakes.dec(GitUtil.pct("th\u01b0 m\u1ee5c/t\u1ec7p 1.txt", true)), "th\u01b0 m\u1ee5c/t\u1ec7p 1.txt");
        eq("clean 1", GitUtil.cleanPath("a\\b//c/"), "a/b/c");
        eq("clean 2", GitUtil.cleanPath(""), "");
        eq("clean 3", GitUtil.cleanPath("/"), "");
        check("clean dotdot", GitUtil.cleanPath("../x") == null);
        check("clean dot", GitUtil.cleanPath("a/./b") == null);
        check("clean dotdot mid", GitUtil.cleanPath("a/../b") == null);
        check("clean ctrl", GitUtil.cleanPath("a/b\nc") == null);
        check("clean null", GitUtil.cleanPath(null) == null);
        eq("join", GitUtil.join("", "a"), "a");
        eq("join2", GitUtil.join("a", "b/c"), "a/b/c");
        eq("join3", GitUtil.join("a", ""), "a");
    }

    // ------------------------------------------------------------------ json
    static void jsonTests() throws Exception {
        Object o = MiniJson.parse(" {\"a\":1,\"b\":[true,false,null,\"x\\n\\u00e9\\ud83d\\ude00\"],\"c\":{\"d\":-2.5e1},\"e\":12345678901} ");
        eq("json a", MiniJson.num(MiniJson.get(o, "a"), -1), 1L);
        eq("json big", MiniJson.num(MiniJson.get(o, "e"), -1), 12345678901L);
        List<Object> b = MiniJson.arr(MiniJson.get(o, "b"));
        eq("json arr size", b.size(), 4);
        check("json true", MiniJson.bool(b.get(0)));
        check("json false", !MiniJson.bool(b.get(1)));
        check("json null", b.get(2) == null);
        eq("json str esc", b.get(3), "x\n\u00e9\ud83d\ude00");
        eq("json double", MiniJson.get(MiniJson.get(o, "c"), "d"), -25.0);
        eq("json str mismatch", MiniJson.str(MiniJson.get(o, "a")), "");
        eq("json obj mismatch", MiniJson.obj("x").size(), 0);
        eq("json arr mismatch", MiniJson.arr(5L).size(), 0);
        eq("json empty obj", MiniJson.obj(MiniJson.parse("{}")).size(), 0);
        eq("json empty arr", MiniJson.arr(MiniJson.parse("[]")).size(), 0);
        eq("json get non-map", MiniJson.get("x", "k"), null);
        String[] bad = {"", "{", "[1,", "{\"a\"}", "{\"a\":}", "[1 2]", "\"abc", "{\"a\":1,}x", "nul", "[1]x", "{'a':1}", "\"\\x\"", "\"\\u12\"", "-", "{\"a\":1 \"b\":2}"};
        for (String s : bad) {
            boolean thrown = false;
            try {
                MiniJson.parse(s);
            } catch (MiniJson.JsonException e) {
                thrown = true;
            }
            check("json bad <" + s + ">", thrown);
        }
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 200; i++) deep.append('[');
        boolean thrown = false;
        try {
            MiniJson.parse(deep.toString());
        } catch (MiniJson.JsonException e) {
            thrown = true;
        }
        check("json too deep", thrown);
        StringBuilder ok = new StringBuilder();
        for (int i = 0; i < 60; i++) ok.append('[');
        for (int i = 0; i < 60; i++) ok.append(']');
        MiniJson.parse(ok.toString());
        check("json depth 60 ok", true);
        String nasty = "q\"\\/\b\f\n\r\t\u0001\u001f\u2028 \u00e9\ud83d\ude00";
        eq("json quote roundtrip", MiniJson.parse(MiniJson.quote(nasty)), nasty);
        check("json quote no raw ctrl", !MiniJson.quote(nasty).matches("(?s).*[\\x00-\\x1f].*"));
        eq("json BOM", MiniJson.num(MiniJson.get(MiniJson.parse("\uFEFF{\"k\":7}"), "k"), 0), 7L);
    }

    // ------------------------------------------------------------------ validators
    static void validatorTests() {
        check("gh repo ok", GitApi.validGithubRepo("Articles-Hub/Build-APK-Test"));
        check("gh repo dots ok", GitApi.validGithubRepo("a.b/c_d.e"));
        check("gh repo 1 seg", !GitApi.validGithubRepo("a"));
        check("gh repo 3 seg", !GitApi.validGithubRepo("a/b/c"));
        check("gh repo dotdot", !GitApi.validGithubRepo("../x"));
        check("gh repo dotdot2", !GitApi.validGithubRepo("a/.."));
        check("gh repo dot", !GitApi.validGithubRepo("./x"));
        check("gh repo space", !GitApi.validGithubRepo("a b/c"));
        check("gh repo null", !GitApi.validGithubRepo(null));
        check("gh repo query", !GitApi.validGithubRepo("a/b?x=1"));
        check("gl ok", GitApi.validGitlabProject("team/sub/notes"));
        check("gl 2 seg", GitApi.validGitlabProject("me/notes"));
        check("gl 1 seg", !GitApi.validGitlabProject("notes"));
        check("gl dotdot", !GitApi.validGitlabProject("a/../b"));
        check("gl empty seg", !GitApi.validGitlabProject("a//b"));
        check("gl trailing", !GitApi.validGitlabProject("a/b/"));
        check("validRepo dispatch gh", GitApi.validRepo(GitApi.GITHUB, "a/b") && !GitApi.validRepo(GitApi.GITHUB, "a/b/c"));
        check("validRepo dispatch gl", GitApi.validRepo(GitApi.GITLAB, "a/b/c"));
        for (String b : new String[]{"main", "feature/x-1", "v1.0", "a_b", "release/2026.01"}) check("branch ok " + b, GitApi.validBranch(b));
        for (String b : new String[]{"", "/a", "a/", "a..b", "a b", "a.lock", "a~", "-x", ".x", "x.", "a//b", "a:b", "a?b", "a*b", "a[b", "a\\b", "a@{b", "@", "a^b"}) {
            check("branch bad <" + b + ">", !GitApi.validBranch(b));
        }
        check("branch null", !GitApi.validBranch(null));
        check("branch long", !GitApi.validBranch(new String(new char[201]).replace('\0', 'a')));
        check("newname ok", GitApi.validNewRepoName("my-notes_1.x"));
        check("newname space", !GitApi.validNewRepoName("my notes"));
        check("newname slash", !GitApi.validNewRepoName("a/b"));
        check("newname dotdot", !GitApi.validNewRepoName(".."));
        check("newname empty", !GitApi.validNewRepoName(""));
        eq("base 1", GitApi.normalizeBase("gitlab.com"), "https://gitlab.com");
        eq("base 2", GitApi.normalizeBase(" https://GitLab.Example.org/ "), "https://gitlab.example.org");
        eq("base 3", GitApi.normalizeBase("https://x.org/api/v4/"), "https://x.org");
        eq("base 4", GitApi.normalizeBase("https://x.org:8443/gitlab"), "https://x.org:8443/gitlab");
        check("base http", GitApi.normalizeBase("http://x.org") == null);
        check("base userinfo", GitApi.normalizeBase("https://u:p@x.org") == null);
        check("base userinfo2", GitApi.normalizeBase("https://x.org@evil.com") == null);
        check("base space", GitApi.normalizeBase("https://x .org") == null);
        check("base query", GitApi.normalizeBase("https://x.org?a=1") == null);
        check("base empty", GitApi.normalizeBase("  ") == null);
        check("base null", GitApi.normalizeBase(null) == null);
        check("base ftp", GitApi.normalizeBase("ftp://x.org") == null);
        check("base dblslash", GitApi.normalizeBase("https://x.org//a") == null);
        check("base host only weird", GitApi.normalizeBase("https://-x.org") == null);
        check("base backslash", GitApi.normalizeBase("https://x.org\\a") == null);
    }

    // ------------------------------------------------------------------ error mapping
    static void errorMapTests() {
        GitException e = GitApi.error("GitHub", Fakes.json(401, "{\"message\":\"Bad credentials\"}"));
        eq("err code", e.code, 401);
        check("err msg", e.getMessage().contains("Bad credentials") && e.getMessage().startsWith("GitHub"));
        check("err fatal 401", e.fatal());
        e = GitApi.error("GitHub", Fakes.json(403, "{\"message\":\"limit\"}", "Retry-After", "30"));
        eq("err retry", e.retryAfterSec, 30);
        e = GitApi.error("GitHub", Fakes.json(403, "{\"message\":\"x\"}", "X-RateLimit-Remaining", "0", "X-RateLimit-Reset", String.valueOf(System.currentTimeMillis() / 1000 + 100)));
        check("err reset ~100", e.retryAfterSec >= 98 && e.retryAfterSec <= 101);
        e = GitApi.error("GitHub", Fakes.json(403, "{\"message\":\"x\"}", "X-RateLimit-Remaining", "5", "X-RateLimit-Reset", "9999999999"));
        eq("err no retry when remaining", e.retryAfterSec, 0);
        e = GitApi.error("GitHub", Fakes.json(429, "{\"message\":\"x\"}", "X-RateLimit-Remaining", "0", "X-RateLimit-Reset", "1"));
        eq("err reset in past => min 1", e.retryAfterSec, 1);
        e = GitApi.error("GitLab", Fakes.json(400, "{\"message\":{\"name\":[\"taken\"]}}"));
        check("err map message", e.getMessage().contains("taken"));
        e = GitApi.error("GitLab", Fakes.json(502, "<html><body>Bad gateway</body></html>"));
        eq("err html ignored", e.getMessage(), "GitLab HTTP 502");
        check("err 502 fatal", e.fatal());
        e = GitApi.error("GitLab", Fakes.json(500, "plain text problem"));
        check("err plain text", e.getMessage().contains("plain text problem"));
        e = GitApi.error("GitHub", Fakes.json(404, "{\"message\":\"Not Found\"}"));
        check("404 not fatal", !e.fatal());
        check("422 not fatal", !new GitException(422, "x").fatal());
        check("409 not fatal", !new GitException(409, "x").fatal());
        check("0 fatal", new GitException(0, "x").fatal());
        check("429 fatal", new GitException(429, "x").fatal());
        check("403 fatal", new GitException(403, "x").fatal());
        e = GitApi.error("GitHub", Fakes.json(403, "{\"message\":\"x\"}", "Retry-After", "abc"));
        eq("err bad retry-after", e.retryAfterSec, 0);
    }

    // ------------------------------------------------------------------ scan
    static void scanTests() throws Exception {
        File d = tmp();
        write(d, "a.txt", "A");
        write(d, "sub/b.txt", "B");
        write(d, "sub/deep/c.txt", "C");
        new File(d, "empty/inner").mkdirs();
        new File(d, "onlyjunk").mkdirs();
        write(d, "onlyjunk/x.bak", "junk");
        write(d, ".git/config", "git");
        write(d, ".drafts/1", "draft");
        write(d, "n.txt~", "tilde");
        write(d, "sub/.DS_Store", "ds");
        write(d, "Thumbs.db", "tb");
        write(d, "x.swp", "s");
        write(d, "dl.crdownload", "c");
        write(d, "p.part", "p");
        write(d, "t.tmp", "t");
        write(d, "real/.gitkeep", "");
        write(d, "thư mục/tệp 1.txt", "vn");
        write(d, "a\\b.txt", "backslash");
        File big = new File(d, "big.bin");
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(big, "rw")) {
            raf.setLength(GitSync.MAX_SIZE + 1);
        }
        try {
            Files.createSymbolicLink(new File(d, "loop").toPath(), d.toPath());
            Files.createSymbolicLink(new File(d, "sub/up").toPath(), new File(d, "sub").toPath());
            Files.createSymbolicLink(new File(d, "linkfile").toPath(), new File(d, "a.txt").toPath());
        } catch (Exception e) {
            System.out.println("(symlinks unavailable: " + e + ")");
        }
        GitSync.Scan s = GitSync.scan(d, null);
        List<String> keys = new ArrayList<>(s.files.keySet());
        eq("scan keys", keys, Arrays.asList("a.txt", "empty/inner/.gitkeep", "onlyjunk/.gitkeep", "real/.gitkeep", "sub/b.txt", "sub/deep/c.txt", "thư mục/tệp 1.txt"));
        check("scan virtual flag", s.files.get("empty/inner/.gitkeep").virtual && s.files.get("onlyjunk/.gitkeep").virtual);
        check("scan real keep not virtual", !s.files.get("real/.gitkeep").virtual);
        eq("scan sha a", s.files.get("a.txt").sha, sha("A"));
        eq("scan size", s.files.get("a.txt").size, 1L);
        eq("scan empty sha", s.files.get("empty/inner/.gitkeep").sha, GitUtil.EMPTY_SHA);
        check("scan skipped big", s.skipped.contains("big.bin"));
        check("scan skipped odd", s.skipped.contains("a\\b.txt"));
        check("scan not tooMany", !s.tooMany);
        boolean thrown = false;
        try {
            GitSync.scan(new File(d, "nope"), null);
        } catch (IOException e) {
            thrown = true;
        }
        check("scan missing root throws", thrown);
        thrown = false;
        try {
            GitSync.scan(new File(d, "a.txt"), null);
        } catch (IOException e) {
            thrown = true;
        }
        check("scan file as root throws", thrown);
        // huỷ giữa chừng
        thrown = false;
        try {
            GitSync.scan(d, () -> true);
        } catch (IOException e) {
            thrown = e.getMessage().contains("cancelled");
        }
        check("scan cancel", thrown);
        // thư mục gốc rỗng: không có mục nào, không lỗi
        File e0 = tmp();
        eq("scan empty root", GitSync.scan(e0, null).files.size(), 0);
        // quá nhiều file
        File many = tmp();
        for (int i = 0; i < GitSync.MAX_FILES + 5; i++) Files.write(new File(many, "f" + i).toPath(), new byte[0]);
        GitSync.Scan sm = GitSync.scan(many, null);
        check("scan tooMany", sm.tooMany);
        GitSync.Plan pm = GitSync.plan(sm, new GitSync.Manifest(), new GitRemote.Tree());
        check("plan tooMany empty", pm.tooMany && pm.changes.isEmpty());
        // sâu quá
        File deep = tmp();
        File cur = deep;
        for (int i = 0; i < GitSync.MAX_DEPTH + 3; i++) {
            cur = new File(cur, "d");
        }
        cur.mkdirs();
        Files.write(new File(cur, "f.txt").toPath(), u("x"));
        GitSync.Scan sd = GitSync.scan(deep, null);
        check("scan depth limit skipped", !sd.skipped.isEmpty() && sd.files.size() <= 1);
        for (File f : new File[]{d, e0, many, deep}) rmrf(f);
        check("ignored helper", GitSync.ignored("X.BAK") && GitSync.ignored(".git") && GitSync.ignored("a~") && !GitSync.ignored("a.txt") && !GitSync.ignored(".gitkeep") && !GitSync.ignored(".gitignore"));
    }

    // ------------------------------------------------------------------ plan
    static GitSync.Scan scanOf(String... kv) {
        GitSync.Scan s = new GitSync.Scan();
        for (int i = 0; i < kv.length; i += 2) {
            boolean virt = kv[i].endsWith("/.gitkeep") && kv[i + 1].isEmpty();
            s.files.put(kv[i], new GitSync.Entry(sha(kv[i + 1]), kv[i + 1].length(), virt));
        }
        return s;
    }

    static GitSync.Manifest manOf(String... kv) {
        GitSync.Manifest m = new GitSync.Manifest();
        for (int i = 0; i < kv.length; i += 2) m.sha.put(kv[i], sha(kv[i + 1]));
        return m;
    }

    static GitRemote.Tree treeOf(String... kv) {
        GitRemote.Tree t = new GitRemote.Tree();
        for (int i = 0; i < kv.length; i += 2) t.files.put(kv[i], sha(kv[i + 1]));
        return t;
    }

    static void planTests() throws Exception {
        // lần đầu, repo trống
        GitSync.Plan p = GitSync.plan(scanOf("a.txt", "A", "d/b.txt", "B"), new GitSync.Manifest(), new GitRemote.Tree());
        eq("first: 2 adds", p.count(GitSync.Kind.ADD), 2);
        check("first: checked", p.changes.get(0).checked && p.changes.get(1).checked);
        eq("first: known empty", p.changes.get(0).known, "");
        check("first: not wiped", !p.wiped && !p.remoteUnknown);
        // đã giống hệt trên remote -> adopt
        p = GitSync.plan(scanOf("a.txt", "A"), new GitSync.Manifest(), treeOf("a.txt", "A"));
        eq("adopt: no changes", p.changes.size(), 0);
        eq("adopt: entry", p.adopt.get("a.txt"), sha("A"));
        GitSync.Manifest m = new GitSync.Manifest();
        check("applySilent changed", GitSync.applySilent(m, p));
        check("applySilent second no change", !GitSync.applySilent(m, p));
        eq("applySilent manifest", m.sha.get("a.txt"), sha("A"));
        // remote khác, sổ trống -> xung đột, không chọn sẵn
        p = GitSync.plan(scanOf("a.txt", "A2"), new GitSync.Manifest(), treeOf("a.txt", "A"));
        GitSync.Change c = find(p, "a.txt");
        check("first-sync conflict", c.kind == GitSync.Kind.MOD && c.conflict && !c.checked);
        eq("conflict known", c.known, sha("A"));
        // remote == sổ, local đổi -> sửa bình thường
        p = GitSync.plan(scanOf("a.txt", "A2"), manOf("a.txt", "A"), treeOf("a.txt", "A"));
        c = find(p, "a.txt");
        check("normal mod", c.kind == GitSync.Kind.MOD && !c.conflict && c.checked);
        // local == sổ, remote đổi -> xung đột
        p = GitSync.plan(scanOf("a.txt", "A"), manOf("a.txt", "A"), treeOf("a.txt", "A-remote"));
        c = find(p, "a.txt");
        check("remote ahead conflict", c != null && c.conflict && !c.checked);
        // cả hai đổi
        p = GitSync.plan(scanOf("a.txt", "A-local"), manOf("a.txt", "A"), treeOf("a.txt", "A-remote"));
        check("both changed conflict", find(p, "a.txt").conflict);
        // local == remote nhưng sổ cũ -> adopt
        p = GitSync.plan(scanOf("a.txt", "A2"), manOf("a.txt", "A"), treeOf("a.txt", "A2"));
        check("adopt newer", p.changes.isEmpty() && sha("A2").equals(p.adopt.get("a.txt")));
        // xoá ở máy
        p = GitSync.plan(scanOf("k.txt", "K"), manOf("k.txt", "K", "gone.txt", "G"), treeOf("k.txt", "K", "gone.txt", "G"));
        c = find(p, "gone.txt");
        check("del normal", c.kind == GitSync.Kind.DEL && c.checked && !c.conflict);
        eq("del known", c.known, sha("G"));
        p = GitSync.plan(scanOf("k.txt", "K"), manOf("k.txt", "K", "gone.txt", "G"), treeOf("k.txt", "K", "gone.txt", "G-edited"));
        c = find(p, "gone.txt");
        check("del conflict unchecked", c.conflict && !c.checked);
        p = GitSync.plan(scanOf("k.txt", "K"), manOf("k.txt", "K", "gone.txt", "G"), treeOf("k.txt", "K"));
        check("del already absent -> drop", p.changes.isEmpty() && p.drop.contains("gone.txt"));
        m = manOf("k.txt", "K", "gone.txt", "G");
        check("drop applied", GitSync.applySilent(m, p) && !m.sha.containsKey("gone.txt"));
        // file lạ trên remote không bao giờ bị xoá
        p = GitSync.plan(scanOf("k.txt", "K"), manOf("k.txt", "K"), treeOf("k.txt", "K", "stranger.txt", "S"));
        check("stranger untouched", p.changes.isEmpty() && p.drop.isEmpty());
        // đổi tên
        p = GitSync.plan(scanOf("b/x.txt", "X-content"), manOf("a/x.txt", "X-content"), treeOf("a/x.txt", "X-content"));
        eq("move count", p.count(GitSync.Kind.MOVE), 1);
        eq("move no add/del", p.count(GitSync.Kind.ADD) + p.count(GitSync.Kind.DEL), 0);
        c = p.changes.get(0);
        check("move fields", c.path.equals("b/x.txt") && c.from.equals("a/x.txt") && c.known.equals("") && c.knownFrom.equals(sha("X-content")) && c.checked);
        // đổi tên ưu tiên trùng tên file
        p = GitSync.plan(scanOf("n1/a.txt", "SAME", "n2/b.txt", "SAME"), manOf("o1/b.txt", "SAME", "o2/a.txt", "SAME"), treeOf("o1/b.txt", "SAME", "o2/a.txt", "SAME"));
        eq("move pair count", p.count(GitSync.Kind.MOVE), 2);
        boolean pairedByName = true;
        for (GitSync.Change mv : p.changes) pairedByName &= mv.path.endsWith(mv.from.substring(mv.from.lastIndexOf('/') + 1));
        check("move pairs by base name", pairedByName);
        // xoá có xung đột thì không ghép
        p = GitSync.plan(scanOf("b/x.txt", "X"), manOf("a/x.txt", "X"), treeOf("a/x.txt", "X-remote"));
        check("conflicted del not moved", p.count(GitSync.Kind.MOVE) == 0 && p.count(GitSync.Kind.ADD) == 1 && p.count(GitSync.Kind.DEL) == 1);
        // file rỗng không ghép
        p = GitSync.plan(scanOf("b/e.txt", ""), manOf("a/e.txt", ""), treeOf("a/e.txt", ""));
        check("empty not moved", p.count(GitSync.Kind.MOVE) == 0 && p.count(GitSync.Kind.ADD) == 1 && p.count(GitSync.Kind.DEL) == 1);
        // thứ tự: MOVE, ADD, MOD, DEL
        p = GitSync.plan(scanOf("m2.txt", "M2new", "a1.txt", "A1", "mv/n.txt", "NNN"), manOf("m2.txt", "M2", "d1.txt", "D1", "old/n.txt", "NNN"),
                treeOf("m2.txt", "M2", "d1.txt", "D1", "old/n.txt", "NNN"));
        List<GitSync.Kind> order = new ArrayList<>();
        for (GitSync.Change x : p.changes) order.add(x.kind);
        eq("order", order, Arrays.asList(GitSync.Kind.MOVE, GitSync.Kind.ADD, GitSync.Kind.MOD, GitSync.Kind.DEL));
        // thư mục trống / mất sạch
        p = GitSync.plan(scanOf(), manOf("a.txt", "A", "b.txt", "B"), treeOf("a.txt", "A", "b.txt", "B"));
        check("wiped", p.wiped && p.count(GitSync.Kind.DEL) == 2);
        boolean anyChecked = false;
        for (GitSync.Change x : p.changes) anyChecked |= x.checked;
        check("wiped => del unchecked", !anyChecked);
        // mất hàng loạt (>=10 và >= nửa)
        List<String> mk = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            mk.add("f" + i);
            mk.add("c" + i);
        }
        GitSync.Manifest big = manOf(mk.toArray(new String[0]));
        GitRemote.Tree bigT = treeOf(mk.toArray(new String[0]));
        List<String> keep = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            keep.add("f" + i);
            keep.add("c" + i);
        }
        p = GitSync.plan(scanOf(keep.toArray(new String[0])), big, bigT);
        check("mass delete => wiped", p.wiped && p.count(GitSync.Kind.DEL) == 12);
        List<String> keep2 = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            keep2.add("f" + i);
            keep2.add("c" + i);
        }
        p = GitSync.plan(scanOf(keep2.toArray(new String[0])), big, bigT);
        check("5 of 20 deleted => not wiped", !p.wiped && p.count(GitSync.Kind.DEL) == 5);
        // danh sách remote bị cắt
        GitRemote.Tree tr = treeOf("seen.txt", "S");
        tr.truncated = true;
        p = GitSync.plan(scanOf("seen.txt", "S", "same.txt", "Z", "chg.txt", "C2", "new.txt", "N"), manOf("same.txt", "Z", "chg.txt", "C", "gone.txt", "G"), tr);
        check("truncated flag", p.remoteUnknown);
        check("truncated: same untouched", find(p, "same.txt") == null);
        c = find(p, "chg.txt");
        check("truncated: mod unknown", c.kind == GitSync.Kind.MOD && c.known == null && c.checked);
        c = find(p, "new.txt");
        check("truncated: add unknown", c.kind == GitSync.Kind.ADD && c.known == null);
        c = find(p, "gone.txt");
        check("truncated: del unknown", c.kind == GitSync.Kind.DEL && c.known == null);
        // remote == null (không lấy được)
        p = GitSync.plan(scanOf("a.txt", "A"), new GitSync.Manifest(), null);
        check("null remote => unknown add", p.remoteUnknown && find(p, "a.txt").known == null);
        // .gitkeep ảo
        p = GitSync.plan(scanOf("d/.gitkeep", ""), new GitSync.Manifest(), new GitRemote.Tree());
        c = find(p, "d/.gitkeep");
        check("virtual add", c.kind == GitSync.Kind.ADD && c.virtual);
        p = GitSync.plan(scanOf("d/f.txt", "F"), manOf("d/.gitkeep", ""), treeOf("d/.gitkeep", ""));
        c = find(p, "d/.gitkeep");
        check("virtual del when folder gets a file", c.kind == GitSync.Kind.DEL && c.virtual && c.checked);
        eq("plan skipped propagated", GitSync.plan(scanOf(), new GitSync.Manifest(), new GitRemote.Tree()).skipped.size(), 0);
        eq("counts", GitSync.counts(GitSync.plan(scanOf("a", "1", "b", "2"), new GitSync.Manifest(), new GitRemote.Tree()).changes).get(GitSync.Kind.ADD), 2);
    }

    // ------------------------------------------------------------------ manifest
    static void manifestTests() throws Exception {
        File d = tmp();
        File f = new File(d, "x/y/m.tsv");
        GitSync.Manifest m = new GitSync.Manifest();
        m.sha.put("a.txt", sha("A"));
        m.sha.put("thư mục/tệp 1.txt", sha("V"));
        m.save(f);
        GitSync.Manifest r = GitSync.Manifest.load(f);
        eq("manifest roundtrip", r.sha, m.sha);
        check("manifest no tmp left", !new File(f.getPath() + ".tmp").exists());
        m.sha.remove("a.txt");
        m.save(f);
        eq("manifest overwrite", GitSync.Manifest.load(f).sha, m.sha);
        Files.write(f.toPath(), u(sha("Q") + "\t../evil.txt\nGARBAGE\n" + sha("K") + "\tok.txt\n" + "zzzz\tbad.txt\n\n" + sha("T") + "\ta\\b\n"));
        GitSync.Manifest g = GitSync.Manifest.load(f);
        eq("manifest skips garbage", new ArrayList<>(g.sha.keySet()), Arrays.asList("ok.txt"));
        eq("manifest missing file", GitSync.Manifest.load(new File(d, "none")).sha.size(), 0);
        eq("manifest null file", GitSync.Manifest.load(null).sha.size(), 0);
        rmrf(d);
    }

    // ------------------------------------------------------------------ links
    static void linkTests() throws Exception {
        GitLink l = new GitLink();
        l.id = GitLink.newId();
        l.repo = "tester/notes";
        l.localDir = "/sdcard/Tệp \"quote\"";
        l.token = "ghp_secret\\x";
        l.prefix = "docs/v1";
        l.ask = false;
        l.lastSync = 1234567890123L;
        GitLink g = new GitLink();
        g.id = GitLink.newId();
        g.provider = GitApi.GITLAB;
        g.base = "https://gitlab.example.org";
        g.repo = "team/sub/notes";
        g.branch = "dev/x";
        g.localDir = "/sdcard/B";
        g.token = "glpat-1";
        String enc = GitLink.encodeAll(Arrays.asList(l, g));
        List<GitLink> back = GitLink.decodeAll(enc);
        eq("links size", back.size(), 2);
        eq("link repo", back.get(0).repo, "tester/notes");
        eq("link dir", back.get(0).localDir, l.localDir);
        eq("link token", back.get(0).token, l.token);
        eq("link ask", back.get(0).ask, false);
        eq("link last", back.get(0).lastSync, 1234567890123L);
        eq("link prefix", back.get(0).prefix, "docs/v1");
        check("link gitlab", back.get(1).isGitlab() && back.get(1).branch.equals("dev/x") && back.get(1).base.equals("https://gitlab.example.org"));
        check("link ask default true", back.get(1).ask);
        eq("link title", back.get(1).title(), "team/sub/notes \u00b7 dev/x");
        GitLink cp = back.get(0).copy();
        cp.repo = "x/y";
        eq("copy independent", back.get(0).repo, "tester/notes");
        eq("decode empty", GitLink.decodeAll("").size(), 0);
        eq("decode garbage", GitLink.decodeAll("{{{").size(), 0);
        eq("decode null", GitLink.decodeAll(null).size(), 0);
        eq("decode non-array", GitLink.decodeAll("{\"a\":1}").size(), 0);
        String badEntries = "[{\"id\":\"1\",\"provider\":\"github\",\"repo\":\"../x\",\"branch\":\"main\",\"dir\":\"/a\",\"token\":\"t\"},"
                + "{\"id\":\"2\",\"provider\":\"github\",\"repo\":\"a/b\",\"branch\":\"main\",\"dir\":\"/a\",\"token\":\"\"},"
                + "{\"id\":\"\",\"provider\":\"github\",\"repo\":\"a/b\",\"branch\":\"main\",\"dir\":\"/a\",\"token\":\"t\"},"
                + "{\"id\":\"4\",\"provider\":\"github\",\"repo\":\"a/b\",\"branch\":\"a..b\",\"dir\":\"/a\",\"token\":\"t\"},"
                + "{\"id\":\"5\",\"provider\":\"github\",\"repo\":\"a/b\",\"branch\":\"main\",\"prefix\":\"../x\",\"dir\":\"/a\",\"token\":\"t\"},"
                + "{\"id\":\"6\",\"provider\":\"gitlab\",\"base\":\"http://plain.example\",\"repo\":\"a/b\",\"branch\":\"main\",\"dir\":\"/a\",\"token\":\"t\"},"
                + "{\"id\":\"7\",\"provider\":\"github\",\"repo\":\"a/b\",\"branch\":\"main\",\"dir\":\"/a\",\"token\":\"t\"}, 5, null]";
        List<GitLink> only = GitLink.decodeAll(badEntries);
        eq("invalid entries dropped", only.size(), 1);
        eq("kept entry", only.get(0).id, "7");
        // contains: so sánh chính xác theo thư mục, không nhầm tiền tố
        File d = tmp();
        File a = new File(d, "a");
        File ab = new File(d, "ab");
        a.mkdirs();
        ab.mkdirs();
        write(a, "in/f.txt", "x");
        write(ab, "f.txt", "x");
        GitLink k = new GitLink();
        k.localDir = a.getPath();
        check("contains child", k.contains(new File(a, "in/f.txt")));
        check("contains non-existing child", k.contains(new File(a, "new/file.txt")));
        check("not contains sibling prefix", !k.contains(new File(ab, "f.txt")));
        check("not contains itself as file", !k.contains(a));
        check("not contains null", !k.contains(null));
        check("not contains dotdot escape", !k.contains(new File(a, "../ab/f.txt")));
        k.localDir = "";
        check("empty dir contains nothing", !k.contains(new File(a, "x")));
        rmrf(d);
        check("newId unique", !GitLink.newId().equals(GitLink.newId()) && GitLink.newId().length() == 12);
    }

    // ------------------------------------------------------------------ GitHub (máy chủ giả)
    static String repoJ(String name, String branch, boolean priv, Boolean push, boolean archived) {
        return "{\"full_name\":\"" + name + "\",\"default_branch\":\"" + branch + "\",\"private\":" + priv + ",\"archived\":" + archived
                + (push == null ? "" : ",\"permissions\":{\"push\":" + push + "}") + "}";
    }

    static GitException expectGit(Callable<Object> c) {
        try {
            c.call();
        } catch (GitException e) {
            return e;
        } catch (Exception e) {
            System.out.println("unexpected " + e);
        }
        return null;
    }

    static void githubTests() throws Exception {
        Fakes.FakeGh fk = new Fakes.FakeGh();
        GitHost h = GitApi.host(GitApi.GITHUB, "", "tok", fk);
        eq("gh verify", h.verify(), "tester");
        GitException ge = expectGit(() -> GitApi.host(GitApi.GITHUB, "", "nope", fk).verify());
        check("gh verify 401", ge != null && ge.code == 401 && ge.getMessage().contains("Bad credentials"));
        Map<String, String> hs = fk.seenHeaders.get(0);
        check("gh headers", "Bearer tok".equals(hs.get("Authorization")) && hs.get("Accept").contains("github") && hs.get("X-GitHub-Api-Version") != null);
        check("gh no content-type on GET", !hs.containsKey("Content-Type"));
        eq("gh token trimmed", GitApi.host(GitApi.GITHUB, "", "  tok\n", fk).verify(), "tester");

        fk.repoJson.add(repoJ("tester/a", "main", false, true, false));
        fk.repoJson.add(repoJ("tester/archived", "main", false, true, true));
        fk.repoJson.add(repoJ("other/readonly", "main", true, false, false));
        fk.repoJson.add(repoJ("tester/noperm", "dev", true, null, false));
        fk.repoJson.add(repoJ("tester/nobranch", "", false, true, false));
        for (int i = 0; i < 100; i++) fk.repoJson.add(repoJ("tester/x" + i, "main", false, true, false));
        List<GitHost.Repo> repos = h.repos();
        eq("gh repos count", repos.size(), 103);
        eq("gh repos first", repos.get(0).name, "tester/a");
        check("gh repos noperm kept with branch dev + private", repos.get(1).name.equals("tester/noperm") && repos.get(1).branch.equals("dev") && repos.get(1).priv);
        eq("gh repos default branch", repos.get(2).branch, "main");
        check("gh repos paged", fk.countLog("GET https://api.github.com/user/repos?per_page=100&sort=pushed&page=2") == 1);

        GitHost.Repo nr = h.create("new-repo", true);
        check("gh create", nr.name.equals("tester/new-repo") && nr.priv && nr.branch.equals("main"));
        ge = expectGit(() -> h.create("new-repo", true));
        check("gh create dup 422", ge != null && ge.code == 422 && ge.getMessage().contains("Repository creation failed"));
        int before = fk.log.size();
        ge = expectGit(() -> h.create("bad name", true));
        check("gh create invalid name offline", ge != null && ge.code == 422 && fk.log.size() == before);
        String createBody = null;
        check("gh tokenUrl", h.tokenUrl().startsWith("https://github.com/settings/tokens/new?") && h.tokenUrl().contains("scopes=repo"));

        boolean iae = false;
        try {
            h.remote("bad", "main", "");
        } catch (IllegalArgumentException e) {
            iae = true;
        }
        check("gh remote bad repo", iae);
        iae = false;
        try {
            h.remote("tester/notes", "a..b", "");
        } catch (IllegalArgumentException e) {
            iae = true;
        }
        check("gh remote bad branch", iae);
        iae = false;
        try {
            h.remote("tester/notes", "main", "../x");
        } catch (IllegalArgumentException e) {
            iae = true;
        }
        check("gh remote bad prefix", iae);

        GitRemote r = h.remote("tester/notes", "main", "");
        eq("gh pacing", r.pacingMs(), 1000);
        eq("gh describe", r.describe(), "tester/notes@main");
        fk.empty = true;
        eq("gh empty repo tree", r.tree().files.size(), 0);
        r.put("a.txt", u("A"), "msg1", "");
        eq("gh create in empty repo", new String(fk.files.get("a.txt"), "UTF-8"), "A");
        eq("gh message", fk.messages.get(0), "msg1");
        check("gh empty cleared", !fk.empty);
        eq("gh tree", r.tree().files.get("a.txt"), sha("A"));
        check("gh tree dirs skipped", !r.tree().files.containsKey("d"));
        fk.log.clear();
        r.put("a.txt", u("A2"), "upd", null);
        eq("gh update known=null content", new String(fk.files.get("a.txt"), "UTF-8"), "A2");
        check("gh known=null did GET first", fk.log.get(0).startsWith("GET ") && fk.log.get(0).contains("/contents/a.txt?ref=main") && fk.log.get(1).startsWith("PUT "));
        ge = expectGit(() -> {
            r.put("a.txt", u("A3"), "stale", sha("A"));
            return null;
        });
        check("gh stale sha 409", ge != null && ge.code == 409 && !ge.fatal());
        ge = expectGit(() -> {
            r.put("a.txt", u("A3"), "no sha", "");
            return null;
        });
        check("gh missing sha 422", ge != null && ge.code == 422);
        r.put("a.txt", u("A3"), "ok", sha("A2"));
        eq("gh update with known", new String(fk.files.get("a.txt"), "UTF-8"), "A3");
        byte[] bin = new byte[70000];
        new java.util.Random(7).nextBytes(bin);
        r.put("bin/data.bin", bin, "bin", "");
        check("gh binary roundtrip", Arrays.equals(fk.files.get("bin/data.bin"), bin));
        r.put("th\u01b0 m\u1ee5c/t\u1ec7p 1+2.txt", u("vn"), "vn", "");
        check("gh unicode path stored", fk.files.containsKey("th\u01b0 m\u1ee5c/t\u1ec7p 1+2.txt"));
        boolean encodedUrl = false;
        synchronized (fk.log) {
            for (String l : fk.log) encodedUrl |= l.contains("/contents/th%C6%B0%20m%E1%BB%A5c/t%E1%BB%87p%201%2B2.txt");
        }
        check("gh unicode path url-encoded", encodedUrl);
        ge = expectGit(() -> {
            r.put("bin", u("x"), "dir as file", null);
            return null;
        });
        check("gh folder path => 422", ge != null && ge.code == 422 && ge.getMessage().contains("folder"));
        // xoá
        fk.log.clear();
        ge = expectGit(() -> {
            r.delete("bin/data.bin", "rm", sha("x"));
            return null;
        });
        check("gh delete wrong sha not applied", ge != null && ge.code == 409 && fk.files.containsKey("bin/data.bin"));
        ge = expectGit(() -> {
            r.delete("a.txt", "rm", sha("WRONG"));
            return null;
        });
        check("gh delete wrong sha 409", ge != null && ge.code == 409 && fk.files.containsKey("a.txt"));
        r.delete("a.txt", "rm a", sha("A3"));
        check("gh delete ok", !fk.files.containsKey("a.txt"));
        fk.log.clear();
        r.delete("a.txt", "rm again", null);
        check("gh delete absent known=null: only GET", fk.log.size() == 1 && fk.log.get(0).startsWith("GET "));
        fk.log.clear();
        r.delete("a.txt", "rm again", "");
        eq("gh delete known=\"\" no request", fk.log.size(), 0);
        r.delete("bin/data.bin", "rm bin", null);
        check("gh delete known=null resolves sha", !fk.files.containsKey("bin/data.bin"));
        // prefix
        fk.files.clear();
        fk.files.put("other.txt", u("o"));
        fk.files.put("notes/sub/y.txt", u("y"));
        fk.files.put("notes/subway/z.txt", u("z"));
        GitRemote pr = h.remote("tester/notes", "main", "/notes/sub/");
        eq("gh prefix describe", pr.describe(), "tester/notes@main/notes/sub");
        GitRemote.Tree pt = pr.tree();
        eq("gh prefix tree", new ArrayList<>(pt.files.keySet()), Arrays.asList("y.txt"));
        pr.put("x.txt", u("x"), "px", "");
        check("gh prefix put path", fk.files.containsKey("notes/sub/x.txt"));
        pr.delete("x.txt", "px", sha("x"));
        check("gh prefix delete path", !fk.files.containsKey("notes/sub/x.txt"));
        // nhánh sai / cắt bớt
        ge = expectGit(() -> h.remote("tester/notes", "nope", "").tree());
        check("gh tree unknown branch 404", ge != null && ge.code == 404 && !ge.fatal());
        ge = expectGit(() -> h.remote("tester/other", "main", "").tree());
        check("gh tree unknown repo 404", ge != null && ge.code == 404);
        fk.truncateTree = true;
        check("gh truncated flag", r.tree().truncated);
        fk.truncateTree = false;
        // nhánh có dấu gạch chéo được mã hoá trong URL
        fk.log.clear();
        expectGit(() -> h.remote("tester/notes", "feature/x", "").tree());
        check("gh branch slash encoded", fk.log.get(0).contains("/git/trees/feature%2Fx?recursive=1"));
        // abort bền vững
        GitHost h2 = GitApi.host(GitApi.GITHUB, "", "tok", fk);
        GitRemote r2 = h2.remote("tester/notes", "main", "");
        fk.aborted = false;
        h2.abort();
        ge = expectGit(() -> r2.tree());
        check("gh after abort: GitException code 0", ge != null && ge.code == 0 && ge.fatal());
        fk.aborted = false;
        // lỗi mạng giữa chừng
        Fakes.FakeGh fk3 = new Fakes.FakeGh();
        fk3.hook = (m, p) -> {
            throw new IOException("Unable to resolve host");
        };
        GitRemote r3 = GitApi.host(GitApi.GITHUB, "", "tok", fk3).remote("tester/notes", "main", "");
        ge = expectGit(() -> r3.tree());
        check("gh network error wrapped", ge != null && ge.code == 0 && ge.getMessage().contains("resolve"));
    }

    // ------------------------------------------------------------------ GitLab (máy chủ giả)
    static void gitlabTests() throws Exception {
        Fakes.FakeGl fk = new Fakes.FakeGl();
        boolean iae = false;
        try {
            GitApi.host(GitApi.GITLAB, "http://insecure.example", "tok", fk);
        } catch (IllegalArgumentException e) {
            iae = true;
        }
        check("gl http base rejected", iae);
        GitHost h = GitApi.host(GitApi.GITLAB, "https://gitlab.example.org/", "tok", fk);
        eq("gl verify", h.verify(), "tester");
        check("gl header", "tok".equals(fk.seenHeaders.get(0).get("PRIVATE-TOKEN")) && !fk.seenHeaders.get(0).containsKey("Authorization"));
        GitException ge = expectGit(() -> GitApi.host(GitApi.GITLAB, "https://gitlab.example.org", "bad", fk).verify());
        check("gl verify 401", ge != null && ge.code == 401);
        fk.repoJson.add("{\"path_with_namespace\":\"team/sub/notes\",\"default_branch\":\"main\",\"visibility\":\"private\"}");
        fk.repoJson.add("{\"path_with_namespace\":\"me/pub\",\"default_branch\":\"master\",\"visibility\":\"public\"}");
        fk.repoJson.add("{\"path_with_namespace\":\"me/internal\",\"default_branch\":null,\"visibility\":\"internal\"}");
        fk.repoJson.add("{\"path_with_namespace\":\"\",\"default_branch\":\"main\"}");
        fk.repoJson.add("{\"path_with_namespace\":\"me/last\",\"default_branch\":\"main\",\"visibility\":\"private\"}");
        List<GitHost.Repo> repos = h.repos();
        eq("gl repos count (skip empty name)", repos.size(), 4);
        check("gl repos fields", !repos.get(1).priv && repos.get(1).branch.equals("master") && repos.get(2).priv && repos.get(2).branch.equals("main"));
        check("gl repos paged 3 requests", fk.countLog("GET https://gitlab.example.org/api/v4/projects?") == 3);
        GitHost.Repo nr = h.create("fresh", false);
        check("gl create", nr.name.equals("tester/fresh") && !nr.priv && nr.branch.equals("main"));
        ge = expectGit(() -> h.create("fresh", false));
        check("gl create dup 400 + message", ge != null && ge.code == 400 && ge.getMessage().contains("taken"));
        eq("gl tokenUrl", h.tokenUrl(), "https://gitlab.example.org/-/user_settings/personal_access_tokens?name=TextEdit&scopes=api");
        iae = false;
        try {
            h.remote("solo", "main", "");
        } catch (IllegalArgumentException e) {
            iae = true;
        }
        check("gl remote bad project", iae);

        GitRemote r = h.remote("team/sub/notes", "main", "");
        eq("gl pacing", r.pacingMs(), 250);
        fk.empty = true;
        ge = expectGit(() -> r.tree());
        check("gl empty repo tree 404 non fatal", ge != null && ge.code == 404 && !ge.fatal());
        fk.empty = false;
        fk.log.clear();
        r.put("a.txt", u("A"), "Add a & b=c #1 \u00e9", "");
        check("gl create uses POST", fk.log.size() == 1 && fk.log.get(0).startsWith("POST ") && fk.log.get(0).endsWith("/repository/files/a.txt"));
        eq("gl create content", new String(fk.files.get("a.txt"), "UTF-8"), "A");
        eq("gl message roundtrip", fk.messages.get(0), "Add a & b=c #1 \u00e9");
        fk.log.clear();
        r.put("a.txt", u("A2"), "upd", sha("A"));
        check("gl update uses PUT", fk.log.size() == 1 && fk.log.get(0).startsWith("PUT "));
        eq("gl update content", new String(fk.files.get("a.txt"), "UTF-8"), "A2");
        fk.log.clear();
        r.put("new/unknown.txt", u("U"), "u", null);
        check("gl known=null: PUT then POST fallback", fk.log.size() == 2 && fk.log.get(0).startsWith("PUT ") && fk.log.get(1).startsWith("POST "));
        check("gl fallback stored", fk.files.containsKey("new/unknown.txt"));
        check("gl path url-encoded with %2F", fk.log.get(0).endsWith("/repository/files/new%2Funknown.txt"));
        fk.log.clear();
        r.put("a.txt", u("A3"), "stale create", "");
        check("gl stale known=\"\": POST then PUT fallback", fk.log.size() == 2 && fk.log.get(0).startsWith("POST ") && fk.log.get(1).startsWith("PUT "));
        eq("gl fallback content", new String(fk.files.get("a.txt"), "UTF-8"), "A3");
        r.put("th\u01b0 m\u1ee5c/t\u1ec7p 1.txt", u("vn"), "vn", "");
        check("gl unicode path", fk.files.containsKey("th\u01b0 m\u1ee5c/t\u1ec7p 1.txt"));
        for (int i = 0; i < 8; i++) r.put("many/f" + i + ".txt", u("f" + i), "m", "");
        fk.log.clear();
        GitRemote.Tree t = r.tree();
        eq("gl tree files", t.files.size(), 1 + 1 + 1 + 8);
        check("gl tree excludes dirs", !t.files.containsKey("many") && !t.files.containsKey("new"));
        eq("gl tree sha", t.files.get("a.txt"), sha("A3"));
        int expectedPages = (fk.files.size() + 3 /*dirs: new, many, thư mục*/ + 2) / 3;
        eq("gl tree pages", fk.countLog("GET "), expectedPages);
        check("gl tree not truncated", !t.truncated);
        // xoá
        fk.log.clear();
        r.delete("a.txt", "rm & co=1 #x", sha("A3"));
        check("gl delete done", !fk.files.containsKey("a.txt"));
        eq("gl delete message roundtrip", fk.messages.get(fk.messages.size() - 1), "rm & co=1 #x");
        check("gl delete is DELETE w/ query", fk.log.get(0).startsWith("DELETE ") && fk.log.get(0).contains("?branch=main&commit_message="));
        fk.log.clear();
        r.delete("a.txt", "again", sha("A3"));
        eq("gl delete absent => no error (1 request)", fk.log.size(), 1);
        fk.log.clear();
        r.delete("a.txt", "again", "");
        eq("gl delete known=\"\" => no request", fk.log.size(), 0);
        // prefix
        GitRemote pr = h.remote("team/sub/notes", "main", "docs");
        fk.files.put("docs/in.txt", u("in"));
        fk.files.put("documents/out.txt", u("out"));
        eq("gl prefix tree", new ArrayList<>(pr.tree().files.keySet()), Arrays.asList("in.txt"));
        pr.put("new.txt", u("n"), "n", "");
        check("gl prefix put", fk.files.containsKey("docs/new.txt"));
        // nhánh sai
        ge = expectGit(() -> h.remote("team/sub/notes", "nope", "").tree());
        check("gl tree wrong branch 404", ge != null && ge.code == 404);
        // abort
        GitHost h2 = GitApi.host(GitApi.GITLAB, "https://gitlab.example.org", "tok", fk);
        GitRemote r2 = h2.remote("team/sub/notes", "main", "");
        h2.abort();
        ge = expectGit(() -> r2.tree());
        check("gl abort sticky", ge != null && ge.code == 0);
        fk.aborted = false;
        // cắt bớt: quá nhiều trang
        Fakes.FakeGl big = new Fakes.FakeGl();
        big.treePage = 1;
        for (int i = 0; i < 101; i++) big.files.put("f" + i, u("x" + i));
        GitRemote.Tree bt = GitApi.host(GitApi.GITLAB, "https://gitlab.example.org", "tok", big).remote("team/sub/notes", "main", "").tree();
        check("gl tree truncated after 100 pages", bt.truncated && bt.files.size() == 100);
    }

    // ------------------------------------------------------------------ Runner (đầu cuối)
    static final class Env {
        final File root, st, manFile;
        final Fakes.FakeGh fk = new Fakes.FakeGh();
        final GitSync.Manifest man = new GitSync.Manifest();
        GitRemote remote;

        Env(String... kv) throws Exception {
            root = tmp();
            st = tmp();
            manFile = new File(st, "m.tsv");
            fk.empty = true;
            for (int i = 0; i < kv.length; i += 2) write(root, kv[i], kv[i + 1]);
            remote = GitApi.host(GitApi.GITHUB, "", "tok", fk).remote("tester/notes", "main", "");
        }

        GitSync.Result run(String msg) throws Exception {
            return sync(remote, root, man, manFile, msg);
        }

        void done() {
            rmrf(root);
            rmrf(st);
        }
    }

    static List<String> keys(Map<String, byte[]> m) {
        return new ArrayList<>(m.keySet());
    }

    static void runnerTests() throws Exception {
        // --- vòng đời đầy đủ ---
        Env e = new Env("a.txt", "A", "d/b.txt", "B");
        new File(e.root, "emptydir").mkdirs();
        sleeps.clear();
        GitSync.Result res = e.run("");
        eq("first ok", res.ok, 3);
        eq("first failed", res.failed + res.skipped, 0);
        eq("first errorCode", res.errorCode, -1);
        check("first flags", !res.stopped && !res.aborted && res.error == null);
        eq("remote files", keys(e.fk.files), Arrays.asList("a.txt", "d/b.txt", "emptydir/.gitkeep"));
        eq("keepfile empty", e.fk.files.get("emptydir/.gitkeep").length, 0);
        eq("commits", e.fk.commits, 3);
        eq("messages", new ArrayList<>(e.fk.messages), Arrays.asList("Add a.txt", "Add d/b.txt", "Add emptydir/.gitkeep"));
        eq("pacing sleeps between ops only", new ArrayList<>(sleeps), Arrays.asList(1000L, 1000L));
        eq("manifest saved", GitSync.Manifest.load(e.manFile).sha.size(), 3);
        // chạy lại: không đẩy gì
        e.fk.log.clear();
        res = e.run("");
        eq("idempotent ok", res.ok, 0);
        eq("idempotent no writes", e.fk.countLog("PUT ") + e.fk.countLog("DELETE "), 0);
        // sổ bị mất: vẫn không đẩy lại (nhận nuôi)
        e.man.sha.clear();
        e.manFile.delete();
        e.fk.log.clear();
        res = e.run("");
        check("lost manifest: adopt, no writes", res.ok == 0 && e.fk.countLog("PUT ") == 0 && e.man.sha.size() == 3);
        // sửa
        write(e.root, "a.txt", "A2");
        res = e.run("note");
        eq("edit ok", res.ok, 1);
        eq("edit remote", new String(e.fk.files.get("a.txt"), "UTF-8"), "A2");
        eq("edit message prefixed", e.fk.messages.get(e.fk.messages.size() - 1), "note: Update a.txt");
        // xoá file cuối trong thư mục -> .gitkeep ảo thay thế
        new File(e.root, "d/b.txt").delete();
        res = e.run("");
        eq("delete last file in folder ok", res.ok, 2);
        check("folder kept via gitkeep", !e.fk.files.containsKey("d/b.txt") && e.fk.files.containsKey("d/.gitkeep"));
        // thêm file vào thư mục có .gitkeep ảo -> gitkeep bị xoá
        write(e.root, "d/new.txt", "N");
        res = e.run("");
        eq("add into kept folder ok", res.ok, 2);
        check("gitkeep cleaned", !e.fk.files.containsKey("d/.gitkeep") && e.fk.files.containsKey("d/new.txt"));
        // đổi tên
        e.fk.commits = 0;
        new File(e.root, "a.txt").renameTo(new File(e.root, "renamed.txt"));
        res = e.run("");
        eq("move ok", res.ok, 1);
        eq("move = 2 commits", e.fk.commits, 2);
        check("move result", e.fk.files.containsKey("renamed.txt") && !e.fk.files.containsKey("a.txt"));
        check("move message", e.fk.messages.get(e.fk.messages.size() - 2).equals("Move a.txt to renamed.txt"));
        check("move manifest", e.man.sha.containsKey("renamed.txt") && !e.man.sha.containsKey("a.txt"));
        // xoá thư mục cả cây
        rmrf(new File(e.root, "d"));
        res = e.run("");
        check("delete folder tree", res.ok >= 1 && !e.fk.files.containsKey("d/new.txt"));
        // xung đột: sửa ở remote
        write(e.root, "renamed.txt", "A-local-2");
        e.fk.files.put("renamed.txt", u("edited on github"));
        GitRemote.Tree t = e.remote.tree();
        GitSync.Plan p = GitSync.plan(GitSync.scan(e.root, null), e.man, t);
        GitSync.Change c = find(p, "renamed.txt");
        check("conflict detected", c != null && c.conflict && !c.checked);
        eq("conflict unselected => nothing runs", GitSync.selected(p).size(), 0);
        c.checked = true;
        GitSync.Runner rr = runner(e.remote, e.root, e.man, e.manFile, "");
        res = rr.run(GitSync.selected(p), (i, n, cc, s, info) -> { });
        eq("forced overwrite ok", res.ok, 1);
        eq("forced overwrite content", new String(e.fk.files.get("renamed.txt"), "UTF-8"), "A-local-2");
        // file lạ trên remote không bị xoá
        e.fk.files.put("stranger.txt", u("s"));
        res = e.run("");
        check("stranger kept", e.fk.files.containsKey("stranger.txt") && res.ok == 0);
        e.done();

        // --- 401 ngay từ đầu ---
        e = new Env("a.txt", "A", "b.txt", "B", "c.txt", "C");
        e.fk.hook = (m, pth) -> m.equals("PUT") ? new int[]{401, 0} : null;
        res = e.run("");
        check("401 aborted", res.aborted && res.errorCode == 401 && res.ok == 0 && res.failed == 1 && res.skipped == 2);
        check("401 message", res.error != null && res.error.contains("injected 401"));
        eq("401 nothing written", e.fk.files.size(), 0);
        check("401 manifest saved (empty)", e.manFile.exists() && GitSync.Manifest.load(e.manFile).sha.isEmpty());
        e.done();

        // --- 403 + Retry-After: thử lại một lần ---
        e = new Env("a.txt", "A", "b.txt", "B");
        java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();
        e.fk.hook = (m, pth) -> m.equals("PUT") && n.getAndIncrement() == 0 ? new int[]{403, 2} : null;
        sleeps.clear();
        res = e.run("");
        check("403 retry-after retried", res.ok == 2 && res.failed == 0 && sleeps.contains(2000L));
        e.done();
        // --- 403 không Retry-After: dừng cả đợt ---
        e = new Env("a.txt", "A", "b.txt", "B");
        e.fk.hook = (m, pth) -> m.equals("PUT") ? new int[]{403, 0} : null;
        res = e.run("");
        check("403 plain aborts", res.aborted && res.errorCode == 403 && res.ok == 0 && res.failed == 1 && res.skipped == 1);
        e.done();
        // --- 429 chờ quá lâu: không thử lại ---
        e = new Env("a.txt", "A", "b.txt", "B");
        e.fk.hook = (m, pth) -> m.equals("PUT") ? new int[]{429, 100} : null;
        sleeps.clear();
        res = e.run("");
        check("429 long wait aborts w/o retry", res.aborted && res.errorCode == 429 && !sleeps.contains(100000L) && e.fk.countLog("PUT ") == 1);
        e.done();
        // --- 422 một file: bỏ qua, làm tiếp ---
        e = new Env("a.txt", "A", "bad.txt", "B", "c.txt", "C");
        e.fk.hook = (m, pth) -> pth.endsWith("/bad.txt") && m.equals("PUT") ? new int[]{422, 0} : null;
        res = e.run("");
        check("422 continues", res.ok == 2 && res.failed == 1 && !res.aborted && res.errorCode == 422);
        check("422 manifest has the good ones", e.man.sha.containsKey("a.txt") && e.man.sha.containsKey("c.txt") && !e.man.sha.containsKey("bad.txt"));
        e.fk.hook = null;
        res = e.run("");
        check("422 fixed: retry only the failed one", res.ok == 1 && e.fk.files.containsKey("bad.txt"));
        e.done();
        // --- 3 lỗi liên tiếp: dừng ---
        e = new Env("f1", "1", "f2", "2", "f3", "3", "f4", "4", "f5", "5");
        e.fk.hook = (m, pth) -> m.equals("PUT") ? new int[]{422, 0} : null;
        res = e.run("");
        check("3 consecutive failures abort", res.aborted && res.failed == 3 && res.skipped == 2 && res.errorCode == 422);
        e.done();
        // --- thành công xen kẽ lỗi: không dừng ---
        e = new Env("f1", "1", "f2", "2", "f3", "3", "f4", "4", "f5", "5", "f6", "6");
        e.fk.hook = (m, pth) -> m.equals("PUT") && (pth.endsWith("/f1") || pth.endsWith("/f2") || pth.endsWith("/f4") || pth.endsWith("/f5")) ? new int[]{422, 0} : null;
        res = e.run("");
        check("failures not consecutive => no abort", !res.aborted && res.failed == 4 && res.ok == 2);
        e.done();
        // --- 409 một lần: thử lại sau 2 giây ---
        e = new Env("a.txt", "A");
        java.util.concurrent.atomic.AtomicInteger n2 = new java.util.concurrent.atomic.AtomicInteger();
        e.fk.hook = (m, pth) -> m.equals("PUT") && n2.getAndIncrement() == 0 ? new int[]{409, 0} : null;
        sleeps.clear();
        res = e.run("");
        check("409 retried once after 2s", res.ok == 1 && sleeps.contains(2000L));
        e.done();
        // --- 409 dai dẳng: thử đúng một lần rồi bỏ qua file đó ---
        e = new Env("a.txt", "A", "b.txt", "B");
        e.fk.hook = (m, pth) -> pth.endsWith("/a.txt") && m.equals("PUT") ? new int[]{409, 0} : null;
        res = e.run("");
        check("409 persistent: 2 attempts, continue", e.fk.countLog("PUT ") == 3 && res.failed == 1 && res.ok == 1 && !res.aborted && res.errorCode == 409);
        e.done();
        // --- 500 ---
        e = new Env("a.txt", "A", "b.txt", "B");
        e.fk.hook = (m, pth) -> m.equals("PUT") ? new int[]{500, 0} : null;
        res = e.run("");
        check("500 aborts", res.aborted && res.errorCode == 500 && res.skipped == 1);
        e.done();
        // --- lỗi mạng ---
        e = new Env("a.txt", "A", "b.txt", "B");
        e.fk.hook = (m, pth) -> {
            if (m.equals("PUT")) throw new IOException("Software caused connection abort");
            return null;
        };
        res = e.run("");
        check("network error aborts with code 0", res.aborted && res.errorCode == 0 && res.error.contains("connection abort"));
        e.done();
        // --- file biến mất giữa lúc lập kế hoạch và lúc chạy ---
        e = new Env("a.txt", "A", "gone.txt", "G", "z.txt", "Z");
        GitSync.Plan gp = planOf(e.root, e.man, e.remote.tree());
        new File(e.root, "gone.txt").delete();
        GitSync.Runner gr = runner(e.remote, e.root, e.man, e.manFile, "");
        res = gr.run(GitSync.selected(gp), (i, nn, cc, s, info) -> { });
        check("vanished file: failed, others ok, not aborted", res.failed == 1 && res.ok == 2 && !res.aborted && res.errorCode == 0);
        e.done();
        // --- file đổi giữa lúc lập kế hoạch và lúc chạy: sổ ghi SHA thật đã đẩy ---
        e = new Env("a.txt", "A");
        gp = planOf(e.root, e.man, e.remote.tree());
        write(e.root, "a.txt", "A-changed-after-plan");
        gr = runner(e.remote, e.root, e.man, e.manFile, "");
        res = gr.run(GitSync.selected(gp), (i, nn, cc, s, info) -> { });
        eq("changed-after-plan pushed new content", new String(e.fk.files.get("a.txt"), "UTF-8"), "A-changed-after-plan");
        eq("changed-after-plan manifest sha real", e.man.sha.get("a.txt"), sha("A-changed-after-plan"));
        check("changed-after-plan next plan clean", planOf(e.root, e.man, e.remote.tree()).changes.isEmpty());
        e.done();
        // --- đổi tên: xoá chỗ cũ lỗi sau khi đẩy chỗ mới ---
        e = new Env("old/n.txt", "NNN");
        e.run("");
        new File(e.root, "old/n.txt").renameTo(new File(e.root, "n.txt"));
        new File(e.root, "old").delete();
        e.fk.hook = (m, pth) -> m.equals("DELETE") && pth.endsWith("/old/n.txt") ? new int[]{422, 0} : null;
        res = e.run("");
        check("move: delete failed after put", res.failed == 1 && e.fk.files.containsKey("n.txt") && e.fk.files.containsKey("old/n.txt"));
        check("move: manifest has new, keeps old", e.man.sha.containsKey("n.txt") && e.man.sha.containsKey("old/n.txt"));
        e.fk.hook = null;
        e.run("");
        check("move: healed on next run", e.fk.files.containsKey("n.txt") && !e.fk.files.containsKey("old/n.txt"));
        e.done();
        // --- đổi tên: 409 khi xoá -> thử lại mà KHÔNG đẩy lại chỗ mới ---
        e = new Env("old/n.txt", "NNN");
        e.run("");
        new File(e.root, "old/n.txt").renameTo(new File(e.root, "n.txt"));
        new File(e.root, "old").delete();
        e.fk.log.clear();
        java.util.concurrent.atomic.AtomicInteger n3 = new java.util.concurrent.atomic.AtomicInteger();
        e.fk.hook = (m, pth) -> m.equals("DELETE") && pth.endsWith("/old/n.txt") && n3.getAndIncrement() == 0 ? new int[]{409, 0} : null;
        res = e.run("");
        check("move 409 on delete: retried w/o re-put", res.ok == 1 && e.fk.countLog("PUT ") == 1 && e.fk.countLog("DELETE ") == 2);
        e.done();
        // --- mất dữ liệu thư mục (ổ đĩa tháo ra): kế hoạch không chọn sẵn việc xoá ---
        e = new Env("a.txt", "A", "b.txt", "B");
        e.run("");
        File gone = new File(e.root, "a.txt");
        gone.delete();
        new File(e.root, "b.txt").delete();
        gp = planOf(e.root, e.man, e.remote.tree());
        check("wiped folder => nothing selected", gp.wiped && GitSync.selected(gp).isEmpty() && gp.count(GitSync.Kind.DEL) == 2);
        e.done();
        // --- GitLab đầu cuối ---
        Fakes.FakeGl fl = new Fakes.FakeGl();
        File root = tmp(), st = tmp();
        write(root, "a.txt", "A");
        write(root, "docs/b.txt", "B");
        write(root, "docs/deep/c.txt", "C");
        new File(root, "blank").mkdirs();
        GitRemote gr2 = GitApi.host(GitApi.GITLAB, "https://gitlab.example.org", "tok", fl).remote("team/sub/notes", "main", "site");
        GitSync.Manifest gman = new GitSync.Manifest();
        File gmf = new File(st, "g.tsv");
        fl.files.put("site/keep.me", u("k"));
        fl.files.put("README.md", u("outside prefix"));
        res = sync(gr2, root, gman, gmf, "bot");
        eq("gl first ok", res.ok, 4);
        eq("gl files", keys(fl.files), Arrays.asList("README.md", "site/a.txt", "site/blank/.gitkeep", "site/docs/b.txt", "site/docs/deep/c.txt", "site/keep.me"));
        eq("gl message", fl.messages.get(0), "bot: Add a.txt");
        write(root, "a.txt", "A-edited");
        new File(root, "docs/b.txt").renameTo(new File(root, "docs/b2.txt"));
        rmrf(new File(root, "docs/deep"));
        fl.commits = 0;
        res = sync(gr2, root, gman, gmf, "");
        check("gl edit+move+delete ok", res.ok == 3 && res.failed == 0);
        check("gl content", new String(fl.files.get("site/a.txt"), "UTF-8").equals("A-edited") && fl.files.containsKey("site/docs/b2.txt") && !fl.files.containsKey("site/docs/b.txt") && !fl.files.containsKey("site/docs/deep/c.txt"));
        check("gl outside prefix and stranger untouched", fl.files.containsKey("README.md") && fl.files.containsKey("site/keep.me"));
        eq("gl commits (mod 1 + move 2 + del 1 -> 4)", fl.commits, 4);
        check("gl idempotent", sync(gr2, root, gman, gmf, "").ok == 0);
        rmrf(root);
        rmrf(st);
    }

    // ------------------------------------------------------------------ Dừng
    static void stopTests() throws Exception {
        final Env e = new Env("a.txt", "A", "b.txt", "B", "c.txt", "C", "d.txt", "D");
        CountDownLatch inflight = new CountDownLatch(1);
        e.fk.hook = (m, pth) -> {
            if (m.equals("PUT") && pth.endsWith("/contents/b.txt")) {
                inflight.countDown();
                try {
                    e.fk.released.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
            }
            return null;
        };
        final GitSync.Plan plan = planOf(e.root, e.man, e.remote.tree());
        final GitSync.Runner rn = runner(e.remote, e.root, e.man, e.manFile, "");
        List<String> events = Collections.synchronizedList(new ArrayList<String>());
        ExecutorService ex = Executors.newSingleThreadExecutor();
        Future<GitSync.Result> fut = ex.submit(() -> rn.run(GitSync.selected(plan), (i, nn, c, s, info) -> events.add(c.path + ":" + s)));
        check("stop: request in flight", inflight.await(5, TimeUnit.SECONDS));
        rn.stop();
        GitSync.Result res = fut.get(10, TimeUnit.SECONDS);
        ex.shutdownNow();
        check("stop flags", res.stopped && !res.aborted && res.failed == 0);
        eq("stop counts", res.ok + res.skipped, 4);
        eq("stop ok=1", res.ok, 1);
        eq("stop skipped=3", res.skipped, 3);
        eq("stop events", new ArrayList<>(events), Arrays.asList("a.txt:RUNNING", "a.txt:OK", "b.txt:RUNNING", "b.txt:SKIPPED", "c.txt:SKIPPED", "d.txt:SKIPPED"));
        eq("stop remote only a", keys(e.fk.files), Arrays.asList("a.txt"));
        eq("stop manifest saved only a", new ArrayList<>(GitSync.Manifest.load(e.manFile).sha.keySet()), Arrays.asList("a.txt"));
        GitException ge = expectGit(() -> {
            e.remote.put("zzz", u("z"), "m", "");
            return null;
        });
        check("stop: session is dead", ge != null && ge.code == 0);
        // làm lại bằng phiên mới: hoàn tất phần còn lại
        e.fk.aborted = false;
        e.fk.hook = null;
        e.remote = GitApi.host(GitApi.GITHUB, "", "tok", e.fk).remote("tester/notes", "main", "");
        res = e.run("");
        check("resume after stop finishes the rest", res.ok == 3 && keys(e.fk.files).size() == 4);
        e.done();

        // dừng trước khi chạy
        Env e3 = new Env("a.txt", "A", "b.txt", "B");
        GitSync.Plan plan3 = planOf(e3.root, e3.man, e3.remote.tree());
        GitSync.Runner rn3 = runner(e3.remote, e3.root, e3.man, e3.manFile, "");
        rn3.stop();
        res = rn3.run(GitSync.selected(plan3), (i, nn, c, s, info) -> { });
        check("stop before run: all skipped", res.stopped && res.ok == 0 && res.skipped == 2 && e3.fk.files.isEmpty());
        e3.done();

        // dừng trong lúc nghỉ giữa hai lần ghi (bộ ngủ thật) — dùng GitLab nghỉ 250 ms
        Fakes.FakeGl fl = new Fakes.FakeGl();
        File root = tmp(), st = tmp();
        write(root, "a", "1");
        write(root, "b", "2");
        write(root, "c", "3");
        GitRemote gr = GitApi.host(GitApi.GITLAB, "https://gitlab.example.org", "tok", fl).remote("team/sub/notes", "main", "");
        GitSync.Manifest man = new GitSync.Manifest();
        File mf = new File(st, "m.tsv");
        GitSync.Plan gp = planOf(root, man, new GitRemote.Tree());
        GitSync.Runner real = new GitSync.Runner(gr, root, man, "", () -> {
            try {
                man.save(mf);
            } catch (IOException ex2) {
                throw new RuntimeException(ex2);
            }
        });
        CountDownLatch firstOk = new CountDownLatch(1);
        ExecutorService ex3 = Executors.newSingleThreadExecutor();
        GitSync.Runner fr = real;
        Future<GitSync.Result> f3 = ex3.submit(() -> fr.run(GitSync.selected(gp), (i, nn, c, s, info) -> {
            if (s == GitSync.State.OK) firstOk.countDown();
        }));
        firstOk.await(5, TimeUnit.SECONDS);
        long t0 = System.currentTimeMillis();
        real.stop();
        res = f3.get(5, TimeUnit.SECONDS);
        ex3.shutdownNow();
        check("stop during pacing: prompt", System.currentTimeMillis() - t0 < 200);
        check("stop during pacing: counts", res.stopped && res.ok >= 1 && res.ok + res.skipped == 3);
        rmrf(root);
        rmrf(st);
    }

    // ------------------------------------------------------------------ các thứ lẻ
    static void misc() throws Exception {
        GitHttpImpl http = new GitHttpImpl();
        http.abort();
        boolean thrown = false;
        try {
            http.request("GET", "https://api.github.com/user", null, null);
        } catch (IOException e) {
            thrown = e.getMessage().contains("aborted");
        }
        check("GitHttpImpl abort is sticky (no network touched)", thrown);
        Fakes.FakeGh fk = new Fakes.FakeGh();
        File root = tmp(), st = tmp();
        GitSync.Manifest man = new GitSync.Manifest();
        GitSync.Runner r = new GitSync.Runner(GitApi.host(GitApi.GITHUB, "", "tok", fk).remote("tester/notes", "main", ""), root, man, "  ", () -> { });
        long t0 = System.currentTimeMillis();
        r.sleeper.sleep(120);
        check("default sleeper sleeps", System.currentTimeMillis() - t0 >= 100);
        Thread th = new Thread(() -> {
            try {
                Thread.sleep(60);
            } catch (InterruptedException ignored) {
                // không làm gì
            }
            r.stop();
        });
        t0 = System.currentTimeMillis();
        th.start();
        r.sleeper.sleep(5000);
        check("default sleeper wakes on stop", System.currentTimeMillis() - t0 < 1000 && r.stopped());
        th.join();
        check("GitLinks-free helpers: selected() on empty", GitSync.selected(new GitSync.Plan()).isEmpty());
        // thông điệp dài bị cắt
        Fakes.FakeGh fk2 = new Fakes.FakeGh();
        fk2.empty = true;
        StringBuilder longMsg = new StringBuilder();
        for (int i = 0; i < 1000; i++) longMsg.append('x');
        write(root, "m.txt", "M");
        GitRemote rem = GitApi.host(GitApi.GITHUB, "", "tok", fk2).remote("tester/notes", "main", "");
        sync(rem, root, new GitSync.Manifest(), new File(st, "x.tsv"), longMsg.toString());
        check("long commit message capped", fk2.messages.get(0).length() == 500);
        rmrf(root);
        rmrf(st);
    }
}
