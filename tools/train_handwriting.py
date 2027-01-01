#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2027 ferlagod
# SPDX-License-Identifier: GPL-3.0-or-later
"""Entrena el reconocedor de caracteres manuscritos (MLP de una capa oculta) -> assets/hand/model.bin.

Uso: train_handwriting.py ujipenchars2.txt <assets> [segundos]
Datos: UJI Pen Characters v2 (UCI, CC-BY 4.0). Evalúa con escritores que no aparecen en el entrenamiento.
La clase '\\0' es «no es un carácter»: letras vecinas juntas o trozos de una letra. Sin ella, «hola» entera se leía como «W».
Las características deben coincidir exactamente con engine/Handwriting.kt.
"""
import sys, re, time, struct, os, math
import numpy as np
src, out = sys.argv[1:3]; budget = float(sys.argv[3]) if len(sys.argv) > 3 else 45
NP, G = 32, 8

def features(strokes):
    allp = np.concatenate(strokes); lo, hi = allp.min(0), allp.max(0)
    s = max(float((hi - lo).max()), 1e-3); c = (lo + hi) / 2
    st = [(p - c) / s for p in strokes]                    # [-.5,.5], conserva proporción
    seg = [np.hypot(*(np.diff(p, axis=0).T)) if len(p) > 1 else np.zeros(0) for p in st]
    tot = max(sum(float(x.sum()) for x in seg), 1e-6)
    pts = np.zeros((NP, 3)); grid = np.zeros((4, G, G)); k = 0; acc = 0.
    for i, p in enumerate(st):                             # remuestreo uniforme por longitud
        L = float(seg[i].sum()); end = acc + L; last = i == len(st) - 1
        cum = np.concatenate([[0], np.cumsum(seg[i])]) if len(p) > 1 else np.zeros(1)
        while k < NP and (tot * k / (NP - 1) <= end + 1e-9 or last):
            d = min(max(tot * k / (NP - 1) - acc, 0), L)
            pts[k] = np.interp(d, cum, p[:, 0]), np.interp(d, cum, p[:, 1]), i % 2; k += 1
        acc = end
        for j in range(len(seg[i])):                       # mapa de orientaciones 4x8x8
            l = seg[i][j]
            if l < 1e-9: continue
            a = math.atan2(p[j+1, 1] - p[j, 1], p[j+1, 0] - p[j, 0]) % math.pi / (math.pi / 4)
            o = int(a) % 4; f = a - int(a); n = max(1, math.ceil(l / .04))
            for t in range(n):
                q = p[j] + (p[j+1] - p[j]) * ((t + .5) / n); w = l / n * 4
                gx, gy = (q[0] + .5) * (G - 1), (q[1] + .5) * (G - 1)
                x0, y0 = min(int(gx), G - 2), min(int(gy), G - 2); fx, fy = gx - x0, gy - y0
                for (yy, xx, ww) in ((y0, x0, (1-fx)*(1-fy)), (y0, x0+1, fx*(1-fy)), (y0+1, x0, (1-fx)*fy), (y0+1, x0+1, fx*fy)):
                    grid[o, yy, xx] += w * ww * (1 - f); grid[(o + 1) % 4, yy, xx] += w * ww * f
    wh = (hi - lo) / s
    return np.concatenate([pts.ravel(), np.minimum(grid, 1.5).ravel(), wh, [min(len(st), 4) / 4]])

data = []; lab = who = None; need = 0; strokes = []
for line in open(src, encoding='utf-8', errors='replace'):
    t = line.split()
    if not t or line.startswith('//'): continue
    if t[0] == 'WORD': lab, who, strokes = t[1], t[2], []
    elif t[0] == 'NUMSTROKES': need = int(t[1])
    elif t[0] == 'POINTS':
        strokes.append(np.array(list(map(float, t[3:]))).reshape(-1, 2))
        if len(strokes) == need and len(lab) == 1 and lab != '\ufffd': data.append((lab, who, strokes))
classes = ['\0'] + sorted({d[0] for d in data}); idx = {c: i for i, c in enumerate(classes)}
writers = sorted({re.sub(r'-\d+$', '', d[1]) for d in data}); held = set(writers[::5])
print(len(data), 'muestras', len(classes), 'clases', len(writers), 'escritores', ''.join(classes))
rng = np.random.default_rng(0)
def aug(st):
    a = np.eye(2) + rng.normal(0, .1, (2, 2)); a[0, 1] += rng.normal(0, .15)
    return [p @ a.T + rng.normal(0, 6, p.shape) for p in st]
