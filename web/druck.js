'use strict';
/*
 * EN: Printing: several notes on an A4 sheet. Nothing is ever cut off: what does not fit continues in the next field.
 * DE: Drucken: mehrere Notizen auf ein A4-Blatt. Es wird nie etwas abgeschnitten: was nicht passt, geht im nächsten Feld weiter.
 * FR: Impression : plusieurs notes sur une feuille A4. Rien n'est jamais coupé : ce qui ne tient pas continue dans la case suivante.
 */
const GRID = { 1: [1, 1], 2: [1, 2], 4: [2, 2], 6: [2, 3], 8: [2, 4], '3x3': [3, 3] };

/**
 * EN: Empty printed card with title and date line; returns [card, text area].
 * DE: Leere Druckkarte mit Titel und Datumszeile; liefert [Karte, Textfeld].
 * FR: Carte d'impression vide avec titre et date ; renvoie [carte, zone de texte].
 */
function printCard(n, o, cont) {
  const c = el('div.pn' + (o.color ? (n.color ? '.c-' + n.color : '') + (n.bg ? '.g-' + n.bg : '') : '.sw0') + (n.size ? '.f-' + n.size : '') + (n.font ? '.ff-' + n.font : ''));
  const body = el('div.pb');
  if (n.title || cont) c.append(el('div.pt', {}, (n.title || tr('Notiz')) + (cont ? ' (' + tr('Fortsetzung') + ')' : '')));
  c.append(body);
  if (o.date) c.append(el('div.pf', {}, S.contacts.length || n.by !== S.uid ? tr('Geändert {0} von {1}', fmtFull(n.modified), n.byName) : tr('Geändert {0}', fmtFull(n.modified))));
  return [c, body];
}

/**
 * EN: Splits a block that is too long by itself at a word boundary.
 * DE: Teilt einen Absatz, der allein schon zu lang ist, an einer Wortgrenze.
 * FR: Coupe entre deux mots un bloc trop long à lui seul.
 */
function splitBlock(b, fits) {
  if (b.t === 'img') return null;
  const d = el('div'); d.append(safe(b.h));
  const len = d.textContent.length; let lo = 0, hi = len;
  const cut = k => { const r = document.createRange(), x = el('div'), y = el('div'); x.append(safe(b.h));
    const w = document.createTreeWalker(x, NodeFilter.SHOW_TEXT); let n, o = k; while ((n = w.nextNode()) && o > n.length) o -= n.length;
    if (!n) return [x, y]; r.setStart(n, o); r.setEnd(x, x.childNodes.length); y.append(r.extractContents()); return [x, y]; };
  while (lo < hi) { const m = (lo + hi + 1) >> 1; if (fits({ ...b, h: cut(m)[0].innerHTML })) lo = m; else hi = m - 1; }
  if (lo < 1) return null;
  const t = d.textContent.slice(0, lo), sp = Math.max(t.lastIndexOf(' '), t.lastIndexOf('\n')); if (sp > lo * 0.5) lo = sp + 1;
  const [x, y] = cut(lo);
  return [{ ...b, h: x.innerHTML }, { ...b, t: 'kln'.includes(b.t) ? 'p' : b.t, h: y.innerHTML }];
}

/**
 * EN: Lays out the notes on sheets inside host and returns the number of pages. o: per ('3x3', 'auto', 1..8), quer, color, date, pt.
 * DE: Verteilt die Notizen auf Blätter in host und liefert die Seitenzahl. o: per ('3x3', 'auto', 1..8), quer, color, date, pt.
 * FR: Répartit les notes sur des feuilles dans host et renvoie le nombre de pages. o : per ('3x3', 'auto', 1..8), quer, color, date, pt.
 */
