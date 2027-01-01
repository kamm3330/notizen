'use strict';
/**
 * EN: First start: ask for the name.
 * DE: Erster Start: nach dem Namen fragen.
 * FR: Premier démarrage : demander le nom.
 */
function welcome() {
  const i = el('input', { maxLength: 40, placeholder: tr('z. B. Peter'), autocomplete: 'name' }), d = el('input', { maxLength: 40, value: S.name });
  const c = dialog(tr('Willkommen'), el('form', { onsubmit: async e => { e.preventDefault(); if (!i.value.trim()) return i.focus(); try { await ui('settings', { uname: i.value, name: d.value }); c(); } catch (x) { fail(x); } } },
    el('p', {}, S.env.linux ? tr('Dein Name steht später bei geteilten Notizen dabei. Hier am PC verwaltest du auch alle Handys und Benutzer.') : tr('Dein Name steht später bei geteilten Notizen dabei. Beim Koppeln mit dem Server kommt der Name von dort.')), el('label.f', {}, tr('Dein Name'), i), el('label.f', {}, tr('Name dieses Geräts'), d), el('div.act', {}, el('button.btn.main', {}, tr('Los geht’s')))),
  { onclose: async () => { await loadState(); await window.androidShared(); if (S.uname && !E.open && !dialogs.length && modeOpen()) modeDialog(); } });
}

/**
 * EN: Dialog that redraws itself on changes while it is open.
 * DE: Dialog, der sich bei Änderungen neu zeichnet, solange er offen ist.
 * FR: Dialogue qui se redessine tant qu'il est ouvert.
 */
function live(title, draw) {
  const box = el('div'), f = () => { if (!box.contains(document.activeElement) || !/INPUT|SELECT/.test(document.activeElement.nodeName)) box.replaceChildren(...draw().flat().filter(Boolean)); };
  f(); document.addEventListener('state', f);
  return dialog(title, box, { onclose: () => document.removeEventListener('state', f) });
}
const since = p => p.error ? el('small.err', {}, trError(p.error)) : p.online ? el('small.good', {}, tr('Verbunden') + ' · ' + p.host) : el('small', {}, p.last ? tr('Zuletzt abgeglichen {0}', fmtShort(p.last)) : tr('Noch nicht abgeglichen'));
const peerItem = p => el('div.item', {}, icon(/phone|handy|blade|pixel|galaxy|sm-|redmi|tab/i.test(p.name) ? 'phone' : 'pc'), el('div', {}, p.name, since(p)), ib('trash', tr('{0} entfernen', p.name), async () => {
  if (await ask(tr('Kopplung entfernen?'), tr('„{0}“ wird nicht mehr abgeglichen. Die Notizen bleiben auf beiden Geräten erhalten.', p.name), tr('Entfernen'), tr('Abbrechen'), true)) ui('peer/remove', { dev: p.dev }).then(loadState).catch(fail); }));

/**
 * EN: Linux: administration of all users and devices. Phone: pairing.
 * DE: Linux: Verwaltung aller Benutzer und Geräte. Handy: koppeln.
 * FR: Linux : administration de tous les utilisateurs et appareils. Téléphone : association.
 */
