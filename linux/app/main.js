'use strict';
/*
 * EN: Window (Electron) for the shared Java core: tray icon, printing, PDF, notifications. The core ends with this program.
 * DE: Fenster (Electron) für den gemeinsamen Java-Kern: Leistensymbol, Drucken, PDF, Benachrichtigungen. Der Kern endet mit diesem
 *     Programm.
 * FR: Fenêtre (Electron) pour le noyau Java commun : icône de barre, impression, PDF, notifications. Le noyau s'arrête avec ce
 *     programme.
 */
const { app, BrowserWindow, Tray, Menu, dialog, ipcMain, shell, nativeImage, Notification, screen } = require('electron');
const { spawn } = require('child_process'), path = require('path'), fs = require('fs'), os = require('os'), readline = require('readline');

const ROOT = process.resourcesPath, HIDDEN = process.argv.includes('--versteckt');
const DATA = process.env.NOTIZEN_DATEN || path.join(process.env.XDG_DATA_HOME || path.join(os.homedir(), '.local/share'), 'notizen');
app.setPath('userData', path.join(DATA, 'fenster'));
/** EN: chosen language or that of the desktop. DE: gewählte Sprache oder die des Desktops. FR: langue choisie ou celle du bureau. */
function language() {
  let l = ''; try { l = JSON.parse(fs.readFileSync(path.join(DATA, 'state.json'), 'utf8')).settings.lang || ''; } catch (e) { /* first start | erster Start | premier démarrage */ }
  const have = x => x === 'de' || fs.existsSync(path.join(ROOT, 'web/lang', x + '.json'));
  const sys = (process.env.LC_ALL || process.env.LC_MESSAGES || process.env.LANG || 'de').slice(0, 2).toLowerCase();
  return /^[a-z]{2}$/.test(l) && have(l) ? l : /^[a-z]{2}$/.test(sys) && have(sys) ? sys : 'en';
}
let words = {};
function loadWords() { try { words = JSON.parse(fs.readFileSync(path.join(ROOT, 'web/lang', language() + '.json'), 'utf8')); } catch (e) { words = {}; } }
const tr = s => words[s] || s;
loadWords(); app.commandLine.appendSwitch('lang', language());
let win, tray, core, url, quitting = false, useTray = true, bar = true, told = false;
const icon = path.join(__dirname, 'icon.png');

if (!app.requestSingleInstanceLock()) app.quit();
else {
  app.on('second-instance', () => show());
  app.whenReady().then(start);
  app.on('window-all-closed', () => { if (!useTray) app.quit(); });
  app.on('before-quit', () => { quitting = true; });
  app.on('will-quit', () => { if (core) { core.stdin.end(); core = null; } });
}

/**
 * EN: Starts the core and waits for "BEREIT".
 * DE: Startet den Kern und wartet auf "BEREIT".
 * FR: Démarre le noyau et attend « BEREIT ».
 */
function start() {
  fs.mkdirSync(DATA, { recursive: true, mode: 0o700 });
  try { const s = JSON.parse(fs.readFileSync(path.join(DATA, 'state.json'), 'utf8')).settings; useTray = s.tray !== false; bar = s.taskbar !== false; } catch (e) { /* first start | erster Start | premier démarrage */ }
  core = spawn(path.join(ROOT, 'jre/bin/java'), ['-Xmx384m', '-XX:+UseSerialGC', '-cp', path.join(ROOT, 'core/notizen.jar') + ':' + path.join(ROOT, 'core/json.jar'), 'de.notizen.Main', DATA, path.join(ROOT, 'web')],
    { env: { ...process.env, NOTIZEN_KIND: '1', NOTIZEN_SPRACHE: language(), LD_LIBRARY_PATH: '' }, stdio: ['pipe', 'pipe', 'pipe'] });
  let err = '';
  core.stderr.on('data', d => { err = (err + d).slice(-3000); process.stderr.write(d); });
  core.on('error', e => fatal(String(e)));
  core.on('exit', c => { core = null; if (!quitting) fatal(c === 3 ? tr('Notizen läuft schon mit diesem Datenordner, vielleicht über ein anderes Fenster oder eine andere Anmeldung.') : tr('Der Notizen-Kern wurde beendet.') + '\n\n' + err.slice(-600)); });
  readline.createInterface({ input: core.stdout }).on('line', l => {
    if (l.startsWith('ERINNERUNG ')) return ring(JSON.parse(l.slice(11)));
    const m = /^BEREIT (\d+) (\S+)/.exec(l);
    if (!m) return;
    url = `http://127.0.0.1:${m[1]}/`; const key = m[2];
    window_(key); makeTray();
    if (!HIDDEN) show(); else if (bar) win.minimize();
  });
}
/** EN: shows a due reminder; a click opens the note. DE: zeigt eine fällige Erinnerung; ein Klick öffnet die Notiz. FR: affiche un rappel ; un clic ouvre la note. */
const rings = new Set();
function ring(n) {
  if (!Notification.isSupported()) { show(); return; }
  const x = new Notification({ title: n.title, body: n.body, icon, urgency: 'critical', timeoutType: 'never' });
  rings.add(x); x.on('click', () => { rings.delete(x); show(); win.webContents.send('open', n.id); }); x.on('close', () => rings.delete(x)); x.show();
}
/**
 * EN: Shows an error and quits.
 * DE: Zeigt einen Fehler und beendet.
 * FR: Affiche une erreur et quitte.
 */
