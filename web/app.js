'use strict';
/*
 * EN: Main part of the interface: state, list, editor frame, sharing, pictures. S is the state of the app, E the open note.
 * DE: Hauptteil der Oberfläche: Zustand, Liste, Rahmen des Editors, Teilen, Bilder. S ist der Zustand der App, E die offene Notiz.
 * FR: Partie principale de l'interface : état, liste, cadre de l'éditeur, partage, images. S est l'état de l'application, E la note
 *     ouverte.
 */
const $ = i => document.getElementById(i);
const COLORS = { '': tr('Ohne'), rot: tr('Rot'), orange: tr('Orange'), gelb: tr('Gelb'), gruen: tr('Grün'), tuerkis: tr('Türkis'), blau: tr('Blau'), lila: tr('Lila'), rosa: tr('Rosa'), braun: tr('Braun'), grau: tr('Grau') };
const BGS = { '': tr('Ohne'), linien: tr('Linien'), karo: tr('Karo'), punkte: tr('Punkte'), streifen: tr('Streifen'), sonne: tr('Abendsonne'), himmel: tr('Himmel'), wiese: tr('Wiese'), berge: tr('Berge'), blumen: tr('Blumen'), sterne: tr('Sterne') };
const S = { uid: '', contacts: [], peers: [], settings: {}, labels: [], view: 'notes', label: '', list: [], sel: new Set(), seq: 0, wlan: true, env: {},
  verName(v) { const d = S.contacts.length || v.u !== S.uid ? S.userName(v.u) : ''; return (d ? tr('Version von {0}', d) : tr('Version')) + ' (' + v.d + ', ' + fmtFull(v.t) + ')'; },
  userName(u) { if (u === S.uid) return S.uname || tr('Ich'); const c = S.contacts.find(x => x.uid === u); return c ? c.name : (S.names && S.names[u]) || tr('Unbekannt'); } };

// ---------- EN: Connection to the own core | DE: Verbindung zum eigenen Kern | FR: Liaison avec le noyau
/**
 * EN: Request to the own core; errors arrive translated.
 * DE: Anfrage an den eigenen Kern; Fehler kommen übersetzt an.
 * FR: Requête au noyau ; les erreurs arrivent traduites.
 */
async function api(method, path, body, raw) {
  const r = await fetch(path.startsWith('/') ? path : '/api/v1/' + path, { method, headers: E.lock ? { 'X-Notizen': '1', 'X-Lock': E.lock } : { 'X-Notizen': '1' }, body: raw ? body : body === undefined ? undefined : JSON.stringify(body) });
  const j = await r.json().catch(() => ({}));
  if (r.status === 401 && !path.startsWith('/ui/pair')) { location.reload(); }
  if (!r.ok) throw Object.assign(new Error(j.error ? trError(j.error) : tr('Fehler') + ' ' + r.status), { status: r.status });
  return j;
}
const ui = (path, body) => api('POST', '/ui/' + path, body || {});

