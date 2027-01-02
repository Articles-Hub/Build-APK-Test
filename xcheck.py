#!/usr/bin/env python3
"""Kiểm tra XML tài nguyên: đúng cú pháp, tham chiếu @type/name tồn tại, lớp trong manifest/layout tồn tại."""
import os, re, sys, glob
import xml.etree.ElementTree as ET

repo = os.path.abspath(sys.argv[1])
res = os.path.join(repo, 'app/src/main/res')
main = os.path.join(repo, 'app/src/main')
bad = 0
def err(msg):
    global bad
    bad += 1; print(msg)

defined = {}
for f in glob.glob(os.path.join(res, 'values*', '*.xml')):
    t = open(f, encoding='utf-8').read()
    for m in re.finditer(r'<(string|color|style|dimen|bool|integer|string-array|array)\s+name="([^"]+)"', t):
        k = m.group(1).replace('string-array', 'array')
        defined.setdefault(k, set()).add(m.group(2))
for d in glob.glob(os.path.join(res, '*')):
    k = re.sub(r'-.*', '', os.path.basename(d))
    if k.startswith('values') or not os.path.isdir(d): continue
    for f in os.listdir(d):
        defined.setdefault(k, set()).add(os.path.splitext(f)[0])
allxml = glob.glob(os.path.join(res, '**', '*.xml'), recursive=True) + [os.path.join(main, 'AndroidManifest.xml')]
for f in allxml:
    try:
        ET.parse(f)
    except ET.ParseError as e:
        err('XML lỗi %s: %s' % (os.path.relpath(f, repo), e)); continue
    t = open(f, encoding='utf-8').read()
    for m in re.finditer(r'@\+id/([A-Za-z0-9_.]+)', t):
        defined.setdefault('id', set()).add(m.group(1))
for f in allxml:
    t = open(f, encoding='utf-8').read()
    for m in re.finditer(r'@(?!android:)(?!\+)([a-z]+)/([A-Za-z0-9_.]+)', t):
        kind, name = m.group(1), m.group(2)
        if name.replace('.', '_') not in {n.replace('.', '_') for n in defined.get(kind, set())} and name not in defined.get(kind, set()):
            err('thiếu tài nguyên @%s/%s (trong %s)' % (kind, name, os.path.relpath(f, repo)))
# lớp trong manifest / layout
java = set()
for f in glob.glob(os.path.join(main, 'java', '**', '*.java'), recursive=True):
    java.add(os.path.splitext(os.path.basename(f))[0])
man = open(os.path.join(main, 'AndroidManifest.xml'), encoding='utf-8').read()
for m in re.finditer(r'android:name="\.([A-Za-z0-9_]+)"', man):
    if m.group(1) not in java: err('manifest: thiếu lớp %s' % m.group(1))
for f in glob.glob(os.path.join(res, 'layout*', '*.xml')):
    t = open(f, encoding='utf-8').read()
    for m in re.finditer(r'<(com\.example\.textedit\.[A-Za-z0-9_]+)', t):
        if m.group(1).split('.')[-1] not in java: err('layout: thiếu lớp %s' % m.group(1))
print('xcheck: %d lỗi' % bad)
sys.exit(1 if bad else 0)
