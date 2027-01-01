#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2027 ferlagod
# SPDX-License-Identifier: GPL-3.0-or-later
"""Actualiza la tabla de idiomas del README a partir de las mediciones de LanguageReport.

Uso: ./gradlew testDebugUnitTest && python3 tools/language_table.py
"""
import json, re
from pathlib import Path
R = Path(__file__).resolve().parent.parent
d = json.loads((R / 'app/build/reports/languages.json').read_text()); emo = json.loads((R / 'app/src/test/resources/emoji_coverage.json').read_text())
# Lo que ofrece sin conexión un Pixel 8 con Android 17 (androidTest/DeviceLanguages).
VOICE = set('da de en es fr it nl pl pt sv tr'.split()); TRANS = set('da de en es fr it nl pl pt sv tr'.split())
n = lambda v, goal: min(1, v / goal)
def score(c, x):
    return (20 * x['keys'] + 25 * n(x['known'], .98) + 15 * n(x['fix'], .88) + 10 * n(x['next'], .25) + 10 * n(x['glide'], .98)
            + 4 * n(emo[c], .8) + 4 * x['hand'] + 5 * (c in VOICE) + 4 * (c in TRANS) + 3 * .5 * x['grammar'])
ok = lambda b: '✅' if b else '—'; pc = lambda v: f'{100 * v:.0f} %'
out = []
for st, title in (('EU', 'Oficiales de la Unión Europea (24)'), ('STATE', 'Oficiales en un Estado miembro (2)'), ('REGION', 'Cooficiales en una región (6)')):
    out += [f'#### {title}', '', '| Idioma | Completado | Vocabulario | Corrige | Acierta la siguiente | Palabras | Emojis | A mano | Dictado | Traductor |', '|---|--:|--:|--:|--:|--:|:-:|:-:|:-:|:-:|']
    for c, x in sorted(((c, x) for c, x in d.items() if x['status'] == st), key=lambda t: -score(*t)):
        out.append(f"| {x['name']} (`{c}`) | **{score(c, x):.0f} %** | {pc(x['known'])} | {pc(x['fix'])} | {pc(x['next'])} | {x['words']:,} | {ok(emo[c] > .5)} | {ok(x['hand'])} | {ok(c in VOICE)} | {ok(c in TRANS)} |".replace(',', '.'))
    out.append('')
p = R / 'README.md'; s = p.read_text(); s = re.sub(r'(<!-- idiomas -->\n).*?(<!-- /idiomas -->)', lambda m: m[1] + '\n'.join(out) + m[2], s, flags=re.S); p.write_text(s)
print('\n'.join(out))
