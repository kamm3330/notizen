'use strict';
/*
 * EN: Appointment with reminder, and taking a photo with the webcam. The ringing itself is done by Reminders.java.
 * DE: Termin mit Erinnerung und Foto mit der Webcam. Das Klingeln selbst übernimmt Reminders.java.
 * FR: Rendez-vous avec rappel et photo avec la webcam. La sonnerie elle-même est gérée par Reminders.java.
 */
/** EN: "today, 18:00"; all-day without the time. DE: „heute, 18:00“; ganztägig ohne Uhrzeit. FR : « aujourd'hui, 18:00 » ; journée entière sans heure. */
function fmtDue(t, allday) {
  const day = x => { const d = new Date(x); return Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / 864e5; }, k = day(t) - day(Date.now());
  return (Math.abs(k) < 2 ? new Intl.RelativeTimeFormat(LANG.code, { numeric: 'auto' }).format(k, 'day') : (new Date(t).getFullYear() === new Date().getFullYear() ? fmtDay : fmtYear).format(t)) + (allday ? '' : ', ' + fmtTime.format(t));
}
/** EN: over and not finished? DE: vorbei und nicht erledigt? FR: passé et non terminé ? */
const isLate = n => !n.silent && !n.cal && !n.cancelled && (n.allday ? +addD(n.next, 1) : n.next) < Date.now();
const dueChip = n => n.due ? el('span.due' + (n.dueDone || n.cancelled ? '.done' : isLate(n) ? '.late' : ''), { title: fmtFull(n.next) }, icon(n.dueDone ? 'check' : n.silent ? 'cal' : 'bell'), fmtDue(n.next, n.allday)) : null;
const REPEAT = { '': 'Einmalig', day: 'Täglich', week: 'Wöchentlich', month: 'Monatlich', year: 'Jährlich' };
/** EN: "every 2 weeks". DE: „alle 2 Wochen“. FR: « toutes les 2 semaines ». */
const repeatText = n => (n.every > 1 ? tr({ day: 'Alle {0} Tage', week: 'Alle {0} Wochen', month: 'Alle {0} Monate', year: 'Alle {0} Jahre' }[n.repeat], n.every) : tr(REPEAT[n.repeat])) + (n.until ? ' ' + tr('bis {0}', fmtD({ day: '2-digit', month: '2-digit', year: 'numeric' }, n.until)) : '');
const DUEF = ['due', 'next', 'end', 'allday', 'lead', 'silent', 'repeat', 'every', 'until', 'dueDone', 'place', 'color', 'cancelled', 'base'];
const span = m => { const [v, unit] = m % 1440 === 0 ? [m / 1440, 'day'] : m % 60 === 0 ? [m / 60, 'hour'] : [m, 'minute']; return new Intl.NumberFormat(LANG.code, { style: 'unit', unit, unitDisplay: 'long' }).format(v); };

/**
 * EN: Everything about an appointment. A note without title also gets a title field, so an appointment needs no text first. start = day
 *     chosen in the calendar.
 * DE: Alles zum Termin. Ohne Titel gibt es auch ein Titelfeld, ein Termin braucht also vorher keinen Text. start = im Kalender gewählter
 *     Tag.
 * FR: Tout sur un rendez-vous. Sans titre, un champ titre s'ajoute : un rendez-vous n'exige pas de texte au préalable. start = jour choisi
 *     dans l'agenda.
 */
