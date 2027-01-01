#!/usr/bin/env python3
"""EN: UI test: first start of the phone with and without server. DE: Oberflächentest: erster Start am Handy mit und ohne Server. FR: test : premier démarrage du téléphone avec et sans serveur. Usage: ui_modus.py FOLDER [PORT]"""
import os, sys, time, urllib.parse
from ui import *
out = sys.argv[1]; P = int(sys.argv[2]) if len(sys.argv) > 2 else 48900; os.makedirs(out, exist_ok=True); bad = n = 0
def t(name, c):
    global bad, n; n += 1
    if not c: bad += 1; print('FEHLER:', name)
SRV = f'Testserver {P}'; pc = Kern(SRV, P); hd = Kern(f'Testhandy {P}', P + 50, {'NOTIZEN_ALS_HANDY': '1'}); h = None
def side(x): return x.js("$('side').textContent")
def menue(x, name): x.js("[...document.querySelectorAll('#side button')].find(b => b.textContent === '%s').click()" % name)
def sync(k): return k.api('POST', '/ui/sync')['reached']
def sieht(k, name): return any(d['name'] == name for d in k.api('POST', '/ui/scan')['devices'])
try:
    pc.api('POST', '/ui/settings', {'uname': 'Peter'}); h = Seite(hd, 400, 820, True); h.wait("document.querySelector('.dlg input')"); h.type('Peter'); h.text('Los geht')
    h.wait("dialogs.length === 1 && document.querySelector('.dlg h2').textContent.startsWith('Wie möchtest')"); h.wait(f"document.querySelector('.dlg').textContent.includes('{SRV}')"); h.shot(out + '/m1_gefunden.png')
    # EN: closing = not chosen, asked again | DE: Schließen = nicht gewählt, es wird wieder gefragt | FR: fermer = pas choisi, la question revient
    h.js('dialogs[0].close()'); t('Hinweis bleibt', h.js("$('hint').textContent.includes('gekoppelt')")); h.js('void location.reload()'); time.sleep(.5); h.wait("typeof S !== 'undefined' && S.uname && dialogs.length === 1"); t('fragt wieder', True); t('vorher sichtbar', sieht(pc, f'Testhandy {P}'))
    allein(h); h.shot(out + '/m2_allein.png'); t('kein Hinweis, kein Abgleichknopf', h.js("!$('hint').textContent && !$('syncbtn').offsetParent")); t('Menue', 'Sicherung' in side(h) and 'Mit Server verbinden' in side(h)); t('im Netz unsichtbar', not sieht(pc, f'Testhandy {P}'))
    h.click('#fab'); h.wait('E.open'); h.click('#title'); h.type('Nur hier'); h.wait('E.id && !E.dirty'); h.js('finish()'); h.js('void location.reload()'); time.sleep(.5); h.wait("typeof S !== 'undefined' && S.list.length === 1"); time.sleep(.4); t('fragt nicht mehr', h.js('!dialogs.length'))
    menue(h, 'Sicherung'); h.wait("dialogs.length === 1"); h.text('Jetzt sichern'); h.wait("document.querySelector('.dlg .item')"); h.shot(out + '/m3_sicherung.png'); h.js('dialogs[0].close()')
    h.js('settingsDialog()'); h.js("[...document.querySelectorAll('.dlg h3')].find(x => x.textContent === 'Abgleich').scrollIntoView()"); h.shot(out + '/m4_einstellungen.png'); t('sofort abgleichen nicht angeboten', 'Immer sofort' not in h.js("document.querySelector('.dlg').textContent")); h.js('dialogs[0].close()')
    # EN: connect later, note goes along | DE: später verbinden, die Notiz kommt mit | FR: connecter plus tard, la note suit
    menue(h, 'Mit Server verbinden'); h.wait(f"document.querySelector('.dlg').textContent.includes('{SRV}')"); h.text(f'Mit „{SRV}“ verbinden'); h.wait('dialogs.length === 2'); h.shot(out + '/m5_code.png'); t('Anleitung', f':{P}' in h.js("dialogs[1].box.textContent"))
    h.js("document.querySelector('.dlg:not([hidden]) input').value = '12345678'"); h.text('Koppeln'); h.wait("dialogs[1].box.querySelector('.err').textContent.includes('kein Koppeln')")
    c = pc.api('POST', '/ui/pair/open', {'for': 'own'})['code']; h.js(f"dialogs[1].box.querySelector('input').value = '{c}'"); h.text('Koppeln'); h.wait("!dialogs.length && S.peers.length === 1 && S.settings.solo === false"); end = time.time() + 10
    while time.time() < end and not pc.api('GET', '/api/v1/notes')['notes']: time.sleep(.2)
    t('Notiz am Server', [q['title'] for q in pc.api('GET', '/api/v1/notes')['notes']] == ['Nur hier']); h.wait("$('syncbtn').offsetParent && [...document.querySelectorAll('#side button')].some(b => b.textContent === 'Geräte koppeln')")
    # EN: pause and continue | DE: ruhen lassen und fortsetzen | FR: pause et reprise
    h.js('settingsDialog()'); h.text('Nur auf diesem Gerät'); h.wait('S.settings.solo === true'); t('ruht', 'ruht' in h.js("document.querySelector('.dlg').textContent")); h.js('dialogs[0].close()'); hd.api('POST', '/api/v1/notes', {'title': 'geheim'}); pc.api('POST', '/api/v1/notes', {'title': 'vom PC'})
    t('Server erreicht es nicht', sync(pc) == 0 and sync(hd) == 0 and len(pc.api('GET', '/api/v1/notes')['notes']) == 2 and len(hd.api('GET', '/api/v1/notes')['notes']) == 2); t('Kopplung bleibt', len(pc.api('GET', '/ui/state')['peers']) == 1)
    menue(h, 'Mit Server verbinden'); h.text('Abgleich wieder einschalten'); h.wait("S.settings.solo === false && S.list.length === 3", 15); t('geht weiter', len(pc.api('GET', '/api/v1/notes')['notes']) == 3)
    t('keine Fehler ' + str(h.w.log[:4]), not [x for x in h.w.log if 'favicon' not in x and '403' not in x])
except Exception as e:
    bad += 1; print('ABBRUCH:', e, h.w.log[:4] if h else '')
    if h: h.shot(out + '/fehler.png')
finally:
    if h: h.close()
    pc.stop(); hd.stop()
print('Modus:', n, 'Pruefungen,', bad, 'Fehler'); sys.exit(bool(bad))
