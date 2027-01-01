#!/usr/bin/env python3
"""
EN: Helpers for the interface tests: start the core (Kern) and drive Chromium (Seite) via the DevTools protocol. SPRACHE = language.
DE: Helfer für die Oberflächentests: starten den Kern (Kern) und bedienen Chromium (Seite) über das DevTools-Protokoll. SPRACHE = Sprache.
FR: Aides pour les tests d'interface : démarrent le noyau (Kern) et pilotent Chromium (Seite) via DevTools. SPRACHE = langue.
"""
import base64, json, os, shutil, socket, struct, subprocess, sys, tempfile, time, urllib.request
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

class WS:
    def __init__(s, url):
        h, p = url[5:].split('/', 1); a, b = h.split(':'); s.s = socket.create_connection((a, int(b)), 30); s.n = 0; s.log = []
        s.s.sendall(f'GET /{p} HTTP/1.1\r\nHost: {h}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: {base64.b64encode(os.urandom(16)).decode()}\r\nSec-WebSocket-Version: 13\r\n\r\n'.encode())
        b = b''
        while b'\r\n\r\n' not in b: b += s.s.recv(1)
    def rx(s, n):
        b = b''
        while len(b) < n:
            c = s.s.recv(n - len(b))
            if not c: raise EOFError
            b += c
        return b
    def recv(s):
        d = b''
        while True:
            a, b = s.rx(2); n = b & 127
            if n == 126: n = struct.unpack('>H', s.rx(2))[0]
            elif n == 127: n = struct.unpack('>Q', s.rx(8))[0]
            d += s.rx(n)
            if a & 128: return json.loads(d)
    def cmd(s, m, **p):
        s.n += 1; d = json.dumps({'id': s.n, 'method': m, 'params': p}).encode(); k = os.urandom(4)
        l = bytes([254]) + struct.pack('>H', len(d)) if 126 <= len(d) < 65536 else bytes([255]) + struct.pack('>Q', len(d)) if len(d) > 65535 else bytes([128 | len(d)])
        s.s.sendall(b'\x81' + l + k + bytes(c ^ k[i % 4] for i, c in enumerate(d)))
        while True:
            r = s.recv()
            if r.get('id') == s.n:
                if 'error' in r: raise RuntimeError(r['error'])
                return r['result']
            if r.get('method') == 'Runtime.exceptionThrown': s.log.append(r['params']['exceptionDetails'].get('exception', {}).get('description', str(r))[:400])
            if r.get('method') == 'Log.entryAdded' and r['params']['entry']['level'] == 'error': s.log.append(r['params']['entry']['text'] + ' ' + r['params']['entry'].get('url', ''))

class Kern:
    def __init__(s, name, port, env=None):
        s.dir = tempfile.mkdtemp(dir='/dev/shm'); s.port = port
        s.p = subprocess.Popen(['java', '-cp', f'{ROOT}/libs/android-json.jar:{ROOT}/build/core', 'de.notizen.Main', s.dir, f'{ROOT}/web', str(port)], stdout=subprocess.PIPE, text=True, env={**os.environ, 'NOTIZEN_NAME': name, **(env or {})})
        while True:
            l = s.p.stdout.readline().split()
            if l and l[0] == 'BEREIT': break
            if not l and s.p.poll() is not None: raise SystemExit('Kern startet nicht')
        s.port, s.key = int(l[1]), l[2] if len(l) > 2 else ''
    def api(s, m, path, body=None, raw=None):
        r = urllib.request.Request(f'http://127.0.0.1:{s.port}{path}', raw if raw is not None else json.dumps(body).encode() if body is not None else None, {'Cookie': 'notizen=' + s.key, 'X-Notizen': '1'}, method=m)
        return json.load(urllib.request.urlopen(r, timeout=40))
    def stop(s): s.p.kill(); s.p.wait(); shutil.rmtree(s.dir)

