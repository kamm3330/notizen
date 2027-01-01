#!/usr/bin/env python3
"""EN: opens the main views in the given languages, looks for German leftovers and clipped texts.
DE: oeffnet die wichtigsten Ansichten in den genannten Sprachen, sucht deutsche Reste und abgeschnittene Knoepfe.
FR: ouvre les vues principales dans les langues donnees, cherche des restes allemands et des boutons coupes. Usage: ui_lang.py FOLDER PORT xx yy ..."""
import sys, os, json, time
out, port, langs = sys.argv[1], int(sys.argv[2]), sys.argv[3:]; os.makedirs(out, exist_ok=True); bad = 0
from ui import *
keys = open(ROOT + '/i18n/keys.txt', encoding='utf-8').read().split('\n')[:-1]; pc = Kern('PC', port, {'NOTIZEN_ALS_HANDY': ''}); s = None
try:
    s = Seite(pc, 1360, 860)
    pc.api('POST', '/ui/settings', {'uname': 'Kim', 'settings': {'lang': langs[0]}}); pc.api('POST', '/api/v1/notes', {'title': 'X1', 'text': 'Y', 'due': int(time.time() * 1000) + 864e5}); pc.api('POST', '/ui/user/add', {'name': 'Alex'})
    for l in langs:
        pc.api('POST', '/ui/settings', {'settings': {'lang': l}}); s.w.cmd('Page.navigate', url=f'http://127.0.0.1:{pc.port}/'); s.wait(f"typeof S !== 'undefined' && S.uname && LANG.code === '{l}' && S.list.length")
        words = json.load(open(f'{ROOT}/web/lang/{l}.json', encoding='utf-8')); same = {k for k in keys if words[k] == k}
        seen = []
        for name, js in [('liste', "openNote(S.list[0].id)"), ('aussehen', "togglePal('x', lookPal)"), ('termin', 'dueDialog()'), ('einst', 'settingsDialog()'), ('admin', 'adminDialog()'), ('sicherung', 'backupDialog()'), ('druck', 'printDialog([E.id])'), ('einladen', 'inviteDialog()'), ('ausgeben', 'exportDialog()'), ('verwalten', 'manageDialog()'), ('kalendermenue', 'calMenu()'), ('woche', "S.view = 'cal'; S.settings.calMode = 'week'; void refresh()"), ('monat', "S.settings.calMode = 'month'; drawCal()")]:
            s.js(js); time.sleep(.45)
            seen += s.js("[...document.querySelectorAll('button, label, h1, h2, h3, p, small, option, span')].filter(e => !e.children.length || e.matches('button')).flatMap(e => [e.textContent.trim(), e.title || '', e.getAttribute('aria-label') || '']).filter(Boolean)")
            cut = s.js("[...document.querySelectorAll('.btn, .tools button, #side button, .dlg h2')].filter(e => e.offsetParent && e.scrollWidth > e.clientWidth + 2).map(e => e.textContent)")
            if cut: bad += 1; print(l, name, 'abgeschnitten', cut[:4])
            if l in (langs[0],) or name in ('termin', 'admin'): s.shot(f'{out}/{l}_{name}.png')
            s.js("while (dialogs.length) dialogs[dialogs.length - 1].close()")
        left = {x for x in seen if x in keys and x not in same and x not in words.values()}
        if left: bad += 1; print(l, 'deutsch:', left)
        s.js("closeEditor(true)")
    if s.w.log: bad += 1; print(s.w.log[:3])
finally:
    if s: s.close()
    pc.stop()
print(' '.join(langs), 'Fehler:', bad); sys.exit(bool(bad))
