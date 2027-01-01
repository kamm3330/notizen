'use strict';
/*
 * EN: Notes with a password: set, open, change, remove, and lock again after a few minutes. The core encrypts (Lock.java); here E.lock is
 *     the token of the opened note.
 * DE: Notizen mit Passwort: setzen, öffnen, ändern, entfernen und nach einigen Minuten wieder sperren. Verschlüsselt wird im Kern
 *     (Lock.java); E.lock ist hier die Marke der geöffneten Notiz.
 * FR: Notes avec mot de passe : définir, ouvrir, changer, retirer et reverrouiller après quelques minutes. Le noyau chiffre (Lock.java) ;
 *     E.lock est ici le jeton de la note ouverte.
 */
/** EN: minutes without input until a note is locked. DE: Minuten ohne Eingabe, bis eine Notiz gesperrt wird. FR: minutes sans saisie avant verrouillage. */
const LOCK_AFTER = 5;
const nameOf = n => n.title || (n.locked ? tr('Geschützte Notiz') : firstLine(n)[0] || '');
/** EN: address of a picture, readable also in an opened protected note. DE: Adresse eines Bildes, lesbar auch in einer geöffneten geschützten Notiz. FR: adresse d'une image, lisible aussi dans une note protégée ouverte. */
const imgUrl = i => '/api/v1/images/' + i + (E.lock ? '?lock=' + E.lock : '');

/**
 * EN: Dialog with password fields; run(password) may fail, the message then appears in the dialog. Returns the result or null.
 * DE: Dialog mit Passwortfeldern; run(Passwort) darf scheitern, die Meldung steht dann im Dialog. Liefert das Ergebnis oder null.
 * FR: Dialogue avec champs de mot de passe ; run(mot de passe) peut échouer, le message apparaît alors dans le dialogue. Renvoie le résultat ou null.
 */
const pwDialog = (title, text, twice, yes, run) => new Promise(done => {
  const f = () => el('input', { type: 'password', autocomplete: twice ? 'new-password' : 'off', required: true, maxLength: 200 }), a = f(), b = f(), err = el('p.err', { role: 'alert' }), go = el('button.btn.main', {}, icon('lock'), yes);
  const c = dialog(title, el('form', { onsubmit: async e => {
    e.preventDefault(); if (go.disabled) return; err.textContent = '';
    if (twice && a.value !== b.value) { err.textContent = tr('Die beiden Passwörter sind verschieden.'); return; }
    go.disabled = true; try { c(await run(a.value)); } catch (x) { err.textContent = x.message; a.select(); } go.disabled = false;
  } }, text.map(t => el('p', {}, t)), el('label.f', {}, tr('Passwort'), a), twice && el('label.f', {}, tr('Passwort wiederholen'), b),
  el('label.chk', {}, el('input', { type: 'checkbox', onchange: e => { a.type = b.type = e.target.checked ? 'text' : 'password'; } }), tr('Passwort anzeigen')), err, el('div.act', {}, go)), { onclose: v => done(v || null), nofocus: true });
});
/** EN: asks for the password and opens. DE: fragt das Passwort und öffnet. FR: demande le mot de passe et ouvre. */
const openLocked = (id, title, text) => pwDialog(title || tr('Geschützte Notiz'), [text || tr('Diese Notiz ist mit einem Passwort geschützt.')], false, tr('Öffnen'), pw => api('POST', 'notes/' + id + '/unlock', { password: pw }));
/** EN: the opened note was locked meanwhile (e.g. restart): ask again, the text stays. DE: die offene Notiz wurde inzwischen gesperrt (z. B. Neustart): noch einmal fragen, der Text bleibt. FR: la note ouverte a été verrouillée entre-temps (p. ex. redémarrage) : redemander, le texte reste. */
async function reopen(n) { const r = await openLocked(E.id, '', tr('Die Notiz wurde inzwischen gesperrt. Zum Speichern bitte das Passwort eingeben.')); if (!r || E.note !== n) return false; E.lock = r.lock; n.locked = true; return true; }

