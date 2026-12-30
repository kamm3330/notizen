'use strict';
/*
 * EN: Translation. The German text is the key; lang.js (served by Api.java) sets window.LANG = {code, words}.
 * DE: Übersetzung. Der deutsche Text ist der Schlüssel; lang.js (kommt aus Api.java) setzt window.LANG = {code, words}.
 * FR: Traduction. Le texte allemand est la clé ; lang.js (fourni par Api.java) définit window.LANG = {code, words}.
 */
const LANG = window.LANG || { code: 'de', words: {} };
/** EN: Languages in their own name. DE: Sprachen mit Eigennamen. FR: Langues dans leur propre nom. */
const LANGS = { de: 'Deutsch', en: 'English', fr: 'Français' };
/** EN: tr('Hello {0}', name). DE: Platzhalter {0}, {1} … werden ersetzt. FR: les repères {0}, {1} … sont remplacés. */
const tr = (s, ...a) => (LANG.words[s] || s).replace(/\{(\d)\}/g, (_, i) => a[i]);
/** EN: Errors from the core may carry details after ": ". DE: Fehler des Kerns tragen Einzelheiten nach ": ". FR: les erreurs du noyau ont des détails après « : ». */
const trError = s => { if (LANG.words[s]) return LANG.words[s]; const i = s.indexOf(': '); return i > 0 ? tr(s.slice(0, i)) + s.slice(i) : s; };
/** EN: Translates the fixed page parts. DE: Übersetzt die festen Seitenteile. FR: Traduit les parties fixes de la page. */
function trPage() {
  document.documentElement.lang = LANG.code; document.title = tr('Notizen');
  for (const k of ['aria-label', 'placeholder', 'title']) for (const e of document.querySelectorAll('[' + k + ']')) e.setAttribute(k, tr(e.getAttribute(k)));
  for (const e of document.querySelectorAll('[data-tr]')) e.textContent = tr(e.textContent);
}
trPage();
