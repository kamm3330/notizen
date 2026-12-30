#!/usr/bin/env python3
"""
EN: Two phones that only know the server (Docker) sync through it. Usage: docker_sync.py PORT PASSWORD (use an empty test server only!)
DE: Zwei Handys, die nur den Server (Docker) kennen, gleichen sich über ihn ab. Aufruf: docker_sync.py PORT PASSWORT (nur mit leerem Testserver!)
FR: Deux téléphones qui ne connaissent que le serveur (Docker) se synchronisent par lui. Usage : docker_sync.py PORT MOT_DE_PASSE (serveur de test vide uniquement !)
"""
import http.cookiejar, json, sys, time, urllib.parse, urllib.request
from ui import Kern
U = f'http://127.0.0.1:{sys.argv[1]}'; o = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar())); bad = n = 0
o.open(U + '/login', urllib.parse.urlencode({'pw': sys.argv[2]}).encode())
def srv(p, b=None, m=None): return json.load(o.open(urllib.request.Request(U + p, None if b is None else json.dumps(b).encode(), {'X-Notizen': '1'}, method=m), timeout=40))
def t(name, f, sec=8):
    global bad, n; n += 1; a = time.time()
    while time.time() - a < sec:
        try:
            if f(): print(f'ok {name} ({time.time() - a:.1f} s)'); return
        except Exception: pass
        time.sleep(.1)
    bad += 1; print('FEHLER', name)
env = {'NOTIZEN_ALS_HANDY': '1'}; a = Kern('HandyA', 48110, env); b = Kern('HandyB', 48210, env)
try:
    alt = a.api('POST', '/api/v1/notes', {'title': 'schon da', 'text': 'vorher'})['id']
    for k in (a, b): k.api('POST', '/ui/pair/join', {'host': '127.0.0.1', 'port': int(sys.argv[1]), 'code': srv('/ui/pair/open', {'for': 'own'})['code']})
    txt = lambda k, i: k.api('GET', '/api/v1/notes/' + i)['text']
    t('alte Notiz am Server', lambda: srv('/api/v1/notes/' + alt)['text'] == 'vorher'); t('alte Notiz auf B', lambda: txt(b, alt) == 'vorher')
    t('A kennt nur den Server', lambda: len(a.api('GET', '/ui/state')['peers']) == 1)
    a.api('PATCH', '/api/v1/notes/' + alt, {'text': 'von A'}); t('A -> B', lambda: txt(b, alt) == 'von A')
    b.api('PATCH', '/api/v1/notes/' + alt, {'text': 'von B'}); t('B -> A', lambda: txt(a, alt) == 'von B')
    i = srv('/api/v1/notes', {'title': 'Browser', 'text': 'am PC'})['id']; t('Browser -> A', lambda: txt(a, i) == 'am PC'); t('Browser -> B', lambda: txt(b, i) == 'am PC')
    srv('/api/v1/notes/' + i + '?forever=1', None, 'DELETE'); srv('/api/v1/notes/' + alt + '?forever=1', None, 'DELETE')
finally: a.stop(); b.stop()
print('Server:', n, 'Pruefungen,', bad, 'Fehler'); sys.exit(bool(bad))
