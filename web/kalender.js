'use strict';
/*
 * EN: Calendar: week, month and year, import and export of .ics files, invitations. Files are read and written by Ics.java.
 * DE: Kalender: Woche, Monat und Jahr, Einlesen und Ausgeben von .ics-Dateien, Einladungen. Dateien liest und schreibt Ics.java.
 * FR: Agenda : semaine, mois et année, import et export de fichiers .ics, invitations. Ics.java lit et écrit les fichiers.
 */
const STAT = { ACCEPTED: tr('Zugesagt'), TENTATIVE: tr('Vielleicht'), DECLINED: tr('Abgesagt'), '': tr('Noch keine Antwort') };
const day0 = t => { const d = new Date(t); d.setHours(0, 0, 0, 0); return d; };
const addD = (t, n) => { const d = new Date(t); d.setDate(d.getDate() + n); return d; };
const monday = t => { const d = day0(t); return addD(d, -((d.getDay() + 6) % 7)); };
const fmtD = (o, t) => new Intl.DateTimeFormat(LANG.code, o).format(t);
/** EN: ISO week number. DE: Kalenderwoche nach ISO. FR: numéro de semaine ISO. */
function weekNo(t) { const d = addD(monday(t), 3), a = monday(new Date(d.getFullYear(), 0, 4)); return 1 + Math.round((monday(d) - a) / 6048e5); }
/** EN: date number k of a repetition, as in Reminders.nth. DE: Termin Nummer k einer Wiederholung, wie Reminders.nth. FR: date numéro k d'une répétition, comme Reminders.nth. */
function nth(n, k) {
  const d = new Date(n.due), e = k * (n.every || 1), q = d.getDate();
  if (n.repeat === 'day' || n.repeat === 'week') { d.setDate(q + e * (n.repeat === 'week' ? 7 : 1)); return +d; }
  d.setDate(1); d.setMonth(d.getMonth() + (n.repeat === 'year' ? 12 * e : e)); d.setDate(Math.min(q, new Date(d.getFullYear(), d.getMonth() + 1, 0).getDate())); return +d;
}
/**
 * EN: All dates that touch the time from a to b, sorted, all-day ones first.
 * DE: Alle Termine, die die Zeit von a bis b berühren, sortiert, ganztägige zuerst.
 * FR: Toutes les dates qui touchent la période de a à b, triées, journées entières d'abord.
 */
function dates(list, a, b) {
  const r = [];
  for (const n of list) {
    const len = n.end > n.due ? n.end - n.due : 0, put = s => { const e = len ? s + len : n.allday ? +addD(s, 1) : s; if (s < b && (e > a || s >= a)) r.push({ n, s, e }); };
    if (!n.repeat) { put(n.due); continue; }
    const unit = { day: 25, week: 169, month: 745, year: 8785 }[n.repeat] * 36e5 * (n.every || 1);
    for (let k = Math.max(0, Math.floor((a - len - n.due) / unit) - 1); ; k++) { const s = nth(n, k); if (s >= b || n.until && s > n.until) break; put(s); }
  }
  return r.sort((x, y) => !!y.n.allday - !!x.n.allday || x.s - y.s || (x.n.title < y.n.title ? -1 : 1));
}
const onDay = (l, d) => { const a = +d, b = +addD(d, 1); return l.filter(o => o.s < b && (o.e > a || o.s >= a)); };
const evName = n => nameOf(n) || tr('Termin');
const evTime = (o, d) => o.n.allday ? '' : d && o.s < +d ? '…' + (o.e < +addD(d, 1) ? ' – ' + fmtTime.format(o.e) : '') : fmtTime.format(o.s) + (o.e > o.s && o.e - o.s < 864e5 ? ' – ' + fmtTime.format(o.e) : '');
const evCls = n => (n.color ? '.c-' + n.color : '.c-none') + (n.dueDone || n.cancelled || n.stat === 'DECLINED' ? '.off' : '');

const Cal = { at: new Date(), wide: false };
/**
 * EN: Draws the calendar into the list.
 * DE: Zeichnet den Kalender in die Liste.
 * FR: Dessine l'agenda dans la liste.
 */
