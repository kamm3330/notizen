#!/usr/bin/env python3
"""EN: UI test of the calendar: week, month, year, import, invitation, font sizes. DE: Oberflächentest Kalender. FR: test d'interface de l'agenda. Usage: ui_kalender.py FOLDER [PORT]"""
import datetime, json, os, sys, time
from ui import *
out = sys.argv[1]; P = int(sys.argv[2]) if len(sys.argv) > 2 else 48400; os.makedirs(out, exist_ok=True); bad = n = 0
def t(name, c):
    global bad, n; n += 1
    if not c: bad += 1; print('FEHLER:', name)
Y = datetime.date.today().year + 1
def ics(*e, method=''): return 'BEGIN:VCALENDAR\r\nVERSION:2.0\r\n' + (f'METHOD:{method}\r\n' if method else '') + ''.join('BEGIN:VEVENT\r\n' + x + '\r\nEND:VEVENT\r\n' for x in e) + 'END:VCALENDAR\r\n'
muell = ics(*[f'UID:m{i}\r\nDTSTART;VALUE=DATE:{datetime.date(Y, 1, 4) + datetime.timedelta(7 * i):%Y%m%d}\r\nSUMMARY:{["Restmüll", "Gelbe Tonne", "Papier", "Biotonne"][i % 4]}' for i in range(50)]).replace('VERSION:2.0', 'VERSION:2.0\r\nX-WR-CALNAME:Müllabfuhr')
pc = Kern('PCkal', P); hd = Kern('Handykal', P + 50, {'NOTIZEN_ALS_HANDY': '1'}); s = h = None
def start(x):
    x.wait("document.querySelector('.dlg input')"); x.type('Peter'); x.text('Los geht'); x.wait("S.uname === 'Peter'"); allein(x) if x is h else x.wait('!dialogs.length')
