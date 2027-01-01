#!/usr/bin/env python3
"""
EN: Collects all German texts from the source, checks i18n/xx.txt and writes web/lang/xx.json plus the Android names.
    i18n/xx.txt has one translation per line, in the order of i18n/keys.txt. "--keys" rewrites keys.txt (appends new texts at the end).
DE: Sammelt alle deutschen Texte aus dem Quelltext, prueft i18n/xx.txt und schreibt web/lang/xx.json sowie die Android-Namen.
    i18n/xx.txt enthaelt je Zeile eine Uebersetzung in der Reihenfolge von i18n/keys.txt. "--keys" ergaenzt keys.txt (Neues ans Ende).
FR: Rassemble tous les textes allemands du code, verifie i18n/xx.txt et ecrit web/lang/xx.json ainsi que les noms Android.
    i18n/xx.txt contient une traduction par ligne, dans l'ordre de i18n/keys.txt. « --keys » complete keys.txt (nouveaux textes a la fin).
"""
import glob, json, os, re, sys
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); os.chdir(R)
L = 'en fr'.split()
CORE = open('i18n/core.txt', encoding='utf-8').read().split('\n')[:-1]      # errors of the core / Fehler des Kerns / erreurs du noyau
found = []
def add(x):
    x = x.replace("\\'", "'").replace("\\n", "\n")
    if x not in found: found.append(x)
for f in sorted(glob.glob('web/*.js')) + ['linux/app/main.js']:
    s = open(f, encoding='utf-8').read(); s = re.sub(r'^\s*(//|/?\*).*$', '', s, flags=re.M)
    for m in re.finditer(r"\btr\(((?:[^()']|'(?:[^'\\]|\\.)*'|\([^()]*\))*)\)", s):
        for x in re.findall(r"'((?:[^'\\]|\\.)*)'", m.group(1)):
            if re.match(r'^[A-ZÄÖÜa-zäöü„{0-9]', x) and not re.match(r"^(data-tr|aria-label|NotFoundError|OverconstrainedError|padStart|0|day|, |auto|numeric|2-digit)$", x): add(x)
add('In den Kalender')
for x in re.findall(r"(?:REPEAT|LAYOUT) = \{(.*?)\};", open('web/termin.js', encoding='utf-8').read()): [add(y) for y in re.findall(r"'([A-ZÄÖÜ][^']+)'", x)]
for f in glob.glob('core/de/notizen/*.java') + glob.glob('android/src/de/notizen/*.java'):
    for x in re.findall(r'\b(?:l|lang\(\))\.t\("([^"]+)"\)', open(f, encoding='utf-8').read()): add(x)
for f in ['web/index.html', 'web/login.html']:
    s = open(f, encoding='utf-8').read()
    for x in re.findall(r'(?:aria-label|placeholder)="([^"]+)"', s) + re.findall(r'data-tr>([^<]+)<', s): add(x)
for x in CORE: add(x)
KF = 'i18n/keys.txt'; keys = open(KF, encoding='utf-8').read().split('\n')[:-1] if os.path.exists(KF) else []
if '--keys' in sys.argv:
    keys += [x for x in found if x not in keys]; open(KF, 'w', encoding='utf-8').write('\n'.join(keys) + '\n'); print(len(keys), 'keys')
bad = [f'missing in keys.txt: {x}' for x in found if x not in keys]
os.makedirs('web/lang', exist_ok=True)
def xml(c, w):
    d = 'android/res/values' + ('-' + c if c else ''); os.makedirs(d, exist_ok=True); e = lambda t: t.replace('&', '&amp;').replace("'", "\\'")
    open(d + '/strings.xml', 'w', encoding='utf-8').write(f'<resources><string name="app">{e(w("Notizen"))}</string><string name="neu">{e(w("Neue Notiz"))}</string><string name="ein">{e(w("In den Kalender"))}</string></resources>\n')
xml('', lambda k: k); xml('de', lambda k: k)
for c in L:
    p = f'i18n/{c}.txt'
    if not os.path.exists(p): bad.append('missing: ' + p); continue
    t = open(p, encoding='utf-8').read().split('\n'); t = t[:-1] if t and t[-1] == '' else t
    if len(t) != len(keys): bad.append(f'{c}: {len(t)} lines, expected {len(keys)}'); continue
    for i, (k, v) in enumerate(zip(keys, t)):
        if not v.strip() or set(re.findall(r'\{\d\}', k)) != set(re.findall(r'\{\d\}', v)): bad.append(f'{c}:{i + 1}: {k} -> {v}')
    d = dict(zip(keys, t)); json.dump(d, open(f'web/lang/{c}.json', 'w', encoding='utf-8'), ensure_ascii=False); xml(c, lambda k: d[k])
if bad and '--keys' not in sys.argv: print('\n'.join(bad[:40])); sys.exit(1)