function drawCal() {
  const L = $('list'), mode = S.settings.calMode || 'month', at = Cal.at, y = at.getFullYear(), m = at.getMonth(), top = L.scrollTop, act = document.activeElement, keep = L.contains(act) ? act.dataset.f : null;
  const wide = Cal.wide = L.clientWidth > 720 * (S.settings.fsCal || 1); L.textContent = '';
  const step = k => { const d = new Date(at); if (mode === 'week') d.setDate(d.getDate() + 7 * k); else { d.setDate(1); d.setMonth(m + (mode === 'year' ? 12 * k : k)); d.setDate(Math.min(at.getDate(), new Date(d.getFullYear(), d.getMonth() + 1, 0).getDate())); } Cal.at = d; drawCal(); };
  const btn = (b, f) => { b.dataset.f = f; return b; }, set = v => { saveSettings({ calMode: v }); drawCal(); };
  const mo = monday(at), su = addD(mo, 6), title = mode === 'year' ? String(y) : mode === 'month' ? fmtD({ month: 'long', year: 'numeric' }, at) : tr('KW {0}', weekNo(at)) + ' · ' + fmtD({ day: 'numeric', month: 'short' }, mo) + ' – ' + fmtD({ day: 'numeric', month: 'short', year: 'numeric' }, su);
  L.append(el('div.calbar', {}, btn(ib('left', tr('Zurück'), () => step(-1)), 'p'), btn(ib('right', tr('Weiter'), () => step(1)), 'n'), el('b.grow', {}, title), btn(el('button.btn.sm', { onclick: () => { Cal.at = new Date(); drawCal(); } }, tr('Heute')), 'h'), btn(ib('more', tr('Kalender'), calMenu), 'm')),
    el('div.seg.calseg', {}, [['week', tr('Woche')], ['month', tr('Monat')], ['year', tr('Jahr')]].map(([v, t]) => btn(el('button.btn.sm' + (v === mode ? '.on' : ''), { onclick: () => set(v) }, t), 'v' + v))));
  if (mode === 'week') week(L, mo, wide); else if (mode === 'month') month(L, y, m, wide, btn); else year(L, y, btn, set);
  L.scrollTop = top; if (keep) { const b = L.querySelector(`[data-f="${keep}"]`); if (b) b.focus({ preventScroll: true }); }
}
/** EN: one entry as a row. DE: ein Eintrag als Zeile. FR: une entrée en ligne. */
function evRow(o, d) {
  const n = o.n, b = el('button.note.ev' + evCls(n), { type: 'button', onclick: () => openNote(n.id) }, el('span.et', {}, evTime(o, d) || tr('Ganztägig')), el('span.en', {}, evName(n), (n.place || n.cal) && el('small', {}, [n.place, n.cal].filter(Boolean).join(' · '))), n.repeat && icon('sync'), (n.guests || n.org || n.shared.length || n.owner !== S.uid) && icon('people'));
  b.dataset.id = n.id; if (E.id === n.id) b.classList.add('open'); return b;
}
const isToday = d => d.toDateString() === new Date().toDateString();
/** EN: entries of one day with "+". DE: Einträge eines Tages mit „+“. FR: entrées d'un jour avec « + ». */
function dayBox(l, d, head) {
  const x = onDay(l, d), add = ib('plus', tr('Neuer Termin'), () => { Cal.at = new Date(d); plus(); }); add.dataset.f = 'a' + +d;
  return el('section.dbox' + (isToday(d) ? '.today' : ''), {}, el('header', {}, el('b', {}, fmtD(head, d)), add), x.length ? x.map(o => evRow(o, d)) : el('p.dim', {}, tr('Keine Termine')));
}
function week(L, mo, wide) { const l = dates(S.list, +mo, +addD(mo, 7)); L.append(el('div.week' + (wide ? '.wide' : ''), {}, [0, 1, 2, 3, 4, 5, 6].map(i => dayBox(l, addD(mo, i), wide ? { weekday: 'short', day: 'numeric' } : { weekday: 'long', day: 'numeric', month: 'long' })))); }
function month(L, y, m, wide, btn) {
  const a = monday(new Date(y, m, 1)), rows = Math.ceil(((new Date(y, m, 1).getDay() + 6) % 7 + new Date(y, m + 1, 0).getDate()) / 7), l = dates(S.list, +a, +addD(a, rows * 7)), g = el('div.month'), max = wide ? 4 : 3;
  g.append(el('span.wn', {}, tr('KW')), ...[0, 1, 2, 3, 4, 5, 6].map(i => el('span.wd', {}, fmtD({ weekday: 'short' }, addD(a, i)))));
  for (let i = 0; i < rows * 7; i++) {
    const d = addD(a, i), x = onDay(l, d); if (i % 7 === 0) g.append(el('span.wn', {}, String(weekNo(d))));
    const c = btn(el('button.day' + (d.getMonth() !== m ? '.other' : '') + (isToday(d) ? '.today' : '') + (d.toDateString() === Cal.at.toDateString() ? '.on' : ''), { type: 'button', onclick: e => { const v = e.target.closest('.chip'); if (v && Cal.wide) return openNote(v.dataset.id); Cal.at = d; drawCal(); } }, el('span.dn', {}, String(d.getDate()))), 'd' + +d);
    x.slice(0, x.length > max ? max - 1 : max).forEach(o => { const s = el('span.note.chip' + evCls(o.n), { title: [evTime(o, d), evName(o.n), o.n.place].filter(Boolean).join(' ') }, wide && !o.n.allday ? el('i', {}, evTime({ n: o.n, s: o.s, e: 0 }, d) + ' ') : null, evName(o.n)); s.dataset.id = o.n.id; c.append(s); });
    if (x.length > max) c.append(el('span.rest', {}, '+' + (x.length - max + 1)));
    c.setAttribute('aria-label', fmtD({ weekday: 'long', day: 'numeric', month: 'long' }, d) + (x.length ? ': ' + x.map(o => evName(o.n)).join(', ') : '')); g.append(c);
  }
  L.append(g, dayBox(l, day0(Cal.at), { weekday: 'long', day: 'numeric', month: 'long' }));
}
function year(L, y, btn, set) {
  const l = dates(S.list, +new Date(y, 0, 1), +new Date(y + 1, 0, 1)), g = el('div.year');
  for (let m = 0; m < 12; m++) {
    const one = new Date(y, m, 1), last = new Date(y, m + 1, 0).getDate(), days = el('span.mini'), lm = l.filter(o => o.s < +new Date(y, m + 1, 1) && (o.e > +one || o.s >= +one));
    for (let i = (one.getDay() + 6) % 7; i > 0; i--) days.append(el('span'));
    for (let i = 1; i <= last; i++) { const d = new Date(y, m, i), x = onDay(lm, d), c = x.map(o => o.n.color).filter(Boolean)[0]; days.append(el('span' + (x.length ? '.note.has' + (c ? '.c-' + c : '.c-none') : '') + (isToday(d) ? '.today' : ''), { title: x.map(o => evName(o.n)).join(', ') }, String(i))); }
    g.append(btn(el('button.ym', { type: 'button', onclick: () => { Cal.at = new Date(y, m, m === new Date().getMonth() && y === new Date().getFullYear() ? new Date().getDate() : 1); set('month'); } }, el('b', {}, fmtD({ month: 'long' }, one)), days), 'y' + m));
  }
  L.append(g);
}
let calT; window.addEventListener('resize', () => { clearTimeout(calT); calT = setTimeout(() => { if (S.view === 'cal' && !$('q').value) drawCal(); }, 150); });

