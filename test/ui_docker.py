#!/usr/bin/env python3
"""EN: UI test in Docker mode: login, version, copy over http, password, logout. DE: Oberflaechentest im Docker-Betrieb. FR: test d'interface en mode Docker. Usage: ui_docker.py FOLDER"""
import json, os, sys, time
import ui
from ui import *
out = sys.argv[1]; os.makedirs(out, exist_ok=True); bad = n = 0
def t(name, c):
    global bad, n; n += 1
    if not c: bad += 1; print('FEHLER:', name)
k = Kern('Notizen-Server', 48310, {'NOTIZEN_DOCKER': '1', 'NOTIZEN_PASSWORT': ''}); pw = json.load(open(k.dir + '/state.json'))['webpw']; s = None
ip = subprocess.check_output(['hostname', '-I'], text=True).split()[0]   # EN: not localhost, so no secure context. DE: nicht localhost, also kein sicherer Kontext. FR: pas localhost, donc pas de contexte sûr.
def login(p): s.wait("document.querySelector('input[name=pw]')"); s.js(f"document.querySelector('input[name=pw]').value = {json.dumps(p)}; document.querySelector('form').submit()"); time.sleep(.5)
drin = "typeof S !== 'undefined' && S.uid && document.querySelector('#side .ver')"
try:
    w = Seite.wait; Seite.wait = lambda *a: True; k.key = 'x'; s = Seite(k, 1360, 860); Seite.wait = w
    s.w.cmd('Page.navigate', url=f'http://{ip}:{k.port}/'); login('falsch'); s.wait("document.getElementById('falsch').textContent"); login(pw); s.wait(drin)
    t('kein sicherer Kontext', not s.js('isSecureContext')); v = s.js("document.querySelector('#side .ver').textContent"); print(v); t('Version', 'Version' in v and '.20' in v)
    s.wait("document.querySelector('.dlg input')"); s.type('Peter'); s.text('Los geht'); s.wait("S.uname === 'Peter' && !dialogs.length")
    s.click('#fab'); s.wait('E.open'); s.click('#title'); s.type('Einkauf'); s.enter(); s.type('Milch'); s.wait('E.id && !E.dirty'); s.shot(out + '/d1.png')
    s.js("window.kopiert = ''; document.addEventListener('copy', () => { window.kopiert = document.activeElement.value; })"); s.js("copyText('Hallo\\nWelt')"); t('Kopieren ohne https', s.js('kopiert') == 'Hallo\nWelt')
    s.js('settingsDialog()'); s.wait("document.querySelector('.dlg select')"); s.text('Passwort ändern'); s.wait("document.querySelectorAll('.dlg input[type=password]').length === 3")
    def pwset(*x): s.js("[...document.querySelectorAll('.dlg input[type=password]')].forEach((e, i) => { e.value = %s[i]; })" % json.dumps(x)); s.text('Speichern'); time.sleep(.4)
    pwset('nein', 'geheim77', 'geheim77'); t('altes Passwort noetig', 'stimmt nicht' in s.js("document.querySelector('.dlg .err').textContent")); s.shot(out + '/d2.png')
    pwset(pw, 'geheim77', 'geheim78'); t('verschieden', 'verschieden' in s.js("document.querySelector('.dlg .err').textContent"))
    pwset(pw, 'geheim77', 'geheim77'); s.wait("!document.querySelector('.dlg input[type=password]')"); t('weiter angemeldet', s.js("api('GET', '/ui/state').then(x => x.uname)") == 'Peter'); s.js("while (dialogs.length) dialogs[0].close()")
    s.js("[...document.querySelectorAll('#side button')].find(b => b.textContent === 'Abmelden').click()"); s.wait("document.querySelector('input[name=pw]')"); login('geheim77'); s.wait(drin + " && S.list.length === 1"); t('neu angemeldet', True)
    print(s.w.log[:4])
finally:
    if s: s.close()
    k.stop()
print('Docker-Oberflaeche:', n, 'Pruefungen,', bad, 'Fehler'); sys.exit(bool(bad))
