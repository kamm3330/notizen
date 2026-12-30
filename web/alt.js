'use strict';
/*
 * EN: Fills gaps of old WebViews (tested with Chromium 66, e.g. Android 9 TV boxes). Does nothing in current browsers.
 * DE: Gleicht Lücken alter WebViews aus (geprüft mit Chromium 66, z. B. TV-Boxen mit Android 9). Tut in aktuellen Browsern nichts.
 * FR: Comble les lacunes des anciennes WebView (testé avec Chromium 66, p. ex. boîtiers TV Android 9). Sans effet dans les navigateurs récents.
 */
(() => {
  const put = (o, k, f) => { if (!o[k]) Object.defineProperty(o, k, { value: f, configurable: true, writable: true }); };
  put(Array.prototype, 'flat', function (d = 1) { return this.reduce((a, x) => a.concat(d > 0 && Array.isArray(x) ? x.flat(d - 1) : [x]), []); });
  put(Array.prototype, 'flatMap', function (f, t) { return this.map(f, t).flat(); });
  put(String.prototype, 'matchAll', function (r) { const c = new RegExp(r.source, r.flags), a = []; let m; while ((m = c.exec(this))) { a.push(m); if (!m[0]) c.lastIndex++; } return a; });
  put(Element.prototype, 'replaceChildren', function (...k) { this.textContent = ''; this.append(...k); });
  if (!('ariaLabel' in Element.prototype)) Object.defineProperty(Element.prototype, 'ariaLabel', { configurable: true, get() { return this.getAttribute('aria-label'); }, set(v) { this.setAttribute('aria-label', v); } });
  const code = (window.LANG || { code: 'de' }).code;
  if (!Intl.RelativeTimeFormat) {
    const w = { de: ['gestern', 'heute', 'morgen'], en: ['yesterday', 'today', 'tomorrow'], fr: ['hier', 'aujourd’hui', 'demain'] }[code] || ['yesterday', 'today', 'tomorrow'];
    // EN: only used for -1, 0 and 1 day | DE: nur für -1, 0 und 1 Tag benutzt | FR: utilisé seulement pour -1, 0 et 1 jour
    Intl.RelativeTimeFormat = function () { this.format = k => w[k + 1]; };
  }
  try { new Intl.NumberFormat('de', { style: 'unit', unit: 'day' }); } catch (e) {
    const N = Intl.NumberFormat, u = { de: { minute: ['Minute', 'Minuten'], hour: ['Stunde', 'Stunden'], day: ['Tag', 'Tage'] }, en: { minute: ['minute', 'minutes'], hour: ['hour', 'hours'], day: ['day', 'days'] }, fr: { minute: ['minute', 'minutes'], hour: ['heure', 'heures'], day: ['jour', 'jours'] } };
    Intl.NumberFormat = function (l, o) { return o && o.style === 'unit' ? { format: v => v + ' ' + (u[code] || u.en)[o.unit][v === 1 ? 0 : 1] } : new N(l, o); };
  }
  // EN: before Chromium 72 fetch sent no cookies by default | DE: vor Chromium 72 schickte fetch von sich aus keine Cookies | FR: avant Chromium 72, fetch n'envoyait pas de cookies par défaut
  if (new Request('/').credentials === 'omit') { const f = window.fetch; window.fetch = (u, o) => f(u, { credentials: 'same-origin', ...o }); }
  // EN: "gap" in flex boxes exists since Chromium 84; style.css then uses margins
  // DE: „gap“ in Flex-Boxen gibt es seit Chromium 84; style.css nimmt sonst Außenabstände
  // FR: « gap » dans les boîtes flex existe depuis Chromium 84 ; sinon style.css utilise des marges
  const d = document.createElement('div'), h = document.documentElement; d.style.cssText = 'display:flex;flex-direction:column;row-gap:1px;position:absolute;visibility:hidden';
  d.append(document.createElement('i'), document.createElement('i')); h.append(d); if (d.scrollHeight !== 1) h.classList.add('alt'); d.remove();
})();