// ---------- EN: Calendars: import, export, manage | DE: Kalender: einlesen, ausgeben, verwalten | FR: Agendas : importer, exporter, gérer
const calMenu = () => menu(tr('Kalender'), [['save', tr('Kalenderdatei einlesen'), pickIcs], ['send', tr('Kalender ausgeben'), exportDialog], ['cal', tr('Kalender verwalten'), manageDialog], ['size', tr('Schriftgröße'), () => dialog(tr('Schriftgröße'), el('div', {}, fontSteps()))]]);
/** EN: names of the imported calendars with number and colour. DE: Namen der eingelesenen Kalender mit Anzahl und Farbe. FR: noms des agendas importés avec nombre et couleur. */
async function calendars() { const r = await api('GET', 'notes?view=due'), m = new Map(); for (const n of r.notes) if (n.cal) { const c = m.get(n.cal) || { name: n.cal, count: 0, color: n.color, shared: n.shared, own: n.owner === S.uid }; c.count++; m.set(n.cal, c); } return [...m.values()].sort((a, b) => a.name.localeCompare(b.name)); }
function pickIcs() {
  if (window.Android) return Android.pickIcs();
  const f = el('input', { type: 'file', accept: '.ics,.ical,.ifb,text/calendar', onchange: () => { if (f.files[0]) icsTake(f.files[0], f.files[0].name); } }); f.click();
}
const leadList = (day, cur) => { const l = day ? [[-480, tr('Am selben Tag um 8 Uhr')], [360, tr('Am Vorabend um 18 Uhr')], [900, tr('Am Tag vorher um 9 Uhr')], [1800, tr('Zwei Tage vorher um 18 Uhr')]] : [[0, tr('Zum Termin')], ...[5, 10, 15, 30, 60, 120, 1440, 2880, 10080].map(m => [m, span(m)])]; if (cur != null && !l.some(x => x[0] === cur)) l.push([cur, span(Math.abs(cur))]); return [['x', tr('Keine Erinnerung')], ...l]; };
const options = (list, cur) => list.map(([v, t]) => el('option', { value: v, selected: String(v) === String(cur) }, t));
const swatchPick = (cur, none) => { const box = el('div'), draw = () => { box.replaceChildren(swatches(box.color, v => { box.color = v; draw(); })); }; box.color = cur; draw(); if (none) box.append(el('p.dim', {}, none)); return box; };
const when = e => e.allday ? fmtD({ weekday: 'short', day: '2-digit', month: '2-digit', year: 'numeric' }, e.due) + (e.end ? ' – ' + fmtD({ day: '2-digit', month: '2-digit', year: 'numeric' }, addD(e.end, -1)) : '') : fmtD({ weekday: 'short' }, e.due) + ' ' + fmtFull(e.due) + (e.end ? ' – ' + (day0(e.end) - day0(e.due) === 0 ? fmtTime.format(e.end) : fmtFull(e.end)) : '');

