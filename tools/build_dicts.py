#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2027 ferlagod
# SPDX-License-Identifier: GPL-3.0-or-later
"""Genera assets/dict/<lang>.bin, assets/emoji/* y las frases reservadas para medir la calidad.

Uso: build_dicts.py <datos> <raíz del proyecto> [idiomas...]   ('emoji' como idioma genera solo los emojis)

<datos> contiene: dict/<l>.txt (AOSP), hb/<l>.txt (HeliBoard), tato/<l>.tsv (Tatoeba),
wiki/<l>.xml.bz2 (muestra de Wikipedia), cldr/<l>.xml y emoji/emoji-test.txt. Fuentes y licencias: README.

Formato .bin (big endian):
  magic 'TKD1', N nodos, B cabeceras de bigrama, M bigramas, F formas especiales
  char[N], int firstChild[N+1], byte freq[N], byte flags[N]
  int prev[B], int off[B+1], int next[M], byte cost[M]      (cost = -ln(p)*16; prev 0 = inicio de frase)
  F x (int nodo, UTF forma)
Los nodos van en orden BFS: los hijos de n son firstChild[n]..firstChild[n+1]-1.
"""
import bz2, collections, json, math, os, re, struct, sys, unicodedata
import xml.etree.ElementTree as ET
from array import array
from multiprocessing import Pool

LANGS = 'bg hr cs da nl en et fi fr de el hu ga it lv lt mt pl pt ro sk sl es sv ca gl eu oc lb tr fy se'.split()
AOSP = set('hr cs da nl en fi fr de el it lv lt pl pt ro sl es sv tr'.split())   # frecuencias fiables
CAP, OFF, FORM = 1, 2, 4
L = r"[^\W\d_]"
WORD = re.compile(rf"{L}+(?:['’·]{L}+)*")
VALID = re.compile(rf"{L}+(?:['’·-]{L}+)*")
ALPHA = {'el': 'GREEK', 'bg': 'CYRILLIC'}
BIAS = {'tom', 'mary', 'tomás', 'maría', 'boston', "tom's", "mary's"}            # artefactos de Tatoeba
MAXW, MAXB, MAXTOK = 140_000, 230_000, 9_000_000

def low(s, lang):
    s = unicodedata.normalize('NFC', s).replace('’', "'").replace('ŀ', 'l·')
    if lang == 'tr': s = s.replace('İ', 'i').replace('I', 'ı')
    return s.lower()
def cap(k, lang): return ('İ' if lang == 'tr' and k[0] == 'i' else k[0].upper()) + k[1:]
def be(code, xs):
    a = array(code, xs)
    if sys.byteorder == 'little': a.byteswap()
    return a.tobytes()

def wordlist(path, lang):
    best = {}
    for line in open(path, encoding='utf-8'):
        m = re.match(r' ?word=(.*?),f=(\d+)(.*)', line)
        if not m or 'not_a_word=true' in m[3]: continue
        w, f = unicodedata.normalize('NFC', m[1]).replace('’', "'"), int(m[2])
        if not VALID.fullmatch(w) or len(w) > 28: continue
        fl = re.search(r'flags=([^,]*)', m[3])
        off = bool(fl) and 'offensive' in fl[1].split(':') or f == 0  # «possibly_offensive» incluye palabras corrientes
        best.setdefault(low(w, lang), []).append((f, w, off))
    res = {}
    for k, v in best.items():
        f, w, off = max(v, key=lambda t: t[0] + (30 if t[1] == k else 0))
        res[k] = [max(x[0] for x in v), OFF if off else 0, w]
    return res

def sentences(path):
    return [l.rstrip('\n').split('\t')[2] for l in open(path, encoding='utf-8')] if os.path.exists(path) else []

def wiki(path):
    """Párrafos limpios de un volcado, aunque esté truncado."""
    if not os.path.exists(path): return
    f = bz2.open(path, 'rt', encoding='utf-8', errors='ignore'); skip = 0
    try:
        for l in f:
            if len(l) < 60 or not l[0].isalpha() and l[0] not in "'«\"[" or '{|' in l or '&lt;text' in l: continue
            l = re.sub(r'&lt;ref.*?(?:/ref&gt;|/&gt;)|\{\{[^{}]*\}\}', '', l)
            l = re.sub(r'\[\[(?:[^|\]]*\|)?([^|\]]*)\]\]', r'\1', l).replace("'''", '').replace("''", '').replace('&quot;', '"')
            l = re.sub(r'&[a-z]+;|\[http\S+|\]', ' ', l)
            if '{' in l or '|' in l or '[' in l or '=' in l: continue
            yield from re.split(r'(?<=[.!?])\s+', l.strip())
    except (EOFError, OSError): pass