function fatal(t) { quitting = true; dialog.showErrorBox('Notizen', t); app.quit(); }

/**
 * EN: Creates the window; it may only show the own address, no microphone, camera allowed.
 * DE: Erzeugt das Fenster; es darf nur die eigene Adresse zeigen, kein Mikrofon, Kamera erlaubt.
 * FR: Crée la fenêtre ; seule l'adresse propre est permise, pas de micro, caméra autorisée.
 */
function window_(key) {
  let b = {}; const bf = path.join(DATA, 'fenster', 'groesse.json');
  try { b = JSON.parse(fs.readFileSync(bf, 'utf8')); } catch (e) { /* default | Standard | par défaut */ }
  win = new BrowserWindow({ width: 1240, height: 800, minWidth: 420, minHeight: 480, ...b, show: false, icon, title: 'Notizen', autoHideMenuBar: true, backgroundColor: '#eef1f0',
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, nodeIntegration: false, sandbox: true, spellcheck: true } });
  win.removeMenu();
  try { win.webContents.session.setSpellCheckerEnabled(false); } catch (e) { /* would load dictionaries from the internet | lädt sonst Wörterbücher aus dem Internet | chargerait sinon des dictionnaires depuis Internet */ }
  const inside = u => u.startsWith(url);
  win.webContents.on('will-navigate', (e, u) => { if (!inside(u)) e.preventDefault(); });
  win.webContents.setWindowOpenHandler(({ url: u }) => { if (/^https?:/.test(u)) shell.openExternal(u); return { action: 'deny' }; });
  win.webContents.session.setPermissionRequestHandler((w, p, cb, d) => cb(p === 'clipboard-sanitized-write' || (p === 'media' && !(d.mediaTypes || []).includes('audio'))));   // EN: camera yes, microphone no | DE: Kamera ja, Mikrofon nein | FR: caméra oui, micro non
  win.webContents.on('before-input-event', (e, i) => { if (i.type === 'keyDown' && i.control && i.key.toLowerCase() === 'q') { e.preventDefault(); app.quit(); } });
  if (HIDDEN) { const once = () => { win.off('restore', once); win.off('show', once); setTimeout(fit, 300); }; setTimeout(() => { win.on('restore', once); win.on('show', once); }, 1500); }
  win.on('close', e => {
    try { if (!win.isMaximized()) fs.writeFileSync(bf, JSON.stringify(win.getBounds())); } catch (x) { /* unimportant | unwichtig | sans importance */ }
    if (quitting || !useTray) return;
    e.preventDefault(); away();
    if (!told && Notification.isSupported()) { told = true; new Notification({ title: tr('Notizen läuft weiter'), body: tr('Der Abgleich mit dem Handy bleibt an. Beenden: im Menü links unten oder über das Symbol in der Leiste.'), icon }).show(); }
  });
  win.loadURL(url + '?k=' + key);
}
/**
 * EN: To the background: minimised with an entry in the taskbar, or only the tray icon.
 * DE: In den Hintergrund: minimiert mit Eintrag in der Taskleiste oder nur mit dem Symbol neben der Uhr.
 * FR: En arrière-plan : réduite avec une entrée dans la barre des tâches, ou seulement l'icône près de l'horloge.
 */