// ---------- EN: Small helpers | DE: Kleine Helfer | FR: Petites aides
const fmtTime = new Intl.DateTimeFormat(LANG.code, { hour: '2-digit', minute: '2-digit' }), fmtDay = new Intl.DateTimeFormat(LANG.code, { day: 'numeric', month: 'short' }), fmtYear = new Intl.DateTimeFormat(LANG.code, { day: '2-digit', month: '2-digit', year: '2-digit' });
const fmtFull = t => new Intl.DateTimeFormat(LANG.code, { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' }).format(t);
/**
 * EN: Short date for the list.
 * DE: Kurzes Datum für die Liste.
 * FR: Date courte pour la liste.
 */
function fmtShort(t) { const d = new Date(t), n = new Date(), y = new Date(n); y.setDate(n.getDate() - 1); return d.toDateString() === n.toDateString() ? fmtTime.format(d) : d.toDateString() === y.toDateString() ? new Intl.RelativeTimeFormat(LANG.code, { numeric: 'auto' }).format(-1, 'day') + ' ' + fmtTime.format(d) : d.getFullYear() === n.getFullYear() ? fmtDay.format(d) : fmtYear.format(d); }
let toastT;
/**
 * EN: Short message, optionally with a button such as "Undo".
 * DE: Kurze Meldung, wahlweise mit Knopf wie "Rückgängig".
 * FR: Message bref, avec bouton éventuel comme « Annuler ».
 */
function toast(msg, action, fn) { const t = $('toast'); t.textContent = ''; t.append(el('span', {}, msg)); if (action) t.append(el('button', { onclick: () => { t.classList.remove('on'); fn(); } }, action)); t.classList.add('on'); clearTimeout(toastT); toastT = setTimeout(() => t.classList.remove('on'), action ? 7000 : 3500); }
const fail = e => toast(e.message || String(e));

const dialogs = [];
/**
 * EN: Opens a window and returns its close function. Windows can be stacked.
 * DE: Öffnet ein Fenster und liefert die Funktion zum Schließen. Fenster können übereinander liegen.
 * FR: Ouvre une fenêtre et renvoie la fonction de fermeture. Les fenêtres peuvent s'empiler.
 */
function dialog(title, content, o = {}) {
  const lay = $('layer'), back = document.activeElement;
  const close = v => { const i = dialogs.indexOf(d); if (i < 0) return; dialogs.splice(i, 1); d.box.remove(); if (dialogs.length) dialogs[dialogs.length - 1].box.hidden = false; else lay.textContent = ''; if (o.onclose) o.onclose(v); if (back && back.isConnected && !o.nofocus) back.focus({ preventScroll: true }); };
  const box = el('div.dlg' + (o.wide ? '.wide' : ''), { role: 'dialog' }, el('header', {}, el('h2', {}, title), ib('x', tr('Schließen'), () => close())), o.wide ? content : el('div.in', {}, content));
  box.setAttribute('aria-modal', 'true'); box.setAttribute('aria-label', title);
  const d = { box, close }; if (dialogs.length) dialogs[dialogs.length - 1].box.hidden = true; dialogs.push(d); lay.append(box);
  const f = box.querySelector('.in input:not([type=checkbox]), .in .main, .in button') || box.querySelector('button'); if (f) f.focus({ preventScroll: true });
  return close;
}
/**
 * EN: Yes/no question as a promise.
 * DE: Ja/Nein-Frage als Promise.
 * FR: Question oui/non sous forme de promesse.
 */
const ask = (title, text, yes, no = tr('Abbrechen'), danger) => new Promise(r => { const c = dialog(title, el('div', {}, el('p', {}, text), el('div.act', {}, no && el('button.btn', { onclick: () => c(false) }, no), el('button.btn' + (danger ? '.del' : '.main'), { onclick: () => c(true) }, yes))), { onclose: v => r(!!v) }); });
/**
 * EN: Asks for one line of text, null if cancelled.
 * DE: Fragt eine Textzeile ab, null bei Abbruch.
 * FR: Demande une ligne de texte, null si annulé.
 */
const prompt2 = (title, label, value = '', yes = tr('Speichern')) => new Promise(r => { const i = el('input', { value, maxLength: 40 }), c = dialog(title, el('form', { onsubmit: e => { e.preventDefault(); if (i.value.trim()) c(i.value.trim()); } }, el('label.f', {}, label, i), el('div.act', {}, el('button.btn.main', {}, yes))), { onclose: v => r(v || null) }); i.select(); });
function menu(title, items) { const c = dialog(title, el('div.menu', {}, items.filter(Boolean).map(([ic, t, fn]) => el('button', { onclick: () => { c(); fn(); } }, icon(ic), t)))); }

// ---------- EN: State and list | DE: Zustand und Liste | FR: État et liste
/**
 * EN: Loads users, devices, settings and ringing reminders.
 * DE: Lädt Benutzer, Geräte, Einstellungen und klingelnde Erinnerungen.
 * FR: Charge utilisateurs, appareils, réglages et rappels en cours.
 */
async function loadState() {
  const s = await api('GET', '/ui/state'); Object.assign(S, s, { seqState: s.seq });
  applySettings(); drawSide(); drawSync(); drawRing();
  document.dispatchEvent(new Event('state'));
}
/**
 * EN: Applies light/dark and font size.
 * DE: Wendet hell/dunkel und Schriftgröße an.
 * FR: Applique clair/sombre et la taille du texte.
 */
function applySettings() {
  const t = S.settings.theme || 'auto', dark = t === 'dark' || (t === 'auto' && matchMedia('(prefers-color-scheme: dark)').matches);
  document.documentElement.classList.toggle('dark', dark); document.documentElement.style.setProperty('--fs', S.settings.fs || 1);
  document.documentElement.style.setProperty('--fl', S.settings.fsList || 1); document.documentElement.style.setProperty('--fc', S.settings.fsCal || 1);
  if (window.Android) Android.bars(dark);
}
async function saveSettings(s) { Object.assign(S.settings, s); applySettings(); try { await ui('settings', { settings: s }); } catch (e) { fail(e); } }

/**
 * EN: Draws the menu on the left.
 * DE: Zeichnet das Menü links.
 * FR: Dessine le menu de gauche.
 */
function drawSide() {
  const go = (v, l) => () => { if (v === 'cal' && S.view !== v) Cal.at = new Date(); S.view = v; if (v === 'cal') $('q').value = ''; S.label = l || ''; $('app').classList.remove('nav'); clearSel(); drawSide(); refresh(); };
  const b = (ic, t, v, l) => el('button' + (S.view === v && S.label === (l || '') ? '.on' : ''), { onclick: go(v, l) }, icon(ic), t);
  $('side').textContent = '';
  $('side').append(el('h1', {}, el('img', { src: 'icon.svg', alt: '' }), tr('Notizen')), b('note', tr('Alle Notizen'), 'notes'), b('cal', tr('Kalender'), 'cal'), b('bell', tr('Termine'), 'due'));
  if (S.labels.length) $('side').append(el('h2', {}, tr('Labels')), ...S.labels.map(l => b('tag', l, 'notes', l)));
  $('side').append(el('h2', {}, tr('Ablage')), b('archive', tr('Archiv'), 'archive'), b('trash', tr('Papierkorb'), 'trash'), el('span.grow'));
  if (S.env.linux) $('side').append(el('button', { onclick: () => { $('app').classList.remove('nav'); adminDialog(); } }, icon('people'), tr('Benutzer & Geräte')), el('button', { onclick: () => { $('app').classList.remove('nav'); backupDialog(); } }, icon('save'), tr('Sicherung')));
  else if (solo() || modeOpen()) $('side').append(solo() && el('button', { onclick: () => { $('app').classList.remove('nav'); backupDialog(); } }, icon('save'), tr('Sicherung')) || '', el('button', { onclick: () => { $('app').classList.remove('nav'); modeDialog(); } }, icon('sync'), tr('Mit Server verbinden')));
  else $('side').append(el('button', { onclick: () => { $('app').classList.remove('nav'); adminDialog(); } }, icon('phone'), tr('Geräte koppeln')));
  $('side').append(el('button', { onclick: () => { $('app').classList.remove('nav'); settingsDialog(); } }, icon('gear'), tr('Einstellungen')));
  if (window.Desktop) $('side').append(el('button', { onclick: async () => { await save(); Desktop.quit(); } }, icon('quit'), tr('Beenden')));
  if (S.env.docker) $('side').append(el('button', { onclick: async () => { await save(); try { await ui('logout'); location.reload(); } catch (e) { fail(e); } } }, icon('quit'), tr('Abmelden')));
  $('side').append(el('p.ver', {}, versionText()));
}
/**
 * EN: Version and date of the program.
 * DE: Version und Datum des Programms.
 * FR: Version et date du programme.
 */
const versionText = () => { const d = new Date(S.date + 'T12:00').toLocaleDateString(LANG.code, { day: '2-digit', month: '2-digit', year: 'numeric' }); return tr('Version {0} vom {1}', S.version, d); };
function drawSync() {
  const b = $('syncbtn'), on = S.peers.filter(p => p.online).length; b.hidden = solo(); if (window.Android) Android.solo(solo());
  b.className = 'ic ' + (on ? 'ok' : 'off'); b.title = !S.peers.length ? tr('Noch kein Gerät gekoppelt') : !S.wlan ? tr('Nicht im WLAN') : on ? tr('Verbunden: {0} von {1}', on, S.peers.length) : tr('Kein Gerät erreichbar'); b.setAttribute('aria-label', tr('Abgleich') + ': ' + b.title);
}
/**
 * EN: Copies text; over plain http the browser offers no clipboard, so via a hidden field.
 * DE: Kopiert Text; über einfaches http bietet der Browser keine Zwischenablage, dann über ein verstecktes Feld.
 * FR: Copie du texte ; en http simple, le navigateur n'offre pas de presse-papiers, donc via un champ caché.
 */
function copyText(t) {
  if (navigator.clipboard && window.isSecureContext) return navigator.clipboard.writeText(t).catch(fail);
  const f = el('textarea', { value: t }); f.style.cssText = 'position:fixed;top:0;left:0;opacity:0'; document.body.append(f); f.select(); document.execCommand('copy'); f.remove();
}
let listRun = 0;
/**
 * EN: Loads and draws the list; only the latest call counts.
 * DE: Lädt und zeichnet die Liste; nur der letzte Aufruf zählt.
 * FR: Charge et dessine la liste ; seul le dernier appel compte.
 */
async function refresh() {
  const my = ++listRun, q = $('q').value.trim();
  const r = await api('GET', `notes?view=${q && S.view === 'notes' && !S.label ? 'all' : S.view === 'cal' ? 'due' : S.view}&q=${encodeURIComponent(q)}&label=${encodeURIComponent(S.label)}`);
  if (my !== listRun) return;
  // EN: past entries of imported calendars only show in the calendar | DE: Vergangenes aus eingelesenen Kalendern zeigt nur der Kalender | FR: le passé des agendas importés n'apparaît que dans l'agenda
  if (S.view === 'due' && !q) r.notes = r.notes.filter(n => !n.cal || (n.end ? n.next + n.end - n.due : +addD(n.next, 1)) > +day0(Date.now()));
  S.list = r.notes; S.names = S.names || {}; for (const n of r.notes) { S.names[n.by] = n.byName; S.names[n.owner] = n.ownerName; }
  drawList();
}
const LAYOUT = { 1: ['rows1', tr('Einzeilig')], 2: ['rows2', tr('Zweizeilig')], 3: ['cards', tr('Karten')] };
/**
 * EN: Draws the list as one line, two lines or cards.
 * DE: Zeichnet die Liste ein-, zweizeilig oder als Karten.
 * FR: Dessine la liste sur une ligne, deux lignes ou en cartes.
 */
function drawList() {
  const mode = +S.settings.view || 2, L = $('list'), who = S.contacts.length > 0 || S.list.some(n => n.by !== S.uid), top = L.scrollTop;
  $('viewbtn').replaceChildren(icon(LAYOUT[mode][0])); $('viewbtn').title = tr('Darstellung') + ': ' + LAYOUT[mode][1];
  const hint = $('hint'); hint.textContent = '';
  if (S.view === 'trash' && S.list.length) hint.append(tr('Gelöschte Notizen verschwinden nach 30 Tagen.'), el('button.btn', { onclick: async () => { if (await ask(tr('Papierkorb leeren?'), tr('Diese Notizen werden auf allen Geräten endgültig gelöscht: {0}', S.list.length), tr('Endgültig löschen'), tr('Abbrechen'), true)) { if (E.id && S.list.some(n => n.id === E.id)) closeEditor(true); await ui('trash/empty').catch(fail); refresh(); } } }, tr('Leeren')));
  else if (S.label) hint.append(tr('Label') + ': ' + S.label, ib('x', tr('Filter aufheben'), () => { S.label = ''; drawSide(); refresh(); }));
  // EN: without this right Android swallows every reminder
  // DE: ohne dieses Recht verschluckt Android jede Erinnerung
  // FR: sans ce droit, Android supprime tous les rappels
  else if (window.Android && (S.view === 'due' || S.view === 'cal' || S.list.some(n => n.due && !n.dueDone && !n.silent)) && !Android.canNotify()) hint.append(tr('Benachrichtigungen sind ausgeschaltet, Termine können nicht erinnern.'), el('button.btn.main', { onclick: () => Android.askNotify() }, tr('Einschalten')));
  else if (!S.peers.length && S.view === 'notes' && !S.settings.nohint && !solo()) hint.append(S.env.linux ? tr('Noch kein Handy gekoppelt.') : tr('Noch nicht mit dem PC oder einem anderen Handy gekoppelt.'), el('span', {}, el('button.btn.main', { onclick: () => modeOpen() ? modeDialog() : adminDialog() }, tr('Koppeln'))), ib('x', tr('Hinweis ausblenden'), () => { saveSettings({ nohint: true }); drawList(); }));
  const cal = S.view === 'cal' && !$('q').value.trim(); $('app').classList.toggle('calview', S.view === 'cal'); L.className = cal ? 'cal' : ''; $('viewbtn').hidden = cal; $('printbtn').hidden = !S.env.linux || cal;
  if (cal) return drawCal();
  L.textContent = '';
  if (!S.list.length) { L.append(el('div.empty', {}, icon($('q').value ? 'search' : S.view === 'trash' ? 'trash' : S.view === 'due' ? 'bell' : 'note'), $('q').value ? tr('Nichts gefunden') : S.view === 'trash' ? tr('Der Papierkorb ist leer') : S.view === 'due' ? tr('Noch keine Termine') : S.view === 'archive' ? tr('Das Archiv ist leer') : tr('Noch keine Notizen'), S.view === 'due' && !$('q').value ? el('div', {}, el('button.btn.main', { style: 'margin-top: 14px', onclick: plus }, icon('plus'), tr('Neuer Termin'))) : null)); return; }
  const pins = S.view === 'notes' ? S.list.filter(n => n.pinned) : [], rest = S.list.filter(n => !pins.includes(n));
  const put = l => { if (mode === 3) { const c = el('div.cards'); l.forEach(n => c.append(card(n, who))); L.append(c); } else l.forEach(n => L.append(row(n, mode, who))); };
  if (mode !== 3) L.append(el('div.head' + (who ? '' : '.solo'), {}, el('span', {}, tr('Notiz')), el('span', {}, tr('Geändert')), who && el('span', {}, tr('Von'))));
  if (pins.length) { L.append(el('div.sec', {}, tr('Angepinnt'))); put(pins); if (rest.length) L.append(el('div.sec', {}, tr('Weitere'))); }
  put(rest); L.scrollTop = top;
}
const skin = n => (n.color ? '.c-' + n.color : '') + (n.bg ? '.g-' + n.bg : '');
/**
 * EN: Click opens, long press or right click selects.
 * DE: Klick öffnet, langes Drücken oder Rechtsklick wählt aus.
 * FR: Clic pour ouvrir, appui long ou clic droit pour sélectionner.
 */
function wire(b, n) {
  let t, held = false, x = 0, y = 0;
  const stop = () => clearTimeout(t);
  b.addEventListener('pointerdown', e => { held = false; x = e.clientX; y = e.clientY; if (e.button === 0) t = setTimeout(() => { held = true; toggleSel(n.id); if (navigator.vibrate) navigator.vibrate(20); }, 480); });
  b.addEventListener('pointermove', e => { if (Math.hypot(e.clientX - x, e.clientY - y) > 10) stop(); });
  b.addEventListener('pointerup', stop); b.addEventListener('pointercancel', stop); b.addEventListener('pointerleave', stop);
  b.addEventListener('contextmenu', e => { e.preventDefault(); stop(); if (!held && e.pointerType !== 'touch') toggleSel(n.id); held = true; setTimeout(() => { held = false; }, 50); });
  b.addEventListener('click', e => { if (held) { held = false; return; } if (S.sel.size || e.ctrlKey) toggleSel(n.id); else openNote(n.id); });
  if (S.sel.has(n.id)) b.classList.add('sel'); if (E.id === n.id) b.classList.add('open');
  return b;
}
const pretty = t => t.replace(/^(\s*)\[ \] /gm, '$1☐ ').replace(/^(\s*)\[x\] /gm, '$1☑ ').replace(/^(\s*)- /gm, '$1• ');
const firstLine = n => pretty(n.text).split('\n').filter(z => z !== '[Bild]').map(x => x.trim()).filter(Boolean);
/**
 * EN: One table row.
 * DE: Eine Tabellenzeile.
 * FR: Une ligne du tableau.
 */
function row(n, mode, who) {
  const li = firstLine(n), title = nameOf(n) || tr('Leere Notiz'), text = (n.title ? li : li.slice(1)).join('  ·  ');
  const marks = [n.locked && icon('lock'), dueChip(n), n.pinned && S.view !== 'notes' && icon('pin'), n.shared.length || n.owner !== S.uid ? icon('people') : null, n.image && icon('image'), n.conflict && el('span.warn', {}, tr('2 Versionen'))];
  const b = el('button.note.row' + (mode === 1 ? '.one' : '') + (who ? '' : '.solo') + skin(n), { type: 'button' },
    el('div.tx', {}, el('div.ti', {}, mode === 1 ? el('span', {}, el('b', {}, title), text ? ' – ' + text : '') : el('span', {}, title), marks), mode === 2 && el('div.tt', {}, text || '\u00a0')),
    el('div.da', { title: fmtFull(n.modified) }, fmtShort(n.modified)), who && el('div.by', { title: n.byName + ' (' + n.device + ')' }, n.byName));
  b.dataset.id = n.id; return wire(b, n);
}
/**
 * EN: One card.
 * DE: Eine Karte.
 * FR: Une carte.
 */
function card(n, who) {
  const b = el('button.note.card' + skin(n), { type: 'button' }, n.image && el('img', { src: '/api/v1/images/' + n.image, alt: '', loading: 'lazy' }), (n.title || n.locked) && el('div.ti', {}, n.locked && icon('lock'), nameOf(n)), n.conflict && el('span.warn', {}, tr('2 Versionen')), dueChip(n),
    !n.locked && el('div.tt', {}, pretty(n.text).split('\n').filter(z => z !== '[Bild]').join('\n')), el('div.fo', {}, fmtShort(n.modified) + (who ? ' · ' + n.byName : '')));
  b.dataset.id = n.id; return wire(b, n);
}

// ---------- EN: Selecting several | DE: Mehrere auswählen | FR: Sélection multiple
function toggleSel(id) { S.sel.has(id) ? S.sel.delete(id) : S.sel.add(id); drawSel(); drawList(); }
function clearSel() { if (S.sel.size) { S.sel.clear(); drawSel(); drawList(); } }
/**
 * EN: Bar for several selected notes.
 * DE: Leiste für mehrere ausgewählte Notizen.
 * FR: Barre pour plusieurs notes sélectionnées.
 */
function drawSel() {
  const b = $('selbar'), n = S.sel.size; b.hidden = !n; $('top').hidden = !!n; b.textContent = ''; if (!n) return;
  const ids = [...S.sel], each = async (f, msg) => { clearSel(); for (const i of ids) await api('PATCH', 'notes/' + i, f).catch(fail); if (msg) toast(msg, tr('Rückgängig'), () => undoTrash(ids, f)); refresh(); };
  b.append(ib('x', tr('Auswahl aufheben'), clearSel), el('b', {}, tr('Ausgewählt: {0}', n)), ib('check', tr('Alle auswählen'), () => { S.list.forEach(x => S.sel.add(x.id)); drawSel(); drawList(); }));
  if (S.view === 'trash') b.append(ib('restore', tr('Wiederherstellen'), () => each({ trashed: false })), ib('trash', tr('Endgültig löschen'), async () => { if (await ask(tr('Endgültig löschen?'), tr('Diese Notizen werden auf allen Geräten endgültig gelöscht: {0}', n), tr('Löschen'), tr('Abbrechen'), true)) { clearSel(); for (const i of ids) await api('DELETE', 'notes/' + i + '?forever=1').catch(fail); refresh(); } }));
  else b.append(ib('palette', tr('Farbe'), () => { const c = dialog(tr('Farbe'), swatches('', v => { c(); each({ color: v }); })); }), ib('tag', tr('Labels'), () => labelDialog(ids)), S.env.linux && ib('print', tr('Drucken'), () => { clearSel(); printDialog(ids); }), ib(S.view === 'archive' ? 'unarchive' : 'archive', S.view === 'archive' ? tr('Aus dem Archiv holen') : tr('Archivieren'), () => each({ archived: S.view !== 'archive' }, S.view === 'archive' ? '' : tr('Archiviert'))), ib('trash', tr('In den Papierkorb'), () => each({ trashed: true }, tr('In den Papierkorb gelegt'))));
}
async function undoTrash(ids, f) { for (const i of ids) await api('PATCH', 'notes/' + i, f.trashed ? { trashed: false } : { archived: false }).catch(fail); refresh(); }
/**
 * EN: Colour buttons.
 * DE: Farbknöpfe.
 * FR: Boutons de couleur.
 */
function swatches(cur, fn) { return el('div.sw', {}, Object.keys(COLORS).map(c => { const b = el('button.note' + (c ? '.c-' + c : '') + (c === cur ? '.on' : ''), { type: 'button', title: COLORS[c], onclick: () => fn(c) }, c ? '' : '–'); b.setAttribute('aria-label', tr('Farbe') + ' ' + COLORS[c]); return b; })); }
/**
 * EN: Sets labels for one or more notes.
 * DE: Setzt Labels für eine oder mehrere Notizen.
 * FR: Définit les étiquettes d'une ou plusieurs notes.
 */
async function labelDialog(ids) {
  const notes = []; for (const i of ids) notes.push(await api('GET', 'notes/' + i).catch(() => null)); const ns = notes.filter(Boolean);
  const all = new Set([...S.labels, ...ns.flatMap(n => n.labels)]), on = new Set([...all].filter(l => ns.every(n => n.labels.includes(l)))), box = el('div');
  const draw = () => box.replaceChildren(...[...all].map(l => el('label.chk', {}, el('input', { type: 'checkbox', checked: on.has(l), onchange: e => { e.target.checked ? on.add(l) : on.delete(l); touched.add(l); } }), l)));
  const touched = new Set(), inp = el('input', { placeholder: tr('Neues Label'), maxLength: 40 }); draw();
  const c = dialog(tr('Labels'), el('form', { onsubmit: async e => { e.preventDefault(); const v = inp.value.trim(); if (v) { all.add(v); on.add(v); touched.add(v); }
    for (const n of ns) { const l = new Set(n.labels); touched.forEach(t => on.has(t) ? l.add(t) : l.delete(t)); await api('PATCH', 'notes/' + n.id, { labels: [...l] }).catch(fail); if (E.id === n.id) E.note.labels = [...l]; }
    c(); clearSel(); loadState(); refresh(); } }, box, inp, el('div.act', {}, el('button.btn.main', {}, tr('Übernehmen')))));
}

// ---------- EN: Editing a note | DE: Notiz bearbeiten | FR: Modifier une note
const E = { id: null, note: null, ed: null, dirty: false, saving: null, lock: '', seen: 0 };
const blank = () => ({ title: '', blocks: [], color: S.settings.defColor || '', bg: S.settings.defBg || '', size: S.settings.defSize || '', font: '', labels: S.label ? [S.label] : [], shared: [], owner: S.uid, pinned: false, archived: false, base: null });
/**
 * EN: Opens a note, or a new one if id is null.
 * DE: Öffnet eine Notiz oder eine neue, wenn id null ist.
 * FR: Ouvre une note, ou une nouvelle si id est null.
 */
async function openNote(id, focus) {
  if (E.open && E.id === id && id) return;
  await closeEditor(true); if (E.open) return;
  let n; try { n = id ? await api('GET', 'notes/' + id) : blank(); } catch (e) { fail(e); refresh(); return; }
  if (n.locked) { n = await openLocked(id, n.title); if (!n || E.open) return; }
  Object.assign(E, { id, note: n, dirty: false, open: true, touched: false, isNew: !id, lock: n.lock || '', seen: Date.now() });
  drawEditor(); $('app').classList.add('editing'); document.querySelectorAll('.note.open').forEach(x => x.classList.remove('open'));
  if (id) { const r = document.querySelector(`.note[data-id="${id}"]`); if (r) r.classList.add('open'); }
  if (focus) E.ed.focusEnd();
}
/**
 * EN: Builds the editor with title bar, text and tools.
 * DE: Baut den Editor mit Kopfleiste, Text und Werkzeugen auf.
 * FR: Construit l'éditeur avec barre de titre, texte et outils.
 */
function drawEditor() {
  const n = E.note, p = $('editpane'), trash = n.trashed; p.textContent = '';
  const title = el('textarea', { id: 'title', placeholder: tr('Titel'), rows: 1, value: n.title, spellcheck: false, readOnly: !!trash }), grow = () => { title.style.height = 'auto'; title.style.height = title.scrollHeight + 'px'; };
  title.addEventListener('input', () => { title.value = title.value.replace(/\n/g, ' '); grow(); mark(); Spell.soon(); });
  title.addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); E.ed.root.focus(); E.ed.setCaret([0, 0]); } });
  const body = el('div.body', { spellcheck: false, role: 'textbox' }); body.setAttribute('aria-multiline', 'true'); body.setAttribute('aria-label', tr('Text der Notiz'));
  const info = el('div.grow', { id: 'edinfo' }), conf = el('div', { id: 'conf' }), pal = el('div.pal', { id: 'pal', hidden: true });
  const ed = E.ed = new Editor(body, mark, S.verName); ed.onfiles = addImages; ed.onlink = u => { if (window.Android) Android.link(u); else window.open(u, '_blank', 'noopener'); }; ed.onimage = imageMenu;
  ed.onpaint = () => Spell.soon(); body.dataset.ph = tr('Notiz schreiben …');
  if (matchMedia('(pointer: coarse)').matches) body.addEventListener('click', e => { const x = Spell.at(e.clientX, e.clientY); if (x) Spell.show(x); });
  else body.addEventListener('contextmenu', e => { const x = Spell.at(e.clientX, e.clientY); if (x) { e.preventDefault(); Spell.show(x, e.clientX, e.clientY); } });
  ed.load(n.blocks); if (trash) body.contentEditable = 'false';
  // EN: keep the selection
  // DE: Markierung behalten
  // FR: garder la sélection
  const T = (ic, t, fn) => { const b = ib(ic, t, fn); b.addEventListener('pointerdown', e => e.preventDefault()); return b; };
  const pop = (t, items) => T(t[0], t[1], () => togglePal(t[1], items));
  const file = el('input', { type: 'file', accept: 'image/*', multiple: true, hidden: true, onchange: () => { addImages([...file.files]); file.value = ''; } });
  const chips = (list, fn, cls) => el('div.sw', {}, list.map(([v, t, k]) => { const b = el('button.wide' + (k || ''), { type: 'button', onclick: () => { fn(v); if (cls) hidePal(); } }, t); b.addEventListener('pointerdown', e => e.preventDefault()); return b; }));
  const needSel = ok => { if (!ok) toast(tr('Bitte zuerst Text markieren')); };
  const tools = el('div.tools', {}, T('undo', tr('Rückgängig'), () => ed.undo()), T('redo', tr('Wiederholen'), () => ed.redo()), el('span.sep'),
    T('box', tr('Kästchen zum Abhaken'), () => ed.type('k')), T('list', tr('Aufzählung'), () => ed.type('l')), T('num', tr('Nummerierung'), () => ed.type('n')), T('image', tr('Bild einfügen'), () => window.Android ? Android.pick() : file.click()), T('camera', tr('Foto aufnehmen'), () => takePhoto()), T('spell', tr('Rechtschreibung'), () => togglePal('spell', () => Spell.list())), el('span.sep'),
    pop(['size', tr('Schriftgröße')], () => [chips([['', tr('Normal')], ['s', tr('Klein')], ['l', tr('Groß')], ['x', tr('Sehr groß')]], v => ed.attr('sz', v)), chips([['h', tr('Überschrift')], ['q', tr('Zitat')]], v => ed.type(v))]),
    T('bold', tr('Fett'), () => ed.inline('bold')), T('italic', tr('Kursiv'), () => ed.inline('italic')), T('under', tr('Unterstrichen'), () => ed.inline('underline')), T('strike', tr('Durchgestrichen'), () => ed.inline('strikeThrough')),
    pop(['color', tr('Schriftfarbe')], () => [chips(Object.keys(FC).map(k => [k, FCN[k], '.fc-' + k]), v => needSel(ed.color('fc', v)))]), pop(['mark', tr('Textmarker')], () => [chips([['', tr('Ohne')], ...Object.keys(HL).map(k => [k, HLN[k], '.hl-' + k])], v => needSel(ed.color('hl', v)))]), el('span.sep'),
    pop(['align', tr('Ausrichtung')], () => [chips([['', tr('Links')], ['c', tr('Mitte')], ['r', tr('Rechts')]], v => ed.attr('al', v))]), T('outdent', tr('Weniger einrücken'), () => ed.indent(-1)), T('indent', tr('Einrücken'), () => ed.indent(1)), file);
  const pin = ib('pin', tr('Anpinnen'), () => { setNote({ pinned: !n.pinned }); pin.classList.toggle('on', n.pinned); }, n.pinned ? 'on' : '');
  const head = el('div.edtop', {}, ib('back', tr('Fertig'), () => finish()), info,
    trash ? [ib('restore', tr('Wiederherstellen'), async () => { await api('PATCH', 'notes/' + E.id, { trashed: false }).catch(fail); closeEditor(true); refresh(); }), ib('trash', tr('Endgültig löschen'), async () => { if (await ask(tr('Endgültig löschen?'), tr('Die Notiz wird auf allen Geräten endgültig gelöscht.'), tr('Löschen'), tr('Abbrechen'), true)) { await api('DELETE', 'notes/' + E.id + '?forever=1').catch(fail); closeEditor(true); refresh(); } })]
      : [pin, ib('bell', tr('Termin und Erinnerung'), () => dueDialog()), ib('palette', tr('Farbe und Hintergrund'), () => togglePal(tr('Aussehen'), lookPal)), S.contacts.length ? ib('people', tr('Mit anderen teilen'), () => shareDialog()) : null, S.env.linux && ib('print', tr('Drucken'), async () => { await save(); if (E.id) printDialog([E.id]); else toast(tr('Die Notiz ist leer')); }), ib('more', tr('Mehr'), noteMenu)]);
  const box = el('div', { id: 'ed' }, head, conf, el('div.scroll', { onclick: e => { if (e.target.classList.contains('scroll') && !trash) ed.focusEnd(); } }, title, el('div', { id: 'duebar' }), body), !trash && pal, !trash && tools);
  p.append(box); skinEditor(); editInfo(); drawConf(); drawDue(); requestAnimationFrame(grow);
}
/**
 * EN: Panel for colour, background, size and font.
 * DE: Feld für Farbe, Hintergrund, Größe und Schriftart.
 * FR: Panneau pour couleur, fond, taille et police.
 */