/**
 * EN: A calendar file arrived (chosen, opened or shared): import, answer an invitation, or take over a reply or cancellation.
 * DE: Eine Kalenderdatei ist da (gewählt, geöffnet oder geteilt): einlesen, Einladung beantworten, Antwort oder Absage übernehmen.
 * FR: Un fichier d'agenda est arrivé (choisi, ouvert ou partagé) : importer, répondre à une invitation, reprendre une réponse ou annulation.
 */
async function icsTake(data, name) {
  let f; try { f = await api('POST', '/ui/ics/look', data, true); } catch (e) { return fail(e); }
  if (!f.count) return toast(tr('Kein Termin in der Datei'));
  const e = f.events[0], own = e.org && S.settings.mail && e.org.mail.toLowerCase() === S.settings.mail.toLowerCase(), run = async b => { try { const r = await ui('ics/message', Object.assign({ text: f.text }, b)); await refresh(); return r; } catch (x) { fail(x); } };
  if (f.method === 'REPLY' && e.guests) {
    const g = e.guests[0]; if (await ask(tr('Antwort auf Einladung'), (g.name || g.mail) + ': ' + (STAT[g.stat] || g.stat) + '\n' + (f.known ? evName(f.known) : e.title) + ', ' + when(e), tr('Übernehmen'))) { const r = await run({}); if (r) { await closeEditor(true); openNote(r.id); } } return;
  }
  if (f.method === 'CANCEL') { if (await ask(tr('Termin abgesagt'), tr('{0} hat diesen Termin abgesagt:', e.org ? e.org.name || e.org.mail : '?') + '\n' + e.title + ', ' + when(e), tr('Übernehmen'))) { const r = await run({}); if (r) { await closeEditor(true); openNote(r.id); } } return; }
  if (f.method === 'REQUEST' && e.org && !own) return answerDialog(f, run);
  importDialog(f, name);
}
const evText = (e, f) => el('div.evinfo', {}, el('b', {}, e.title || tr('Termin')), el('span', {}, when(e) + (e.repeat ? ' · ' + repeatText(e) : '') + (f.count > 1 ? ' · ' + tr('{0} Termine', f.count) : '')), e.place && el('span', {}, e.place), e.text && el('p.dim', {}, e.text.slice(0, 400)));
/** EN: invitation from outside. DE: Einladung von außen. FR: invitation de l'extérieur. */
function answerDialog(f, run) {
  const e = f.events[0], org = e.org.name || e.org.mail, gs = (e.guests || []).filter(g => g.mail.toLowerCase() !== e.org.mail.toLowerCase()), mine = gs.find(g => S.settings.mail && g.mail.toLowerCase() === S.settings.mail.toLowerCase()) || (gs.length === 1 ? gs[0] : null);
  const me = gs.length ? el('select', {}, options([...(mine ? [] : [['', tr('Bitte wählen')]]), ...gs.map(g => [g.mail, (g.name ? g.name + ' – ' : '') + g.mail])], mine ? mine.mail : '')) : el('input', { type: 'email', value: S.settings.mail || '' }), back = el('input', { type: 'checkbox', checked: true });
  const go = stat => async () => {
    if (!me.value.trim()) return toast(tr('Bitte zuerst wählen, wer du bist'));
    const r = await run({ stat, mail: me.value.trim() }); if (!r) return; c(); if (!S.settings.mail) saveSettings({ mail: me.value.trim() });
    toast(tr('Im Kalender eingetragen')); if (back.checked) sendIcs(r.ics, 'antwort.ics', [r.mail], STAT[stat] + ': ' + e.title, STAT[stat] + ': ' + e.title + '\n' + when(e));
  };
  const c = dialog(tr('Einladung von {0}', org), el('div', {}, f.known && el('p.dim', {}, tr('Dieser Termin steht schon im Kalender und wird aktualisiert.')), evText(e, f), el('label.f', {}, tr('Ich bin'), me), el('label.chk', {}, back, tr('Antwort an {0} schicken', org)),
    el('div.act', {}, el('button.btn', { onclick: go('DECLINED') }, tr('Absagen')), el('button.btn', { onclick: go('TENTATIVE') }, tr('Vielleicht')), el('button.btn.main', { onclick: go('ACCEPTED') }, tr('Zusagen')))));
}
/** EN: import with name, colour and reminder. DE: Einlesen mit Name, Farbe und Erinnerung. FR: import avec nom, couleur et rappel. */
async function importDialog(f, file) {
  const cals = await calendars().catch(() => []), days = f.alldays * 2 >= f.count, known = f.known && f.known.cal, few = f.count < 4 && !f.name;
  const name = el('input', { maxLength: 60, value: known || (few ? '' : f.name || String(file || '').replace(/\.\w+$/, '')), placeholder: tr('Eigene Termine') }), id = 'cals', col = swatchPick('', tr('„–“ übernimmt die Farben der Datei.'));
  name.setAttribute('list', id); const lead = el('select', {}, options([...(f.alarms ? [['file', tr('Wie in der Datei')]] : []), ...leadList(days)], f.alarms ? 'file' : 'x')), pick = new Set();
  const c = dialog(tr('Kalenderdatei einlesen'), el('form', { onsubmit: async ev => { ev.preventDefault(); const b = ev.target.querySelector('.main'); b.disabled = true; try {
    const o = { text: f.text, cal: name.value.trim(), color: col.color }; if (lead.value === 'file') o.keepLead = true; else if (lead.value === 'x') o.silent = true; else o.lead = +lead.value; if (pick.size) o.shared = [...pick];
    const r = await ui('ics/load', o); c(); S.view = 'cal'; S.label = ''; $('q').value = ''; if (f.count === 1 || f.from > +addD(new Date(), 31)) Cal.at = new Date(f.from); drawSide(); await refresh(); if (!o.silent && window.Android) Android.askNotify();
    toast(tr('Neu: {0}, geändert: {1}, schon da: {2}', r.added, r.changed, r.unchanged) + (r.bad ? ', ' + tr('nicht lesbar: {0}', r.bad) : '')); } catch (x) { b.disabled = false; fail(x); } } },
  el('p', {}, el('b', {}, tr('{0} Termine', f.count)), ' · ' + fmtD({ day: '2-digit', month: '2-digit', year: 'numeric' }, f.from) + (f.to > f.from ? ' – ' + fmtD({ day: '2-digit', month: '2-digit', year: 'numeric' }, f.to) : '')), f.bad ? el('p.err', {}, tr('nicht lesbar: {0}', f.bad)) : null,
  el('ul.evs', {}, f.events.map(e => el('li', {}, e.title + ', ' + when(e))), f.count > f.events.length ? el('li', {}, '…') : null),
  el('label.f', {}, tr('In diesen Kalender'), name), el('datalist', { id }, cals.map(x => el('option', { value: x.name }))), el('p.dim', {}, tr('Zum Beispiel „Müllabfuhr“ oder „Feiertage“. Leer lassen: zu den eigenen Terminen. Einträge mit Kalendernamen stehen nicht zwischen den Notizen.')),
  el('label.f', {}, tr('Erinnern (vorher)'), lead), el('h3', {}, tr('Farbe')), col, S.contacts.length ? [el('h3', {}, tr('Teilen mit')), contactChecks(pick)] : null, el('div.act', {}, el('button.btn.main', {}, tr('Einlesen')))));
}
/** EN: hands a file over: share menu on Android, download elsewhere. DE: gibt eine Datei weiter: Teilen-Menü bei Android, sonst Herunterladen. FR: transmet un fichier : menu de partage sur Android, sinon téléchargement. */
function saveFile(ics, file) { const u = URL.createObjectURL(new Blob([ics], { type: 'text/calendar' })), a = el('a', { href: u, download: file }); document.body.append(a); a.click(); a.remove(); setTimeout(() => URL.revokeObjectURL(u), 60000); }
function sendIcs(ics, file, mails, subject, text) {
  if (window.Android) return Android.sendIcs(ics, file, mails.join(','), subject, text);
  const to = mails.map(encodeURIComponent).join(',').replace(/%40/g, '@');
  dialog(tr('Verschicken'), el('div', {}, el('p', {}, tr('Zuerst die Datei herunterladen, dann an die E-Mail anhängen. Das Mailprogramm des Empfängers erkennt sie als Termin.')), mails.length ? el('p.dim', {}, mails.join(', ')) : null,
    el('div.act', {}, el('a.btn', { href: 'mailto:' + to + '?subject=' + encodeURIComponent(subject) + '&body=' + encodeURIComponent(text) }, icon('send'), tr('E-Mail schreiben')), el('button.btn.main', { onclick: () => saveFile(ics, file) }, icon('save'), tr('Herunterladen')))));
}
async function exportDialog() {
  let cals; try { cals = await calendars(); } catch (e) { return fail(e); }
  const sel = el('select', {}, options([['*', tr('Alle Termine')], ['', tr('Eigene Termine')], ...cals.map(c => ['=' + c.name, c.name + ' (' + c.count + ')'])], '*'));
  const get = async fn => { try { const v = sel.value, r = await fetch('/api/v1/calendar.ics' + (v === '*' ? '' : '?cal=' + encodeURIComponent(v.slice(1))), { headers: { 'X-Notizen': '1' } }); if (!r.ok) throw new Error(tr('Fehler') + ' ' + r.status); c(); fn(await r.text(), (v.length > 1 ? v.slice(1).replace(/[^\wäöüÄÖÜß-]+/g, '_') : 'kalender') + '.ics'); } catch (e) { fail(e); } };
  const c = dialog(tr('Kalender ausgeben'), el('div', {}, el('label.f', {}, tr('Welche Termine?'), sel), el('p.dim', {}, tr('Die Datei (.ics) lässt sich in jedem Kalenderprogramm einlesen.')), el('div.act', {}, window.Android && el('button.btn', { onclick: () => get((t, f) => Android.sendIcs(t, f, '', tr('Kalender'), '')) }, icon('send'), tr('Senden')), el('button.btn.main', { onclick: () => get((t, f) => window.Android ? Android.saveIcs(t, f) : saveFile(t, f)) }, icon('save'), tr('Speichern')))));
}
function manageDialog() {
  const box = el('div'), draw = async () => { let l; try { l = await calendars(); } catch (e) { return fail(e); }
    box.replaceChildren(...(l.length ? l.map(c => el('div.item', {}, el('span.note.dot' + (c.color ? '.c-' + c.color : '.c-none')), el('div', {}, c.name, el('small', {}, tr('{0} Termine', c.count))), ib('pen', tr('{0} ändern', c.name), () => edit(c)), ib('trash', tr('{0} entfernen', c.name), async () => { if (await ask(tr('{0} entfernen?', c.name), tr('Alle {0} Einträge dieses Kalenders werden auf allen Geräten gelöscht.', c.count), tr('Entfernen'), tr('Abbrechen'), true)) { try { await ui('cal/remove', { cal: c.name }); refresh(); draw(); } catch (e) { fail(e); } } }))) : [el('p.dim', {}, tr('Noch kein Kalender eingelesen.'))]),
      el('div.act', {}, el('button.btn.main', { onclick: () => { close(); pickIcs(); } }, icon('plus'), tr('Kalenderdatei einlesen')))); };
  const edit = c => {
    const name = el('input', { value: c.name, maxLength: 60, required: true }), col = swatchPick(c.color), lead = el('select', {}, options([['', tr('Nicht ändern')], ...leadList(true), ...leadList(false).slice(1)], '')), pick = new Set(c.shared);
    const k = dialog(c.name, el('form', { onsubmit: async e => { e.preventDefault(); if (!name.value.trim()) return; const f = { cal: name.value.trim() }; if (col.color !== c.color) f.color = col.color; if (lead.value === 'x') f.silent = true; else if (lead.value) { f.silent = false; f.lead = +lead.value; } if (S.contacts.length && c.own) f.shared = [...pick]; try { await ui('cal/edit', { cal: c.name, fields: f }); k(); refresh(); draw(); } catch (x) { fail(x); } } },
      el('label.f', {}, tr('Name'), name), el('h3', {}, tr('Farbe')), col, el('label.f', {}, tr('Erinnern (vorher)'), lead), S.contacts.length && c.own ? [el('h3', {}, tr('Teilen mit')), contactChecks(pick)] : null, el('div.act', {}, el('button.btn.main', {}, tr('Speichern')))));
  };
  const close = dialog(tr('Kalender verwalten'), box); draw();
}

