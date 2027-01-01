'use strict';
/*
 * EN: Simple line icons of our own (24x24) and helpers to build elements.
 * DE: Eigene, schlichte Strichsymbole (24x24) und Helfer zum Aufbau von Elementen.
 * FR: Icônes au trait maison (24x24) et aides pour créer des éléments.
 */
const ICONS = {
  cal: 'M4 6h16v14H4zM4 10h16M8 3v4M16 3v4M8 14h.01M12 14h.01M16 14h.01', left: 'M15 5l-7 7 7 7', right: 'M9 5l7 7-7 7',
  menu: 'M4 7h16M4 12h16M4 17h16', search: 'M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13zM15.5 15.5 20 20', plus: 'M12 5v14M5 12h14', back: 'M19 12H5M11 6l-6 6 6 6', x: 'M6 6l12 12M18 6 6 18', check: 'M5 12.5 10 17 19 7',
  rows1: 'M4 6h16M4 10h16M4 14h16M4 18h16', rows2: 'M4 5h16M4 8h10M4 13h16M4 16h10M4 21h16', cards: 'M4 4h7v9H4zM13 4h7v5h-7zM13 11h7v9h-7zM4 15h7v5H4z',
  sync: 'M19 8a8 8 0 0 0-14.3 1M5 4v5h5M5 16a8 8 0 0 0 14.3-1M19 20v-5h-5', print: 'M7 9V4h10v5M7 17H4v-8h16v8h-3M7 14h10v6H7z',
  lock: 'M6 11h12v9H6zM8.500 11V8a3.500 3.500 0 0 1 7 0v3M12 14.500v2', unlock: 'M6 11h12v9H6zM8.500 11V8a3.500 3.500 0 0 1 6.800-1.200M12 14.500v2',
  note: 'M5 4h14v11l-5 5H5zM19 15h-5v5M8 8h8M8 12h5', tag: 'M4 4h8l8 8-8 8-8-8zM8 8h.01', archive: 'M4 5h16v4H4zM5 9v10h14V9M10 13h4', unarchive: 'M4 5h16v4H4zM5 9v10h14V9M12 18v-6M9.500 14.500 12 12l2.500 2.500', trash: 'M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13M10 11v5M14 11v5',
  gear: 'M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6zM12 3v3M12 18v3M3 12h3M18 12h3M5.600 5.600l2.100 2.100M16.300 16.300l2.100 2.100M5.600 18.400l2.100-2.100M16.300 7.700l2.100-2.100',
  pin: 'M9 4h6l-1 6 3 3H7l3-3zM12 13v7', palette: 'M12 4a8 8 0 1 0 0 16c1.500 0 2-1 1.500-2-.6-1.300.2-2.500 1.500-2.500h2A3 3 0 0 0 20 12.500C20 7.500 16.400 4 12 4zM8 11h.01M11 8h.01M15 8.500h.01', more: 'M12 6h.01M12 12h.01M12 18h.01',
  list: 'M9 7h11M9 12h11M9 17h11M5 7h.01M5 12h.01M5 17h.01', num: 'M10 7h10M10 12h10M10 17h10M4.500 6 6 5v4M4 14h2.500L4 17.500h2.800', box: 'M5 5h14v14H5zM8.500 12l2.500 2.500 5-5.500',
  bold: 'M7 5h6a3.500 3.500 0 0 1 0 7H7zM7 12h7a3.500 3.500 0 0 1 0 7H7z', italic: 'M10 5h7M7 19h7M14 5l-4 14', under: 'M7 4v7a5 5 0 0 0 10 0V4M6 20h12', strike: 'M5 12h14M16 8c0-2-1.700-3-4-3s-4 1-4 3M8 16c0 2 1.700 3 4 3s4-1 4-3',
  size: 'M3 19 8.500 5 14 19M5 14h7M14.500 19l3-8 3 8M15.500 16.500h4', color: 'M6 16 12 4l6 12M8 12h8M5 20h14', mark: 'M5 20h14M8 15l8.500-9 2.500 2.500L10.500 17H8z', image: 'M4 5h16v14H4zM4 16l5-5 4 4 2-2 5 4M15 9h.01', undo: 'M8 5 4 9l4 4M4 9h10a5 5 0 0 1 0 10h-4', redo: 'M16 5l4 4-4 4M20 9H10a5 5 0 0 0 0 10h4',
  align: 'M4 6h16M7 10h10M4 14h16M7 18h10', indent: 'M4 5h16M11 10h9M11 14h9M4 19h16M4 9.500 7 12l-3 2.500', outdent: 'M4 5h16M11 10h9M11 14h9M4 19h16M7 9.500 4 12l3 2.500',
  people: 'M9 5a3 3 0 1 0 0 6 3 3 0 0 0 0-6zM3 19c0-3 2.500-5 6-5s6 2 6 5M16 5.500a3 3 0 0 1 0 5.500M18 14.500c2 .8 3 2.400 3 4.500', send: 'M7 10a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5zM17 4a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5zM17 15a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5zM9.200 11.300l5.600-3.500M9.200 13.700l5.600 3.500', copy: 'M8 8h11v11H8zM5 15V5h10', restore: 'M5 5v5h5M5.500 10A7.500 7.500 0 1 1 5 15M12 9v4l3 2',
  bell: 'M6 17V11a6 6 0 0 1 12 0v6l2 1H4zM10 20.500h4', camera: 'M4 8h4l1.500-3h5L16 8h4v11H4zM12 10a3.200 3.200 0 1 0 0 6.400 3.200 3.200 0 0 0 0-6.400z', spell: 'M3.500 13 7 4l3.500 9M4.700 10h4.600M13 4v9h2.500a2.400 2.400 0 0 0 0-4.800H13M15 8.200a2.100 2.100 0 0 0 0-4.200h-2M8 17.500l3.500 3.500L20 14', globe: 'M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM4 12h16M12 4c-5 5-5 11 0 16M12 4c5 5 5 11 0 16',
  pen: 'M5 19l1-4L16 5l3 3L9 18zM14 7l3 3', quit: 'M12 4v8M7 7a7 7 0 1 0 10 0', phone: 'M8 3h8v18H8zM11 18h2', pc: 'M3 5h18v11H3zM9 20h6M12 16v4', user: 'M12 5a3.500 3.500 0 1 0 0 7 3.500 3.500 0 0 0 0-7zM5 20c0-3.500 3-6 7-6s7 2.500 7 6', save: 'M12 4v10M8 10.500l4 4 4-4M5 19h14', key: 'M8 11a4 4 0 1 0 0 8 4 4 0 0 0 0-8zM11 12l8-8M16 7l2.500 2.500', info: 'M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM12 11v5M12 8h.01'
};
/**
 * EN: Creates the SVG of an icon.
 * DE: Erzeugt das SVG eines Symbols.
 * FR: Crée le SVG d'une icône.
 */
