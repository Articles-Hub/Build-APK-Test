package com.example.textedit;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Kho các liên kết thư mục ↔ repo. Token nằm trong SharedPreferences "gitlinks" (riêng tư của app, đã loại khỏi
 * sao lưu tự động trong manifest); sổ "đã đẩy gì" của từng liên kết là một file .tsv trong thư mục dữ liệu của app.
 */
final class GitLinks {
    private GitLinks() { }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("gitlinks", Context.MODE_PRIVATE);
    }

    static List<GitLink> all(Context c) {
        return GitLink.decodeAll(sp(c).getString("links", ""));
    }

    private static void saveAll(Context c, List<GitLink> list) {
        sp(c).edit().putString("links", GitLink.encodeAll(list)).commit();
    }

    static GitLink find(Context c, String id) {
        for (GitLink l : all(c)) {
            if (l.id.equals(id)) return l;
        }
        return null;
    }

    /** Thêm mới hoặc thay thế theo id. */
    static void put(Context c, GitLink link) {
        List<GitLink> list = all(c);
        boolean done = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(link.id)) {
                list.set(i, link);
                done = true;
                break;
            }
        }
        if (!done) list.add(link);
        saveAll(c, list);
    }

    /** Bỏ liên kết (xoá cả token và sổ). Không đụng tới file trên máy hay trên repo. */
    static void remove(Context c, String id) {
        List<GitLink> list = new ArrayList<>();
        for (GitLink l : all(c)) {
            if (!l.id.equals(id)) list.add(l);
        }
        saveAll(c, list);
        File m = manifestFile(c, id);
        if (m.exists()) m.delete();
    }

    static File manifestFile(Context c, String id) {
        return new File(new File(c.getApplicationContext().getFilesDir(), "gitbot"), id + ".tsv");
    }

    /** Liên kết chứa file này (chọn thư mục sâu nhất nếu có nhiều). */
    static GitLink forFile(Context c, File file) {
        GitLink best = null;
        for (GitLink l : all(c)) {
            if (l.contains(file) && (best == null || l.localDir.length() > best.localDir.length())) best = l;
        }
        return best;
    }

    /** Liên kết cần hỏi khi lưu file này (đã bật "hỏi khi lưu"), hoặc null. */
    static GitLink askFor(Context c, File file) {
        GitLink l = forFile(c, file);
        return l != null && l.ask ? l : null;
    }
}
