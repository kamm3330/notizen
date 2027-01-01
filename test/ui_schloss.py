#!/usr/bin/env python3
"""EN: UI test of notes with a password. DE: Oberflächentest Notizen mit Passwort. FR: test d'interface des notes avec mot de passe. Usage: ui_schloss.py FOLDER [PORT]"""
import glob, os, sys, time
from ui import *
out = sys.argv[1]; P = int(sys.argv[2]) if len(sys.argv) > 2 else 48700; os.makedirs(out, exist_ok=True); bad = n = 0
def t(name, c):
    global bad, n; n += 1
    if not c: bad += 1; print('FEHLER:', name)
pc = Kern('PCschloss', P); hd = Kern('Handyschloss', P + 50, {'NOTIZEN_ALS_HANDY': '1'}); s = h = None
def start(x): x.wait("document.querySelector('.dlg input')"); x.type('Peter'); x.text('Los geht'); x.wait("S.uname === 'Peter'"); allein(x) if x is h else x.wait('!dialogs.length')
def pw(x, *p): x.wait("document.querySelector('.dlg input[type=password]')"); x.js("[...document.querySelectorAll('.dlg input[type=password]')].forEach((e, i) => { e.value = %s[i]; })" % json.dumps(p)); x.js("document.querySelector('.dlg form .act .main').click()")
def mehr(x, text): x.click('button[title="Mehr"]'); x.wait("document.querySelector('.dlg .menu')"); x.text(text)
def platte(k): return b''.join(open(f, 'rb').read() for f in glob.glob(k.dir + '/notes/*') + glob.glob(k.dir + '/images/*'))
err = "document.querySelector('.dlg .err').textContent"
try:
    s = Seite(pc, 1300, 860); h = Seite(hd, 400, 820, True); start(s); start(h)
    hd.api('POST', '/ui/pair/join', {'host': '127.0.0.1', 'port': pc.port, 'code': pc.api('POST', '/ui/pair/open', {'for': 'own'})['code']})
    s.click('#fab'); s.wait('E.open'); s.click('#title'); s.type('Bankdaten'); s.enter(); s.type('PIN XGEHEIMX'); s.wait('E.id && !E.dirty'); i = s.js('E.id')
    s.js("new Promise(r => { const c = document.createElement('canvas'); c.width = 300; c.height = 120; const g = c.getContext('2d'); g.fillStyle = '#3366aa'; g.fillRect(0, 0, 300, 120); c.toBlob(r); }).then(b => addImages([b])).then(save)"); s.wait("E.ed.get().some(b => b.img) && !E.dirty")
    bild = "(() => { const i = document.querySelector('.body img'); return i && i.complete && i.naturalWidth === 300; })()"
    mehr(s, 'Mit Passwort schützen'); s.wait("document.querySelector('.dlg .err')"); s.shot(out + '/s1_schuetzen.png'); pw(s, 'geheim', 'anders'); s.wait(err); t('verschieden', 'verschieden' in s.js(err)); pw(s, 'abc', 'abc'); s.wait(err + ".includes('mindestens')"); pw(s, 'geheim', 'geheim')
    s.wait("E.lock && !dialogs.length"); s.wait(bild); t('bleibt offen', s.js("E.open && E.ed.get()[0].h === 'PIN XGEHEIMX'")); t('nichts lesbar', b'XGEHEIMX' not in platte(pc) and b'PNG' not in platte(pc))
    time.sleep(.5); t('immer noch offen', s.js('E.open && !!E.lock')); s.wait("S.list.length && S.list[0].locked"); t('Liste nur Titel', s.js("document.querySelector('.note.row .ti span').textContent === 'Bankdaten' && !document.querySelector('.note.row').textContent.includes('GEHEIM') && !!document.querySelector('.note.row .ti .svg')")); s.shot(out + '/s2_offen.png')
    s.js("E.ed.focusEnd()"); s.type('mehr Text'); s.wait('!E.dirty'); s.js('finish()'); s.wait("!E.open && !E.lock"); time.sleep(.3); t('keine Frage, kein Fenster', s.js('!dialogs.length'))
    # EN: phone | DE: Handy | FR: téléphone
    h.wait("S.list.length === 1 && S.list[0].locked", 20); t('Handy nichts lesbar', b'XGEHEIMX' not in platte(hd)); h.shot(out + '/s3_handy_liste.png'); h.click('.note.row'); h.wait("document.querySelector('.dlg input[type=password]')"); h.shot(out + '/s4_handy_oeffnen.png'); t('nicht offen', not h.js('E.open')); pw(h, 'falsch'); h.wait(err); t('falsch', 'stimmt nicht' in h.js(err)); pw(h, 'geheim'); h.wait("E.open && E.ed.get().some(b => b.h === 'mehr Text')"); h.wait(bild, 20); h.shot(out + '/s5_handy_offen.png')
    h.click('button[title="Mehr"]'); h.wait("document.querySelector('.dlg .menu')"); h.shot(out + '/s6_menue.png'); t('kein Duplizieren', not h.js("document.querySelector('.menu').textContent.includes('Duplizieren')")); h.js('dialogs[0].close()')
    h.js("E.ed.focusEnd()"); h.type(' vom Handy'); h.wait('!E.dirty'); h.js("while (dialogs.length) dialogs[0].close()")
    # EN: token lost while writing | DE: Marke weg beim Schreiben | FR: jeton perdu pendant l'écriture
    h.js("E.lock = 'weg'"); h.js("E.ed.focusEnd()"); h.type(' nochmal'); pw(h, 'geheim'); h.wait("!dialogs.length && !E.dirty && E.lock !== 'weg'"); t('Text blieb', h.js("E.ed.get().some(b => (b.h || '').includes('nochmal'))"))
    h.js("E.seen = Date.now() - 6 * 60000; lockIdle()"); h.wait('!E.open'); t('gesperrt nach Pause', 'gesperrt' in h.js("$('toast').textContent"))
    t('Suche', h.js("api('GET', 'notes?view=all&q=nochmal').then(r => r.notes.length)") == 0)
    h.js("saveSettings({ view: 3 }).then(drawList)"); h.wait("document.querySelector('.card')"); t('Karte nur Titel', h.js("!document.querySelector('.card .tt') && !document.querySelector('.card img') && document.querySelector('.card .ti').textContent === 'Bankdaten'")); h.shot(out + '/s7_karte.png')
    # EN: cancel, change, print, remove | DE: abbrechen, ändern, drucken, entfernen | FR: annuler, changer, imprimer, retirer
    s.wait("S.list.length === 1"); s.click('.note.row'); s.wait('dialogs.length === 1'); s.js('dialogs[0].close()'); time.sleep(.2); t('Abbruch oeffnet nicht', not s.js('E.open')); s.js("printDialog(S.list.map(n => n.id))"); time.sleep(.5); t('nicht gedruckt', s.js('!dialogs.length') and 'nicht gedruckt' in s.js("$('toast').textContent"))
    s.click('.note.row'); pw(s, 'geheim'); s.wait("E.open && E.ed.get().some(b => (b.h || '').includes('nochmal'))", 20); s.js("printDialog([E.id])"); s.wait("document.querySelector('.pre img') && document.querySelector('.pre img').naturalWidth === 300"); t('offen druckbar', 'XGEHEIMX' in s.js("document.querySelector('.pre').textContent")); s.js('dialogs[0].close()')
    mehr(s, 'Passwort ändern'); pw(s, 'neues1', 'neues1'); s.wait("!dialogs.length && $('toast').textContent === 'Passwort geändert'"); s.js('finish()'); s.wait('!E.open'); s.click('.note.row'); pw(s, 'geheim'); s.wait(err); pw(s, 'neues1'); s.wait('E.open'); s.wait(bild)
    mehr(s, 'Passwortschutz entfernen'); s.text('Schutz entfernen'); s.wait("!E.lock && !E.note.locked"); s.wait(bild); time.sleep(.5); t('offen ohne Schutz', s.js("E.open && E.ed.get()[0].h === 'PIN XGEHEIMX'")); h.wait("S.list.length === 1 && !S.list[0].locked", 20); t('wieder lesbar', 'XGEHEIMX' in h.js('S.list[0].text'))
    # EN: protected elsewhere while open here | DE: anderswo geschützt, hier offen | FR: protégée ailleurs, ouverte ici
    hd.api('POST', f'/api/v1/notes/{i}/lock', {'password': 'neues2'}); s.wait('!E.open', 20); t('schliesst sich', 'gesperrt' in s.js("$('toast').textContent"))
    t('keine Fehler ' + str(s.w.log[:4] + h.w.log[:4]), not [x for x in s.w.log + h.w.log if 'favicon' not in x and '403' not in x and '423' not in x and '400' not in x])
except Exception as e:
    bad += 1; print('ABBRUCH:', e, (s.w.log[:4] if s else ''), (h.w.log[:4] if h else ''))
    for x, w in ((s, 'pc'), (h, 'handy')):
        if x: x.shot(f'{out}/fehler_{w}.png')
finally:
    for x in (s, h):
        if x: x.close()
    pc.stop(); hd.stop()
print('Schloss:', n, 'Pruefungen,', bad, 'Fehler'); sys.exit(bool(bad))