const lookPal = () => { const n = E.note, hx = t => el('h3', {}, t);
  return [hx(tr('Farbe')), swatches(n.color, v => { setNote({ color: v }); repal(); }), hx(tr('Hintergrund')), el('div.sw', {}, Object.keys(BGS).map(b => el('button.sq.note' + (n.color ? '.c-' + n.color : '') + (b ? '.g-' + b : '') + (n.bg === b ? '.on' : ''), { type: 'button', title: BGS[b], ariaLabel: tr('Hintergrund') + ' ' + BGS[b], onclick: () => { setNote({ bg: b }); repal(); } }, b ? '' : '–'))),
    hx(tr('Schriftgröße der ganzen Notiz')), el('div.sw', {}, [['s', tr('Klein')], ['', tr('Normal')], ['l', tr('Groß')], ['x', tr('Sehr groß')]].map(([v, t]) => el('button.wide' + (n.size === v ? '.on' : ''), { type: 'button', onclick: () => { setNote({ size: v }); repal(); } }, t))),
    hx(tr('Schriftart')), el('div.sw', {}, [['', tr('Standard')], ['serif', tr('Buchschrift')], ['mono', tr('Schreibmaschine')], ['hand', tr('Handschrift')]].map(([v, t]) => el('button.wide' + (v ? '.ff-' + v : '') + (n.font === v ? '.on' : ''), { type: 'button', onclick: () => { setNote({ font: v }); repal(); } }, t)))]; };
