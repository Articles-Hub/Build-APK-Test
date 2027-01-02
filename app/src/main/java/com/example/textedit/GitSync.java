package com.example.textedit;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Bộ não của con bot: quét thư mục trên máy, so với repo (và với "sổ" ghi lại lần đẩy trước) để ra danh sách thay đổi
 * (thêm / sửa / xoá / đổi tên), rồi thực hiện từng thay đổi — mỗi thay đổi một commit.
 *
 * <p>Nguyên tắc an toàn: chỉ đẩy lên, không kéo về; không bao giờ xoá file mà bot chưa từng đẩy; thay đổi có xung đột
 * (remote đã khác so với lần đẩy trước) và lệnh xoá hàng loạt mặc định KHÔNG được chọn sẵn; mọi so sánh dựa trên mã SHA
 * blob thật của Git nên chạy lại bao nhiêu lần cũng không đẩy trùng.
 */
final class GitSync {
    private GitSync() { }

    static final long MAX_SIZE = 10L * 1024 * 1024;
    static final long MAX_TOTAL = 300L * 1024 * 1024;
    static final int MAX_FILES = 5000;
    static final int MAX_DEPTH = 40;
    static final String KEEP = ".gitkeep";

    // ================= Sổ ghi lần đẩy trước =================

    /** Đường dẫn -> SHA blob lúc đẩy lần trước. Lưu dạng "sha<TAB>đường dẫn" mỗi dòng. */
    static final class Manifest {
        final Map<String, String> sha = new TreeMap<>();

        static Manifest load(File f) {
            Manifest m = new Manifest();
            if (f == null || !f.isFile()) return m;
            try {
                BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
                try {
                    String line;
                    while ((line = r.readLine()) != null) {
                        int t = line.indexOf('\t');
                        if (t != 40) continue;
                        String s = line.substring(0, 40);
                        String p = line.substring(41);
                        if (!s.matches("[0-9a-f]{40}")) continue;
                        if (!p.equals(GitUtil.cleanPath(p))) continue;
                        m.sha.put(p, s);
                    }
                } finally {
                    r.close();
                }
            } catch (IOException e) {
                return new Manifest();
            }
            return m;
        }

        void save(File f) throws IOException {
            File dir = f.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new IOException("cannot create " + dir);
            File tmp = new File(f.getPath() + ".tmp");
            Writer w = new OutputStreamWriter(new FileOutputStream(tmp), "UTF-8");
            try {
                for (Map.Entry<String, String> e : sha.entrySet()) {
                    w.write(e.getValue());
                    w.write('\t');
                    w.write(e.getKey());
                    w.write('\n');
                }
            } finally {
                w.close();
            }
            if (!tmp.renameTo(f)) {
                if (f.exists() && !f.delete()) throw new IOException("cannot replace " + f);
                if (!tmp.renameTo(f)) throw new IOException("cannot rename " + tmp);
            }
        }
    }

    // ================= Quét thư mục =================

    static final class Entry {
        final String sha;
        final long size;
        /** File ".gitkeep" do bot tự thêm để Git giữ được thư mục rỗng (không có thật trên máy). */
        final boolean virtual;

        Entry(String sha, long size, boolean virtual) {
            this.sha = sha;
            this.size = size;
            this.virtual = virtual;
        }
    }

    static final class Scan {
        final Map<String, Entry> files = new TreeMap<>();
        /** File/thư mục bị bỏ qua vì quá lớn, tên lạ hoặc không đọc được. */
        final List<String> skipped = new ArrayList<>();
        /** Vượt giới hạn số file / dung lượng: kết quả chưa đầy đủ nên không được dùng để xoá gì cả. */
        boolean tooMany;
    }

    interface Cancel {
        boolean cancelled();
    }

    private static final Set<String> IGNORED_NAMES = new HashSet<>(Arrays.asList(
            ".git", ".drafts", ".ds_store", "thumbs.db", ".nomedia", ".trash", ".thumbnails"));
    private static final String[] IGNORED_SUFFIX = {".bak", "~", ".tmp", ".swp", ".crdownload", ".part"};

