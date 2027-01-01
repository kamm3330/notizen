#!/usr/bin/env python3
"""EN: Short test in Firefox (WebDriver BiDi). DE: Kurzer Test in Firefox. FR: Test rapide dans Firefox. Usage: firefox.py FIREFOX ADDRESS PASSWORD PICTURE (empty test server only)"""
import base64, json, os, subprocess, sys, tempfile, time
from ui import WS
ff, url, pw, pic = sys.argv[1:]; bad = n = 0
p = subprocess.Popen([ff, '--headless', '--no-remote', '--profile', tempfile.mkdtemp(), '--remote-debugging-port', '9333', '--width', '1360', '--height', '860'], stderr=subprocess.PIPE, stdout=subprocess.DEVNULL, text=True)
def t(name, c):
    global bad, n; n += 1
    if not c: bad += 1; print('FEHLER:', name)
try:
    for l in p.stderr:
        if 'BiDi listening' in l: break
    w = WS('ws://127.0.0.1:9333/session')
    def cmd(m, **a):
        w.n += 1; d = json.dumps({'id': w.n, 'method': m, 'params': a}).encode(); k = os.urandom(4); h = bytes([128 | len(d)]) if len(d) < 126 else bytes([254]) + len(d).to_bytes(2, 'big'); w.s.sendall(b'\x81' + h + k + bytes(y ^ k[i % 4] for i, y in enumerate(d)))
        while True:
            r = w.recv()
            if r.get('id') == w.n:
                if r.get('type') == 'error': raise RuntimeError(r)
                return r['result']
    cmd('session.new', capabilities={}); c = cmd('browsingContext.getTree')['contexts'][0]['context']
    def js(e):
        r = cmd('script.evaluate', expression=f'(async () => JSON.stringify(await ({e})))()', awaitPromise=True, target={'context': c})
        if r['type'] == 'exception': raise RuntimeError(r['exceptionDetails']['text'])
        return json.loads(r['result'].get('value') or 'null')
    def wait(e, s=12):
        a = time.time()
        while time.time() - a < s:
            try:
                if js('!!(' + e + ')'): return
            except RuntimeError: pass
            time.sleep(.1)
        raise RuntimeError('Zeit: ' + e)
    def tippe(x): cmd('input.performActions', context=c, actions=[{'type': 'key', 'id': 'k', 'actions': [{'type': y, 'value': z} for z in x for y in ('keyDown', 'keyUp')]}])
    cmd('browsingContext.navigate', context=c, url=url, wait='complete'); js(f"void (document.querySelector('input[name=pw]').value = {json.dumps(pw)}, document.querySelector('form').submit())")
    wait("typeof S !== 'undefined' && S.uid && document.querySelector('#side .ver')"); js("ui('settings', { uname: 'Test', settings: { lang: 'de' } })"); cmd('browsingContext.reload', context=c, wait='complete'); wait("typeof S !== 'undefined' && S.uname && LANG.code === 'de' && document.querySelector('#side .ver')"); wait('!dialogs.length')
    js("void document.getElementById('fab').click()"); wait('E.open'); js("void document.getElementById('title').focus()"); tippe('Firefox'); tippe('\ue007'); tippe('Ein Hauss und Milch'); tippe('\ue007'); tippe('zweite Zeile'); wait('E.id && !E.dirty')
    x = js("api('GET', 'notes/' + E.id)"); t('Text ' + repr(x['text']), x['title'] == 'Firefox' and x['text'] == 'Ein Hauss und Milch\nzweite Zeile')
    wait('Spell.errors.length === 1', 20); t('Rechtschreibung', js('Spell.errors[0].word') == 'Hauss'); t('markiert', js("CSS.highlights.get('fehler').size") == 1)
    js("void (window.kop = '', document.addEventListener('copy', () => { window.kop = document.activeElement.value; }), copyText('abc'))"); t('Kopieren', js('window.kop') == 'abc')
    js('void (window.druck = 0, window.print = () => { window.druck = document.querySelectorAll("#print .sheet").length || 1; }, printDialog([E.id]))'); wait("document.querySelector('.pre .sheet')"); js("void [...document.querySelectorAll('.dlg .btn.main')].pop().click()"); wait('window.druck'); t('Drucken', True)
    # EN: password | DE: Passwort | FR: mot de passe
    js('void dialogs[0].close()'); js('void lockDialog()'); wait("document.querySelectorAll('.dlg input[type=password]').length === 2"); tippe('Schlüssel'); tippe('\ue004'); tippe('Schlüssel'); tippe('\ue007'); wait('E.lock && !dialogs.length && S.list[0].locked'); t('geschuetzt', js("E.ed.get()[1].h") == 'zweite Zeile' and js("document.querySelector('.note.row').textContent.includes('Hauss')") is False)
    i = js('E.id'); js('void finish()'); wait('!E.open'); js("void openNote(%s)" % json.dumps(i)); wait("document.querySelector('.dlg input[type=password]')"); tippe('falsch'); tippe('\ue007'); wait("document.querySelector('.dlg .err').textContent.includes('stimmt nicht')"); tippe('Schlüssel'); tippe('\ue007'); wait("E.open && E.ed.get().length === 2"); t('wieder offen', True); js('void printDialog([E.id])'); wait("document.querySelector('.pre .sheet')")
    probe = 'BEGIN:VCALENDAR\r\nX-WR-CALNAME:Probe\r\n' + ''.join(f'BEGIN:VEVENT\r\nUID:f{i}\r\nDTSTART;VALUE=DATE:{time.localtime().tm_year + 1}01{i + 1:02d}\r\nSUMMARY:Tag {i}\r\nCOLOR:green\r\nEND:VEVENT\r\n' for i in range(20)) + 'END:VCALENDAR\r\n'
    js('void dialogs[0].close()'); js(f'void icsTake({json.dumps(probe)}, "probe.ics")'); wait("document.querySelector('.dlg datalist')"); js("void document.querySelector('.dlg form .main').click()"); wait("S.view === 'cal' && S.list.length === 20 && !dialogs.length"); js(f'void (Cal.at = new Date({time.localtime().tm_year + 1}, 0, 5), drawCal())'); t('Kalender', js("document.querySelectorAll('.chip.c-gruen').length") == 20)
    js("void (window.dl = 0, HTMLAnchorElement.prototype.click = function () { window.dl = this.download; }, saveFile('x', 'a.ics'))"); t('Herunterladen', js('window.dl') == 'a.ics')
    open(pic, 'wb').write(base64.b64decode(cmd('browsingContext.captureScreenshot', context=c)['data'])); js("ui('cal/remove', { cal: 'Probe' })"); js("api('DELETE', 'notes/' + E.id + '?forever=1')")
finally: p.kill()
print('Firefox:', n, 'Pruefungen,', bad, 'Fehler'); sys.exit(bool(bad))
