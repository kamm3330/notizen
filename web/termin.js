'use strict';
/*
 * EN: Appointment with reminder, and taking a photo with the webcam. The ringing itself is done by Reminders.java.
 * DE: Termin mit Erinnerung und Foto mit der Webcam. Das Klingeln selbst übernimmt Reminders.java.
 * FR: Rendez-vous avec rappel et photo avec la webcam. La sonnerie elle-même est gérée par Reminders.java.
 */
/** EN: "today, 18:00". DE: „heute, 18:00“. FR : « aujourd'hui, 18:00 ». */
function fmtDue(t) {
  const day = x => { const d = new Date(x); return Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / 864e5; }, k = day(t) - day(Date.now());
  return (Math.abs(k) < 2 ? new Intl.RelativeTimeFormat(LANG.code, { numeric: 'auto' }).format(k, 'day') : (new Date(t).getFullYear() === new Date().getFullYear() ? fmtDay : fmtYear).format(t)) + ', ' + fmtTime.format(t);
}
const dueChip = n => n.due ? el('span.due' + (n.dueDone ? '.done' : n.due < Date.now() ? '.late' : ''), { title: fmtFull(n.due) }, icon(n.dueDone ? 'check' : 'bell'), fmtDue(n.due)) : null;
const REPEAT = { '': 'Einmalig', day: 'Täglich', week: 'Wöchentlich', month: 'Monatlich', year: 'Jährlich' };
const span = m => { const [v, unit] = m % 1440 === 0 ? [m / 1440, 'day'] : m % 60 === 0 ? [m / 60, 'hour'] : [m, 'minute']; return new Intl.NumberFormat(LANG.code, { style: 'unit', unit, unitDisplay: 'long' }).format(v); };

/**
 * EN: Date, time, lead and repetition. A note without title also gets a title field, so an appointment needs no text first.
 * DE: Datum, Uhrzeit, Vorlauf und Wiederholung. Ohne Titel gibt es auch ein Titelfeld, ein Termin braucht also vorher keinen Text.
 * FR: Date, heure, avance et répétition. Sans titre, un champ titre s'ajoute : un rendez-vous n'exige pas de texte au préalable.
 */
async function dueDialog() {
  await save(); if (!E.open) return;
  const n = E.note, what = $('title').value.trim() ? null : el('input', { maxLength: 200, placeholder: tr('z. B. Zahnarzt'), autocomplete: 'off' }), p2 = x => String(x).padStart(2, '0'), iso = d => d.getFullYear() + '-' + p2(d.getMonth() + 1) + '-' + p2(d.getDate()), hm = d => p2(d.getHours()) + ':' + p2(d.getMinutes());
  const at = (days, h) => { const d = new Date(); d.setDate(d.getDate() + days); d.setHours(h, 0, 0, 0); return d; };
  const first = n.due ? new Date(n.due) : new Date().getHours() < 17 ? at(0, 18) : at(1, 9);
  const day = el('input', { type: 'date', value: iso(first), required: true }), time = el('input', { type: 'time', value: hm(first), required: true });
  const opt = (list, cur) => el('select', {}, list.map(([v, t]) => el('option', { value: v, selected: String(v) === String(cur) }, t)));
  const lead = opt([[0, tr('Zum Termin')], ...[...new Set([5, 10, 15, 30, 60, 120, 1440, 2880, 10080, n.lead || 5])].sort((a, b) => a - b).map(m => [m, span(m)])], n.lead || 0), rep = opt(Object.keys(REPEAT).map(k => [k, tr(REPEAT[k])]), n.repeat || '');
  const quick = [[at(0, 18), 0], [at(1, 9), 1], [at(7, 9), 7]].filter(([d]) => d > Date.now()).map(([d]) => el('button.wide', { type: 'button', onclick: () => { day.value = iso(d); time.value = hm(d); } }, fmtDue(+d)));
  const send = async f => { c(); try {
    if (E.note !== n) return;
    if (what && f.due && (what.value.trim() || !E.id)) { $('title').value = what.value.trim() || (E.ed.get().length ? '' : tr('Termin')); mark(); }
    await save(); const id = E.id; if (!id) { toast(tr('Der Termin konnte nicht gespeichert werden')); return; }
    const r = await api('PATCH', 'notes/' + id, f); if (E.id === id) { Object.assign(E.note, { due: r.due, lead: r.lead, repeat: r.repeat, dueDone: r.dueDone, base: r.base }); drawDue(); editInfo(); } refresh(); if (f.due && window.Android) Android.askNotify(); } catch (e) { fail(e); } };
  const c = dialog(tr('Termin und Erinnerung'), el('form', { onsubmit: e => {
    e.preventDefault(); const [y, m, d] = day.value.split('-').map(Number), [h, i] = time.value.split(':').map(Number), t = +new Date(y, m - 1, d, h, i);
    if (!(t > 0)) return; if (t < Date.now() && !rep.value && t !== n.due) { toast(tr('Dieser Zeitpunkt ist schon vorbei')); return; }
    send({ due: t, lead: +lead.value, repeat: rep.value });
  } }, what && el('label.f', {}, tr('Worum geht es?'), what), el('div.sw', {}, quick), el('div.two', {}, el('label.f', {}, tr('Datum'), day), el('label.f', {}, tr('Uhrzeit'), time)), el('label.f', {}, tr('Erinnern (vorher)'), lead), el('label.f', {}, tr('Wiederholung'), rep),
  n.shared.length || n.owner !== S.uid ? el('p.dim', {}, tr('Alle, mit denen die Notiz geteilt ist, werden erinnert.')) : null,
  el('div.act', {}, n.due ? el('button.btn.del', { type: 'button', onclick: () => send({ due: 0 }) }, tr('Termin entfernen')) : null, el('button.btn.main', {}, tr('Speichern')))));
}
/**
 * EN: "+": in the list of appointments directly a new appointment, otherwise a new note.
 * DE: „+“: in der Terminliste gleich ein neuer Termin, sonst eine neue Notiz.
 * FR : « + » : dans la liste des rendez-vous directement un nouveau rendez-vous, sinon une nouvelle note.
 */