/**
 * EN: Protects the open note or changes its password.
 * DE: Schützt die offene Notiz oder ändert ihr Passwort.
 * FR: Protège la note ouverte ou change son mot de passe.
 */
async function lockDialog() {
  await save(); const n = E.note, id = E.id, was = n.locked; if (!id) { toast(tr('Die Notiz ist noch leer')); return; }
  const r = await pwDialog(was ? tr('Passwort ändern') : tr('Mit Passwort schützen'), [!was && tr('In der Übersicht steht dann nur noch die Überschrift. Text und Bilder werden verschlüsselt, auf allen Geräten.'), !was && !$('title').value.trim() && tr('Diese Notiz hat noch keine Überschrift, in der Übersicht steht dann „Geschützte Notiz“.'), n.shared.length ? tr('Auch alle, mit denen die Notiz geteilt ist, brauchen das Passwort.') : '', tr('Wichtig: Ohne das Passwort kann niemand die Notiz wieder öffnen. Es lässt sich nicht zurücksetzen.')].filter(Boolean), true, was ? tr('Speichern') : tr('Schützen'),
    async pw => { await save(); E.busy = true; try { return await api('POST', 'notes/' + id + '/lock', { password: pw }); } catch (e) { E.busy = false; throw e; } });
  E.busy = false;
  if (!r || E.note !== n) return;
  took(r); toast(was ? tr('Passwort geändert') : tr('Die Notiz ist jetzt geschützt')); refresh();
}
/** EN: shows the note after a change of protection; "undo" must not bring back old pictures. DE: zeigt die Notiz nach geändertem Schutz; „Rückgängig“ darf keine alten Bilder zurückholen. FR: affiche la note après changement de protection ; « annuler » ne doit pas ramener d'anciennes images. */
function took(r) { E.lock = r.lock || ''; E.touched = false; Object.assign(E.note, { otherPassword: false, unlocked: false }, r); drawEditor(); }
async function unprotect() {
  await save(); const n = E.note, id = E.id;
  if (!await ask(tr('Passwortschutz entfernen?'), tr('Text und Bilder sind dann wieder ohne Passwort lesbar, auf allen Geräten.'), tr('Schutz entfernen')) || E.note !== n) return;
  E.busy = true; try { const r = await api('POST', 'notes/' + id + '/free'); if (E.note === n) took(r); toast(tr('Passwortschutz entfernt')); refresh(); } catch (e) { fail(e); } E.busy = false;
}
/** EN: a version with another password: open it too. DE: eine Fassung mit anderem Passwort: auch sie öffnen. FR: une version avec un autre mot de passe : l'ouvrir aussi. */
async function openOther() { await save(); const n = E.note, r = await openLocked(E.id, tr('Anderes Passwort'), tr('Ein Teil dieser Notiz wurde auf einem anderen Gerät mit einem anderen Passwort geschützt.')); if (!r || E.note !== n) return; took(r); E.dirty = E.touched = true; save(); }

/** EN: locks after a while without input. DE: sperrt nach einer Weile ohne Eingabe. FR: verrouille après un moment sans saisie. */
async function lockIdle() {
  if (!E.open || !E.lock || Date.now() - E.seen < LOCK_AFTER * 60000) return;
  const n = E.note; await save(); if (E.note !== n || E.dirty) return;
  while (dialogs.length) dialogs[dialogs.length - 1].close();
  await closeEditor(true); toast(tr('Die Notiz wurde gesperrt'));
}
for (const t of ['pointerdown', 'pointermove', 'keydown', 'input', 'wheel', 'touchmove']) document.addEventListener(t, () => { E.seen = Date.now(); }, { passive: true, capture: true });
setInterval(lockIdle, 10000); document.addEventListener('visibilitychange', () => { if (!document.hidden) lockIdle(); });
