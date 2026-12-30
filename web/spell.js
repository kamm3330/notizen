'use strict';
/*
 * EN: Spell checking in the editor. Marks words with the CSS Highlight API, so the note itself is never changed by checking.
 * DE: Rechtschreibprüfung im Editor. Markiert Wörter über die CSS-Highlight-Schnittstelle, die Notiz selbst bleibt dabei unverändert.
 * FR: Correction orthographique dans l'éditeur. Marque les mots avec l'API CSS Highlight ; la note elle-même n'est jamais modifiée.
 */
const Spell = {
  /** EN: needs Chromium 80 or newer. DE: braucht Chromium 80 oder neuer. FR: nécessite Chromium 80 ou plus récent. */
  old: !window.DecompressionStream,
  worker: null, n: 0, wait: new Map(), known: new Map(), skip: new Set(), errors: [], told: new Set(),
  /** EN: chosen languages. DE: gewählte Sprachen. FR: langues choisies. */
  langs() { const l = S.settings.spell; return Array.isArray(l) ? l.filter(x => x in LANGS) : [LANG.code]; },
  call(op, x) {
    if (!this.worker) {
      this.worker = new Worker('spell/worker.js', { type: 'module' });
      this.worker.onmessage = e => { const f = this.wait.get(e.data.id); this.wait.delete(e.data.id); for (const l of e.data.failed || []) if (!this.told.has(l)) { this.told.add(l); toast(tr('Wörterbuch konnte nicht geladen werden') + ': ' + l); } if (f) f(e.data); };
    }
    return new Promise(r => { const id = ++this.n; this.wait.set(id, r); this.worker.postMessage({ id, op, langs: this.langs(), ...x }); });
  },
  /** EN: words with position; links, addresses and words with digits are left out. DE: Wörter mit Stelle, ohne Links, Adressen und Wörter mit Ziffern. FR: mots avec position, sans liens, adresses ni mots avec chiffres. */
  words(text) {
    text = text.replace(/\S+(:\/\/|@)\S+|www\.\S+|\S*[\p{L}_]\d\S*|\S*\d[\p{L}_]\S*/gu, m => ' '.repeat(m.length));
    return [...text.matchAll(/[\p{L}\p{M}]+(?:['’-][\p{L}\p{M}]+)*/gu)].filter(m => m[0].length > 1).map(m => ({ word: m[0], at: m.index }));
  },
  soon() { clearTimeout(this.t); this.t = setTimeout(() => this.paint().catch(e => console.warn(e)), 350); },
  reset() { this.known.clear(); this.soon(); },
  async paint() {
    const run = ++this.run || (this.run = 1), ed = E.ed;
    if (window.CSS && CSS.highlights) CSS.highlights.delete('fehler');
    this.errors = [];
    if (this.old || !ed || !this.langs().length || E.note.trashed || ed.comp) return;
    const found = [];
    for (const b of ed.blocks()) {
      if (b.dataset.t === 'img') continue;
      const w = document.createTreeWalker(b, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT), parts = []; let n, text = '';
      while ((n = w.nextNode())) if (n.nodeType === 3) { parts.push([n, text.length]); text += n.parentNode.closest('a') ? ' '.repeat(n.length) : n.data; } else if (n.nodeName === 'BR') text += '\n';
      const spot = o => { let p = parts[0]; for (const x of parts) if (x[1] <= o) p = x; return p; };
      for (const x of this.words(text)) found.push({ ...x, spot, block: b });
    }
    const title = $('title'); for (const x of this.words(title.value)) found.push({ ...x, title: true });
    const want = [...new Set(found.map(x => x.word))].filter(w => !this.known.has(w));
    if (want.length) { const r = await this.call('check', { words: want }); want.forEach((w, i) => this.known.set(w, r.ok[i])); }
    if (run !== this.run || E.ed !== ed) return;
    const mine = new Set(S.settings.words || []), s = getSelection();
    for (const x of found) {
      if (this.known.get(x.word) || mine.has(x.word) || this.skip.has(x.word)) continue;
      if (!x.title) {
        const r = document.createRange(), a = x.spot(x.at), z = x.spot(x.at + x.word.length - 1);
        try { r.setStart(a[0], x.at - a[1]); r.setEnd(z[0], x.at + x.word.length - z[1]); } catch (e) { continue; }
        if (document.activeElement === ed.root && s.isCollapsed && s.rangeCount && r.endContainer === s.anchorNode && r.endOffset === s.anchorOffset) continue;   // EN: still typing. DE: wird gerade getippt. FR: en cours de frappe.
        x.range = r;
      }
      this.errors.push(x);
    }
    if (window.CSS && CSS.highlights) CSS.highlights.set('fehler', new Highlight(...this.errors.filter(x => x.range).map(x => x.range)));
    document.dispatchEvent(new Event('spell'));
  },
  at(x, y) { return this.errors.find(e => e.range && [...e.range.getClientRects()].some(r => x >= r.left - 2 && x <= r.right + 2 && y >= r.top - 3 && y <= r.bottom + 3)); },
  fix(err, text) {
    if (err.title) { const t = $('title'); t.value = t.value.slice(0, err.at) + text + t.value.slice(err.at + err.word.length); mark(); this.soon(); return; }
    E.ed.act(() => {
      const r = err.range, a = r.startContainer, o = r.startOffset;
      if (a === r.endContainer) a.replaceData(o, r.endOffset - o, text); else { r.deleteContents(); r.insertNode(document.createTextNode(text)); r.startContainer.parentNode.normalize(); }
    });
    this.soon();
  },
  /** EN: suggestions for one word. DE: Vorschläge für ein Wort. FR: suggestions pour un mot. */
  offer(err, done) {
    const box = el('div', {}, el('h3', {}, '„' + err.word + '“')), sw = el('div.sw', {}, el('span.dim', {}, '…'));
    const b = (t, fn, c = '') => { const x = el('button.wide' + c, { type: 'button', onclick: () => { done(); fn(); } }, t); x.addEventListener('pointerdown', e => e.preventDefault()); return x; };
    box.append(sw, el('div.sw', {}, b(tr('Ins Wörterbuch'), () => { saveSettings({ words: [...new Set([...(S.settings.words || []), err.word])] }); this.soon(); }), b(tr('Ignorieren'), () => { this.skip.add(err.word); this.soon(); })));
    this.call('suggest', { word: err.word }).then(r => sw.replaceChildren(...(r.list.length ? r.list.map(w => b(w, () => this.fix(err, w), '.fix')) : [el('span.dim', {}, tr('Keine Vorschläge'))])));
    return box;
  },
  /** EN: floating menu for the mouse, bottom panel for touch. DE: Menü an der Maus, am Handy unten. FR: menu flottant à la souris, panneau en bas au toucher. */
  show(err, x, y) {
    if (matchMedia('(pointer: coarse)').matches) { hidePal(); togglePal('spell1', () => [this.offer(err, hidePal)]); return; }
    this.close(); const m = this.menu = el('div.ctx', { role: 'menu' }); m.append(this.offer(err, () => this.close())); document.body.append(m);
    const put = () => { m.style.left = Math.max(8, Math.min(x, innerWidth - m.offsetWidth - 8)) + 'px'; m.style.top = Math.max(8, Math.min(y + 10, innerHeight - m.offsetHeight - 8)) + 'px'; }; put(); new ResizeObserver(put).observe(m);
  },
  close() { if (this.menu) { this.menu.remove(); this.menu = null; return true; } return false; },
  /** EN: list of all errors. DE: Liste aller Fehler. FR: liste de toutes les erreurs. */
  list() {
    const seen = new Set(), l = this.errors.filter(e => !seen.has(e.word) && seen.add(e.word));
    const b = (t, fn) => { const x = el('button.wide', { type: 'button', onclick: fn }, t); x.addEventListener('pointerdown', e => e.preventDefault()); return x; };
    return [el('h3', {}, tr('Rechtschreibung')), this.old ? el('p.dim', {}, tr('Die Prüfung geht auf diesem Gerät nicht, seine Android-WebView ist zu alt.')) : !this.langs().length ? el('p.dim', {}, tr('Die Prüfung ist ausgeschaltet.')) : l.length ? el('div.sw', {}, l.slice(0, 60).map(e => b(e.word, () => { hidePal(); togglePal('spell1', () => [this.offer(e, hidePal)]); }))) : el('p.dim', {}, tr('Keine Fehler gefunden')), el('div.sw', {}, b(tr('Sprachen wählen'), () => { hidePal(); spellDialog(); }))];
  }
};
document.addEventListener('pointerdown', e => { if (Spell.menu && !Spell.menu.contains(e.target)) Spell.close(); }, true);
document.addEventListener('selectionchange', () => { if (E.ed && document.activeElement === E.ed.root) Spell.soon(); });

/** EN: choose languages and edit the own words. DE: Sprachen wählen und eigene Wörter pflegen. FR: choisir les langues et gérer ses propres mots. */
function spellDialog() {
  const on = new Set(Spell.langs()), box = el('div');
  const save = async () => { await saveSettings({ spell: [...on] }); Spell.reset(); };
  const draw = () => box.replaceChildren(el('p.dim', {}, tr('Ein Wort gilt als richtig, wenn eine der gewählten Sprachen es kennt. Die Prüfung läuft ohne Internet.')),
    el('div.lg', {}, Object.keys(LANGS).map(l => el('label.chk', {}, el('input', { type: 'checkbox', checked: on.has(l), onchange: e => { e.target.checked ? on.add(l) : on.delete(l); save(); } }), el('span', {}, LANGS[l])))),
    el('h3', {}, tr('Eigene Wörter')), (S.settings.words || []).length ? el('div.sw', {}, S.settings.words.map(w => el('button.wide', { type: 'button', title: tr('Entfernen'), onclick: async () => { await saveSettings({ words: S.settings.words.filter(x => x !== w) }); Spell.soon(); draw(); } }, w + '  ×'))) : el('p.dim', {}, tr('Noch keine')));
  draw(); dialog(tr('Rechtschreibung'), box);
}
