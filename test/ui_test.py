#!/usr/bin/env python3
"""
EN: Interface test: writing, pairing, sharing, conflicts, printing. Usage: ui_test.py FOLDER a|b (both parts may run at once).
DE: Oberflächentest: Schreiben, Koppeln, Teilen, Konflikte, Drucken. Aufruf: ui_test.py ORDNER a|b (beide Teile gleichzeitig möglich).
FR: Test d'interface : écriture, association, partage, conflits, impression. Usage : ui_test.py DOSSIER a|b (en parallèle possible).
"""
import sys, time, json, io, os
from ui import *
out = sys.argv[1]; teil = sys.argv[2]; B = 100 if teil == 'b' else 0; os.makedirs(out, exist_ok=True); bad = 0; n = 0
def t(name, c):
    global bad, n; n += 1
    if not c: bad += 1; print('FEHLER:', name)
pc = Kern('Linux-PC' + teil, 47860 + B); hd = Kern('Handy' + teil, 47880 + B, {'NOTIZEN_ALS_HANDY': '1'}); s = h = None
try:
    s = Seite(pc, 1360, 860); h = Seite(hd, 400, 820, True, True)
    s.wait("document.querySelector('.dlg input')"); s.shot(out + '/01_willkommen.png')
    s.type('Peter'); s.text('Los geht'); s.wait("S.uname === 'Peter' && !dialogs.length")
    h.wait("document.querySelector('.dlg input')"); h.type('Handyname'); h.text('Los geht'); allein(h)
    if teil == 'a':
     # Neue Notiz mit Tastatur
     s.click('#fab'); s.wait('E.open'); s.click('#title'); s.type('Einkauf am Samstag'); s.enter(); s.type('Für das Wochenende:'); s.enter()
     s.click('button[title="Kästchen zum Abhaken"]'); s.type('Milch'); s.enter(); s.type('Brot'); s.enter(); s.type('Käse'); s.enter(); s.enter(); s.type('Danach zum Baumarkt')
     s.wait("E.id && !E.dirty"); b = s.js('E.ed.get()')
     t('Absaetze ' + json.dumps(b), [x['t'] for x in b] == ['p', 'k', 'k', 'k', 'p'] and b[4]['h'] == 'Danach zum Baumarkt')
     # abhaken durch Klick
     p = s.js("(() => { const r = E.ed.blocks()[1].getBoundingClientRect(); return [r.x + 12, r.y + 13]; })()"); s.at(*p); t('abgehakt', s.js('E.ed.get()[1].done'))
     # Markieren: fett, Farbe, Marker, Groesse
     s.js("getSelection().selectAllChildren(E.ed.blocks()[4])"); s.click('button[title="Fett"]'); s.click('button[title="Schriftfarbe"]'); s.click('.pal .fc-rot'); s.click('button[title="Textmarker"]'); s.click('.pal .hl-gelb'); s.click('button[title="Schriftgröße"]'); s.click('.pal .sw button', 2)
     x = s.js('E.ed.get()[4]'); t('Auszeichnung ' + json.dumps(x), '<b>' in x['h'] and 'fc-rot' in x['h'] and 'hl-gelb' in x['h'] and x['sz'] == 'l')
     s.key('z', 90, 2); t('Rueckgaengig', 'sz' not in s.js('E.ed.get()[4]')); s.key('y', 89, 2); t('Wiederholen', s.js('E.ed.get()[4].sz') == 'l')
     # Backspace am Zeilenanfang
     s.js("E.ed.setCaret([2,0])"); s.key('Backspace', 8); t('Kaestchen weg', s.js("E.ed.get()[2].t") == 'p'); s.key('Backspace', 8); t('Zeilen verbunden', s.js("E.ed.get()[1].h") == 'MilchBrot'); s.key('z', 90, 2); s.key('z', 90, 2); t('zurueck', s.js("E.ed.get().length") == 5)
     # Einfuegen mehrzeilig
     s.js("E.ed.setCaret([0,99])"); s.js(r"E.ed.insertText('\n- Äpfel <b>x</b>\n[x] Birnen\nEnde')"); q = s.js('E.ed.get()'); t('einfuegen ' + json.dumps(q[:5]), [z['t'] for z in q[:4]] == ['p', 'l', 'k', 'p'] and q[1]['h'] == 'Äpfel &lt;b&gt;x&lt;/b&gt;'); s.key('z', 90, 2)
     # Bild
     s.js("(async () => { const c = document.createElement('canvas'); c.width = 2600; c.height = 1500; const g = c.getContext('2d'); const f = g.createLinearGradient(0,0,2600,1500); f.addColorStop(0,'#2a6'); f.addColorStop(1,'#fc4'); g.fillStyle = f; g.fillRect(0,0,2600,1500); const b = await new Promise(r => c.toBlob(r, 'image/png')); E.ed.focusEnd(); await addImages([b]); })()")
     s.wait("document.querySelector('.b img') && document.querySelector('.b img').naturalWidth === 1800"); t('Bild verkleinert', True)
     s.click('button[title="Farbe und Hintergrund"]'); s.click('.pal .c-gelb'); s.click('.pal .g-linien'); s.shot(out + '/02_editor.png'); s.click('button[title="Farbe und Hintergrund"]')
     s.wait('!E.dirty'); eid = s.js('E.id')
     # Fremder Inhalt darf nichts ausfuehren
     pc.api('POST', '/api/v1/notes', {'title': '<img src=x onerror=alert(1)>', 'blocks': [{'t': 'p', 'h': '<img src=x onerror="window.boese=1"><script>window.boese=1</script><a href="javascript:window.boese=1">klick</a><b onclick="window.boese=1" style="position:fixed">fett</b><svg onload="window.boese=1"></svg>'}]})
     for i, (ti, tx, c, g) in enumerate([('Garten', 'Tomaten gießen\nHecke schneiden\nRasen mähen', 'gruen', 'wiese'), ('Arzt', 'Termin am 12. Januar um 9:30 Uhr', 'rosa', ''), ('', 'Nur ein kurzer Gedanke ohne Titel', '', ''), ('Rezept Pfannkuchen', '4 Eier\n250 g Mehl\n500 ml Milch\n1 Prise Salz\n\nAlles verrühren und 20 Minuten ruhen lassen. Danach in heißem Fett ausbacken.', 'orange', 'karo'), ('Ideen Urlaub', '- Ostsee\n- Harz\n- Schwarzwald', 'blau', 'himmel'), ('WLAN Gäste', 'Name: Gast', 'lila', 'sterne')]):
         pc.api('POST', '/api/v1/notes', {'title': ti, 'text': tx, 'color': c, 'bg': g})
     s.wait('S.list.length === 8'); t('neueste oben', s.js('S.list[0].title') == 'WLAN Gäste')
     bid = s.js("S.list.find(n => n.title.startsWith('<img')).id"); s.js(f"openNote('{bid}')"); s.wait(f"E.id === '{bid}'"); time.sleep(.4)
     t('kein Skript', not s.js('window.boese') and s.js("document.querySelectorAll('.body script, .body svg, .body a, .body [onclick], .body [style]').length") == 0); pc.api('DELETE', f'/api/v1/notes/{bid}?forever=1'); s.wait('!E.open'); s.shot(out + '/03_liste.png')
     # Koppeln ueber die Oberflaeche: Benutzer Anna am PC anlegen, Handy gehoert Anna
     s.text('Benutzer & Geräte'); s.text('Benutzer anlegen'); s.type('Anna'); s.text('Anlegen'); s.wait("S.contacts.length === 1"); time.sleep(.3); s.shot(out + '/04_verwaltung.png')
     s.js("[...document.querySelectorAll('.ublock')][1].querySelector('.act button').click()"); s.wait("document.querySelector('.code')"); s.shot(out + '/05_code.png'); code = s.js("document.querySelector('.code').textContent")
     h.shot(out + '/06_handy_leer.png'); h.click('#menu'); time.sleep(.3); h.shot(out + '/07_handy_menue.png'); h.text('Mit Server verbinden'); h.text('Anderes Gerät oder Adresse')
     h.wait("[...document.querySelectorAll('.dlg .menu button')].some(b => b.textContent.startsWith('Linux-PCa'))", 15); h.text('Linux-PCa'); h.wait("document.querySelector('.dlg form input')"); h.type(code); h.shot(out + '/08_handy_code.png'); h.text('Koppeln')
     h.wait("S.uname === 'Anna' && S.peers.length === 1", 20); s.wait("S.peers.length === 1 && !document.querySelector('.code')"); t('gekoppelt', True)
     h.js('while (dialogs.length) dialogs[0].close()'); s.js('while (dialogs.length) dialogs[0].close()')
     # Bearbeiten beenden -> Frage nach Teilen
     s.js(f"openNote('{eid}')"); s.wait(f"E.id === '{eid}'"); s.js('E.ed.focusEnd()'); s.type(' geteilt'); s.click('button[title="Fertig"]'); s.wait("document.querySelector('.dlg')"); t('Frage', 'Mit Anna teilen?' in s.js("document.querySelector('.dlg').textContent")); s.shot(out + '/09_teilen.png'); s.text('Teilen')
     h.wait("S.list.length === 1 && S.list[0].title === 'Einkauf am Samstag'", 15); t('von wem', 'Peter' in h.js("document.querySelector('.row .by').textContent")); h.shot(out + '/10_handy_liste.png')
     h.click('.row'); h.wait('E.open'); h.wait("document.querySelector('.b img').naturalWidth > 0", 12); h.shot(out + '/11_handy_notiz.png')
     # Aenderung laeuft live in das offene Fenster des PC
     s.js(f"openNote('{eid}')"); s.wait('E.open'); h.js("E.ed.setCaret([3,99])"); h.type(' und Butter'); s.wait("E.ed && E.ed.get()[3].h === 'Käse und Butter'", 15); t('live am PC', True)
     # Gleichzeitig aendern: Leitung trennen (Handy-Kern anhalten), beide aendern
     import signal
     hd.p.send_signal(signal.SIGSTOP); s.js("E.ed.setCaret([2,99])"); s.type(' vom Bäcker'); s.wait('!E.dirty && !E.saving'); time.sleep(3)
     pid = eid; hd.p.send_signal(signal.SIGCONT)
     k = pc.api('GET', '/api/v1/notes/' + pid)
     old = json.loads(json.dumps(k['blocks'])); old[2]['h'] = 'Brot aus dem Supermarkt'
     b0 = dict(k['base']); dev = [d for d in b0 if d == s.js('S.dev')][0]; b0[dev] -= 1
     time.sleep(4); pc.api('PATCH', '/api/v1/notes/' + pid, {'blocks': old, 'base': b0})
     s.wait("document.querySelector('.vtag')", 10); s.shot(out + '/12_zwei_versionen.png'); t('zwei Fassungen', s.js("document.querySelectorAll('.vtag').length") == 2 and s.js("document.querySelectorAll('#conf button').length") == 3)
     h.wait("document.querySelector('.vtag')", 15); h.shot(out + '/13_handy_versionen.png')
     s.text('Alles behalten'); s.wait("!document.querySelector('.vtag') && !E.dirty && !E.saving"); t('beide Zeilen da', s.js("E.ed.get().filter(b => b.h && b.h.startsWith('Brot')).length") == 2)
     h.wait("!document.querySelector('.vtag')", 15)
     # Darstellungen, Druck, Einstellungen, Sicherung
     s.js('closeEditor(true)'); s.click('#viewbtn'); time.sleep(.3); s.shot(out + '/14_karten.png'); s.click('#viewbtn'); time.sleep(.3); s.shot(out + '/15_einzeilig.png')
     h.js('closeEditor(true)'); h.click('#viewbtn'); time.sleep(.3); h.shot(out + '/16_handy_karten.png')
    else:
      for i in range(7): pc.api('POST', '/api/v1/notes', {'title': 'Rezept Pfannkuchen' if i == 3 else f'Notiz {i}', 'text': '250 g Mehl\n[ ] Zucker\n- Salz' if i == 3 else f'Text {i}\n' * (i * 3 + 1), 'color': ['', 'gelb', 'rot', 'blau', 'gruen', 'lila', 'rosa'][i], 'bg': ['', 'linien', 'karo', 'berge', 'wiese', 'sterne', 'blumen'][i]})
      lang = '\n'.join(f'Zeile {i}: ' + 'langer Text zum Umbrechen ' * 5 for i in range(1, 90)); lid = pc.api('POST', '/api/v1/notes', {'title': 'Sehr lang', 'text': lang, 'color': 'tuerkis'})['id']; pc.api('POST', '/api/v1/notes', {'title': 'Ein Absatz', 'text': 'Wort ' * 3000})
      s.wait('S.list.length === 9'); s.click('#printbtn'); s.wait("document.querySelectorAll('.pre .sheet').length > 1 && !document.querySelector('.meas')", 30); s.shot(out + '/17_druck.png')
      for per in ['auto', '1', '2', '4', '6', '8', '3x3']:
          s.js(f"(() => {{ const x = document.querySelector('.opt select'); x.value = '{per}'; x.onchange ? 0 : 0; x.dispatchEvent(new Event('change')); }})()"); time.sleep(.2); s.wait("!document.querySelector('.meas')", 40)
          r = s.js("""(() => { const p = document.querySelector('.pre'); const tx = p.textContent; let over = 0; p.querySelectorAll('.pb').forEach(b => { if (b.scrollHeight > b.clientHeight + 2) over++; }); p.querySelectorAll('.cell').forEach(b => { if (b.scrollHeight > b.clientHeight + 3) over++; });
            let miss = 0; for (let i = 1; i < 90; i++) if (!tx.includes('Zeile ' + i + ': ')) miss++; return [p.children.length, over, miss, (tx.match(/Wort/g) || []).length]; })()""")
          t(f'Druck {per}: Seiten, abgeschnitten, fehlende Zeilen, Woerter {r}', r[1] == 0 and r[2] == 0 and r[3] == 3000)
          if per in '48': s.shot(out + f'/18_druck_{per}.png')
      s.key('Escape', 27); s.text('Sicherung'); s.wait("document.querySelector('.dlg h3')"); s.text('Jetzt sichern'); s.wait("document.querySelectorAll('.dlg .item').length >= 1"); s.shot(out + '/19_sicherung.png'); s.key('Escape', 27)
      s.text('Einstellungen'); time.sleep(.4); s.shot(out + '/20_einstellungen.png'); s.text('Dunkel'); time.sleep(.3); s.key('Escape', 27); time.sleep(.3); s.shot(out + '/21_dunkel.png')
      # Papierkorb, Auswahl, Suche
      s.click('#q'); s.type('mehl'); s.wait('S.list.length === 1'); t('Suche', s.js('S.list[0].title') == 'Rezept Pfannkuchen'); s.key('Escape', 27); s.wait('S.list.length === 9')
      s.js(f"toggleSel('{lid}')"); s.click('#selbar button[title="In den Papierkorb"]'); s.wait('S.list.length === 8'); s.text('Papierkorb'); s.wait("S.view === 'trash' && S.list.length === 1"); s.text('Leeren'); s.text('Endgültig'); s.wait('S.list.length === 0'); t('Papierkorb leer', True)
except Exception as e:
    bad += 1; print('ABBRUCH:', e)
    for x, nm in ((s, 'pc'), (h, 'handy')):
        if x: x.shot(f'{out}/fehler_{teil}_{nm}.png')
finally:
    for x in (s, h):
        if x: print('Konsole:', x.w.log[:8]); x.close()
    pc.stop(); hd.stop()
print('Teil', teil, n, 'Pruefungen,', bad, 'Fehler'); sys.exit(bool(bad))
