'use strict';
/*
 * EN: Small editor of its own: each line is a <div class="b" data-t="type">, stored as a list of blocks. FC/HL are the allowed text and
 *     marker colours.
 * DE: Eigener kleiner Editor: jede Zeile ist ein <div class="b" data-t="Art">, gespeichert als Liste von Absätzen. FC/HL sind die
 *     erlaubten Schrift- und Markerfarben.
 * FR: Petit éditeur maison : chaque ligne est un <div class="b" data-t="type">, stockée en liste de blocs. FC/HL sont les couleurs de
 *     texte et de surlignage autorisées.
 */
const FC = { std: '#000001', rot: '#b3261e', orange: '#a64b00', gruen: '#1c6b34', blau: '#1155a8', lila: '#6a35b0', grau: '#66706e' };
const HL = { gelb: '#ffe14d', gruen: '#a4e883', blau: '#9fd3ff', rosa: '#ffb3d4' };
const FCN = { std: tr('Normal'), rot: tr('Rot'), orange: tr('Orange'), gruen: tr('Grün'), blau: tr('Blau'), lila: tr('Lila'), grau: tr('Grau') }, HLN = { gelb: tr('Gelb'), gruen: tr('Grün'), blau: tr('Blau'), rosa: tr('Rosa') };

const hexOf = c => { const m = /rgba?\((\d+), *(\d+), *(\d+)/.exec(c || ''); return m ? '#' + m.slice(1, 4).map(x => (+x).toString(16).padStart(2, '0')).join('') : (c || '').toLowerCase(); };
const byHex = (map, c) => { c = hexOf(c); return Object.keys(map).find(k => map[k] === c); };

/**
 * EN: Copies only known formatting, everything else becomes plain text. Also protects against harmful notes.
 * DE: Übernimmt nur bekannte Auszeichnungen, alles andere wird reiner Text. Schützt auch vor schädlichen Notizen.
 * FR: Ne reprend que la mise en forme connue, le reste devient du texte. Protège aussi contre les notes malveillantes.
 */
function clean(node, out) {
  for (const n of [...node.childNodes]) {
    if (n.nodeType === 3) { out.append(n.data.replace(/\u200b/g, '')); continue; }
    if (n.nodeType !== 1 || /^(SCRIPT|STYLE|TITLE|IFRAME|OBJECT|TEMPLATE|SVG|MATH)$/i.test(n.nodeName)) continue;
    const tag = { B: 'b', STRONG: 'b', I: 'i', EM: 'i', U: 'u', S: 's', STRIKE: 's', DEL: 's', BR: 'br' }[n.nodeName];
    let e = null;
    if (tag) e = document.createElement(tag);
    else if (n.nodeName === 'A' && /^https?:\/\//i.test(n.getAttribute('href') || '')) { e = document.createElement('a'); e.href = n.getAttribute('href'); e.rel = 'noreferrer noopener'; e.target = '_blank'; }
    else if (n.nodeName === 'SPAN' || n.nodeName === 'FONT') {
      const cls = [...n.classList].filter(c => (c.startsWith('fc-') && c.slice(3) in FC) || (c.startsWith('hl-') && c.slice(3) in HL));
      const f = byHex(FC, n.color || n.style.color), h = byHex(HL, n.style.backgroundColor);
      if (f) cls.push('fc-' + f); if (h) cls.push('hl-' + h);
      if (cls.length) { e = document.createElement('span'); e.className = [...new Set(cls)].join(' '); }
    }
    if (e) { clean(n, e); if (e.childNodes.length || tag === 'br') out.append(e); } else clean(n, out);
  }
  return out;
}
const PARSER = new DOMParser();
/**
 * EN: HTML text to harmless elements.
 * DE: HTML-Text zu ungefährlichen Elementen.
 * FR: Texte HTML en éléments sans danger.
 */
const safe = html => { const f = document.createDocumentFragment(); clean(PARSER.parseFromString('<body>' + (html || ''), 'text/html').body, f); return f; };
/**
 * EN: Element back to stored HTML.
 * DE: Element zurück zu gespeichertem HTML.
 * FR: Élément vers HTML enregistré.
 */
function htmlOf(e) { const d = document.createElement('div'); clean(e, d); if (d.lastChild && d.lastChild.nodeName === 'BR') d.lastChild.remove(); return d.innerHTML; }

const vKey = v => v ? v.u + '|' + v.d + '|' + v.t : '';
/**
 * EN: Builds the element of one block.
 * DE: Baut das Element eines Absatzes.
 * FR: Construit l'élément d'un bloc.
 */
function blockEl(b) {
  const e = el('div.b'); e.dataset.t = b.t || 'p';
  if (b.t === 'img') {
    e.contentEditable = 'false'; e.dataset.img = b.img;
    const i = el('img', { alt: tr('Bild'), src: '/api/v1/images/' + b.img, draggable: false });
    if (b.w) { i.style.width = b.w + '%'; e.dataset.w = b.w; }
    // EN: the picture often arrives shortly after the text
    // DE: das Bild kommt oft kurz nach dem Text
    // FR: l'image arrive souvent juste après le texte
    i.onerror = () => { if (i.isConnected) setTimeout(() => { i.src = '/api/v1/images/' + b.img + '?' + Date.now(); }, 4000); };
    e.append(i);
  } else { e.append(safe(b.h)); if (!e.childNodes.length) e.append(el('br')); }
  if (b.done) e.dataset.done = 1;
  for (const k of ['in', 'sz', 'al']) if (b[k]) e.dataset[k] = b[k];
  if (b.v) e.dataset.v = JSON.stringify(b.v);
  return e;
}
/**
 * EN: Builds all blocks; places with two versions get a heading with name and time.
 * DE: Baut alle Absätze; Stellen mit zwei Fassungen bekommen eine Kopfzeile mit Name und Zeit.
 * FR: Construit tous les blocs ; les passages à deux versions reçoivent un en-tête avec nom et heure.
 */
function renderBlocks(root, blocks, tagText) {
  root.textContent = '';
  let last = ''; const seen = [];
  for (const b of blocks) {
    const e = blockEl(b), k = vKey(b.v);
    if (k) {
      if (!seen.includes(k)) seen.push(k);
      e.classList.add('v', 'v' + (seen.indexOf(k) % 2 + 1));
      if (k !== last) { const t = el('div.vtag.v' + (seen.indexOf(k) % 2 + 1), {}, tagText(b.v)); t.contentEditable = 'false'; root.append(t); }
    }
    last = k; root.append(e);
  }
}

/**
 * EN: Editor for one note. onchange is called after every change; tagText names a version.
 * DE: Editor für eine Notiz. onchange läuft nach jeder Änderung; tagText benennt eine Fassung.
 * FR: Éditeur d'une note. onchange est appelé après chaque modification ; tagText nomme une version.
 */
class Editor {
  constructor(root, onchange, tagText) {
    this.root = root; this.onchange = onchange; this.tagText = tagText; this.undoS = []; this.redoS = [];
    root.contentEditable = 'true';
    try { document.execCommand('defaultParagraphSeparator', false, 'div'); document.execCommand('styleWithCSS', false, 'false'); } catch (e) { /* old browser | alter Browser | ancien navigateur */ }
    root.addEventListener('input', e => { if (!this.again) return; e.stopImmediatePropagation(); const [l, c] = this.again; this.again = null; root.replaceChildren(...l); if (c) this.setCaret(c); });
    root.addEventListener('input', () => { if (this.comp) return; this.normalize(); this.changed(); });
    root.addEventListener('compositionstart', () => { this.comp = true; });
    root.addEventListener('compositionend', () => { this.comp = false; this.normalize(); this.changed(); });
    root.addEventListener('beforeinput', e => { if (e.inputType === 'historyUndo') { e.preventDefault(); this.undo(); } if (e.inputType === 'historyRedo') { e.preventDefault(); this.redo(); }
      if (e.inputType === 'insertParagraph' && this.enter()) this.mine(e);
      if (e.inputType === 'deleteContentBackward' && this.backspace()) this.mine(e); });
    root.addEventListener('keydown', e => this.key(e));
    root.addEventListener('paste', e => this.paste(e));
    root.addEventListener('drop', e => { e.preventDefault(); const f = [...e.dataTransfer.files]; if (f.length) this.onfiles(f); });
    root.addEventListener('click', e => this.click(e));
  }
  /**
   * EN: Shows blocks; keep=true keeps cursor and undo.
   * DE: Zeigt Absätze; keep=true behält Schreibstelle und Rückgängig.
   * FR: Affiche des blocs ; keep=true garde le curseur et l'annulation.
   */
  load(blocks, keep) {
    const pos = keep ? this.caret() : null;
    renderBlocks(this.root, blocks.length ? blocks : [{ t: 'p', h: '' }], this.tagText);
    if (!this.blocks().length || this.root.lastElementChild.dataset.t === 'img') this.root.append(blockEl({ t: 'p' }));
    this.empty(); if (pos) this.setCaret(pos);
    this.last = JSON.stringify(this.get());
    if (!keep) { this.undoS = []; this.redoS = []; }
  }
  blocks() { return [...this.root.children].filter(e => e.classList.contains('b')); }
  /**
   * EN: Current content as a list of blocks.
   * DE: Aktueller Inhalt als Liste von Absätzen.
   * FR: Contenu actuel en liste de blocs.
   */
  get() {
    const r = this.blocks().map(e => {
      const d = e.dataset, b = { t: d.t || 'p' };
      if (b.t === 'img') { b.img = d.img; if (d.w) b.w = +d.w; } else b.h = htmlOf(e);
      if (d.done) b.done = true; if (d.in) b.in = +d.in; if (d.sz) b.sz = d.sz; if (d.al) b.al = d.al; if (d.v) b.v = JSON.parse(d.v);
      return b;
    });
    // EN: empty lines at the end
    // DE: leere Zeilen am Ende
    // FR: lignes vides à la fin
    while (r.length && r[r.length - 1].t === 'p' && !r[r.length - 1].h) r.pop();
    return r;
  }
  empty() { if (this.onpaint) this.onpaint(); const b = this.blocks(); this.root.classList.toggle('leer', b.length === 1 && b[0].dataset.t === 'p' && !b[0].textContent); }
  /**
   * EN: Notices changes and fills the undo list.
   * DE: Bemerkt Änderungen und füllt die Rückgängig-Liste.
   * FR: Détecte les changements et alimente l'annulation.
   */
  changed() {
    const now = JSON.stringify(this.get());
    this.empty();
    if (now === this.last) return;
    if (!this.undoT || Date.now() - this.undoT > 700 || this.force) { this.undoS.push(this.last); if (this.undoS.length > 150) this.undoS.shift(); }
    this.undoT = Date.now(); this.force = false; this.redoS = []; this.last = now;
    this.onchange();
  }
  /**
   * EN: Runs a change as one undo step.
   * DE: Führt eine Änderung als einen Rückgängig-Schritt aus.
   * FR: Exécute une modification en une seule étape d'annulation.
   */
  act(fn) { this.force = true; fn(); this.normalize(); this.changed(); this.undoT = 0; }
  undo() { this.step(this.undoS, this.redoS); } redo() { this.step(this.redoS, this.undoS); }
  step(from, to) { if (!from.length) return; to.push(this.last); const s = from.pop(); this.load(JSON.parse(s), true); this.last = s; this.undoT = 0; this.onchange(); }
  /**
   * EN: Repairs loose texts and nested lines the browser creates while typing and deleting.
   * DE: Repariert lose Texte und geschachtelte Zeilen, die der Browser beim Tippen und Löschen erzeugt.
   * FR: Répare les textes isolés et lignes imbriquées créés par le navigateur.
   */
  normalize() {
    const r = this.root, sel = getSelection(); let fix = null;
    const keep = sel.rangeCount ? [sel.anchorNode, sel.anchorOffset] : null;
    for (const n of [...r.childNodes]) {
      if (n.nodeType === 1 && (n.classList.contains('b') || n.classList.contains('vtag'))) continue;
      if (n.nodeType === 1 && n.nodeName === 'DIV') { n.className = 'b'; n.dataset.t = n.dataset.t || 'p'; fix = true; continue; }
      if (n.nodeType === 3 && !n.data) { n.remove(); continue; }
      const d = el('div.b'); d.dataset.t = 'p'; n.before(d); d.append(n); fix = true;
      while (d.nextSibling && (d.nextSibling.nodeType === 3 || !/^DIV$/.test(d.nextSibling.nodeName))) d.append(d.nextSibling);
    }
    for (const b of this.blocks()) for (const inner of [...b.querySelectorAll('div')]) { if (inner.classList.contains('b')) { b.after(inner); } else { inner.before(el('br')); inner.replaceWith(...inner.childNodes); } fix = true; }
    if (!this.blocks().length) { const d = blockEl({ t: 'p' }); r.append(d); this.setCaret([0, 0]); return; }
    for (const b of this.blocks()) if (!b.childNodes.length) b.append(el('br'));
    if (this.blocks().pop().dataset.t === 'img') r.append(blockEl({ t: 'p' }));
    if (fix && keep && r.contains(keep[0])) try { sel.collapse(keep[0], keep[1]); } catch (e) { /* place no longer exists | Stelle gibt es nicht mehr | l'endroit n'existe plus */ }
  }
  cur(node) { let n = node || (getSelection().rangeCount ? getSelection().anchorNode : null); if (!n || !this.root.contains(n)) return null; while (n && n.parentNode !== this.root) n = n.parentNode; return n && n.classList && n.classList.contains('b') ? n : null; }
  /**
   * EN: All blocks touched by the selection.
   * DE: Alle Absätze, die die Markierung berührt.
   * FR: Tous les blocs touchés par la sélection.
   */
  selected() {
    const s = getSelection(); if (!s.rangeCount || !this.root.contains(s.anchorNode)) { const b = this.blocks(); return b.length ? [b[b.length - 1]] : []; }
    const r = s.getRangeAt(0), l = this.blocks().filter(b => r.intersectsNode(b) && b.dataset.t !== 'img');
    return l.length ? l : [this.cur()].filter(Boolean);
  }
  offset(b) { const s = getSelection(); if (!s.rangeCount || !b) return 0; const r = document.createRange(); r.selectNodeContents(b); try { r.setEnd(s.anchorNode, s.anchorOffset); } catch (e) { return 0; } return r.toString().length; }
  caret() { const b = this.cur(); return b && document.activeElement === this.root ? [this.blocks().indexOf(b), this.offset(b)] : null; }
  /**
   * EN: Puts the cursor into block i at character o.
   * DE: Setzt die Schreibstelle in Absatz i an Zeichen o.
   * FR: Place le curseur dans le bloc i au caractère o.
   */
  setCaret([i, o]) {
    const bl = this.blocks(), b = bl[Math.min(i, bl.length - 1)]; if (!b) return;
    const w = document.createTreeWalker(b, NodeFilter.SHOW_TEXT); let n;
    while ((n = w.nextNode())) { if (o <= n.length) { getSelection().collapse(n, o); return; } o -= n.length; }
    getSelection().collapse(b, b.dataset.t === 'img' || (b.childNodes.length === 1 && b.firstChild.nodeName === 'BR') ? 0 : b.childNodes.length);
  }
  focusEnd() { this.root.focus({ preventScroll: true }); this.setCaret([1e9, 1e9]); }
  /**
   * EN: We handled the key ourselves. Old WebViews cannot cancel here and act as well: then our state is restored after "input".
   * DE: Die Taste haben wir selbst erledigt. Alte WebViews können hier nicht abbrechen und handeln zusätzlich: dann wird unser Stand nach „input“ wiederhergestellt.
   * FR: Nous avons traité la touche. Les anciennes WebView ne peuvent pas annuler ici : notre état est alors rétabli après « input ».
   */
  mine(e) { if (e.cancelable) { e.preventDefault(); return; } this.again = [[...this.root.childNodes].map(n => n.cloneNode(true)), this.caret()]; setTimeout(() => { this.again = null; }, 0); }
  /**
   * EN: Enter key: lists continue, an empty item ends the list.
   * DE: Eingabetaste: Listen gehen weiter, ein leerer Punkt beendet die Liste.
   * FR: Touche Entrée : les listes continuent, un élément vide termine la liste.
   */
  enter() {
    const s = getSelection(), b = this.cur(); if (!b || b.dataset.t === 'img') return false;
    const list = 'kln'.includes(b.dataset.t);
    // EN: pressing Enter twice ends the list
    // DE: zweimal Enter beendet die Liste
    // FR: deux fois Entrée termine la liste
    if (list && !b.textContent.replace(/\u200b/g, '')) {
      this.act(() => { if (b.dataset.in) this.shift(b, -1); else { b.dataset.t = 'p'; delete b.dataset.done; } }); return true;
    }
    this.act(() => {
      const r = s.getRangeAt(0); r.deleteContents();
      const c = this.cur(r.startContainer) || b, t = document.createRange(); t.selectNodeContents(c); t.setStart(r.startContainer, r.startOffset);
      const f = t.extractContents(), n = blockEl({ t: c.dataset.t === 'h' ? 'p' : c.dataset.t }); n.textContent = ''; n.append(f);
      for (const k of ['in', 'sz', 'al']) if (c.dataset[k] && c.dataset.t !== 'h') n.dataset[k] = c.dataset[k];
      if (!n.textContent) { n.textContent = ''; n.append(el('br')); } if (!c.textContent) { c.textContent = ''; c.append(el('br')); }
      c.after(n); this.setCaret([this.blocks().indexOf(n), 0]);
      n.scrollIntoView({ block: 'nearest' });
    });
    return true;
  }
  /**
   * EN: Backspace at the start of a line: outdent, make plain, or join lines.
   * DE: Rücktaste am Zeilenanfang: ausrücken, normal machen oder Zeilen verbinden.
   * FR: Retour arrière en début de ligne : désindenter, normaliser ou joindre.
   */
  backspace() {
    const s = getSelection(), b = this.cur(); if (!b || !s.isCollapsed || this.offset(b) > 0) return false;
    if (b.dataset.in) { this.act(() => this.shift(b, -1)); return true; }
    if (b.dataset.t !== 'p') { this.act(() => { b.dataset.t = 'p'; delete b.dataset.done; }); return true; }
    const bl = this.blocks(), i = bl.indexOf(b), p = bl[i - 1]; if (!p) return !b.textContent;
    if (p.dataset.t === 'img') { this.act(() => { p.remove(); }); return true; }
    // EN: join by ourselves: the browser would invent formatting
    // DE: selbst verbinden: der Browser erfindet sonst Formatierungen
    // FR: joindre nous-mêmes : le navigateur inventerait une mise en forme
    const len = p.textContent.length;
    this.act(() => { if (p.lastChild && p.lastChild.nodeName === 'BR') p.lastChild.remove(); if (b.lastChild && b.lastChild.nodeName === 'BR') b.lastChild.remove(); p.append(...b.childNodes); b.remove(); if (!p.childNodes.length) p.append(el('br')); this.setCaret([i - 1, len]); });
    return true;
  }
  key(e) {
    const c = e.ctrlKey || e.metaKey, k = e.key.toLowerCase();
    if (c && k === 'z') { e.preventDefault(); e.shiftKey ? this.redo() : this.undo(); }
    else if (c && k === 'y') { e.preventDefault(); this.redo(); }
    else if (c && ['b', 'i', 'u'].includes(k)) { e.preventDefault(); this.inline({ b: 'bold', i: 'italic', u: 'underline' }[k]); }
    else if (e.key === 'Tab') { e.preventDefault(); this.indent(e.shiftKey ? -1 : 1); }
  }
  /**
   * EN: Ticks boxes, opens links, selects pictures.
   * DE: Hakt Kästchen ab, öffnet Links, wählt Bilder aus.
   * FR: Coche les cases, ouvre les liens, sélectionne les images.
   */
  click(e) {
    const b = this.cur(e.target); this.root.querySelectorAll('.pick').forEach(x => x.classList.remove('pick'));
    const a = e.target.closest && e.target.closest('a'); if (a && this.root.contains(a)) { e.preventDefault(); this.onlink(a.href); return; }
    if (!b) return;
    if (b.dataset.t === 'k') { const r = b.getBoundingClientRect(), fs = parseFloat(getComputedStyle(b).fontSize); if (e.clientX - r.left < fs * 1.7) { this.act(() => { if (b.dataset.done) delete b.dataset.done; else b.dataset.done = 1; }); if (matchMedia('(pointer: coarse)').matches) this.root.blur(); } }
    if (b.dataset.t === 'img') { b.classList.add('pick'); this.onimage(b); }
  }
  shift(b, d) { const n = Math.max(0, Math.min(6, (+b.dataset.in || 0) + d)); if (n) b.dataset.in = n; else delete b.dataset.in; }
  indent(d) { this.act(() => this.selected().forEach(b => this.shift(b, d))); }
  type(t) { const l = this.selected(), off = l.every(b => b.dataset.t === t); this.act(() => l.forEach(b => { b.dataset.t = off ? 'p' : t; if (t !== 'k' || off) delete b.dataset.done; })); }
  attr(k, v) { this.act(() => this.selected().forEach(b => { if (v) b.dataset[k] = v; else delete b.dataset[k]; })); }
  inline(cmd) { this.root.focus({ preventScroll: true }); this.force = true; document.execCommand(cmd); }
  /**
   * EN: Text colour (fc) or marker (hl) for the selection.
   * DE: Schriftfarbe (fc) oder Textmarker (hl) für die Markierung.
   * FR: Couleur du texte (fc) ou surlignage (hl) de la sélection.
   */
  color(kind, name) {
    this.root.focus({ preventScroll: true });
    if (!getSelection().rangeCount || getSelection().isCollapsed) return false;
    this.act(() => {
      const s = getSelection();
      if (kind === 'hl' && !name) { const r = s.getRangeAt(0); this.root.querySelectorAll('[class*=hl-]').forEach(x => { if (r.intersectsNode(x)) x.className = x.className.replace(/hl-\w+/g, '').trim(); }); return; }
      document.execCommand(kind === 'fc' ? 'foreColor' : 'hiliteColor', false, kind === 'fc' ? FC[name] : HL[name]);
      const p = [s.anchorNode, s.anchorOffset, s.focusNode, s.focusOffset];
      this.root.querySelectorAll('font, span[style]').forEach(x => {
        const f = byHex(FC, x.color || x.style.color), h = byHex(HL, x.style.backgroundColor), n = el('span');
        const cls = [...x.classList].filter(c => !(f && c.startsWith('fc-')) && !(h && c.startsWith('hl-'))); if (f) cls.push('fc-' + f); if (h) cls.push('hl-' + h);
        if (cls.length) { n.className = cls.join(' '); n.append(...x.childNodes); x.replaceWith(n); } else x.replaceWith(...x.childNodes);
      });
      try { s.setBaseAndExtent(...p); } catch (e) { /* selection lost | Markierung verloren | sélection perdue */ }
    });
    return true;
  }
  /**
   * EN: Pastes pictures, or text without foreign formatting.
   * DE: Fügt Bilder ein oder Text ohne fremde Formatierung.
   * FR: Colle des images, ou du texte sans mise en forme étrangère.
   */
  paste(e) {
    e.preventDefault(); const c = e.clipboardData, files = [...c.files].filter(f => f.type.startsWith('image/'));
    if (files.length && !c.getData('text/plain')) { this.onfiles(files); return; }
    this.insertText(c.getData('text/plain').replace(/\r/g, ''));
  }
  /**
   * EN: Inserts text of several lines; "[ ]" and "-" become boxes and lists.
   * DE: Fügt mehrzeiligen Text ein; "[ ]" und "-" werden Kästchen und Listen.
   * FR: Insère un texte de plusieurs lignes ; « [ ] » et « - » deviennent cases et listes.
   */
  insertText(t) {
    if (!t) return;
    const lines = t.split('\n'); if (lines.length > 1 && !lines[lines.length - 1]) lines.pop();
    if (lines.length === 1) { this.force = true; document.execCommand('insertText', false, lines[0]); return; }
    this.act(() => {
      const s = getSelection(); let b = this.cur();
      if (b && b.dataset.t !== 'img') { const r = s.getRangeAt(0); r.deleteContents(); b = this.cur(r.startContainer) || b; const o = this.offset(b); const l = b.textContent.length;
        if (o < l) { const x = document.createRange(); x.selectNodeContents(b); x.setStart(s.anchorNode, s.anchorOffset); const f = x.extractContents(), n = blockEl({ t: b.dataset.t }); n.textContent = ''; n.append(f); b.after(n); }
      } else b = this.blocks().pop();
      const mk = z => { const m = /^\s*(?:[-*] )?\[([ xX])\] (.*)/.exec(z), l = /^\s*[-*•] (.*)/.exec(z), d = el('div'); d.textContent = m ? m[2] : l ? l[1] : z; return blockEl({ t: m ? 'k' : l ? 'l' : 'p', done: m && m[1] !== ' ', h: d.innerHTML }); };
      let first = 0, at = b; if (b.textContent) { b.append(lines[0]); first = 1; }
      for (const z of lines.slice(first)) { const n = mk(z); at.after(n); at = n; }
      if (!first && !b.textContent) b.remove();
      this.setCaret([this.blocks().indexOf(at), at.textContent.length]);
    });
  }
  /**
   * EN: Inserts a picture below the current line.
   * DE: Fügt ein Bild unter der aktuellen Zeile ein.
   * FR: Insère une image sous la ligne actuelle.
   */
  insertImage(id) {
    this.act(() => { const b = this.cur() || this.blocks().pop(), i = blockEl({ t: 'img', img: id }); b.after(i); if (!b.textContent && b.dataset.t === 'p') b.remove(); if (!i.nextElementSibling) i.after(blockEl({ t: 'p' })); this.setCaret([this.blocks().indexOf(i) + 1, 0]); i.scrollIntoView({ block: 'nearest' }); });
  }
}
