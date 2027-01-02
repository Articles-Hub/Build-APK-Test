#!/usr/bin/env python3
"""Biên dịch kiểm tra: sinh R.java từ res/, thay RemoteFsImpl (cần commons-net/jsch) bằng bản rỗng, chạy javac với android.jar."""
import os, re, sys, subprocess, shutil, glob

HERE = os.path.dirname(os.path.abspath(__file__))
AJ = os.path.join(HERE, 'sdk/android-platforms/android-34/android.jar')

def names_in_values(resdir):
    out = {'string': set(), 'color': set(), 'style': set(), 'dimen': set(), 'array': set(), 'bool': set(), 'integer': set(), 'attr': set()}
    for d in glob.glob(os.path.join(resdir, 'values*')):
        for f in glob.glob(os.path.join(d, '*.xml')):
            t = open(f, encoding='utf-8').read()
            for m in re.finditer(r'<(string|color|style|dimen|string-array|integer-array|array|bool|integer|attr)\s+name="([^"]+)"', t):
                kind = m.group(1)
                if kind in ('string-array', 'integer-array'): kind = 'array'
                out[kind].add(m.group(2).replace('.', '_'))
    return out

def gen_r(resdir, pkg):
    types = names_in_values(resdir)
    for kind in ('drawable', 'layout', 'anim', 'menu', 'mipmap', 'xml', 'raw', 'animator', 'color', 'font'):
        for d in glob.glob(os.path.join(resdir, kind + '*')):
            for f in os.listdir(d):
                if os.path.isfile(os.path.join(d, f)):
                    types.setdefault(kind, set()).add(os.path.splitext(f)[0])
    ids = set()
    for f in glob.glob(os.path.join(resdir, '**', '*.xml'), recursive=True):
        t = open(f, encoding='utf-8').read()
        for m in re.finditer(r'@\+?id/([A-Za-z0-9_.]+)', t):
            ids.add(m.group(1).replace('.', '_'))
    types['id'] = ids
    lines = ['package %s;' % pkg, '', 'public final class R {', '    private R() { }']
    tno = 1
    for kind in sorted(types):
        lines.append('    public static final class %s {' % kind)
        lines.append('        private %s() { }' % kind)
        i = 0
        for n in sorted(types[kind]):
            lines.append('        public static final int %s = 0x7f%02x%04x;' % (n, tno, i))
            i += 1
        lines.append('    }')
        tno += 1
    lines.append('}')
    return '\n'.join(lines) + '\n'

def remote_stub():
    return '''package com.example.textedit;
import android.content.SharedPreferences;
import java.util.List;
/** Bản rỗng chỉ để biên dịch kiểm tra (bản thật cần commons-net + jsch). */
final class RemoteFsImpl {
    private RemoteFsImpl() { }
    static String join(String dir, String name) {
        if (dir == null || dir.isEmpty() || dir.equals("/")) return "/" + name;
        return dir.endsWith("/") ? dir + name : dir + "/" + name;
    }
    static void sortEntries(List<RemoteEntry> list) { }
    static abstract class Stub implements RemoteFs {
        public List<RemoteEntry> list(String dir) throws Exception { throw new UnsupportedOperationException(); }
        public byte[] read(String path) throws Exception { throw new UnsupportedOperationException(); }
        public void write(String path, byte[] data, String message) throws Exception { throw new UnsupportedOperationException(); }
        public boolean wantsMessage() { return false; }
        public String start() { return "/"; }
    }
    static final class Ftp extends Stub { Ftp(String host, int port, String user, String pass, boolean tls, String start) { } }
    static final class Sftp extends Stub { Sftp(String host, int port, String user, String pass, String start, SharedPreferences hostKeys) { } }
    static final class GitHub extends Stub { GitHub(String token, String repo, String branch, String start) { } }
    static final class GitLab extends Stub { GitLab(String base, String token, String project, String branch, String start) { } }
}
'''

def main():
    repo = os.path.abspath(sys.argv[1]); scratch = os.path.abspath(sys.argv[2])
    resdir = os.path.join(repo, 'app/src/main/res')
    srcdir = os.path.join(repo, 'app/src/main/java')
    gen = os.path.join(scratch, 'gen'); classes = os.path.join(scratch, 'classes')
    for d in (gen, classes):
        if os.path.isdir(d): shutil.rmtree(d)
        os.makedirs(d)
    pkgdir = os.path.join(gen, 'com/example/textedit'); os.makedirs(pkgdir)
    open(os.path.join(pkgdir, 'R.java'), 'w', encoding='utf-8').write(gen_r(resdir, 'com.example.textedit'))
    open(os.path.join(pkgdir, 'RemoteFsImpl.java'), 'w', encoding='utf-8').write(remote_stub())
    files = [f for f in glob.glob(os.path.join(srcdir, '**', '*.java'), recursive=True) if os.path.basename(f) != 'RemoteFsImpl.java']
    files += glob.glob(os.path.join(gen, '**', '*.java'), recursive=True)
    cmd = ['javac', '-encoding', 'UTF-8', '-source', '8', '-target', '8', '-Xlint:-options', '-Xlint:unchecked', '-nowarn',
           '-d', classes, '-cp', AJ] + files
    p = subprocess.run(cmd, capture_output=True, text=True)
    err = '\n'.join(l for l in p.stderr.splitlines() if not l.startswith('Picked up'))
    if p.returncode != 0:
        print(err); print('javac FAILED'); sys.exit(1)
    if err.strip(): print(err)
    print('javac OK (%d files)' % len(files))

main()