async function layoutPages(notes, o, host) {
  host.textContent = '';
  const pages = [], auto = o.per === 'auto', dyn = o.per === '3x3', per = auto ? 0 : o.per, tag = v => S.verName(v);
  let page, cell, used = 0;
  const newPage = () => {
    page = el('div.sheet' + (o.quer ? '.quer' : '') + '.p' + (per || 'a')); const g = el('div.grid'); page.append(g); page.style.fontSize = o.pt + 'pt';
    let [c, r] = auto ? [o.quer ? 3 : 2, 1] : GRID[per]; if (o.quer && !auto && !dyn) [c, r] = [r, c];
    g.style.gridTemplateColumns = `repeat(${c}, minmax(0, 1fr))`; g.style.gridTemplateRows = `repeat(${r}, minmax(0, 1fr))`;
    page.cells = c * r; page.g = g; host.append(page); pages.push(page); used = 0;
    page.free = Array.from({ length: r }, () => Array(c).fill(true));
  };
  const newCell = () => { if (!page || used >= page.cells) newPage(); cell = el('div.cell' + (auto ? '.flow' : '.full')); page.g.append(cell); used++; };
  const over = body => auto ? cell.scrollHeight > cell.clientHeight + 1 : body.scrollHeight > body.clientHeight + 1;
  const imgs = [...new Set(notes.flatMap(n => n.blocks.filter(b => b.img).map(b => b.img)))];
  await Promise.all(imgs.map(i => { const x = new Image(); x.src = imgUrl(i); return x.decode().catch(() => 0); }));
  /** EN: fills a full card, returns what did not fit. DE: füllt ein Feld und gibt zurück, was nicht passte. FR: remplit une case et renvoie le reste. */
  const fill = async (body, rest) => {
    let lo = 0, hi = rest.length - 1; const show = l => { renderBlocks(body, l, tag); return !over(body); };
    while (lo < hi) { const m = (lo + hi + 1) >> 1; await 0; if (show(rest.slice(0, m))) lo = m; else hi = m - 1; }
    const head = rest.slice(0, lo), sp = rest[lo] ? splitBlock(rest[lo], b => show([...head, b])) : null;
    if (sp && (sp[0].h.length > 40 || !lo)) { renderBlocks(body, [...head, sp[0]], tag); return [sp[1], ...rest.slice(lo + 1)]; }
    if (lo) { renderBlocks(body, head, tag); return rest.slice(lo); }
    renderBlocks(body, rest.slice(0, 1), tag); body.querySelectorAll('img').forEach(i => { i.style.maxHeight = Math.max(40, body.clientHeight - 20) + 'px'; }); return rest.slice(1);
  };
  const ready = body => Promise.all([...body.querySelectorAll('img')].map(i => i.decode().catch(() => 0)));
  /*
   * EN: 3 x 3: each note takes 1, 2 or 3 rows of a column, whatever it needs; three long notes stand side by side.
   * DE: 3 x 3: jede Notiz belegt 1, 2 oder 3 Felder einer Spalte, je nach Länge; drei lange stehen nebeneinander.
   * FR: 3 x 3 : chaque note occupe 1, 2 ou 3 cases d'une colonne selon sa longueur ; trois longues notes sont côte à côte.
   */
  const place = (span, from) => {
    const find = () => { for (let r = 0; r + span <= 3; r++) for (let c = from; c < 3; c++) if ([...Array(span).keys()].every(i => page.free[r + i][c])) return [r, c]; return null; };
    let p = page && find(); if (!p) { newPage(); from = 0; p = find(); }
    for (let i = 0; i < span; i++) page.free[p[0] + i][p[1]] = false;
    cell = el('div.cell.full'); cell.style.gridArea = `${p[0] + 1} / ${p[1] + 1} / span ${span} / span 1`; page.g.append(cell); return p[1];
  };
  if (dyn) {
    newPage(); const probe = pages.pop(); page = null;                    // EN: measuring sheet. DE: Blatt nur zum Messen. FR: feuille de mesure.
    for (const n of notes) {
      let rest = n.blocks.length ? n.blocks.slice() : [{ t: 'p', h: '' }], cont = false, col = -1;
      while (rest.length) {
        let span = 1;
        for (; span <= 3; span++) {
          const x = el('div.cell.full'), [c, body] = printCard(n, o, cont); x.style.gridArea = `1 / 1 / span ${span} / span 1`; probe.g.replaceChildren(x); x.append(c);
          renderBlocks(body, rest, tag); await ready(body); if (!over(body)) break;
        }
        col = place(Math.min(span, 3), col + 1);
        const [c, body] = printCard(n, o, cont); cell.append(c); renderBlocks(body, rest, tag); await ready(body);
        if (span <= 3) break;
        rest = await fill(body, rest); cont = true;
      }
    }
    probe.remove(); return pages.length;
  }
  for (const n of notes) {
    let rest = n.blocks.slice(), cont = false;
    if (!rest.length) rest = [{ t: 'p', h: '' }];
    while (rest.length) {
      if (!auto || !cell) newCell();
      let [c, body] = printCard(n, o, cont); cell.append(c);
      renderBlocks(body, rest, tag); await ready(body);
      if (!over(body)) break;
      // EN: next column
      // DE: nächste Spalte
      // FR: colonne suivante
      if (auto && cell.children.length > 1) { c.remove(); newCell(); continue; }
      rest = await fill(body, rest);
      cont = true; if (auto) newCell();
    }
  }
  return pages.length;
}