def junk(pool):
    """Dos a cuatro letras de la misma persona en fila, o una letra incompleta."""
    if rng.random() < .25:
        while True:
            s = pool[rng.integers(len(pool))][2]
            if len(s) > 1: break
        # Un trazo suelto puede ser otra letra; se exige que falte el trazo mayor.
        big = max(range(len(s)), key=lambda i: np.ptp(s[i], 0).max()); r = [p for i, p in enumerate(s) if i != big]
        if max(np.ptp(np.concatenate(r), 0)) > 250: return r
    d = pool[rng.integers(len(pool))]; same = by[d[1]]; x = 0; out = []
    for _ in range(rng.choice([2, 2, 2, 3, 4])):
        s = same[rng.integers(len(same))][2]; p = np.concatenate(s); lo, hi = p[:, 0].min(), p[:, 0].max()
        out += [q + [x - lo, 0] for q in s]; x += hi - lo + rng.uniform(-40, 220)
    # Una letra y un trozo de la siguiente también es un error de corte.
    n = max(2, len(out) - rng.integers(0, 2)); return out[:n] if n <= 5 else out[:5]
by = {}
for d in data:
    if d[0].isalnum(): by.setdefault(d[1], []).append(d)
tr = [d for d in data if re.sub(r'-\d+$', '', d[1]) not in held]; te = [d for d in data if re.sub(r'-\d+$', '', d[1]) in held]
t0 = time.time(); X = [features(d[2]) for d in tr]; Y = [idx[d[0]] for d in tr]
Xt = np.array([features(d[2]) for d in te], 'f4'); Yt = np.array([idx[d[0]] for d in te])
ltr = [d for d in tr if d[0].isalnum()]; lte = [d for d in te if d[0].isalnum()]; Xj = np.array([features(junk(lte)) for _ in range(600)], 'f4')
while time.time() - t0 < budget * .6:
    for i in rng.integers(0, len(tr), 200): X.append(features(aug(tr[i][2]))); Y.append(idx[tr[i][0]])
    for _ in range(50): X.append(features(aug(junk(ltr)))); Y.append(0)
X = np.array(X, 'f4'); Y = np.array(Y); print('entrenamiento', X.shape, round(time.time() - t0, 1), 's')
H = 192; D = X.shape[1]; C = len(classes)
P = [rng.normal(0, math.sqrt(2 / D), (D, H)).astype('f4'), np.zeros(H, 'f4'), rng.normal(0, .05, (H, C)).astype('f4'), np.zeros(C, 'f4')]
M = [np.zeros_like(p) for p in P]; V = [np.zeros_like(p) for p in P]; step = 0; t1 = time.time(); el = 0
def fwd(x): h = np.maximum(x @ P[0] + P[1], 0); return h, h @ P[2] + P[3]
while (el := time.time() - t1) < budget * .4:
    perm = rng.permutation(len(X)); lr = 2e-3 * (1 - el / (budget * .4)) + 5e-5
    for b in range(0, len(X), 128):
        i = perm[b:b+128]; x = X[i]; h = np.maximum(x @ P[0] + P[1], 0); m = (rng.random(h.shape) > .3) / .7
        h = (h * m).astype('f4'); z = h @ P[2] + P[3]; z -= z.max(1, keepdims=True); e = np.exp(z); e /= e.sum(1, keepdims=True)
        e[np.arange(len(i)), Y[i]] -= 1; e /= len(i); gh = (e @ P[2].T) * (h > 0) * m
        gr = [x.T @ gh, gh.sum(0), h.T @ e, e.sum(0)]; step += 1
        for p, g, a, v in zip(P, gr, M, V):
            a *= .9; a += .1 * g; v *= .999; v += .001 * g * g
            p -= (lr * (a / (1 - .9 ** step) / (np.sqrt(v / (1 - .999 ** step)) + 1e-8) + 1e-3 * p)).astype('f4')
z = fwd(Xt)[1]; r = np.argsort(-z, 1); low = [c.lower() for c in classes]
al = [i for i, y in enumerate(Yt) if classes[y].isalpha()]
print('top1 %.3f top3 %.3f | letras sin distinguir may/min: top1 %.3f top3 %.3f (%d trazos de escritores nuevos)' % (
    (r[:, 0] == Yt).mean(), np.mean([Yt[i] in r[i, :3] for i in range(len(Yt))]),
    np.mean([low[r[i, 0]] == low[Yt[i]] for i in al]), np.mean([low[Yt[i]] in [low[j] for j in r[i, :3]] for i in al]), len(Yt)))
print('no es un carácter: detectado %.3f; letras rechazadas por error %.3f' % ((fwd(Xj)[1].argmax(1) == 0).mean(), (r[:, 0] == 0).mean()))
os.makedirs(f'{out}/hand', exist_ok=True)
with open(f'{out}/hand/model.bin', 'wb') as f:
    f.write(struct.pack('>3i', D, H, C) + b''.join(struct.pack('>H', ord(c)) for c in classes))
    for p in P: f.write(p.astype('>f4').tobytes())