def seite(x, name): x.js("[...document.querySelectorAll('#side button')].find(b => b.textContent === '%s').click()" % name)
def nimm(x, text, name=''): x.js(f"void icsTake({json.dumps(text)}, {json.dumps(name)})")
try:
    s = Seite(pc, 1500, 900); h = Seite(hd, 400, 820, True); start(s); start(h)
    for x, k, w in ((s, pc, 'pc'), (h, hd, 'handy')):
        nimm(x, muell, 'abfuhr.ics'); x.wait("document.querySelector('.dlg datalist')"); t('Name aus Datei', x.js("document.querySelector('.dlg .in input').value") == 'Müllabfuhr'); x.shot(f'{out}/k1_einlesen_{w}.png')
        x.js("document.querySelector('.dlg .sw .c-braun').click(); document.querySelector('.dlg select').value = '360'"); x.text('Einlesen'); x.wait("S.view === 'cal' && !dialogs.length && S.list.length === 50")
        x.js(f"Cal.at = new Date({Y}, 0, 11); drawCal()")
        for tag, ti, end, c in ((12, 'Zahnarzt', 13, 'rot'), (12, 'Elternabend mit langem Namen', 0, 'blau'), (12, 'Sport', 0, ''), (12, 'Kino', 0, 'lila'), (15, 'Geburtstag Oma', 0, 'gelb')):
            d = int(datetime.datetime(Y, 1, tag, 12).timestamp() * 1000); k.api('POST', '/api/v1/notes', {'title': ti, 'due': d, 'end': d + 3600000 if end else 0, 'color': c, 'place': 'Hauptstr. 1' if end else '', 'repeat': 'year' if tag == 15 else ''})
        d = int(datetime.datetime(Y, 1, 20).timestamp() * 1000); k.api('POST', '/api/v1/notes', {'title': 'Urlaub', 'due': d, 'end': d + 5 * 864 * 10**5, 'allday': True, 'color': 'gruen'})
        x.wait('S.list.length === 56'); t('Monat ' + w, x.js("document.querySelectorAll('.day').length") in (28, 35, 42) and x.js("[...document.querySelectorAll('.chip')].filter(c => c.textContent === 'Urlaub').length") == 5); x.shot(f'{out}/k2_monat_{w}.png')
        x.js(f"document.querySelector('.day[data-f=\"d' + +new Date({Y}, 0, 12) + '\"]').click()"); t('Tag darunter', x.js("document.querySelectorAll('.dbox .ev').length") == 4); t('+2', x.js("document.querySelector('.day.on .rest').textContent") in ('+1', '+2') if w == 'handy' else True)
        t('nicht breiter als das Fenster', x.js("$('list').scrollWidth <= $('list').clientWidth")); x.text('Woche'); x.wait("document.querySelector('.week')"); t('Woche', x.js("document.querySelectorAll('.week .dbox').length") == 7 and x.js("document.querySelectorAll('.week .ev').length") == 6); x.shot(f'{out}/k3_woche_{w}.png')
        x.text('Jahr'); x.wait("document.querySelector('.year')"); t('Jahr', x.js("document.querySelectorAll('.ym').length") == 12 and x.js("document.querySelectorAll('.mini .c-braun').length") == 50); x.shot(f'{out}/k4_jahr_{w}.png')
        x.js("document.querySelectorAll('.ym')[6].click()"); x.wait("document.querySelector('.month') && Cal.at.getMonth() === 6")
        # EN: new appointment on the chosen day | DE: neuer Termin am gewählten Tag | FR: nouveau rendez-vous le jour choisi
        x.click('#fab'); x.wait("document.querySelector('.dlg input[type=date]')"); t('Tag vorgeschlagen', x.js("document.querySelector('.dlg input[type=date]').value") == f'{Y}-07-01'); x.type('Sommerfest'); x.text('Ganztägig'); t('ganztaegig ohne Uhrzeit', x.js("document.querySelector('.dlg input[type=time]').offsetParent === null"))
        x.js(f"document.querySelectorAll('.dlg input[type=date]')[1].value = '{Y}-07-03'; document.querySelector('.dlg .sw .c-rosa').click()"); x.shot(f'{out}/k5_termin_{w}.png'); x.text('Speichern'); x.wait("!E.open && S.list.length === 57")
        f = [q for q in k.api('GET', '/api/v1/notes?view=due')['notes'] if q['title'] == 'Sommerfest'][0]; t('gespeichert', f['allday'] and f['color'] == 'rosa' and f['lead'] == 360 and f['end'] - f['due'] == 3 * 864 * 10**5); t('drei Tage', x.js("[...document.querySelectorAll('.chip')].filter(c => c.textContent === 'Sommerfest').length") == 3)
        # EN: cancelled dialog leaves nothing | DE: abgebrochener Dialog hinterlässt nichts | FR: un dialogue annulé ne laisse rien
        x.click('#fab'); x.wait("dialogs.length === 1"); x.js('dialogs[0].close()'); x.wait('!E.open'); t('Abbruch', x.js('S.list.length') == 57)
        seite(x, 'Alle Notizen'); x.wait("S.view === 'notes' && S.list.length === 7"); t('Muell nicht in den Notizen', True)
        x.js("saveSettings({ fsList: 1 }).then(drawList)"); time.sleep(.2); a = x.js("document.querySelector('.row .ti').getBoundingClientRect().height"); x.js("settingsDialog()"); x.wait("document.querySelector('.steps')"); [x.js("document.querySelectorAll('.steps')[0].querySelectorAll('button')[1].click()") for _ in range(6)]; time.sleep(.8); x.js("document.querySelector('.steps').scrollIntoView()"); x.shot(f'{out}/k6_schrift_{w}.png'); x.js('dialogs[0].close()'); t('Liste groesser', x.js("document.querySelector('.row .ti').getBoundingClientRect().height") > a * 1.4 and x.js('S.settings.fsList') == 1.6); x.shot(f'{out}/k7_liste_gross_{w}.png')
        x.js("saveSettings({ fsList: 1, fsCal: 1.6 }).then(drawList)"); seite(x, 'Kalender'); x.wait("document.querySelector('.month')"); x.shot(f'{out}/k8_kalender_gross_{w}.png'); t('gross passt', x.js("$('list').scrollWidth <= $('list').clientWidth")); x.js("saveSettings({ fsCal: 1 }).then(drawList)")
    # EN: invitation from one core to the other | DE: Einladung von einem Kern zum anderen | FR: invitation d'un noyau à l'autre
    s.js("window.datei = null; window.saveFile = (t, f) => { window.datei = t; }"); h.js("window.datei = null; window.saveFile = (t, f) => { window.datei = t; }")
    i = [q for q in pc.api('GET', '/api/v1/notes?view=due')['notes'] if q['title'] == 'Zahnarzt'][0]['id']; s.js(f"openNote('{i}')"); s.wait('E.open'); s.text('Einladen'); s.wait("document.getElementById('guests')"); s.js("$('guests').value = 'Anna <anna@example.org>, quatsch'; document.querySelector('.dlg input[type=email]').value = 'peter@example.org'"); s.text('Verschicken'); time.sleep(.3); t('falsche Adresse gemeldet', 'quatsch' in s.js("$('toast').textContent")); s.shot(out + '/k9_einladen.png')
    s.js("$('guests').value = 'Anna <anna@example.org>'"); s.text('Verschicken'); s.wait("document.querySelector('.dlg a[href^=\"mailto:anna@example.org?\"]')"); s.shot(out + '/k10_verschicken.png'); s.text('Herunterladen'); req = s.js('window.datei'); t('Datei', 'METHOD:REQUEST' in req and 'mailto:anna@example.org' in req); s.js('dialogs[0].close()')
    nimm(h, req); h.wait("document.querySelector('.evinfo')"); h.shot(out + '/k11_eingeladen.png'); h.text('Zusagen'); h.wait("document.querySelector('.dlg a[href^=\"mailto:peter@example.org?\"]')"); h.text('Herunterladen'); rep = h.js('window.datei'); h.js('dialogs[0].close()'); t('Antwort', 'METHOD:REPLY' in rep and 'PARTSTAT=ACCEPTED' in rep)
    nimm(s, rep); s.wait("dialogs.length === 1"); s.text('Übernehmen'); s.wait("document.querySelector('.guest.s-ACCEPTED')"); t('Zusage zu sehen', 'Anna: Zugesagt' in s.js("$('duebar').textContent")); s.shot(out + '/k12_zugesagt.png')
    s.text('Einladen'); s.wait("document.getElementById('guests')"); s.text('Allen absagen'); s.wait("document.querySelector('.dlg a[href^=mailto]')"); s.text('Herunterladen'); ab = s.js('window.datei'); s.js('dialogs[0].close()'); nimm(h, ab); h.wait("dialogs.length === 1"); h.text('Übernehmen'); h.wait("document.querySelector('#duebar .warn')"); h.shot(out + '/k13_abgesagt.png'); h.js('closeEditor(true)')
    # EN: export through the interface, manage, remove | DE: Ausgeben, verwalten, entfernen | FR: exporter, gérer, supprimer
    s.js('exportDialog()'); s.wait("document.querySelector('.dlg select')"); s.js("document.querySelector('.dlg select').value = '=Müllabfuhr'; window.datei = null"); s.text('Speichern'); s.wait('window.datei'); t('Ausgabe', s.js('window.datei').count('BEGIN:VEVENT') == 50)
    s.js('manageDialog()'); s.wait("document.querySelector('.dlg .item')"); s.shot(out + '/k14_verwalten.png'); s.click('.dlg .item button[title="Müllabfuhr ändern"]'); s.wait('dialogs.length === 2'); s.js("[...document.querySelectorAll('.dlg .sw .c-grau')].pop().click(); [...document.querySelectorAll('.dlg input')].pop(); dialogs[1].box.querySelector('input').value = 'Tonnen'"); s.text('Speichern'); s.wait("dialogs.length === 1 && document.querySelector('.dlg .item').textContent.startsWith('Tonnen')"); t('Farbe aller', all(q['color'] == 'grau' for q in pc.api('GET', '/api/v1/notes?view=due')['notes'] if q['cal']))
    s.click('.dlg .item button[title="Tonnen entfernen"]'); s.text('Entfernen'); s.wait("dialogs.length === 1 && !document.querySelector('.dlg .item')"); t('entfernt', not [q for q in pc.api('GET', '/api/v1/notes?view=due')['notes'] if q['cal']])
    t('keine Fehler ' + str(s.w.log[:4] + h.w.log[:4]), not [x for x in s.w.log + h.w.log if 'favicon' not in x])
except Exception as e:
    bad += 1; print('ABBRUCH:', e, (s.w.log[:4] if s else ''), (h.w.log[:4] if h else ''))
    for x, w in ((s, 'pc'), (h, 'handy')):
        if x: x.shot(f'{out}/fehler_{w}.png')
finally:
    for x in (s, h):
        if x: x.close()
    pc.stop(); hd.stop()
print('Kalender:', n, 'Pruefungen,', bad, 'Fehler'); sys.exit(bool(bad))