/**
 * EN: Dialog with preview, printing and PDF.
 * DE: Dialog mit Vorschau, Druck und PDF.
 * FR: Dialogue avec aperçu, impression et PDF.
 */
async function printDialog(ids) {
  const notes = []; let closed = 0;
  for (const id of ids) { try { const n = await api('GET', 'notes/' + id); if (n.locked && !n.unlocked) closed++; else notes.push(n); } catch (e) { /* gone meanwhile | inzwischen weg | disparu entre-temps */ } }
  if (closed) toast(tr('Geschützte Notizen werden nicht gedruckt. Bitte einzeln öffnen und drucken.')); if (!notes.length && closed) return;
  if (!notes.length) { toast(tr('Keine Notiz zum Drucken')); return; }
  const o = Object.assign({ per: '3x3', quer: false, color: true, date: true, pt: 11 }, S.settings.print2 || {});
  const pre = el('div.pre'), info = el('p.dim'); let run = 0;
  const draw = async () => {
    const my = ++run, h = el('div.meas'); document.body.append(h);
    info.textContent = tr('Seiten werden aufgeteilt …');
    const k = await layoutPages(notes, o, h);
    if (my !== run) { h.remove(); return; }
    pre.textContent = ''; pre.append(...h.children); h.remove();
    const z = Math.min(1, (pre.clientWidth - 40) / pre.firstChild.offsetWidth); for (const p of pre.children) p.style.zoom = z;
    info.textContent = tr('Notizen: {0} · Seiten: {1}', notes.length, k);
    saveSettings({ print2: o });
  };
  const sel = (label, key, opts) => { const s = el('select', { onchange: () => { o[key] = s.value; draw(); } }, opts.map(([v, t]) => el('option', { value: v, selected: String(o[key]) === String(v) }, t))); return el('label.f', {}, label, s); };
  const chk = (label, key) => el('label.chk', {}, el('input', { type: 'checkbox', checked: o[key], onchange: e => { o[key] = e.target.checked; draw(); } }), label);
  const out = async pdf => {
    const p = document.getElementById('print'); p.textContent = '';
    p.append(...[...pre.children].map(x => { const c = x.cloneNode(true); c.style.zoom = ''; return c; }));
    const st = el('style', { id: 'pagestyle' }, `@page { size: A4 ${o.quer ? 'landscape' : 'portrait'}; margin: 0 }`); document.head.append(st);
    await Promise.all([...p.querySelectorAll('img')].map(i => i.decode().catch(() => 0)));
    const title = document.title; document.title = notes.length === 1 && notes[0].title ? notes[0].title : tr('Notizen');
    try {
      if (pdf) { const f = await window.Desktop.pdf(document.title, !!o.quer); if (f) toast(tr('Gespeichert') + ': ' + f); } else if (window.Desktop) { const e = await window.Desktop.print(!!o.quer); if (e) toast(trError(e)); } else window.print();
    } catch (e) { toast(tr('Das hat nicht geklappt') + ': ' + e.message); }
    document.title = title; st.remove(); p.textContent = '';
  };
  const box = el('div.prt', {}, el('div.opt', {}, sel(tr('Notizen je Blatt'), 'per', [['3x3', '3 × 3'], ['auto', tr('Zwei Spalten, fortlaufend')], [1, '1'], [2, '2'], [4, '4'], [6, '6'], [8, '8']]),
    el('p.dim', { id: 'prthint' }, tr('Bei 3 × 3 bekommen lange Notizen zwei Felder oder eine ganze Spalte. Bei lauter langen Notizen stehen drei nebeneinander.')),
    sel(tr('Schriftgröße'), 'pt', [[8, tr('Klein')], [9.5, tr('Etwas kleiner')], [11, tr('Normal')], [14, tr('Groß')], [18, tr('Sehr groß')]]), chk(tr('Querformat'), 'quer'), chk(tr('Farben und Hintergründe'), 'color'), chk(tr('Datum drucken'), 'date'), info,
    el('div.act', {}, window.Desktop && el('button.btn', { onclick: () => out(true) }, tr('Als PDF speichern')), el('button.btn.main', { onclick: () => out(false) }, icon('print'), tr('Drucken')))), pre);
  dialog(tr('Drucken'), box, { wide: true });
  draw();
}