function adminDialog() {
  live(S.env.linux ? tr('Benutzer & Geräte') : tr('Geräte koppeln'), () => {
    const add = (t, f) => el('button.btn', { onclick: () => pairShow(f, t) }, icon('plus'), tr('Gerät koppeln'));
    if (!S.env.linux) return [S.wlan ? null : el('p.err', {}, tr('Du bist gerade nicht im WLAN. Koppeln und Abgleichen geht nur im WLAN.')), S.peers.map(p => { const i = peerItem(p); i.children[1].append(el('small', {}, p.own ? tr('Dein Gerät: alle Notizen') : p.hub ? tr('Verwaltet deine Notizen') : tr('Gehört {0}: nur geteilte Notizen', p.user))); return i; }),
      el('h3', {}, tr('Neues Gerät')), el('p.dim', {}, tr('Mit dem Notizen-Server oder PC: Dort unter „Benutzer & Geräte“ auf „Gerät koppeln“ gehen, dann hier den Code eingeben. Zwei Handys gehen auch direkt.')),
      el('div.act', {}, el('button.btn', { onclick: () => pairKind() }, tr('Code anzeigen')), el('button.btn.main', { onclick: pairJoin }, tr('Code eingeben')))];
    const users = [{ uid: S.uid, name: S.uname || tr('Ich'), me: true }, ...S.contacts];
    return [users.map(u => { const ps = S.peers.filter(p => p.uid === u.uid), mg = !!S.managed[u.uid];
      return el('div.ublock', {}, el('div.item', {}, icon('user'), el('div', {}, u.name, el('small', {}, u.me ? tr('Das bist du. Deine Geräte haben alle Notizen.') : mg ? tr('Alle Geräte werden über diesen PC abgeglichen und hier mitgesichert') : tr('Bekommt nur geteilte Notizen'))),
        ib('pen', tr('{0} umbenennen', u.name), async () => { const n = await prompt2(tr('Benutzer umbenennen'), tr('Name'), u.me ? S.uname : u.name); if (n) ui('user/rename', { uid: u.uid, name: n }).then(loadState).catch(fail); }),
        !u.me && ib('trash', tr('{0} entfernen', u.name), async () => { if (await ask(tr('{0} entfernen?', u.name), tr('Alle Geräte von {0} werden getrennt. Private Notizen von {0} verschwinden von diesem PC, auf den eigenen Geräten bleiben sie.', u.name), tr('Entfernen'), tr('Abbrechen'), true)) ui('user/remove', { uid: u.uid }).then(loadState).catch(fail); })),
      ps.map(peerItem), el('div.act', {}, add(u.me ? tr('Eigenes Gerät koppeln') : tr('Gerät für {0}', u.name), u.me ? 'own' : mg ? u.uid : 'other'))); }),
    el('div.act', {}, el('button.btn', { onclick: pairJoin }, tr('Code von anderem Gerät eingeben')), el('button.btn.main', { onclick: async () => { const n = await prompt2(tr('Neuer Benutzer'), tr('Name der Person'), '', tr('Anlegen')); if (n) ui('user/add', { name: n }).then(loadState).catch(fail); } }, icon('plus'), tr('Benutzer anlegen')))];
  });
  ui('sync').then(loadState).catch(() => 0);
}
const pairKind = () => { const c = dialog(tr('Wem gehört das andere Gerät?'), el('div.menu', {}, el('button', { onclick: () => { c(); pairShow('own'); } }, icon('phone'), el('span', {}, tr('Mir'), el('br'), el('small.dim', {}, tr('Alle Notizen sind auf beiden Geräten')))), el('button', { onclick: () => { c(); pairShow('other'); } }, icon('people'), el('span', {}, tr('Einer anderen Person'), el('br'), el('small.dim', {}, tr('Nur Notizen, die ich teile')))))); };
/**
 * EN: Shows a pairing code; target: own, other or a user id.
 * DE: Zeigt einen Kopplungscode; target: own, other oder eine Benutzerkennung.
 * FR: Affiche un code d'association ; target : own, other ou un identifiant d'utilisateur.
 */