let palFn = null;
/**
 * EN: Opens or closes the panel above the tools.
 * DE: Öffnet oder schließt das Feld über den Werkzeugen.
 * FR: Ouvre ou ferme le panneau au-dessus des outils.
 */
function togglePal(name, fn) { const p = $('pal'); if (!p.hidden && p.dataset.n === name) return hidePal(); p.dataset.n = name; palFn = fn; repal(); p.hidden = false; }
function repal() { const p = $('pal'), y = p.scrollTop; p.replaceChildren(...palFn()); p.scrollTop = y; }
function hidePal() { const p = $('pal'); if (p) p.hidden = true; }
function skinEditor() { const n = E.note, b = $('ed'); b.className = 'note' + (skin(n)).replace(/\./g, ' '); $('ed').querySelector('.body').className = 'body' + (E.ed.root.classList.contains('leer') ? ' leer' : '') + (n.size ? ' f-' + n.size : '') + (n.font ? ' ff-' + n.font : ''); if (window.Android) Android.tint(getComputedStyle(b).backgroundColor); }
function editInfo() { const n = E.note, i = $('edinfo'); if (!i) return; i.textContent = n.trashed ? tr('Im Papierkorb') : n.modified ? (S.contacts.length || n.by !== S.uid ? tr('Geändert {0} von {1}', fmtShort(n.modified), n.byName) : tr('Geändert {0}', fmtShort(n.modified))) + (n.shared.length || n.owner !== S.uid ? ' · ' + tr('geteilt mit') + ' ' + [n.owner, ...n.shared].filter(u => u !== S.uid).map(S.userName).join(', ') : '') : tr('Neue Notiz'); }
/**
 * EN: Notice with choices if the note contains two versions.
 * DE: Hinweis mit Auswahl, wenn die Notiz zwei Versionen enthält.
 * FR: Avis avec choix si la note contient deux versions.
 */