async function plus() { if (S.view !== 'due') return openNote(null, true); await openNote(null); if (E.open && !E.id) dueDialog(); }
/** EN: line below the title. DE: Zeile unter dem Titel. FR: ligne sous le titre. */
function drawDue() {
  const d = $('duebar'), n = E.note; if (!d) return; d.textContent = ''; if (!n.due) return;
  const b = el('button', { type: 'button', title: tr('Termin und Erinnerung'), onclick: () => { if (!n.trashed) dueDialog(); } }, dueChip(n)); d.append(b);
  if (n.repeat) d.append(el('small', {}, tr(REPEAT[n.repeat])));
  if (!n.trashed) d.append(el('button.btn.sm', { type: 'button', onclick: async () => { const id = E.id; try { const r = await api('PATCH', 'notes/' + id, { dueDone: !n.dueDone }); if (E.id === id) { Object.assign(n, { due: r.due, dueDone: r.dueDone }); drawDue(); } refresh(); } catch (e) { fail(e); } } }, tr(n.dueDone ? 'Wieder öffnen' : 'Erledigt')));
}
/** EN: reminders ringing right now. DE: gerade klingelnde Erinnerungen. FR: rappels en cours. */
function drawRing() {
  const act = (path, b) => () => ui('remind/' + path, b).then(loadState).then(refresh).then(remote).catch(fail);
  document.title = ((S.ringing || []).length ? '🔔 ' : '') + tr('Notizen');   // EN: visible in the browser tab | DE: sichtbar im Reiter des Browsers | FR: visible dans l'onglet du navigateur
  $('ring').replaceChildren(...(S.ringing || []).map(n => el('div', {}, el('button.t', { type: 'button', onclick: () => openNote(n.id) }, icon('bell'), el('span', {}, el('b', {}, n.title || pretty(n.text).split('\n')[0] || tr('Erinnerung')), el('small', {}, fmtDue(n.due)))),
    el('span.act', {}, el('button.btn.sm', { type: 'button', onclick: act('done', { id: n.id }) }, tr('Erledigt')), el('button.btn.sm', { type: 'button', onclick: act('snooze', { id: n.id, minutes: 10 }) }, tr('In 10 Minuten')), el('button.btn.sm', { type: 'button', onclick: act('snooze', { id: n.id, minutes: 60 }) }, tr('In 1 Stunde')), ib('x', tr('Schließen'), act('snooze', { id: n.id, minutes: 0 }))))));
}

/** EN: Android: camera app; PC: webcam; browser without permission: file/camera chooser. DE: Handy: Kamera-App; PC: Webcam; sonst Auswahl des Browsers. FR: Android : appli photo ; PC : webcam ; sinon sélecteur du navigateur. */
async function takePhoto() {
  if (window.Android) return Android.camera();
  if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) { const f = el('input', { type: 'file', accept: 'image/*', onchange: () => addImages([...f.files]) }); f.setAttribute('capture', 'environment'); f.click(); return; }
  let stream, open = true; const ed = E.ed, v = el('video', { autoplay: true, muted: true, playsInline: true }), err = el('p.err'), cams = el('select', { hidden: true, onchange: () => start(cams.value) }), shot = el('button.btn.main', { type: 'button', disabled: true }, icon('camera'), tr('Aufnehmen'));
  const stop = () => { if (stream) stream.getTracks().forEach(t => t.stop()); stream = null; };
  const start = async dev => {
    stop(); shot.disabled = true; err.textContent = '';
    try {
      const s = await navigator.mediaDevices.getUserMedia({ audio: false, video: { width: { ideal: 1920 }, height: { ideal: 1080 }, ...(dev ? { deviceId: { exact: dev } } : {}) } });
      if (!open) { s.getTracks().forEach(t => t.stop()); return; }
      stream = s; v.srcObject = s; await v.play(); shot.disabled = false;
      const l = (await navigator.mediaDevices.enumerateDevices()).filter(d => d.kind === 'videoinput'), cur = s.getVideoTracks()[0].getSettings().deviceId;
      cams.hidden = l.length < 2; cams.replaceChildren(...l.map((d, i) => el('option', { value: d.deviceId, selected: d.deviceId === cur }, d.label || tr('Kamera') + ' ' + (i + 1))));
    } catch (e) { err.textContent = tr(e.name === 'NotFoundError' || e.name === 'OverconstrainedError' ? 'Keine Kamera gefunden' : 'Die Kamera ist belegt oder nicht erlaubt'); }
  };
  shot.onclick = () => { const c = el('canvas'); c.width = v.videoWidth; c.height = v.videoHeight; c.getContext('2d').drawImage(v, 0, 0); close(); c.toBlob(b => { if (b && E.ed === ed) addImages([b]); }, 'image/jpeg', 0.92); };
  const close = dialog(tr('Foto aufnehmen'), el('div.cam', {}, v, cams, err, el('div.act', {}, shot)), { onclose: () => { open = false; stop(); }, nofocus: true });
  start();
}