async function dueDialog(start) {
  await save(); if (!E.open) return; if (!(start instanceof Date)) start = null;
  const n = E.note, what = $('title').value.trim() ? null : el('input', { maxLength: 200, placeholder: tr('z. B. Zahnarzt'), autocomplete: 'off' }), p2 = x => String(x).padStart(2, '0'), iso = d => d.getFullYear() + '-' + p2(d.getMonth() + 1) + '-' + p2(d.getDate()), hm = d => p2(d.getHours()) + ':' + p2(d.getMinutes());
  const at = (days, h) => { const d = new Date(); d.setDate(d.getDate() + days); d.setHours(h, 0, 0, 0); return d; }, read = (d, t) => { const [y, m, q] = d.split('-').map(Number), [h, i] = (t || '0:0').split(':').map(Number); return +new Date(y, m - 1, q, h, i); };
  const first = n.due ? new Date(n.due) : start || (new Date().getHours() < 17 ? at(0, 18) : at(1, 9)), last = n.end ? n.allday ? addD(n.end, -1) : new Date(n.end) : first;
  const day = el('input', { type: 'date', value: iso(first), required: true }), time = el('input', { type: 'time', value: n.allday ? '09:00' : hm(first), required: true }), day2 = el('input', { type: 'date', value: iso(last) }), time2 = el('input', { type: 'time', value: n.end && !n.allday ? hm(last) : '' });
  let from = day.value; day.addEventListener('change', () => { if (!day.value) return; const k = Math.round((read(day2.value || from) - read(from)) / 864e5); day2.value = iso(addD(read(day.value), Math.max(0, k))); from = day.value; });
  const all = el('input', { type: 'checkbox', checked: !!n.allday, onchange: () => flip(true) }), lead = el('select'), place = el('input', { value: n.place || '', maxLength: 300, autocomplete: 'off' }), col = swatchPick(n.color);
  const reps = Object.keys(REPEAT).map(k => [k, tr(REPEAT[k])]); reps.splice(3, 0, ['week*2', repeatText({ repeat: 'week', every: 2 })]); const cur = (n.repeat || '') + (n.every > 1 ? '*' + n.every : ''); if (!reps.some(r => r[0] === cur)) reps.push([cur, repeatText({ repeat: n.repeat, every: n.every })]);
  const rep = el('select', { onchange: () => { till.hidden = !rep.value; } }, options(reps, cur)), until = el('input', { type: 'date', value: n.until ? iso(new Date(n.until)) : '' }), till = el('label.f', { hidden: !cur }, tr('Wiederholen bis (leer = immer)'), until);
  const flip = fresh => { time.parentNode.hidden = time2.parentNode.hidden = all.checked; time.disabled = all.checked; const v = n.due && !fresh ? n.silent ? 'x' : n.lead : all.checked ? 360 : 0; lead.replaceChildren(...options(leadList(all.checked, v === 'x' ? null : v), v)); };
  const quick = [[at(0, 18), 0], [at(1, 9), 1], [at(7, 9), 7]].filter(([d]) => !start && d > Date.now()).map(([d]) => el('button.wide', { type: 'button', onclick: () => { day.value = day2.value = from = iso(d); time.value = hm(d); time2.value = ''; } }, fmtDue(+d)));
  let sent = false;
  const send = async f => { sent = true; c(); try {
    if (E.note !== n) return;
    if (what && f.due && (what.value.trim() || !E.id)) { $('title').value = what.value.trim() || (E.ed.get().length ? '' : tr('Termin')); mark(); }
    await save(); const id = E.id; if (!id) { toast(tr('Der Termin konnte nicht gespeichert werden')); return; }
    const r = await api('PATCH', 'notes/' + id, f); if (E.id === id) { for (const k of DUEF) E.note[k] = r[k]; if (!r.due) for (const k of ['guests', 'org', 'rsvp', 'stat']) delete E.note[k]; skinEditor(); drawDue(); editInfo(); } if (start) await closeEditor(true); else refresh(); if (f.due && !f.silent && window.Android) Android.askNotify(); } catch (e) { fail(e); } };
  const c = dialog(tr('Termin und Erinnerung'), el('form', { onsubmit: e => {
    e.preventDefault(); const a = all.checked, t = read(day.value, a ? '' : time.value), [r, ev] = rep.value.split('*'), over = !r && (a ? +addD(t, 1) : t) < Date.now(); let z = 0;
    if (!(t > 0)) return;
    if (a) z = day2.value && read(day2.value) > t ? +addD(read(day2.value), 1) : 0; else if (time2.value) z = read(day2.value || day.value, time2.value);
    if (!a && time2.value && z <= t) return toast(tr('Das Ende liegt vor dem Beginn'));
    if (over && t !== n.due) toast(tr('Dieser Termin liegt in der Vergangenheit und klingelt nicht'));
    send({ due: t, end: z, allday: a, lead: lead.value === 'x' ? 0 : +lead.value, silent: lead.value === 'x' || over && t !== n.due, repeat: r, every: +ev || 1, until: r && until.value ? +addD(read(until.value), 1) - 1000 : 0, place: place.value.trim(), color: col.color });
  } }, what && el('label.f', {}, tr('Worum geht es?'), what), quick.length ? el('div.sw.quick', {}, quick) : null, el('label.chk', {}, all, tr('Ganztägig')), el('div.two', {}, el('label.f', {}, tr('Datum'), day), el('label.f', {}, tr('Uhrzeit'), time)), el('div.two', {}, el('label.f', {}, tr('Ende (Datum)'), day2), el('label.f', {}, tr('Ende (Uhrzeit)'), time2)),
  el('label.f', {}, tr('Erinnern (vorher)'), lead), el('label.f', {}, tr('Wiederholung'), rep), till, el('label.f', {}, tr('Ort'), place), el('div.f', {}, tr('Farbe'), col),
  n.shared.length || n.owner !== S.uid ? el('p.dim', {}, tr('Alle, mit denen die Notiz geteilt ist, werden erinnert.')) : null, n.guests && !n.org && n.guests.length ? el('p.dim', {}, tr('Nach einer Änderung die Einladung bitte noch einmal verschicken.')) : null,
  el('div.act', {}, n.due ? el('button.btn.del', { type: 'button', onclick: () => send({ due: 0 }) }, tr('Termin entfernen')) : null, el('button.btn.main', {}, tr('Speichern')))), { onclose: () => { if (start && !sent && !E.id) closeEditor(true); } });
  flip(false);
}
/**
 * EN: "+": in the calendar and the list of appointments directly a new appointment, otherwise a new note.
 * DE: „+“: im Kalender und in der Terminliste gleich ein neuer Termin, sonst eine neue Notiz.
 * FR : « + » : dans l'agenda et la liste des rendez-vous directement un nouveau rendez-vous, sinon une nouvelle note.
 */