function drawConf() {
  const c = $('conf'), vs = []; if (!c) return; c.textContent = ''; c.className = '';
  if (E.note.otherPassword) { c.className = 'conf'; c.append(tr('Ein Teil dieser Notiz wurde auf einem anderen Gerät mit einem anderen Passwort geschützt.'), el('div', {}, el('button.btn.main', { onclick: openOther }, tr('Anderes Passwort eingeben')))); return; }
  for (const b of E.ed.get()) if (b.v && !vs.some(v => vKey(v) === vKey(b.v))) vs.push(b.v);
  if (!vs.length) return; c.className = 'conf';
  const res = keep => { const l = E.ed.get().filter(b => !b.v || !keep || vKey(b.v) === keep).map(b => { delete b.v; return b; }); E.ed.undoS.push(E.ed.last); E.ed.load(l, true); mark(); save(); drawConf(); };
  c.append(tr('Diese Notiz wurde an zwei Stellen gleichzeitig geändert. Beide Versionen stehen farbig markiert im Text.'), el('div', {}, vs.slice(-4).map(v => el('button.btn', { onclick: () => res(vKey(v)) }, tr('Nur {0}', S.verName(v)))), el('button.btn.main', { onclick: () => res('') }, tr('Alles behalten, Markierung entfernen'))));
}
/**
 * EN: Look and personal fields are saved at once, text separately.
 * DE: Aussehen und Persönliches sofort speichern, Text läuft getrennt.
 * FR: L'aspect et le personnel sont enregistrés aussitôt, le texte à part.
 */