function away() { if (bar) win.minimize(); else win.hide(); }
/**
 * EN: Keeps the title bar reachable if the window was created before the panel existed (start at login).
 * DE: Hält die Titelzeile erreichbar, wenn das Fenster vor der Leiste entstand (Start beim Anmelden).
 * FR: Garde la barre de titre accessible si la fenêtre a été créée avant le panneau (démarrage à la connexion).
 */
function fit() {
  if (win.isMaximized() || win.isFullScreen()) return;
  const b = win.getBounds(), a = screen.getDisplayMatching(b).workArea, w = Math.min(b.width, a.width), h = Math.min(b.height, a.height - 40);
  const x = Math.max(a.x, Math.min(b.x, a.x + a.width - w)), y = Math.max(a.y + 32, Math.min(b.y, a.y + a.height - h));
  if (b.y < a.y || w !== b.width || h !== b.height || x !== b.x) win.setBounds({ x, y, width: w, height: h });
}
function show() { if (!win) return; if (win.isMinimized()) win.restore(); win.show(); win.focus(); }
/**
 * EN: Icon in the panel.
 * DE: Symbol in der Leiste.
 * FR: Icône dans la barre.
 */
function makeTray() {
  try {
    tray = new Tray(nativeImage.createFromPath(icon).resize({ width: 22 })); trayMenu();
    tray.on('click', show);
  } catch (e) { console.error('Kein Symbol in der Leiste: ' + e); }
}

function trayMenu() {
  if (!tray) return; tray.setToolTip(tr('Notizen'));
  tray.setContextMenu(Menu.buildFromTemplate([{ label: tr('Notizen öffnen'), click: show }, { type: 'separator' }, { label: tr('Beenden'), click: () => app.quit() }]));
}

const auto = path.join(process.env.XDG_CONFIG_HOME || path.join(os.homedir(), '.config'), 'autostart', 'notizen.desktop');
/**
 * EN: Function for the page; other senders are refused.
 * DE: Funktion für die Seite; andere Absender werden abgewiesen.
 * FR: Fonction pour la page ; les autres expéditeurs sont refusés.
 */
const guard = (name, f) => ipcMain.handle(name, (e, ...a) => { if (!url || !e.senderFrame.url.startsWith(url)) throw new Error('nicht erlaubt'); return f(...a); });
guard('folder', async d => { const r = await dialog.showOpenDialog(win, { title: tr('Ordner für Sicherungen'), defaultPath: d, properties: ['openDirectory', 'createDirectory'] }); return r.canceled ? '' : r.filePaths[0]; });
guard('print', quer => new Promise(r => win.webContents.print({ silent: false, printBackground: true, landscape: !!quer, pageSize: 'A4', margins: { marginType: 'none' } }, (ok, why) => r(ok || /cancel/i.test(why) ? '' : 'Drucken nicht möglich: ' + (/no .*printer|invalid printer|printer settings/i.test(why) ? 'kein Drucker eingerichtet' : why)))));
guard('pdf', async (name, quer) => {
  const d = await win.webContents.printToPDF({ preferCSSPageSize: true, printBackground: true, landscape: !!quer, margins: { top: 0, bottom: 0, left: 0, right: 0 } });
  const r = await dialog.showSaveDialog(win, { defaultPath: path.join(app.getPath('documents'), String(name).replace(/[\/\\:*?"<>|]/g, '_').slice(0, 80) + '.pdf'), filters: [{ name: 'PDF', extensions: ['pdf'] }] });
  if (r.canceled) return '';
  fs.writeFileSync(r.filePath, d); return r.filePath;
});
guard('autostart', on => {
  if (on === true) { fs.mkdirSync(path.dirname(auto), { recursive: true }); fs.writeFileSync(auto, `[Desktop Entry]\nType=Application\nName=Notizen\nExec="${(process.env.APPIMAGE || process.execPath).replace(/(["\\`$])/g, '\\$1')}" --versteckt\nX-GNOME-Autostart-enabled=true\n`); }
  else if (on === false) fs.rmSync(auto, { force: true });
  return fs.existsSync(auto);
});
guard('tray', on => { useTray = !!on; });
guard('taskbar', on => { bar = !!on; });
guard('lang', () => { loadWords(); trayMenu(); });
guard('quit', () => app.quit());