async function pairShow(target, title) {
  let r; try { r = await ui('pair/open', { for: target }); } catch (e) { return fail(e); }
  const left = el('span'), t = setInterval(() => { const s = Math.max(0, Math.round((r.until - Date.now()) / 1000)); left.textContent = s ? tr('Der Code gilt noch {0} Minuten.', Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0')) : tr('Der Code ist abgelaufen. Bitte noch einmal öffnen.'); }, 500);
  const done = () => { if (S.lastPaired) { toast(tr('Gekoppelt mit {0}', S.lastPaired)); c(); } else if (!S.pairOpen && Date.now() < r.until) left.textContent = tr('Der Code wurde nach zu vielen Fehlversuchen gesperrt. Bitte noch einmal öffnen.'); };
  document.addEventListener('state', done);
  const c = dialog(title || tr('Code zum Koppeln'), el('div', {}, el('p', {}, tr('Auf dem anderen Gerät die App Notizen öffnen, im Menü „Geräte koppeln“ und dann „Code eingeben“ wählen. Beide müssen im gleichen WLAN sein.')), el('div.code', {}, r.code.slice(0, 4) + ' ' + r.code.slice(4)), el('p.dim', {}, left), el('p.dim', {}, tr('Wird dieses Gerät dort nicht gefunden, die Adresse eintippen:') + ' ' + (r.addr.map(a => a + ':' + r.port).join(' / ') || tr('kein Netz')))),
    { onclose: () => { clearInterval(t); document.removeEventListener('state', done); ui('pair/close').catch(() => 0); } });
}
/**
 * EN: Searches for devices and asks for their code.
 * DE: Sucht Geräte und fragt nach deren Code.
 * FR: Recherche des appareils et demande leur code.
 */
function pairJoin(also) {
  const list = el('div.menu', {}, el('p.dim', {}, tr('Suche im WLAN …'))), box = el('div', {}, el('p', {}, tr('Wähle das Gerät, das gerade den Code anzeigt.')), list, el('div.act', {}, el('button.btn', { onclick: async () => { const a = await prompt2(tr('Adresse eingeben'), tr('Adresse des anderen Geräts, z. B. 192.168.0.20:47800'), '', tr('Weiter')); if (a) { const [h, p] = a.replace(/^https?:\/\//, '').replace(/\/.*$/, '').split(':'); code({ host: h, port: +p || 47800, name: h, typed: true }); } } }, 'Adresse eintippen')));
  const code = d => pairCode(d, () => { c(); if (typeof also === 'function') also(); });
  let open = true; const c = dialog(tr('Code eingeben'), box, { onclose: () => { open = false; } });
  (async () => { while (open) { let r; try { r = await ui('scan'); } catch (e) { r = { devices: [] }; } if (!open) return; const l = r.devices.sort((a, b) => !!b.pair - !!a.pair);
    list.replaceChildren(...(l.length ? l.map(d => el('button', { onclick: () => d.pair ? code(d) : toast(tr('Dort zuerst den Code anzeigen lassen')) }, icon('phone'), el('span', {}, d.name, el('br'), el('small.dim', {}, d.pair ? tr('Zeigt gerade einen Code') : tr('Zeigt noch keinen Code'))))) : [el('p.dim', {}, tr('Noch kein Gerät gefunden. Ist die App dort offen und im gleichen WLAN?'))])); await new Promise(x => setTimeout(x, 800)); } })();
}

/**
 * EN: Asks for the code of a device; for a server that shows none yet, with the steps to get it.
 * DE: Fragt nach dem Code eines Geräts; bei einem Server, der noch keinen zeigt, mit den Schritten dorthin.
 * FR: Demande le code d'un appareil ; pour un serveur qui n'en affiche pas encore, avec les étapes pour l'obtenir.
 */
function pairCode(d, done) {
  const i = el('input', { inputMode: 'numeric', maxLength: 11, placeholder: '1234 5678', autocomplete: 'off' }), err = el('p.err', { role: 'alert' }), b = el('button.btn.main', {}, tr('Koppeln'));
  const k = dialog(d.name, el('form', { onsubmit: async e => { e.preventDefault(); b.disabled = true; err.textContent = ''; b.textContent = tr('Verbinde …'); try { const r = await ui('pair/join', { host: d.host, port: d.port, code: i.value }); k(); done(); await loadState(); refresh(); toast(tr('Gekoppelt mit {0}', r.name)); } catch (x) { err.textContent = x.message; b.disabled = false; b.textContent = tr('Koppeln'); } } },
    d.pair ? el('p', {}, d.pair === 'own' ? tr('Dieses Gerät wird als eigenes Gerät von {0} eingerichtet. Alle Notizen beider Geräte werden zusammengelegt.', d.uname || '–') : d.pair === 'managed' ? tr('Dieses Gerät wird für {0} eingerichtet. Alle Notizen, auch private, werden auf „{1}“ mitgesichert und zwischen den Geräten von {0} abgeglichen.', d.forName, d.name) : tr('Das Gerät gehört {0}. Nur geteilte Notizen werden abgeglichen.', d.uname || '–'))
      : d.server && el('div', {}, el('ol', {}, el('li', {}, tr('Am PC im Browser öffnen und anmelden:') + ' ', el('b', {}, 'http://' + d.host + ':' + d.port)), el('li', {}, tr('Dort „Benutzer & Geräte“ wählen, dann „Gerät koppeln“.')), el('li', {}, tr('Den angezeigten Code hier eingeben.'))), el('p.dim', {}, tr('Notizen, die schon auf diesem Gerät sind, kommen dabei auf den Server.'))),
    el('label.f', {}, tr('Code vom anderen Gerät'), i), err, el('div.act', {}, b)));
}

/**
 * EN: Settings.
 * DE: Einstellungen.
 * FR: Réglages.
 */
function settingsDialog() {
  live(tr('Einstellungen'), () => {
    const seg = (key, opts, def) => el('div.seg', {}, opts.map(([v, t]) => el('button.btn' + ((S.settings[key] == null ? def : S.settings[key]) === v ? '.on' : ''), { onclick: async () => { await saveSettings({ [key]: v }); document.dispatchEvent(new Event('state')); drawList(); } }, t)));
    const field = (label, val, fn) => el('label.f', {}, label, el('input', { value: val, maxLength: 200, onchange: e => fn(e.target.value).then(loadState).catch(fail) }));
    return [el('h3', {}, tr('Sprache')), el('select', { onchange: async e => { await saveSettings({ lang: e.target.value }); await save(); if (window.Desktop) Desktop.lang(); location.reload(); } }, [['', tr('Wie das System')], ...Object.entries(LANGS)].map(([v, t]) => el('option', { value: v, selected: (S.settings.lang || '') === v }, t))),
      el('div.act', {}, el('button.btn', { onclick: spellDialog }, icon('spell'), tr('Rechtschreibung'))), el('h3', {}, tr('Aussehen')), seg('theme', [['auto', tr('Wie das System')], ['light', tr('Hell')], ['dark', tr('Dunkel')]], 'auto'), el('h3', {}, tr('Schriftgröße der App')), seg('fs', [[0.9, tr('Klein')], [1, tr('Normal')], [1.15, tr('Groß')], [1.35, tr('Sehr groß')]], 1), fontSteps(), el('h3', {}, tr('Liste')), seg('view', [[1, tr('Einzeilig')], [2, tr('Zweizeilig')], [3, tr('Karten')]], 2),
      el('h3', {}, tr('Neue Notizen beginnen mit')), swatches(S.settings.defColor || '', v => saveSettings({ defColor: v }).then(() => document.dispatchEvent(new Event('state')))),
      el('h3', {}, tr('Kalender')), el('div.act.left', {}, el('button.btn', { onclick: pickIcs }, icon('save'), tr('Kalenderdatei einlesen')), el('button.btn', { onclick: exportDialog }, icon('send'), tr('Kalender ausgeben')), el('button.btn', { onclick: manageDialog }, icon('cal'), tr('Kalender verwalten'))),
      el('h3', {}, tr('Name')), field(tr('Dein Name'), S.uname, v => ui('settings', { uname: v })), field(tr('Name dieses Geräts'), S.name, v => ui('settings', { name: v })), field(tr('Deine E-Mail-Adresse (für Einladungen)'), S.settings.mail || '', v => ui('settings', { settings: { mail: v.trim() } })),
      !S.env.linux && el('h3', {}, tr('Abgleich')), !S.env.linux && el('div.seg', {}, [[false, tr('Mit Server oder anderen Geräten')], [true, tr('Nur auf diesem Gerät')]].map(([v, t]) => el('button.btn' + (solo() === v && !modeOpen() ? '.on' : ''), { type: 'button', onclick: () => { if (!v && !S.peers.length) modeDialog(); else setSolo(v).catch(fail); } }, t))), solo() && el('p.dim', {}, S.peers.length ? tr('Der Abgleich ruht. Die Kopplung bleibt erhalten und geht weiter, sobald du ihn wieder einschaltest.') : tr('Alle Notizen bleiben hier. Denk ab und zu an eine Sicherung (im Menü links).')),
      window.Android && !solo() && el('label.chk', {}, el('input', { type: 'checkbox', checked: !!S.settings.live, onchange: async e => { const on = e.target.checked; await saveSettings({ live: on }); Android.live(on); } }), el('span', {}, tr('Immer sofort abgleichen'), el('small', {}, tr('Auch bei geschlossener App. Zeigt eine dauerhafte Benachrichtigung und braucht etwas mehr Akku. Ohne diese Einstellung gleicht das Handy beim Öffnen, beim Verbinden mit dem WLAN und etwa alle 15 Minuten ab.')))),
      window.Desktop && el('label.chk', {}, el('input', { type: 'checkbox', checked: !!S.autostart, onchange: e => Desktop.autostart(e.target.checked).then(v => { S.autostart = v; }) }), el('span', {}, tr('Beim Anmelden im Hintergrund starten'), el('small', {}, tr('Dann ist der PC immer bereit, wenn das Handy ins WLAN kommt.')))),
      window.Desktop && el('label.chk', {}, el('input', { type: 'checkbox', checked: S.settings.tray !== false, onchange: e => { saveSettings({ tray: e.target.checked }); Desktop.tray(e.target.checked); } }), el('span', {}, tr('Beim Schließen im Hintergrund weiterlaufen'), el('small', {}, tr('Beenden geht über das Symbol in der Leiste.')))),
      window.Desktop && S.settings.tray !== false && el('label.chk', {}, el('input', { type: 'checkbox', checked: S.settings.taskbar !== false, onchange: e => { saveSettings({ taskbar: e.target.checked }); Desktop.taskbar(e.target.checked); } }), el('span', {}, tr('Im Hintergrund in der Taskleiste zeigen'), el('small', {}, tr('Sonst bleibt nur das kleine Symbol neben der Uhr, falls der Desktop eines anzeigt.')))),
      S.env.docker && !S.env.pwfix && el('div.act', {}, el('button.btn', { onclick: passwordDialog }, icon('key'), tr('Passwort ändern'))),
      el('h3', {}, tr('Zugang für andere Programme (API)')), el('p.dim', {}, tr('Andere Programme im Heimnetz können mit einem Schlüssel Notizen lesen und schreiben. Adresse:') + ' ' + (S.addr[0] ? `http://${S.addr[0]}:${S.port}/api/v1` : tr('kein Netz'))),
      S.tokens.map(t => el('div.item', {}, icon('key'), el('div', {}, t.name, el('small', {}, t.readonly ? tr('Nur lesen') : tr('Lesen und schreiben'))), ib('trash', tr('Zugang löschen'), () => ui('token/remove', { id: t.id }).then(loadState).catch(fail)))),
      el('div.act', {}, el('button.btn', { onclick: tokenNew }, icon('plus'), tr('Zugang anlegen'))), el('p.dim', {}, tr('Notizen') + ' · ' + versionText() + ' · MIT')];
  });
  if (window.Desktop) Desktop.autostart().then(v => { if (S.autostart !== v) { S.autostart = v; document.dispatchEvent(new Event('state')); } });
}
/**
 * EN: Changes the password for the browser (Docker).
 * DE: Ändert das Passwort für den Browser (Docker).
 * FR: Change le mot de passe du navigateur (Docker).
 */
function passwordDialog() {
  const f = a => el('input', { type: 'password', autocomplete: a, required: true }), alt = f('current-password'), neu = f('new-password'), noch = f('new-password'), err = el('p.err');
  const c = dialog(tr('Passwort ändern'), el('form', { onsubmit: async e => { e.preventDefault(); if (neu.value !== noch.value) { err.textContent = tr('Die beiden neuen Passwörter sind verschieden.'); return; } try { await ui('password', { alt: alt.value, neu: neu.value }); c(); toast(tr('Passwort geändert')); } catch (x) { err.textContent = trError(x.message); } } },
    el('label.f', {}, tr('Bisheriges Passwort'), alt), el('label.f', {}, tr('Neues Passwort'), neu), el('label.f', {}, tr('Neues Passwort wiederholen'), noch), err, el('p.dim', {}, tr('Andere Browser müssen sich danach neu anmelden.')), el('div.act', {}, el('button.btn.main', {}, tr('Speichern')))));
}
/**
 * EN: Creates an API key.
 * DE: Legt einen API-Schlüssel an.
 * FR: Crée une clé d'API.
 */
function tokenNew() {
  const n = el('input', { placeholder: tr('z. B. Mediathek'), maxLength: 40 }), ro = el('input', { type: 'checkbox' });
  const c = dialog(tr('Zugang anlegen'), el('form', { onsubmit: async e => { e.preventDefault(); try { const r = await ui('token/new', { name: n.value || 'API', readonly: ro.checked }); c(); loadState(); dialog(tr('Schlüssel'), el('div', {}, el('p', {}, tr('Bitte jetzt kopieren, er wird nur einmal angezeigt.')), el('div.code.klein', {}, r.token))); } catch (x) { fail(x); } } }, el('label.f', {}, tr('Name des Programms'), n), el('label.chk', {}, ro, tr('Darf nur lesen')), el('div.act', {}, el('button.btn.main', {}, tr('Anlegen')))));
}

/**
 * EN: Backup and restore.
 * DE: Sichern und Wiederherstellen.
 * FR: Sauvegarde et restauration.
 */
async function backupDialog() {
  const box = el('div'); let r;
  const size = b => b > 1e6 ? new Intl.NumberFormat(LANG.code, { maximumFractionDigits: 1 }).format(b / 1e6) + ' MB' : Math.max(1, Math.round(b / 1e3)) + ' KB';
  const rest = async (name, run) => { const all = el('input', { type: 'checkbox' });
    const c = dialog(tr('Wiederherstellen'), el('div', {}, el('p', {}, tr('Aus „{0}“ werden gelöschte und fehlende Notizen zurückgeholt. Neuere Notizen bleiben immer erhalten.', name)), el('label.chk', {}, all, el('span', {}, tr('Auch geänderte Notizen zurücksetzen'), el('small', {}, tr('Ihr Text wird auf den Stand der Sicherung gesetzt, auch auf den Handys.')))), el('div.act', {}, el('button.btn.main', { onclick: async () => { c(); try { const x = await run(all.checked ? 1 : 0); toast(tr('Zurückgeholt: {0}, zurückgesetzt: {1}, unverändert: {2}', x.restored, x.replaced, x.unchanged)); refresh(); } catch (e) { fail(e); } } }, tr('Wiederherstellen'))))); };
  const file = el('input', { type: 'file', accept: '.zip', hidden: true, onchange: () => { const f = file.files[0]; if (f) rest(f.name, all => api('POST', '/ui/restore?all=' + all, f, true)); file.value = ''; } });
  const draw = async () => { try { r = await api('GET', '/ui/backups'); } catch (e) { return fail(e); }
    box.replaceChildren(S.env.linux ? el('p', {}, tr('Gesichert wird in:') + ' ', el('b', {}, r.dir)) : el('p', {}, tr('Diese Sicherungen liegen in der App. Geht das Gerät verloren oder wird die App gelöscht, sind sie weg. Speichere deshalb ab und zu eine Datei an einem anderen Ort.')), el('div.act', {}, window.Desktop && el('button.btn', { onclick: async () => { const d = await Desktop.folder(r.dir); if (d) { await saveSettings({ backupDir: d }); draw(); } } }, tr('Ordner ändern')), el('button.btn.main', { onclick: async () => { try { const x = await ui('backup/now'); toast(tr('Gesichert') + (S.env.linux ? ': ' + x.file : '')); draw(); } catch (e) { fail(e); } } }, icon('save'), tr('Jetzt sichern'))),
      el('label.chk', {}, el('input', { type: 'checkbox', checked: !S.settings.noAutoBackup, onchange: e => saveSettings({ noAutoBackup: !e.target.checked }) }), el('span', {}, tr('Täglich automatisch sichern'), el('small', {}, tr('Nur wenn sich etwas geändert hat. Die letzten 14 bleiben.')))),
      Object.keys(S.managed).length ? el('p.dim', {}, tr('Die Sicherung enthält auch die privaten Notizen der verwalteten Benutzer.')) : '', el('h3', {}, tr('Vorhandene Sicherungen')), r.files.length ? el('div', {}, r.files.map(f => el('div.item', {}, icon('save'), el('div', {}, fmtFull(f.time), el('small', {}, f.name + ' · ' + size(f.size))), el('button.btn', { onclick: () => rest(f.name, all => ui('restore?all=' + all + '&file=' + encodeURIComponent(f.name))) }, tr('Zurückholen'))))) : el('p.dim', {}, tr('Noch keine')),
      el('h3', {}, tr('Als Datei')), el('div.act', {}, window.Android ? el('button.btn.main', { onclick: () => Android.saveBackup() }, tr('Als Datei speichern')) : el('a.btn', { href: '/ui/backup', download: '' }, tr('Herunterladen')), el('button.btn', { onclick: () => { if (window.Android) { window.androidBackup = () => rest(tr('Datei'), all => ui('restore?all=' + all + '&file=notizen-import.zip')); Android.pickBackup(); } else file.click(); } }, tr('Aus Datei zurückholen'))), file); };
  await draw(); dialog(tr('Sicherung'), box);
}