class Seite:
    def __init__(s, kern, w, h, touch=False, dark=False):
        s.d = tempfile.mkdtemp(dir='/dev/shm')
        s.p = subprocess.Popen([os.environ.get('CHROME', 'chromium'), '--headless' if 'CHROME' in os.environ else '--headless=new', '--no-sandbox', '--disable-gpu', '--lang=' + os.environ.get('SPRACHE', 'de'), '--accept-lang=' + os.environ.get('SPRACHE', 'de'), '--use-fake-device-for-media-stream', '--use-fake-ui-for-media-stream', '--remote-debugging-port=0', '--user-data-dir=' + s.d, 'about:blank'], stderr=subprocess.DEVNULL, stdout=subprocess.DEVNULL)
        f = s.d + '/DevToolsActivePort'
        while not os.path.exists(f) or not open(f).read().strip(): time.sleep(.1)
        port = open(f).readline().strip(); t = json.load(urllib.request.urlopen(f'http://127.0.0.1:{port}/json'))
        s.w = WS([x for x in t if x['type'] == 'page'][0]['webSocketDebuggerUrl'])
        for d in ('Page', 'Runtime', 'Log'): s.w.cmd(d + '.enable')
        s.w.cmd('Emulation.setDeviceMetricsOverride', width=w, height=h, deviceScaleFactor=1, mobile=touch)
        if dark and 'CHROME' not in os.environ: s.w.cmd('Emulation.setEmulatedMedia', features=[{'name': 'prefers-color-scheme', 'value': 'dark'}])
        s.w.cmd('Page.navigate', url=f'http://127.0.0.1:{kern.port}/?k={kern.key}'); s.wait("typeof S !== 'undefined' && S.uid && document.querySelector('#side h1')")
    def js(s, e):
        r = s.w.cmd('Runtime.evaluate', expression=e, awaitPromise=True, returnByValue=True)
        if 'exceptionDetails' in r: raise RuntimeError(e + ' -> ' + str(r['exceptionDetails'].get('exception', {}).get('description')))
        return r['result'].get('value')
    def wait(s, e, t=10):
        end = time.time() + t
        while time.time() < end:
            try:
                if s.js('!!(' + e + ')'): return True
            except RuntimeError: pass
            time.sleep(.08)
        raise RuntimeError('Zeit abgelaufen: ' + e)
    def click(s, sel, n=0):
        r = s.js(f"(() => {{ const e = [...document.querySelectorAll({json.dumps(sel)})].filter(x => x.offsetParent)[{n}]; if (!e) return null; e.scrollIntoView({{block:'nearest', inline:'nearest'}}); const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2]; }})()")
        if not r: raise RuntimeError('nicht sichtbar: ' + sel)
        s.at(*r)
    def text(s, t):
        r = s.js(f"(() => {{ const e = [...document.querySelectorAll('button, a.btn, label.chk')].filter(x => x.offsetParent && x.textContent.trim().startsWith({json.dumps(t)})).pop(); if (!e) return null; e.scrollIntoView({{block:'nearest'}}); const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2]; }})()")
        if not r: raise RuntimeError('kein Knopf: ' + t)
        s.at(*r)
    def at(s, x, y):
        for t in ('mousePressed', 'mouseReleased'): s.w.cmd('Input.dispatchMouseEvent', type=t, x=x, y=y, button='left', clickCount=1)
        time.sleep(.12)
    def type(s, t):
        if 'CHROME' in os.environ: s.js(f"document.execCommand('insertText', false, {json.dumps(t)})")   # EN: old protocol. DE: altes Protokoll. FR: ancien protocole.
        else: s.w.cmd('Input.insertText', text=t)
    def key(s, k, code=0, mod=0, txt=None):
        p = dict(key=k, code=k if len(k) > 1 else 'Key' + k.upper(), windowsVirtualKeyCode=code, modifiers=mod)
        s.w.cmd('Input.dispatchKeyEvent', type='keyDown', **p, **({'text': txt} if txt else {})); s.w.cmd('Input.dispatchKeyEvent', type='keyUp', **p)
    def enter(s): s.key('Enter', 13, txt='\r')
    def shot(s, f): open(f, 'wb').write(base64.b64decode(s.w.cmd('Page.captureScreenshot', format='png')['data']))
    def close(s): s.p.terminate(); s.p.wait(); shutil.rmtree(s.d, ignore_errors=True)


def allein(x):
    """EN: phone: first start, use only on this device. DE: Handy: erster Start, nur auf diesem Gerät. FR: téléphone : premier démarrage, seulement sur cet appareil."""
    x.wait("dialogs.length === 1 && document.querySelector('.dlg h2').textContent.startsWith('Wie möchtest')"); x.text('Nur auf diesem Gerät'); x.wait('!dialogs.length && S.settings.solo === true')
