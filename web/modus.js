'use strict';
/*
 * EN: Phone: use with the server or only on this device. settings.solo: true = alone, false = syncs, missing = not chosen yet. While alone
 *     the core neither sends nor answers anything (Sync.on); pairings stay and can be continued.
 * DE: Handy: mit dem Server benutzen oder nur auf diesem Gerät. settings.solo: true = allein, false = gleicht ab, fehlt = noch nicht gewählt.
 *     Allein sendet und beantwortet der Kern nichts (Sync.on); Kopplungen bleiben und lassen sich fortsetzen.
 * FR: Téléphone : utiliser avec le serveur ou seulement sur cet appareil. settings.solo : true = seul, false = synchronise, absent = pas encore
 *     choisi. Seul, le noyau n'envoie et ne répond rien (Sync.on) ; les associations restent et peuvent reprendre.
 */
const solo = () => !S.env.linux && !!S.settings.solo;
/** EN: still to be asked? DE: noch zu fragen? FR: encore à demander ? */
const modeOpen = () => !S.env.linux && S.settings.solo == null && !S.peers.length;
async function setSolo(on) { await saveSettings({ solo: on }); if (on && S.settings.live) { await saveSettings({ live: false }); if (window.Android) Android.live(false); } await loadState(); drawList(); document.dispatchEvent(new Event('state')); if (!on) ui('sync').then(loadState).catch(() => 0); }

/**
 * EN: Looks for a server by itself and lets the user choose.
 * DE: Sucht selbst nach einem Server und lässt wählen.
 * FR: Cherche lui-même un serveur et laisse choisir.
 */
function modeDialog() {
  let open = true; const box = el('div.menu', {}), item = (ic, t, small, fn) => el('button', { type: 'button', onclick: fn }, icon(ic), el('span', {}, t, el('br'), el('small.dim', {}, small)));
  const c = dialog(tr('Wie möchtest du Notizen nutzen?'), el('div', {}, box, el('div.menu', {},
    S.peers.length ? item('sync', tr('Abgleich wieder einschalten'), S.peers.map(p => p.name).join(', '), async () => { c(); await setSolo(false); }) : null,
    item('phone', tr('Nur auf diesem Gerät'), tr('Ohne Server. Alle Notizen bleiben hier, es wird nichts abgeglichen. Später jederzeit änderbar.'), async () => { c(); await setSolo(true); toast(tr('Notizen läuft jetzt nur auf diesem Gerät')); }),
    item('people', tr('Anderes Gerät oder Adresse eingeben'), tr('Für ein zweites Handy oder wenn der Server nicht gefunden wird'), () => pairJoin(c)))), { onclose: () => { open = false; } });
  const show = (l, tries) => box.replaceChildren(...(l.length ? l.map(d => item('pc', tr('Mit „{0}“ verbinden', d.name), tr('Server gefunden: {0}', d.host) + (S.peers.some(p => p.dev === d.dev) ? ' · ' + tr('schon gekoppelt') : ''), () => pairCode(d, c))) :
    [el('p' + (S.wlan ? '.dim' : '.err'), { role: 'status' }, !S.wlan ? tr('Du bist gerade nicht im WLAN. Koppeln und Abgleichen geht nur im WLAN.') : tries < 2 ? tr('Suche den Notizen-Server im WLAN …') : tr('Kein Server gefunden. Läuft der Docker-Container, und ist dieses Gerät im gleichen WLAN? Die Suche läuft weiter.'))]));
  show([], 0); let last = '[]';
  (async () => { for (let k = 1; open; k++) { let r; try { r = await ui('scan'); } catch (e) { r = { devices: [] }; } if (!open) return; const l = r.devices.filter(d => d.server).sort((a, b) => a.name.localeCompare(b.name)), now = JSON.stringify(l.map(d => [d.dev, d.host, d.port, d.name])) + (k < 2);
    if (now !== last) show(l, k); last = now; await new Promise(x => setTimeout(x, 1500)); } })();
}