def build(a):
    lang, data, root = a
    hb = f'{data}/hb/{lang}.txt'; ao = f'{data}/dict/{lang}.txt'
    words = wordlist(ao, lang) if lang in AOSP else wordlist(hb, lang) if os.path.exists(hb) else {}
    tat = sentences(f'{data}/tato/{lang}.tsv')
    # Una de cada N frases se reserva para medir: nunca entra en el entrenamiento.
    step = max(2, min(200, len(tat) // 400)); held = [s for i, s in enumerate(tat) if i % step == 0 and 10 < len(s) < 110][:400]
    heldset = set(held); tat = [s for s in tat if s not in heldset]
    wk, tok = [], 0
    for i, s in enumerate(wiki(f'{data}/wiki/{lang}.xml.bz2')):
        if len(held) < 250 and i % 97 == 5 and 30 < len(s) < 110: held.append(s); continue
        wk.append(s); tok += s.count(' ') + 1
        if tok > MAXTOK: break
    def count(ss):
        c, form = collections.Counter(), collections.defaultdict(collections.Counter)
        for s in ss:
            for j, m in enumerate(WORD.findall(s)):
                k = low(m, lang); c[k] += 1
                if j and m[0].isupper(): form[k][m.replace('’', "'")] += 1
        return c, form
    ct, _ = count(tat); cw, forms_w = count(wk); nt, nw = sum(ct.values()), sum(cw.values())
    if not words:                                            # sin lista libre: se deduce del corpus
        en = wordlist(f'{data}/dict/en.txt', 'en'); minc = 2 if nw < 1_500_000 else 4
        for k, n in cw.items():
            n += ct[k]
            if n < minc or not VALID.fullmatch(k) or len(k) > 28 or len(k) == 1 and n < 200: continue
            if any(ch > '\u024f' and not '\u1e00' <= ch <= '\u1eff' for ch in k): continue
            if k in en and math.exp((en[k][0] - 255) * .09) > 15 * n / (nw + nt): continue    # inglés colado
            fm = forms_w.get(k); up = sum(fm.values()) if fm else 0
            words[k] = [0, 0, fm.most_common(1)[0][0] if up > .8 * n else k]
    for k, n in (ct + cw).items():                           # las listas catalanas parten «col·legi» en dos
        if '·' in k and n >= 3 and k not in words and len(k) < 28: words[k] = [0, 0, k]
    script = ALPHA.get(lang, 'LATIN')
    words = {k: v for k, v in words.items() if all(script in unicodedata.name(c, '') for c in k if c.isalpha())}
    # Probabilidad: mezcla de lo que haya, con más peso a la lengua cotidiana si la muestra es grande.
    wa = .5 if lang in AOSP else 0; wt = .5 * min(1, nt / 150_000); ww = (.5 if nw else 0) * (1.2 - wt); tw = wa + wt + ww
    tt, tn = max(nt, 1), max(nw, 1); P = {}
    for k, (f, fl, w) in words.items():
        p = (wa * math.exp((f - 255) * .09) + (0 if k in BIAS else wt * ct[k] / tt) + ww * cw[k] / tn) / tw
        P[k] = p or .3 / max(nt + nw, 1_000_000)
        if P[k] < 1e-10: P[k] = 1e-10
    keep = sorted(P, key=lambda k: -P[k])[:200_000 if lang in ('es', 'en') else MAXW]
    words = {k: (max(1, min(255, round(255 + math.log(P[k]) / .09))), words[k][1], words[k][2]) for k in keep}

    trie = {}
    for w in words:
        n = trie
        for c in w: n = n.setdefault(c, {})
        n[''] = w
    chars, first, freq, flags, forms, ids = [' '], [], [0], [0], [], {}
    q = collections.deque([trie])
    while q:
        n = q.popleft(); first.append(len(chars))
        for c in sorted(k for k in n if k):
            ch = n[c]; w = ch.get(''); f = fl = 0
            if w is not None:
                f, fl, form = words[w]; ids[w] = len(chars)
                if form != w:
                    if form == cap(w, lang): fl |= CAP
                    else: fl |= FORM; forms.append((len(chars), form))
            chars.append(c); freq.append(f); flags.append(fl); q.append(ch)
    first.append(len(chars)); N = len(chars)

    bi = collections.defaultdict(collections.Counter)
    for ss, weight in ((tat, 3), (wk, 1)):
        for s in ss:
            start = True
            for clause in re.split(r'[.!?¡¿;:,"()«»„“”…–—]+', s):
                if not clause.strip(): continue
                p = 0 if start and weight == 3 else None; start = False
                for m in WORD.findall(clause):
                    k = low(m, lang); x = ids.get(k)
                    if x is not None and (words[k][1] & OFF or k in BIAS): x = None
                    if p is not None and x is not None: bi[p][x] += weight
                    p = x
    flat = sorted(((v, p, x) for p, c in bi.items() for x, v in c.most_common(48) if v >= (5 if len(tat) > 1e5 else 3 if nw + nt < 3e6 else 4)), reverse=True)[:MAXB]
    sel = collections.defaultdict(list)
    for v, p, x in flat: sel[p].append((x, v))
    prev, off, nxt, cost = [], [0], [], []
    for p in sorted(sel):
        tot = sum(bi[p].values()) + 6; prev.append(p)
        for x, v in sel[p]: nxt.append(x); cost.append(min(255, round(-math.log(v / tot) * 16)))
        off.append(len(nxt))
    os.makedirs(f'{root}/app/src/main/assets/dict', exist_ok=True); os.makedirs(f'{root}/app/src/test/resources/heldout', exist_ok=True)
    with open(f'{root}/app/src/main/assets/dict/{lang}.bin', 'wb') as f:
        f.write(b'TKD1' + struct.pack('>4i', N, len(prev), len(nxt), len(forms)))
        f.write(be('H', map(ord, chars)) + be('i', first) + bytes(freq) + bytes(flags))
        f.write(be('i', prev) + be('i', off) + be('i', nxt) + bytes(cost))
        for n, s in forms: b = s.encode(); f.write(struct.pack('>iH', n, len(b)) + b)
    with open(f'{root}/app/src/test/resources/heldout/{lang}.txt', 'w', encoding='utf-8') as f: f.write('\n'.join(held))
    top = ' '.join(list(words)[:12])
    return lang, f'{lang}: {len(words)} palabras, {len(nxt)} bigramas, tatoeba {nt//1000}k, wiki {nw//1000}k, reservadas {len(held)} | {top}'

def emoji(data, root):
    strip = lambda s: s.replace('\ufe0f', ''); out = f'{root}/app/src/main/assets/emoji'; os.makedirs(out, exist_ok=True)
    groups, cur = collections.OrderedDict(), None; tones = {chr(c) for c in range(0x1F3FB, 0x1F400)}
    for line in open(f'{data}/emoji/emoji-test.txt', encoding='utf-8'):
        if line.startswith('# group:'): cur = line[8:].strip(); continue
        if '; fully-qualified' not in line or cur == 'Component': continue
        e = ''.join(chr(int(x, 16)) for x in line.split(';')[0].split()); g = groups.setdefault(cur, collections.OrderedDict())
        if any(c in tones for c in e):
            base = strip(''.join(c for c in e if c not in tones))
            if base in g: g[base][1].append(e)
            continue
        g[strip(e)] = (e, [])
    order = []
    with open(f'{out}/emoji.tsv', 'w', encoding='utf-8') as f:
        for g, es in groups.items():
            f.write('#' + g + '\n')
            for k, (e, var) in es.items():
                order.append(k); f.write(e + '\t' + ' '.join(v for v in var if len({c for c in v if c in tones}) == 1) + '\n')
    cover = {}
    for l in LANGS:                                          # una línea de palabras clave por emoji, en el mismo orden
        kw = {}; p = f'{data}/cldr/{l}.xml'
        for a in (ET.parse(p).iter('annotation') if os.path.exists(p) and os.path.getsize(p) > 200 else ()): kw.setdefault(a.get('cp'), []).extend((a.text or '').replace('|', ' ').lower().split())
        rows = [' '.join(dict.fromkeys(x for x in kw.get(k, ()) if x != '↑↑↑')) for k in order]; cover[l] = round(sum(map(bool, rows)) / len(rows), 3)
        if any(rows): open(f'{out}/{l}.txt', 'w', encoding='utf-8').write('\n'.join(rows))
    json.dump(cover, open(f'{root}/app/src/test/resources/emoji_coverage.json', 'w')); print('emojis', len(order), cover)

if __name__ == '__main__':
    data, root = sys.argv[1:3]; todo = sys.argv[3:] or LANGS + ['emoji']
    with Pool(4) as p:
        for lang, msg in p.imap_unordered(build, [(l, data, root) for l in todo if l != 'emoji']): print(msg, flush=True)
    if 'emoji' in todo: emoji(data, root)