async function setNote(f) { Object.assign(E.note, f); skinEditor(); if (E.id) { try { await api('PATCH', 'notes/' + E.id, f); refresh(); } catch (e) { fail(e); } } }
let saveT;
/**
 * EN: Something was typed: save shortly.
 * DE: Es wurde getippt: gleich speichern.
 * FR: Saisie : enregistrer sous peu.
 */
function mark() { E.dirty = true; E.touched = true; clearTimeout(saveT); saveT = setTimeout(save, 900); if ($('conf') && $('conf').className) drawConf(); }
/**
 * EN: Saves text with the version it was based on ("base"). If the core merged, its result is taken over.
 * DE: Speichert den Text mit dem Stand, auf dem er beruht ("base"). Hat der Kern zusammengeführt, wird sein Ergebnis übernommen.
 * FR: Enregistre le texte avec la version de départ (« base »). Si le noyau a fusionné, son résultat est repris.
 */
async function save() {
  clearTimeout(saveT);
  if (E.saving) { await E.saving; if (!E.dirty) return; }
  if (!E.open || !E.dirty) return;
  const run = async () => {
    const n = E.note, ed = E.ed, t = $('title').value.trim(), blocks = ed.get(); E.dirty = false;
    if (!E.id && !t && !blocks.length) return;
    const sent = JSON.stringify(blocks);
    try {
      const put = () => api('PATCH', 'notes/' + E.id, { title: t, blocks, base: n.base });
      const r = E.id ? await put().catch(async e => { if (e.status !== 423) throw e; if (E.note === n && await reopen(n)) return put(); e.asked = true; throw e; }) : await api('POST', 'notes', { title: t, blocks, color: n.color, bg: n.bg, size: n.size, font: n.font, labels: n.labels, pinned: n.pinned });
      if (E.note !== n) return;
      if (r.gone) { toast(tr('Diese Notiz ist nicht mehr für dich freigegeben')); closeEditor(true); return; }
      E.id = r.id; Object.assign(n, r, { title: r.title });
      // EN: the core has merged
      // DE: der Kern hat zusammengeführt
      // FR: le noyau a fusionné
      if (JSON.stringify(r.blocks.map(norm)) !== JSON.stringify(JSON.parse(sent).map(norm)) || r.title !== t) takeOver(r);
      editInfo();
    } catch (e) { if (E.note !== n) return; E.dirty = true; fail(e); clearTimeout(saveT); if (!e.asked) saveT = setTimeout(save, 5000); }
  };
  E.saving = run(); await E.saving; E.saving = null;
}
const norm = b => [b.t, b.h || '', b.img || '', !!b.done, b.in || 0, b.sz || '', b.al || '', vKey(b.v)];
/**
 * EN: Shows a changed text without losing the scroll position.
 * DE: Zeigt einen geänderten Text, ohne die Position zu verlieren.
 * FR: Affiche un texte modifié sans perdre la position.
 */
function takeOver(r) { if (!E.dirty) { const y = document.querySelector('.scroll').scrollTop; E.ed.load(r.blocks, true); if (document.activeElement !== $('title')) $('title').value = r.title; document.querySelector('.scroll').scrollTop = y; } drawConf(); if (r.conflict) toast(tr('Gleichzeitig geändert: beide Versionen stehen in der Notiz')); }
/**
 * EN: The open note was changed on another device.
 * DE: Die offene Notiz wurde auf einem anderen Gerät geändert.
 * FR: La note ouverte a été modifiée sur un autre appareil.
 */
async function remote() {
  if (!E.open || !E.id || E.dirty || E.saving || E.busy) return;
  const n = E.note, key = E.lock; let r; try { r = await api('GET', 'notes/' + E.id); } catch (e) { if (E.note === n && !E.dirty) { toast(tr('Diese Notiz wurde gelöscht oder die Freigabe beendet')); closeEditor(true); } return; }
  if (E.note !== n || E.dirty || E.saving || E.busy || E.lock !== key) return;
  if (r.locked && !r.unlocked) { await closeEditor(true); toast(tr('Die Notiz wurde gesperrt')); return; }
  const text = JSON.stringify(r.base) !== JSON.stringify(n.base), wasTrash = n.trashed; Object.assign(n, r);
  if (r.trashed !== wasTrash) { drawEditor(); return; }
  if (text) { takeOver(r); if (r.by !== S.uid || r.device !== S.name) toast(tr('Geändert von {0}', r.by === S.uid ? r.device : r.byName)); }
  skinEditor(); editInfo(); drawDue();
}
/**
 * EN: Closes the note, removes empty ones and asks about sharing if silent is false.
 * DE: Schließt die Notiz, entfernt leere und fragt nach dem Teilen, wenn silent false ist.
 * FR: Ferme la note, supprime les notes vides et propose le partage si silent vaut false.
 */
async function closeEditor(silent) {
  if (!E.open) return;
  if (document.activeElement && $('editpane').contains(document.activeElement)) document.activeElement.blur();
  await save(); if (!E.open) return;
  if (E.dirty && E.note.locked && !await ask(tr('Nicht gespeichert'), tr('Die Notiz ist gesperrt, die letzten Änderungen sind noch nicht gespeichert.'), tr('Änderungen verwerfen'), tr('Zurück zur Notiz'), true)) return;
  const n = E.note, id = E.id, touched = E.touched, lock = E.lock;
  if (id && !n.trashed && touched && !$('title').value.trim() && !E.ed.get().length && n.owner === S.uid) { await api('DELETE', 'notes/' + id + '?forever=1').catch(() => 0); }
  else if (!silent && id && touched && S.contacts.length && !n.shared.length && n.owner === S.uid && !n.noask && !n.trashed && !n.locked) askShare(id);
  if (lock) api('POST', 'notes/' + id + '/close').catch(() => 0);
  Object.assign(E, { open: false, id: null, note: null, ed: null, dirty: false, lock: '' });
  $('app').classList.remove('editing'); noEditor(); if (window.Android) Android.tint('');
  refresh();
}
const finish = () => closeEditor(false);
function noEditor() { $('editpane').replaceChildren(el('div.nosel', {}, el('div', {}, tr('Links eine Notiz auswählen oder')), el('button.btn.main', { style: 'margin: 12px auto', onclick: plus }, icon('plus'), tr('Neue Notiz')))); }

