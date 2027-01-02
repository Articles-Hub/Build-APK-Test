#!/usr/bin/env python3
"""Kiểm tra chuỗi: đủ khoá ở mọi ngôn ngữ, đúng escape cho aapt2, định dạng %s/%d khớp nhau."""
import os, re, sys, glob
import xml.etree.ElementTree as ET

repo = os.path.abspath(sys.argv[1])
res = os.path.join(repo, 'app/src/main/res')
dirs = sorted(glob.glob(os.path.join(res, 'values*')))
files = {}
for d in dirs:
    f = os.path.join(d, 'strings.xml')
    if os.path.isfile(f):
        files[os.path.basename(d)] = f
bad = 0
def err(loc, key, msg):
    global bad
    bad += 1
    print('[%s] %s: %s' % (loc, key, msg))

SPEC = re.compile(r'%(?:(\d+)\$)?([-#+ 0,(]*)(\d*)(?:\.(\d+))?([a-zA-Z%])')
data = {}
for loc, f in files.items():
    raw = open(f, encoding='utf-8').read()
    try:
        root = ET.fromstring(raw)
    except ET.ParseError as e:
        err(loc, '-', 'XML lỗi: %s' % e); continue
    d = {}
    for el in root:
        if el.tag != 'string':
            continue
        key = el.get('name')
        if key in d: err(loc, key, 'trùng khoá')
        if len(el):
            err(loc, key, 'chứa thẻ con (tránh < >)')
        txt = ''.join(el.itertext())
        d[key] = txt
    # kiểm tra escape trên văn bản thô
    for m in re.finditer(r'<string name="([^"]+)"[^>]*>(.*?)</string>', raw, re.S):
        key, body = m.group(1), m.group(2)
        quoted = len(body) >= 2 and body.startswith('"') and body.endswith('"')
        inner = body[1:-1] if quoted else body
        if not quoted:
            if re.search(r"(?<!\\)'", body): err(loc, key, "dấu ' chưa escape")
            if re.search(r'(?<!\\)"', body): err(loc, key, 'dấu " chưa escape')
        if body[:1] in ('@', '?') and not body.startswith('\\'):
            err(loc, key, 'bắt đầu bằng @ hoặc ?')
        if re.search(r'&(?!amp;|lt;|gt;|quot;|apos;|#\d+;|#x[0-9a-fA-F]+;)', body):
            err(loc, key, '& chưa escape')
        if '<' in body.replace('&lt;', ''):
            err(loc, key, 'có < thô')
    data[loc] = d

def sigs(txt):
    out = []; plain = 0
    for m in SPEC.finditer(txt):
        conv = m.group(5)
        if conv == '%':
            continue
        if conv == 'n':
            continue
        if conv not in 'sdfxXeEgGcboh':
            out.append(('?', conv)); continue
        if m.group(1) is None: plain += 1; out.append((str(plain), conv))
        else: out.append((m.group(1), conv))
    return plain, sorted(out)

def bare_percent(txt):
    t = SPEC.sub('', txt)
    return '%' in t

base = data.get('values', {})
for loc, d in data.items():
    for key, txt in d.items():
        plain, sg = sigs(txt)
        if plain > 1 and any(True for _ in SPEC.finditer(txt)) and not re.search(r'%\d+\$', txt):
            err(loc, key, 'nhiều %s không đánh số (dùng %1$s %2$s)')
        if bare_percent(txt):
            err(loc, key, '% lẻ (dùng %%)')
        if any(c == '?' for c, _ in [(s[0], 0) for s in sg]):
            err(loc, key, 'định dạng % không hợp lệ')
        if loc != 'values' and key in base:
            if sg != sigs(base[key])[1]:
                err(loc, key, 'định dạng khác bản gốc: %s vs %s' % (sg, sigs(base[key])[1]))
    if loc != 'values':
        miss = sorted(set(base) - set(d)); extra = sorted(set(d) - set(base))
        for k in miss: err(loc, k, 'thiếu khoá')
        for k in extra: err(loc, k, 'thừa khoá (không có ở bản gốc)')
    for key, txt in d.items():
        if txt.strip() == '': err(loc, key, 'rỗng')
print('%d chuỗi × %d ngôn ngữ, %d lỗi' % (len(base), len(data), bad))
sys.exit(1 if bad else 0)