// ---------- EN: Inviting | DE: Einladen | FR: Inviter
/** EN: "Name <a@b.de>" or plain addresses. DE: „Name <a@b.de>“ oder nur Adressen. FR: « Nom <a@b.fr> » ou adresses seules. */
function readGuests(t) { return t.split(/[\n,;]+/).map(x => x.trim()).filter(Boolean).map(x => { const m = /^(.*?)<?([^\s<>@]+@[^\s<>@]+)>?$/.exec(x); if (!m) throw new Error(tr('Keine gültige E-Mail-Adresse: {0}', x)); return { name: m[1].trim().replace(/^"|"$/g, ''), mail: m[2] }; }); }
async function inviteDialog() {
  await save(); const n = E.note, id = E.id; if (!id || !n.due) return toast(tr('Bitte zuerst einen Termin eintragen'));
  if (n.org) return toast(tr('Nur wer eingeladen hat, kann weitere Gäste einladen'));
  const own = n.owner === S.uid, pick = new Set(n.shared), was = n.guests || [], list = el('textarea', { id: 'guests', rows: 3, value: was.map(g => g.name ? g.name + ' <' + g.mail + '>' : g.mail).join('\n'), placeholder: 'anna@example.org' }), mail = el('input', { type: 'email', value: S.settings.mail || '', autocomplete: 'email' });
  const send = cancel => async () => {
    let g; try { g = readGuests(list.value); } catch (e) { return fail(e); }
    if (g.length && !mail.value.trim()) { mail.focus(); return toast(tr('Bitte auch deine eigene E-Mail-Adresse eingeben')); }
    try {
      if (own && S.contacts.length) await api('PATCH', 'notes/' + id, { shared: [...pick] });
      const r = await ui('ics/invite', { id, guests: cancel ? undefined : g, mail: mail.value.trim(), cancel }); if (mail.value.trim() !== (S.settings.mail || '')) saveSettings({ mail: mail.value.trim() });
      c(); if (E.id === id) { Object.assign(E.note, r.note); E.touched = false; drawDue(); editInfo(); } refresh();
      const t = evName(r.note), s = cancel ? tr('Abgesagt: {0}', t) : g.length ? tr('Einladung: {0}', t) : t; sendIcs(r.ics, cancel ? 'absage.ics' : 'einladung.ics', r.mails, s, s + '\n' + when(r.note) + (r.note.place ? '\n' + r.note.place : ''));
    } catch (e) { fail(e); }
  };
  const home = async () => { try { const r = await api('PATCH', 'notes/' + id, { shared: [...pick] }); c(); if (E.id === id) { E.note.shared = r.shared; E.touched = false; drawDue(); editInfo(); } refresh(); toast(pick.size ? tr('Eingeladen: {0}', [...pick].map(S.userName).join(', ')) : tr('Gespeichert')); } catch (e) { fail(e); } };
  const c = dialog(tr('Jemanden einladen'), el('div', {}, own && S.contacts.length ? [el('h3', {}, tr('Im Haus (über die App)')), contactChecks(pick), el('div.act', {}, el('button.btn', { onclick: home }, tr('Im Haus einladen')))] : null,
    el('h3', {}, tr('Andere (E-Mail, Messenger)')), el('label.f', {}, tr('E-Mail-Adressen der Gäste, eine je Zeile'), list), window.Android && el('button.btn.sm', { type: 'button', onclick: () => Android.pickMail() }, icon('user'), tr('Aus den Kontakten')), el('label.f', {}, tr('Deine E-Mail-Adresse (für die Antworten)'), mail),
    el('p.dim', {}, tr('Die Einladung geht als Kalenderdatei über „Teilen“ an dein Mailprogramm. Kommt eine Antwort, deren Anhang mit Notizen öffnen, dann steht hier, wer zugesagt hat. Ohne Adressen wird nur der Termin verschickt, z. B. an einen Messenger.')),
    el('div.act', {}, was.length ? el('button.btn.del', { onclick: send(true) }, tr('Allen absagen')) : null, el('button.btn.main', { onclick: send(false) }, icon('send'), tr('Verschicken')))));
}
window.androidMail = (name, mail) => { const g = $('guests'); if (g) g.value = (g.value.trim() ? g.value.trim() + '\n' : '') + (name && name !== mail ? name.replace(/[,;<>\n]/g, ' ').trim() + ' <' + mail + '>' : mail); };
/** EN: guests, organiser and answers below the appointment. DE: Gäste, Einladender und Antworten unter dem Termin. FR: invités, organisateur et réponses sous le rendez-vous. */
function drawGuests(d, n) {
  const st = (name, s) => el('span.guest.s-' + (s || 'NONE'), {}, name + ': ' + (STAT[s] || STAT[''])), rs = n.rsvp || {};
  if (n.cancelled) d.append(el('span.warn', {}, tr('Termin abgesagt')));
  if (n.org) d.append(el('div.guests', {}, el('span', {}, tr('Einladung von {0}', n.org.name || n.org.mail)), n.stat && el('span.guest.s-' + n.stat, {}, STAT[n.stat])));
  const l = [...(n.guests && !n.org ? n.guests.map(g => st(g.name || g.mail, g.stat)) : []), ...[n.owner, ...n.shared].filter(u => u !== n.owner && (u !== S.uid || rs[u])).map(u => st(S.userName(u), rs[u]))];
  if (l.length) d.append(el('div.guests', {}, l));
  if (n.owner !== S.uid && !n.trashed) d.append(el('div.guests', {}, el('span', {}, tr('Kommst du?')), [['ACCEPTED', tr('Zusagen')], ['TENTATIVE', tr('Vielleicht')], ['DECLINED', tr('Absagen')]].map(([s, t]) => el('button.btn.sm' + (rs[S.uid] === s ? '.main' : ''), { type: 'button', onclick: async () => { const id = E.id; try { const r = await api('PATCH', 'notes/' + id, { answer: s }); if (E.id === id) { Object.assign(E.note, { rsvp: r.rsvp }); drawDue(); } } catch (e) { fail(e); } } }, t))));
}

