#!/usr/bin/env python3
"""EN: UI test for 1.1 (spelling, reminder, camera, 3x3 print). DE: Oberflaechentest 1.1. FR: test d'interface 1.1. Usage: ui_neu.py FOLDER"""
import sys, time, json, os
from ui import *
out = sys.argv[1]; os.makedirs(out, exist_ok=True); bad = n = 0
def t(name, c):
    global bad, n; n += 1
    if not c: bad += 1; print('FEHLER:', name)
pc = Kern('PCneu', 48060); s = None
try:
    s = Seite(pc, 1360, 860); s.wait("document.querySelector('.dlg input')"); s.type('Peter'); s.text('Los geht'); s.wait("S.uname === 'Peter' && !dialogs.length")
    s.click('#fab'); s.wait('E.open'); s.click('#title'); s.type('Einkaufszetel'); s.enter(); s.type('Das ist ein Hauss mit Weihnachtsbaum und Straßenbahn, siehe www.beispil.de und 3kg Mehl'); s.enter(); s.type('Die Katze schläft'); s.wait('E.id && !E.dirty')
    s.wait("Spell.errors.length === 2"); w = s.js("Spell.errors.map(e => e.word)"); t('Fehler gefunden ' + str(w), sorted(w) == ['Einkaufszetel', 'Hauss']); t('unterstrichen', s.js("CSS.highlights.get('fehler').size") == 1)
    vorher = s.js('JSON.stringify(E.ed.get())'); t('Notiz unveraendert', 'span' not in vorher)
    r = s.js("(() => { const r = Spell.errors.find(e => e.range).range.getBoundingClientRect(); const ev = new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: r.x + 5, clientY: r.y + 5 }); E.ed.blocks()[0].dispatchEvent(ev); return ev.defaultPrevented; })()"); t('Menue', r)
    s.wait("document.querySelector('.ctx .fix')"); s.shot(out + '/n1_recht.png'); t('Vorschlag Haus', s.js("[...document.querySelectorAll('.ctx .fix')].map(x => x.textContent)")[0] == 'Haus'); s.click('.ctx .fix')
    s.wait("E.ed.get()[0].h.startsWith('Das ist ein Haus mit')"); s.wait('Spell.errors.length === 1')
    s.click('button[title="Rechtschreibung"]'); s.click('.pal .wide'); s.wait("document.querySelector('.pal .fix')"); t('Titelvorschlag', 'Einkaufszettel' in s.js("[...document.querySelectorAll('.pal .fix')].map(x => x.textContent)")); s.text('Ins Wörterbuch'); s.wait('!Spell.errors.length'); t('eigenes Wort', s.js('S.settings.words') == ['Einkaufszetel'])
    s.js("saveSettings({ spell: ['de', 'fr'] }).then(() => { E.ed.focusEnd(); E.ed.insertText(' maison aujourd’hui écrirre'); Spell.reset(); E.ed.root.blur(); })"); s.wait("Spell.errors.length === 1"); t('zwei Sprachen', s.js('Spell.errors[0].word') == 'écrirre')
    s.wait('E.id && !E.dirty'); nid = s.js('E.id')
    # Termin
    s.click('button[title="Termin und Erinnerung"]'); s.wait("document.querySelector('.dlg input[type=date]')"); s.shot(out + '/n2_termin.png')
    s.js("(() => { const d = document.querySelector('.dlg input[type=date]'), y = new Date(Date.now() + 864e5 * 3); d.value = y.toISOString().slice(0, 10); document.querySelector('.dlg input[type=time]').value = '14:30'; const l = document.querySelectorAll('.dlg select'); l[0].value = '30'; l[1].value = 'week'; })()"); s.text('Speichern'); s.wait("document.querySelector('#duebar .due')")
    x = pc.api('GET', '/api/v1/notes/' + nid); t('Termin gespeichert', x['lead'] == 30 and x['repeat'] == 'week' and time.localtime(x['due'] / 1000)[3:5] == (14, 30)); t('Text blieb', 'Haus mit' in x['text'])
    s.wait("document.querySelector('.row .due')")
    f = pc.api('POST', '/api/v1/notes', {'title': 'Zahnarzt', 'text': 'Gleich', 'due': int(time.time() * 1000) + 1500}); s.wait("document.querySelector('#ring .t')", 12); s.shot(out + '/n3_klingelt.png'); s.js("[...document.querySelectorAll('#ring .btn')][0].click()"); s.wait("!document.querySelector('#ring .t')"); t('erledigt', pc.api('GET', '/api/v1/notes/' + f['id'])['dueDone'])
    s.js("S.list = []; [...document.querySelectorAll('#side button')].find(b => b.textContent === 'Termine').click()"); s.wait("S.view === 'due' && S.list.length === 2"); t('offene zuerst', s.js('S.list[0].id') == nid)
    # 1.1.2: "+" in der Terminliste, Titel im Dialog
    s.click('#fab'); s.wait("document.querySelector('.dlg input[placeholder=\"z. B. Zahnarzt\"]')"); s.shot(out + '/n3b_neuer_termin.png')
    s.js("document.querySelector('.dlg input[placeholder]').value = 'Friseur'; document.querySelectorAll('.dlg .quick button')[document.querySelectorAll('.dlg .quick button').length - 1].click()"); s.text('Speichern'); s.wait("S.list.length === 3 && document.querySelector('#duebar .due')")
    t('neuer Termin', [x['title'] for x in s.js('S.list')].count('Friseur') == 1)
    s.js("closeEditor(true).then(plus)"); s.wait("dialogs.length === 1"); s.text('Speichern'); s.wait("S.list.length === 4"); t('ohne Titel', 'Termin' in [x['title'] for x in s.js('S.list')]); did = [x['id'] for x in s.js('S.list') if x['title'] == 'Termin'][0]
    s.js('closeEditor(true)'); s.wait('!E.open')
    pc.api('DELETE', '/api/v1/notes/' + did + '?forever=1'); s.wait("S.list.length === 3"); s.js("openNote(%s)" % json.dumps(nid)); s.wait("E.id === %s" % json.dumps(nid))
    # Kamera (Testbild des Browsers)
    s.click('button[title="Foto aufnehmen"]'); s.wait("document.querySelector('.cam .main') && !document.querySelector('.cam .main').disabled"); s.shot(out + '/n4_kamera.png'); s.click('.cam .main'); s.wait("E.ed.get().some(b => b.t === 'img')"); s.wait('!E.dirty'); t('Foto in Notiz', bool(pc.api('GET', '/api/v1/notes/' + nid)['image'])); t('Kamera aus', not s.js("!!document.querySelector('video')"))
    # Druck 3x3
    k = [pc.api('POST', '/api/v1/notes', {'title': f'Kurz {i}', 'text': 'Eine kurze Notiz\n[ ] eins\n[ ] zwei', 'color': ['gelb', 'blau', 'rosa'][i % 3]})['id'] for i in range(9)]
    l = [pc.api('POST', '/api/v1/notes', {'title': f'Lang {i}', 'text': '\n'.join(f'Zeile {j} der langen Notiz' for j in range(42))})['id'] for i in range(3)]
    m = pc.api('POST', '/api/v1/notes', {'title': 'Mittel', 'text': '\n'.join(f'Zeile {j}' for j in range(20))})['id']; g = pc.api('POST', '/api/v1/notes', {'title': 'Riesig', 'text': '\n'.join(f'Punkt {j} Ende' for j in range(130))})['id']
    def druck(ids, name):
        s.js("window.fertig = 0; (async () => { const ns = []; for (const i of %s) ns.push(await api('GET', 'notes/' + i)); document.querySelectorAll('.meas').forEach(x => x.remove()); const h = el('div.meas'); document.body.append(h); await layoutPages(ns, { per: '3x3', quer: false, color: true, date: true, pt: 11 }, h); window.fertig = [...h.children].map(p => [...p.querySelectorAll('.cell')].map(c => c.style.gridArea.replace(/\\s/g, '') + '|' + c.querySelector('.pt').textContent)); window.zuviel = [...h.querySelectorAll('.pb')].filter(b => b.scrollHeight > b.clientHeight + 1).length; window.punkte = h.textContent; h.style.cssText = 'left:0;top:0;z-index:99;zoom:.7;background:#777'; })()" % json.dumps(ids))
        s.wait('window.fertig', 30); s.shot(out + '/' + name); r = s.js('window.fertig'); t('nichts abgeschnitten ' + name, s.js('window.zuviel') == 0); x = s.js('window.punkte'); s.js("document.querySelectorAll('.meas').forEach(x => x.remove())"); return r, x
    r, _ = druck(k, 'n5_kurz.png'); t('9 auf einem Blatt ' + str(r), len(r) == 1 and len(r[0]) == 9)
    r, _ = druck(l, 'n6_lang.png'); t('3 lange nebeneinander ' + str(r), len(r) == 1 and len(r[0]) == 3 and all('span3' in c for c in r[0]))
    r, _ = druck([k[0], l[0], m] + k[1:5], 'n7_gemischt.png'); print(r); t('gemischt', len(r) == 1 and len(r[0]) == 6 or len(r) == 2)
    r, x = druck([g, k[0]], 'n8_riesig.png'); print(r); t('alles da', all(f'Punkt {j} Ende' in x for j in range(130)))
    s.js(f"printDialog({json.dumps(k)})"); s.wait("document.querySelector('.pre .sheet')"); time.sleep(.5); s.shot(out + '/n9_dialog.png'); s.js('dialogs[0].close()')
    # Sprache
    s.js("settingsDialog()"); s.wait("document.querySelector('.dlg select')"); s.shot(out + '/n10_einst.png'); s.js('dialogs[0].close()'); s.js("spellDialog()"); time.sleep(.3); s.shot(out + '/n11_sprachen.png')
    t('keine Fehler ' + str(s.w.log[:4]), not [x for x in s.w.log if 'favicon' not in x])
finally:
    if s: s.close()
    pc.stop()
print('neu:', n, 'Pruefungen,', bad, 'Fehler'); sys.exit(bool(bad))