async function plus() {
  if (S.view !== 'due' && S.view !== 'cal') return openNote(null, true);
  let d = null; if (S.view === 'cal') { d = new Date(Cal.at); d.setHours(isToday(d) ? Math.min(23, new Date().getHours() + 1) : 9, 0, 0, 0); }
  await openNote(null); if (E.open && !E.id) dueDialog(d);
}
/** EN: line below the title. DE: Zeile unter dem Titel. FR: ligne sous le titre. */
function drawDue() {
  const d = $('duebar'), n = E.note; if (!d) return; d.textContent = ''; if (!n.due) return;
  const b = el('button', { type: 'button', title: tr('Termin und Erinnerung'), onclick: () => { if (!n.trashed) dueDialog(); } }, dueChip(n)); d.append(b);
  const more = [n.end ? tr('bis {0}', n.allday ? fmtDue(+addD(n.end, -1), true) : new Date(n.end).toDateString() === new Date(n.due).toDateString() ? fmtTime.format(n.end) : fmtDue(n.end)) : '', n.repeat && repeatText(n), n.place, n.cal].filter(Boolean).join(' · ');
  if (more) d.append(el('small', {}, more));
  if (!n.trashed) d.append(el('button.btn.sm', { type: 'button', onclick: async () => { const id = E.id; try { const r = await api('PATCH', 'notes/' + id, { dueDone: !n.dueDone, doneOcc: n.next }); if (E.id === id) { for (const k of DUEF) n[k] = r[k]; drawDue(); } refresh(); } catch (e) { fail(e); } } }, tr(n.dueDone ? 'Wieder öffnen' : 'Erledigt')), !n.org && el('button.btn.sm', { type: 'button', onclick: inviteDialog }, icon('people'), tr('Einladen')) || '');
  drawGuests(d, n);
}
/** EN: reminders ringing right now. DE: gerade klingelnde Erinnerungen. FR: rappels en cours. */
function drawRing() {
  const act = (path, b) => () => ui('remind/' + path, b).then(loadState).then(refresh).then(remote).catch(fail);
  document.title = ((S.ringing || []).length ? '🔔 ' : '') + tr('Notizen');   // EN: visible in the browser tab | DE: sichtbar im Reiter des Browsers | FR: visible dans l'onglet du navigateur
  $('ring').replaceChildren(...(S.ringing || []).map(n => el('div', {}, el('button.t', { type: 'button', onclick: () => openNote(n.id) }, icon('bell'), el('span', {}, el('b', {}, nameOf(n) || tr('Erinnerung')), el('small', {}, fmtDue(n.due, n.allday) + (n.place ? ' · ' + n.place : '')))),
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