/** EN: font size of list and calendar in steps. DE: Schriftgröße von Liste und Kalender in Stufen. FR: taille du texte de la liste et de l'agenda par paliers. */
function fontSteps() {
  return [['fsList', tr('Schriftgröße der Notizliste')], ['fsCal', tr('Schriftgröße im Kalender')]].map(([k, t]) => {
    let f = S.settings[k] || 1, t0; const v = el('b.pct'), ex = el('div.fsex', {}, tr('So groß wird die Schrift')), draw = () => { v.textContent = Math.round(f * 100) + ' %'; ex.style.fontSize = f + 'em'; };
    // EN: save only after the last tap, otherwise an older state could win | DE: erst nach dem letzten Tippen speichern, sonst könnte ein älterer Stand gewinnen | FR: n'enregistrer qu'après le dernier appui, sinon un ancien état pourrait l'emporter
    const go = s => () => { const x = Math.round((f + s) * 10) / 10; if (x < 0.6 || x > 2.5) return; f = x; draw(); clearTimeout(t0); t0 = setTimeout(() => saveSettings({ [k]: f }).then(drawList), 350); }; draw();
    return el('div', {}, el('h3', {}, t), el('div.steps', {}, el('button.btn', { type: 'button', ariaLabel: tr('Kleiner'), onclick: go(-0.1) }, 'A−'), v, el('button.btn', { type: 'button', ariaLabel: tr('Größer'), onclick: go(0.1) }, 'A+')), ex);
  });
}