    static boolean ignored(String name) {
        String n = name.toLowerCase(java.util.Locale.US);
        if (IGNORED_NAMES.contains(n)) return true;
        for (String s : IGNORED_SUFFIX) {
            if (n.endsWith(s)) return true;
        }
        return false;
    }

    private static boolean oddName(String name) {
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 32 || c == 127 || c == '\\') return true;
        }
        return false;
    }

    static Scan scan(File root, Cancel cancel) throws IOException {
        Scan s = new Scan();
        String canon = root.getCanonicalPath();
        if (root.listFiles() == null) throw new IOException("cannot read folder");
        walk(root, canon, "", 0, s, new long[1], cancel);
        return s;
    }

    /** Trả về true nếu thư mục này đóng góp ít nhất một mục (file thật hoặc .gitkeep ảo). */
    private static boolean walk(File dir, String dirCanon, String rel, int depth, Scan s, long[] total, Cancel c) throws IOException {
        if (c != null && c.cancelled()) throw new IOException("cancelled");
        File[] list = dir.listFiles();
        if (list == null) {
            s.skipped.add(rel.isEmpty() ? "/" : rel + "/");
            return false;
        }
        Arrays.sort(list, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().compareTo(b.getName());
            }
        });
        boolean any = false;
        for (File f : list) {
            if (s.tooMany) return any;
            String name = f.getName();
            if (ignored(name)) continue;
            String r = GitUtil.join(rel, name);
            if (oddName(name)) {
                s.skipped.add(r);
                continue;
            }
            boolean isDir = f.isDirectory();
            if (!isDir && !f.isFile()) continue;
            // bỏ qua liên kết tượng trưng (tránh vòng lặp và thoát ra ngoài thư mục gốc)
            String canon = f.getCanonicalPath();
            if (!canon.equals(dirCanon + File.separator + name)) continue;
            if (isDir) {
                if (depth + 1 > MAX_DEPTH) {
                    s.skipped.add(r + "/");
                    continue;
                }
                boolean sub = walk(f, canon, r, depth + 1, s, total, c);
                if (!sub && !s.tooMany) {
                    s.files.put(r + "/" + KEEP, new Entry(GitUtil.EMPTY_SHA, 0, true));
                }
                any = true;
            } else {
                long len = f.length();
                if (len > MAX_SIZE) {
                    s.skipped.add(r);
                    continue;
                }
                if (s.files.size() >= MAX_FILES) {
                    s.tooMany = true;
                    return any;
                }
                total[0] += len;
                if (total[0] > MAX_TOTAL) {
                    s.tooMany = true;
                    return any;
                }
                String sha;
                try {
                    sha = GitUtil.blobSha(f);
                } catch (IOException e) {
                    s.skipped.add(r);
                    continue;
                }
                s.files.put(r, new Entry(sha, len, false));
                any = true;
            }
        }
        return any;
    }

    // ================= Lập kế hoạch =================

    enum Kind { MOVE, ADD, MOD, DEL }

    static final class Change {
        final Kind kind;
        final String path;
        /** Đổi tên: đường dẫn cũ. */
        final String from;
        final String sha;
        final long size;
        final boolean virtual;
        /** Remote đã khác so với lần đẩy trước (có người sửa chỗ khác) — ghi đè / xoá có thể mất dữ liệu ở đó. */
        boolean conflict;
        /** Được chọn sẵn hay không (người dùng tự đổi được). */
        boolean checked;
        /** SHA hiện có của "path" trên remote: mã / "" (chưa có) / null (chưa biết). */
        String known;
        String knownFrom;

        Change(Kind kind, String path, String from, String sha, long size, boolean virtual) {
            this.kind = kind;
            this.path = path;
            this.from = from;
            this.sha = sha;
            this.size = size;
            this.virtual = virtual;
        }
    }

    static final class Plan {
        final List<Change> changes = new ArrayList<>();
        /** Remote đã có đúng nội dung này: ghi vào sổ, không cần đẩy. */
        final Map<String, String> adopt = new TreeMap<>();
        /** Vốn đã vắng trên remote: bỏ khỏi sổ. */
        final List<String> drop = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        boolean remoteUnknown;
        boolean tooMany;
        /** Thư mục trống hoặc mất hàng loạt file: các lệnh xoá không được chọn sẵn. */
        boolean wiped;

        int count(Kind k) {
            int n = 0;
            for (Change c : changes) {
                if (c.kind == k) n++;
            }
            return n;
        }
    }

    private static final Comparator<Change> BY_PATH = new Comparator<Change>() {
        @Override
        public int compare(Change a, Change b) {
            return a.path.compareTo(b.path);
        }
    };

    static Plan plan(Scan scan, Manifest man, GitRemote.Tree remote) {
        Plan p = new Plan();
        p.skipped = scan.skipped;
        if (scan.tooMany) {
            p.tooMany = true;
            return p;
        }
        boolean trunc = remote == null || remote.truncated;
        Map<String, String> rf = remote == null ? Collections.<String, String>emptyMap() : remote.files;
        p.remoteUnknown = trunc;

        List<Change> adds = new ArrayList<>();
        List<Change> mods = new ArrayList<>();
        List<Change> dels = new ArrayList<>();

        for (Map.Entry<String, Entry> e : scan.files.entrySet()) {
            String path = e.getKey();
            Entry en = e.getValue();
            String m = man.sha.get(path);
            String r = rf.get(path);
            if (r != null || !trunc) {
                if (r != null && r.equals(en.sha)) {
                    if (!en.sha.equals(m)) p.adopt.put(path, en.sha);
                    continue;
                }
                if (r == null) {
                    Change c = new Change(Kind.ADD, path, null, en.sha, en.size, en.virtual);
                    c.known = "";
                    adds.add(c);
                } else {
                    Change c = new Change(Kind.MOD, path, null, en.sha, en.size, en.virtual);
                    c.known = r;
                    c.conflict = !r.equals(m);
                    mods.add(c);
                }
            } else {
                // danh sách remote bị cắt và file này không có trong phần nhận được: chỉ dựa vào sổ
                if (en.sha.equals(m)) continue;
                Change c = new Change(m == null ? Kind.ADD : Kind.MOD, path, null, en.sha, en.size, en.virtual);
                c.known = null;
                if (c.kind == Kind.ADD) adds.add(c);
                else mods.add(c);
            }
        }

        for (Map.Entry<String, String> e : man.sha.entrySet()) {
            String path = e.getKey();
            if (scan.files.containsKey(path)) continue;
            String m = e.getValue();
            String r = rf.get(path);
            boolean keep = path.equals(KEEP) || path.endsWith("/" + KEEP);
            if (r == null && !trunc) {
                p.drop.add(path);
                continue;
            }
            Change c = new Change(Kind.DEL, path, null, m, 0, keep && GitUtil.EMPTY_SHA.equals(m));
            c.known = r;
            c.conflict = r != null && !r.equals(m);
            dels.add(c);
        }

        Collections.sort(adds, BY_PATH);
        Collections.sort(mods, BY_PATH);
        Collections.sort(dels, BY_PATH);

        // Ghép "xoá chỗ cũ + thêm chỗ mới cùng nội dung" thành một lệnh Đổi tên / Di chuyển.
        List<Change> moves = new ArrayList<>();
        List<Change> keptAdds = new ArrayList<>();
        Set<Change> usedDel = new HashSet<>();
        for (Change a : adds) {
            Change pair = null;
            if (!GitUtil.EMPTY_SHA.equals(a.sha)) {
                for (Change d : dels) {
                    if (usedDel.contains(d) || d.conflict || !d.sha.equals(a.sha)) continue;
                    if (pair == null) pair = d;
                    if (base(d.path).equals(base(a.path))) {
                        pair = d;
                        break;
                    }
                }
            }
            if (pair == null) {
                keptAdds.add(a);
                continue;
            }
            usedDel.add(pair);
            Change mv = new Change(Kind.MOVE, a.path, pair.path, a.sha, a.size, false);
            mv.known = a.known;
            mv.knownFrom = pair.known;
            moves.add(mv);
        }
        List<Change> keptDels = new ArrayList<>();
        for (Change d : dels) {
            if (!usedDel.contains(d)) keptDels.add(d);
        }

        int delCount = keptDels.size() + moves.size() * 0;
        p.wiped = (scan.files.isEmpty() && !man.sha.isEmpty()) || (delCount >= 10 && delCount * 2 >= man.sha.size());

        p.changes.addAll(moves);
        p.changes.addAll(keptAdds);
        p.changes.addAll(mods);
        p.changes.addAll(keptDels);
        for (Change c : p.changes) {
            c.checked = !c.conflict && !(c.kind == Kind.DEL && p.wiped);
        }
        return p;
    }

    private static String base(String path) {
        int i = path.lastIndexOf('/');
        return i < 0 ? path : path.substring(i + 1);
    }

    /** Áp phần "không cần đẩy" của kế hoạch vào sổ. Trả về true nếu sổ có thay đổi. */
    static boolean applySilent(Manifest man, Plan p) {
        boolean changed = false;
        for (Map.Entry<String, String> e : p.adopt.entrySet()) {
            if (!e.getValue().equals(man.sha.put(e.getKey(), e.getValue()))) changed = true;
        }
        for (String d : p.drop) {
            if (man.sha.remove(d) != null) changed = true;
        }
        return changed;
    }

    // ================= Thực hiện =================

    enum State { RUNNING, OK, FAILED, SKIPPED }

    interface Listener {
        /** info: thông báo lỗi khi FAILED, ngược lại null. Gọi từ luồng nền. */
        void onStep(int index, int total, Change change, State state, String info);
    }

    static final class Result {
        int ok;
        int failed;
        int skipped;
        boolean stopped;
        boolean aborted;
        String error;
        /** Mã của lỗi đầu tiên (0 = lỗi mạng), -1 nếu không có lỗi. */
        int errorCode = -1;
    }

    interface Sleeper {
        void sleep(long ms) throws InterruptedException;
    }

    static final class Runner {
        private final GitRemote remote;
        private final File root;
        private final Manifest man;
        private final String userMessage;
        private final Runnable saveManifest;
        private volatile boolean stopFlag;
        Sleeper sleeper = new Sleeper() {
            @Override
            public void sleep(long ms) throws InterruptedException {
                long end = System.currentTimeMillis() + ms;
                while (!stopFlag) {
                    long left = end - System.currentTimeMillis();
                    if (left <= 0) return;
                    Thread.sleep(Math.min(left, 100));
                }
            }
        };

        Runner(GitRemote remote, File root, Manifest man, String userMessage, Runnable saveManifest) {
            this.remote = remote;
            this.root = root;
            this.man = man;
            this.userMessage = userMessage == null ? "" : userMessage.trim();
            this.saveManifest = saveManifest;
        }

        /** Dừng ngay: ngắt yêu cầu đang chạy, không làm thêm gì. Phiên remote này không dùng lại được. */
        void stop() {
            stopFlag = true;
            remote.abort();
        }

        boolean stopped() {
            return stopFlag;
        }

        private String message(Change c) {
            String def;
            switch (c.kind) {
                case ADD: def = "Add " + c.path; break;
                case MOD: def = "Update " + c.path; break;
                case DEL: def = "Delete " + c.path; break;
                default: def = "Move " + c.from + " to " + c.path;
            }
            String m = userMessage.isEmpty() ? def : userMessage + ": " + def;
            return m.length() > 500 ? m.substring(0, 500) : m;
        }

        private static boolean retryable(GitException e) {
            if (e.code == 409) return true;
            return (e.code == 403 || e.code == 429) && e.retryAfterSec > 0 && e.retryAfterSec <= 60;
        }

        /** Đọc file, đẩy lên và ghi sổ. Trả về SHA thực đã đẩy. */
        private String putFile(Change c, String path, String known) throws IOException {
            byte[] data;
            if (c.virtual) {
                data = new byte[0];
            } else {
                File f = new File(root, path);
                if (!f.isFile()) throw new IOException("file is gone: " + path);
                if (f.length() > MAX_SIZE) throw new IOException("file too large: " + path);
                InputStream in = new FileInputStream(f);
                try {
                    data = Backends.readAll(in);
                } finally {
                    in.close();
                }
            }
            remote.put(path, data, message(c), known);
            return GitUtil.blobSha(data);
        }

        private void execute(Change c, boolean[] putDone) throws IOException {
            switch (c.kind) {
                case ADD:
                case MOD:
                    man.sha.put(c.path, putFile(c, c.path, c.known));
                    break;
                case DEL:
                    remote.delete(c.path, message(c), c.known);
                    man.sha.remove(c.path);
                    break;
                default: // MOVE: đẩy chỗ mới trước, rồi mới xoá chỗ cũ (đứt giữa chừng cũng không mất dữ liệu)
                    if (!putDone[0]) {
                        man.sha.put(c.path, putFile(c, c.path, c.known));
                        putDone[0] = true;
                    }
                    remote.delete(c.from, message(c), c.knownFrom);
                    man.sha.remove(c.from);
            }
        }

        private void runOne(Change c) throws IOException {
            boolean[] putDone = new boolean[1];
            for (int attempt = 0; ; attempt++) {
                try {
                    execute(c, putDone);
                    return;
                } catch (GitException e) {
                    if (attempt == 0 && !stopFlag && retryable(e)) {
                        try {
                            sleeper.sleep((e.code == 409 ? 2 : e.retryAfterSec) * 1000L);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            throw e;
                        }
                        if (stopFlag) throw e;
                        continue;
                    }
                    throw e;
                }
            }
        }

        /** Chạy lần lượt các thay đổi đã chọn (gọi từ luồng nền). */
        Result run(List<Change> list, Listener l) {
            Result res = new Result();
            int total = list.size();
            int sinceSave = 0;
            int consecutive = 0;
            try {
                for (int i = 0; i < total; i++) {
                    Change c = list.get(i);
                    if (stopFlag || res.aborted) {
                        if (stopFlag) res.stopped = true;
                        res.skipped++;
                        l.onStep(i, total, c, State.SKIPPED, null);
                        continue;
                    }
                    l.onStep(i, total, c, State.RUNNING, null);
                    try {
                        runOne(c);
                        res.ok++;
                        consecutive = 0;
                        if (++sinceSave >= 5) {
                            sinceSave = 0;
                            saveManifest.run();
                        }
                        l.onStep(i, total, c, State.OK, null);
                    } catch (IOException e) {
                        if (stopFlag) {
                            res.stopped = true;
                            res.skipped++;
                            l.onStep(i, total, c, State.SKIPPED, null);
                            continue;
                        }
                        GitException ge = e instanceof GitException ? (GitException) e : null;
                        boolean fromRemote = ge != null;
                        int code = ge != null ? ge.code : -2;
                        String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                        res.failed++;
                        consecutive++;
                        if (res.error == null) {
                            res.error = msg;
                            res.errorCode = code == -2 ? 0 : code;
                        }
                        l.onStep(i, total, c, State.FAILED, msg);
                        if ((fromRemote && ge.fatal()) || consecutive >= 3) res.aborted = true;
                    }
                    if (i + 1 < total && !stopFlag && !res.aborted) {
                        try {
                            sleeper.sleep(remote.pacingMs());
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            stopFlag = true;
                        }
                    }
                }
            } finally {
                saveManifest.run();
            }
            return res;
        }
    }

    /** Dùng cho kiểm thử và giao diện: gom các thay đổi đang được chọn. */
    static List<Change> selected(Plan p) {
        List<Change> out = new ArrayList<>();
        for (Change c : p.changes) {
            if (c.checked) out.add(c);
        }
        return out;
    }

    /** Bảng băm tên -> số lượng cho dòng tóm tắt. */
    static Map<Kind, Integer> counts(List<Change> list) {
        Map<Kind, Integer> m = new LinkedHashMap<>();
        for (Kind k : Kind.values()) m.put(k, 0);
        for (Change c : list) m.put(c.kind, m.get(c.kind) + 1);
        return m;
    }
}