function icon(n) {
  const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg'), p = document.createElementNS(s.namespaceURI, 'path');
  s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('class', 'svg'); s.setAttribute('aria-hidden', 'true');
  p.setAttribute('d', ICONS[n]); s.append(p);
  return s;
}
/**
 * EN: el('div.class', {onclick, title}, children...). Text is always text, never HTML.
 * DE: el('div.klasse', {onclick, title}, Kinder...). Text immer als Text, nie als HTML.
 * FR: el('div.classe', {onclick, title}, enfants...). Le texte reste du texte, jamais du HTML.
 */
function el(sel, props, ...kids) {
  const [tag, ...cls] = sel.split('.'), e = document.createElement(tag || 'div');
  if (cls.length) e.className = cls.join(' ');
  for (const k in props || {}) {
    if (k.startsWith('on')) e.addEventListener(k.slice(2), props[k]);
    else if (k in e && k !== 'list') e[k] = props[k]; else e.setAttribute(k, props[k]);
  }
  e.append(...kids.flat().filter(x => x != null && x !== false));
  return e;
}
/**
 * EN: Round button with icon and accessible name.
 * DE: Runder Knopf mit Symbol und vorlesbarem Namen.
 * FR: Bouton rond avec icône et nom accessible.
 */
const ib = (ic, label, onclick, cls = '') => { const b = el('button.ic', { type: 'button', title: label, onclick }, icon(ic)); b.setAttribute('aria-label', label); if (cls) b.classList.add(cls); return b; };