// ---------- EN: Sharing at home | DE: Teilen im Haus | FR: Partage à la maison
/**
 * EN: Question after writing: share this note?
 * DE: Frage nach dem Schreiben: Notiz teilen?
 * FR: Question après l'écriture : partager la note ?
 */
function askShare(id) {
  const pick = new Set(S.contacts.length === 1 ? [S.contacts[0].uid] : []), one = S.contacts.length === 1 ? S.contacts[0].name : '';
  const send = async f => { c(); try { await api('PATCH', 'notes/' + id, f); if (f.shared && f.shared.length) toast(tr('Geteilt mit {0}', f.shared.map(S.userName).join(', '))); refresh(); } catch (e) { fail(e); } };
  const c = dialog(one ? tr('Mit {0} teilen?', one) : tr('Notiz teilen?'), el('div', {}, el('p', {}, one ? tr('{0} bekommt die Notiz und kann sie auch ändern.', one) : tr('Wer soll die Notiz bekommen und ändern dürfen?')), one ? null : contactChecks(pick),
    el('div.act', {}, el('button.btn', { onclick: () => send({ noask: true }) }, tr('Nie bei dieser Notiz')), el('button.btn', { onclick: () => c() }, tr('Nicht jetzt')), el('button.btn.main', { onclick: () => pick.size ? send({ shared: [...pick] }) : toast(tr('Bitte jemanden auswählen')) }, tr('Teilen')))));
}
const contactChecks = pick => el('div', {}, S.contacts.map(k => el('label.chk', {}, el('input', { type: 'checkbox', checked: pick.has(k.uid), onchange: e => { e.target.checked ? pick.add(k.uid) : pick.delete(k.uid); } }), k.name)));
/**
 * EN: Chooses who gets the note.
 * DE: Wählt, wer die Notiz bekommt.
 * FR: Choisit qui reçoit la note.
 */
async function shareDialog() {
  await save(); const n = E.note; if (!E.id) { toast(tr('Die Notiz ist noch leer')); return; }
  if (n.owner !== S.uid) { const c = dialog(tr('Geteilte Notiz'), el('div', {}, el('p', {}, tr('Diese Notiz gehört {0}. Nur {0} kann sie mit weiteren Personen teilen.', n.ownerName)), el('div.act', {}, el('button.btn.del', { onclick: async () => { c(); await api('PATCH', 'notes/' + E.id, { trashed: true }).catch(fail); E.dirty = false; closeEditor(true); } }, tr('Aus meiner Liste entfernen'))))); return; }
  const pick = new Set(n.shared), id = E.id;
  const c = dialog(tr('Teilen mit'), el('div', {}, contactChecks(pick), n.locked && el('p.dim', {}, tr('Auch alle, mit denen die Notiz geteilt ist, brauchen das Passwort.')), el('p.dim', {}, tr('Wer hier abgewählt wird, verliert die Notiz auf seinem Gerät.')), el('div.act', {}, el('button.btn.main', { onclick: async () => { c(); try { const r = await api('PATCH', 'notes/' + id, { shared: [...pick] }); if (E.id === id) { E.note.shared = r.shared; E.touched = false; editInfo(); } refresh(); } catch (e) { fail(e); } } }, tr('Übernehmen')))));
}
/**
 * EN: Menu with three dots.
 * DE: Menü mit drei Punkten.
 * FR: Menu à trois points.
 */
function noteMenu() {
  const n = E.note, plain = () => ($('title').value + '\n' + textOf(E.ed.get())).trim();
  menu(tr('Notiz'), [!n.locked && n.owner === S.uid && ['lock', tr('Mit Passwort schützen'), lockDialog], n.locked && n.owner === S.uid && ['key', tr('Passwort ändern'), lockDialog], n.locked && n.owner === S.uid && ['unlock', tr('Passwortschutz entfernen'), unprotect],
    ['tag', tr('Labels'), async () => { await save(); E.id ? labelDialog([E.id]) : toast(tr('Die Notiz ist noch leer')); }],
    n.due && !n.org && ['people', tr('Jemanden einladen'), inviteDialog],
    window.Android && ['send', tr('An andere App senden'), () => Android.share($('title').value, textOf(E.ed.get()), n.locked ? '' : E.ed.get().filter(b => b.img).map(b => b.img).join(','))],
    ['copy', tr('Text kopieren'), () => { if (window.Android) Android.copy(plain()); else copyText(plain()); toast(tr('Kopiert')); }],
    !n.locked && ['note', tr('Duplizieren'), async () => { await save(); if (!E.id) return; const { title, blocks, color, bg, size, font, labels } = E.note, bl = E.ed.get(); try { const r = await api('POST', 'notes', { title: title + ' (' + tr('Kopie') + ')', blocks: bl, color, bg, size, font, labels }); await openNote(r.id); } catch (e) { fail(e); } }],
    ['check', tr('Abgehakte Zeilen entfernen'), () => { const l = E.ed.get(); E.ed.undoS.push(E.ed.last); E.ed.load(l.filter(b => !b.done), true); mark(); }],
    [n.archived ? 'unarchive' : 'archive', n.archived ? tr('Aus dem Archiv holen') : tr('Archivieren'), async () => { await save(); if (E.id) { const id = E.id; await setNote({ archived: !n.archived }); E.touched = false; await closeEditor(true); if (n.archived) toast(tr('Archiviert'), tr('Rückgängig'), () => undoTrash([id], {})); } }],
    ['trash', n.owner === S.uid ? tr('In den Papierkorb') : tr('Aus meiner Liste entfernen'), async () => { await save(); if (E.id) { const id = E.id, own = n.owner === S.uid; await api('PATCH', 'notes/' + id, { trashed: true }).catch(fail); E.touched = false; E.dirty = false; await closeEditor(true); if (own) toast(tr('In den Papierkorb gelegt'), tr('Rückgängig'), () => undoTrash([id], { trashed: true })); } else closeEditor(true); }]]);
}
/**
 * EN: Blocks as plain text for copying and sending.
 * DE: Absätze als reiner Text zum Kopieren und Senden.
 * FR: Blocs en texte brut pour copier et envoyer.
 */
function textOf(bl) { let i = 0; return bl.map(b => { i = b.t === 'n' ? i + 1 : 0; if (b.t === 'img') return ''; const d = el('div'); d.append(safe((b.h || '').replace(/<br>/g, '\n'))); return '  '.repeat(b.in || 0) + (b.t === 'k' ? (b.done ? '☑ ' : '☐ ') : b.t === 'l' ? '• ' : b.t === 'n' ? i + '. ' : '') + d.textContent; }).join('\n').trim(); }

// ---------- EN: Pictures | DE: Bilder | FR: Images
/**
 * EN: Reduces pictures to at most 1800 pixels.
 * DE: Verkleinert Bilder auf höchstens 1800 Punkte.
 * FR: Réduit les images à 1800 pixels au plus.
 */
async function shrink(file) {
  const bmp = await createImageBitmap(file, { imageOrientation: 'from-image' }).catch(() => createImageBitmap(file))   /* old WebView | alte WebView | ancienne WebView */, k = Math.min(1, 1800 / Math.max(bmp.width, bmp.height));
  if (k === 1 && file.size < 700000 && /^image\/(png|jpeg|webp|gif)$/.test(file.type)) return file;
  const c = document.createElement('canvas'); c.width = Math.round(bmp.width * k); c.height = Math.round(bmp.height * k); const g = c.getContext('2d'); g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height); g.drawImage(bmp, 0, 0, c.width, c.height);
  return new Promise((r, j) => c.toBlob(b => b ? r(b) : j(new Error(tr('Bild nicht lesbar'))), 'image/jpeg', 0.86));
}
async function upload(file) { let b; try { b = await shrink(file); } catch (e) { throw new Error(tr('Dieses Bild kann nicht gelesen werden')); } return (await api('POST', 'images', b, true)).image; }
/**
 * EN: Uploads pictures and inserts them at the cursor.
 * DE: Lädt Bilder hoch und fügt sie an der Schreibstelle ein.
 * FR: Envoie des images et les insère au curseur.
 */
async function addImages(files) { for (const f of files) try { const id = await upload(f); if (E.ed) E.ed.insertImage(id); } catch (e) { fail(e); } }
/**
 * EN: Size, alignment and removal of a picture.
 * DE: Größe, Ausrichtung und Entfernen eines Bildes.
 * FR: Taille, alignement et suppression d'une image.
 */
function imageMenu(b) {
  const set = w => () => E.ed.act(() => { const i = b.querySelector('img'); if (w) { b.dataset.w = w; i.style.width = w + '%'; } else { delete b.dataset.w; i.style.width = ''; } });
  const al = b.dataset.al;
  menu(tr('Bild'), [['image', tr('Klein'), set(30)], ['image', tr('Mittel'), set(60)], ['image', tr('Volle Breite'), set(100)], ['align', al === 'c' ? tr('Links ausrichten') : tr('Mittig ausrichten'), () => E.ed.act(() => { if (al === 'c') delete b.dataset.al; else b.dataset.al = 'c'; })], ['trash', tr('Bild entfernen'), () => E.ed.act(() => b.remove())]]);
}
/**
 * EN: Android: pictures from choice or camera, stored under a one-time name.
 * DE: Android: Bilder aus Auswahl oder Kamera, abgelegt unter einem Einmal-Namen.
 * FR: Android : images choisies ou prises, sous un nom à usage unique.
 */
window.androidImages = async names => { for (const n of names) try { const r = await fetch('/api/v1/images/' + n); if (!r.ok) throw new Error(tr('Bild nicht lesbar')); await addImages([await r.blob()]); if (E.lock) await ui('image/drop', { id: n }); } catch (e) { fail(e); } };
/**
 * EN: Shared from another app: new note.
 * DE: Aus einer anderen App geteilt: neue Notiz.
 * FR: Partagé depuis une autre application : nouvelle note.
 */
window.androidShared = async () => {
  if (!window.Android) return; const j = JSON.parse(Android.shared() || 'null'); if (!j) return;
  while (dialogs.length) dialogs[dialogs.length - 1].close();
  if (j.ics) return icsTake(j.ics, j.name);
  await openNote(null); $('title').value = j.title || ''; if (j.title) mark();
  if (j.text) { E.ed.root.focus({ preventScroll: true }); E.ed.setCaret([0, 0]); E.ed.insertText(j.text); }
  if (j.error) toast(tr(j.error));
  await window.androidImages(j.images || []); await save(); E.ed.root.blur(); $('title').blur(); toast(tr('Als neue Notiz gespeichert'));
};
/**
 * EN: Back key; false = the app may close.
 * DE: Zurück-Taste; false = App darf schließen.
 * FR: Touche retour ; false = l'application peut se fermer.
 */
window.onBack = () => {
  if (Spell.close()) return true;
  if (dialogs.length) dialogs[dialogs.length - 1].close(); else if ($('app').classList.contains('nav')) $('app').classList.remove('nav'); else if ($('pal') && !$('pal').hidden) hidePal(); else if (E.open) finish(); else if (S.sel.size) clearSel();
  else if ($('q').value) { $('q').value = ''; refresh(); } else if (S.view !== 'notes' || S.label) { S.view = 'notes'; S.label = ''; drawSide(); refresh(); } else return false;
  return true;
};
/** EN: opened from a notification. DE: aus einer Benachrichtigung geöffnet. FR: ouvert depuis une notification. */
window.androidNote = () => { const id = window.Android && Android.note(); if (id) showNote(id); };
function showNote(id) { while (dialogs.length) dialogs[dialogs.length - 1].close(); openNote(id); }
if (window.Desktop) Desktop.onopen(id => showNote(id));
window.flush = () => { save(); };
window.insets = (t, b) => { document.documentElement.style.setProperty('--sat', t + 'px'); document.documentElement.style.setProperty('--sab', b + 'px'); };

// ---------- EN: Start | DE: Start | FR: Démarrage
/**
 * EN: Waits for changes in the core and redraws.
 * DE: Wartet auf Änderungen im Kern und zeichnet neu.
 * FR: Attend les changements du noyau et redessine.
 */
async function watch() {
  for (;;) try { const r = await api('GET', 'changes?since=' + S.seq); if (r.seq !== S.seq) { S.seq = r.seq; await loadState(); S.seq = Math.max(S.seq, r.seq); await refresh(); await remote(); } } catch (e) { await new Promise(r => setTimeout(r, 1500)); }
}
$('menu').append(icon('menu')); $('sicon').append(icon('search')); $('syncbtn').append(icon('sync')); $('fab').append(icon('plus')); $('printbtn').append(icon('print'));
$('menu').onclick = () => $('app').classList.add('nav'); $('shade').onclick = () => $('app').classList.remove('nav');
$('fab').onclick = plus;
$('viewbtn').onclick = () => { saveSettings({ view: ((+S.settings.view || 2) % 3) + 1 }); drawList(); toast(LAYOUT[+S.settings.view][1]); };
$('printbtn').onclick = () => S.list.length ? printDialog(S.list.map(n => n.id)) : toast(tr('Keine Notizen zum Drucken'));
$('syncbtn').onclick = async () => { if (!S.peers.length) return modeOpen() ? modeDialog() : adminDialog(); $('syncbtn').classList.add('busy'); try { const r = await ui('sync'); await loadState(); toast(!r.wlan ? tr('Abgleich nur im WLAN') : r.reached ? tr('Abgeglichen mit {0}', S.peers.filter(p => p.online).map(p => p.name).join(', ')) : tr('Kein Gerät erreichbar')); } catch (e) { fail(e); } $('syncbtn').classList.remove('busy'); };
let qT; $('q').addEventListener('input', () => { clearTimeout(qT); qT = setTimeout(() => refresh().catch(fail), 150); });
document.addEventListener('keydown', e => {
  if (e.key === 'Escape') { if (window.onBack()) e.preventDefault(); return; }
  if (e.key === 'Tab' && dialogs.length) { const f = [...dialogs[dialogs.length - 1].box.querySelectorAll('button, input, select, a[href]')].filter(x => !x.disabled && x.offsetParent), i = f.indexOf(document.activeElement); if (f.length && (i < 0 || (e.shiftKey ? i === 0 : i === f.length - 1))) { e.preventDefault(); f[e.shiftKey ? f.length - 1 : 0].focus(); } return; }
  if (!e.ctrlKey || dialogs.length) return; const k = e.key.toLowerCase();
  if (k === 'n') { e.preventDefault(); openNote(null, true); } if (k === 'f') { e.preventDefault(); $('q').focus(); } if (k === 's') { e.preventDefault(); save(); }
  if (k === 'p' && S.env.linux) { e.preventDefault(); if (E.id) save().then(() => printDialog([E.id])); else $('printbtn').click(); }
});
matchMedia('(prefers-color-scheme: dark)').addEventListener('change', applySettings);
document.addEventListener('visibilitychange', () => { if (document.hidden) save(); else ui('sync').catch(() => 0); });
window.addEventListener('pagehide', () => save());
(async () => {
  await loadState(); S.seq = S.seqState; noEditor(); await refresh(); watch();
  if (!S.uname) welcome(); else { await window.androidShared(); window.androidNote(); if (!E.open && !dialogs.length && modeOpen()) modeDialog(); }
})().catch(fail);
