/*
 * EN: Spell checking in a background thread, fully offline. Messages: {id, op, langs, words|word} -> {id, ok|list, failed}.
 *     A word is correct as soon as ONE of the chosen languages knows it.
 * DE: Rechtschreibprüfung in einem Hintergrund-Thread, ganz ohne Internet. Nachrichten: {id, op, langs, words|word} -> {id, ok|list, failed}.
 *     Ein Wort gilt als richtig, sobald EINE der gewählten Sprachen es kennt.
 * FR: Correction orthographique dans un fil d'arrière-plan, sans Internet. Messages : {id, op, langs, words|word} -> {id, ok|list, failed}.
 *     Un mot est correct dès qu'UNE des langues choisies le connaît.
 */
import { createHunspellFromStrings } from './Hunspell.js';
const FILES = { en: ['en-gb', 'en'] };
const dicts = new Map();

async function load(file) {
  const r = await fetch('/dict/' + file + '.dict');
  if (!r.ok) throw new Error(file);
  const text = await new Response(r.body.pipeThrough(new DecompressionStream('gzip'))).text(), cut = text.indexOf('\0');
  return createHunspellFromStrings(text.slice(0, cut), text.slice(cut + 1));
}
/** EN: Loads what is needed, frees the rest. DE: Lädt Nötiges, gibt den Rest frei. FR: Charge le nécessaire, libère le reste. */
async function use(langs, failed) {
  const want = langs.flatMap(l => FILES[l] || [l]);
  for (const [f, d] of dicts) if (!want.includes(f)) { if (d) d.dispose(); dicts.delete(f); }
  for (const f of want) if (!dicts.has(f)) try { dicts.set(f, await load(f)); } catch (e) { dicts.set(f, null); console.warn('dict', f, e); }
  for (const f of want) if (!dicts.get(f)) failed.push(f);
  return want.map(f => dicts.get(f)).filter(Boolean);
}
const known = (ds, w) => ds.some(d => d.testSpelling(w));
function ok(ds, w) {
  w = w.replace(/’/g, "'");
  return known(ds, w) || (w.includes('-') && w.split('-').every(x => !x || known(ds, x)));
}
let queue = Promise.resolve();
onmessage = e => { queue = queue.then(async () => {
  const { id, op, langs, words, word } = e.data, failed = [];
  try {
    const ds = await use(langs, failed);
    if (op === 'check') postMessage({ id, ok: words.map(w => !ds.length || ok(ds, w)), failed });
    else {
      const lists = ds.map(d => d.getSpellingSuggestions(word.replace(/’/g, "'"))), list = [];
      for (let i = 0; i < 8; i++) for (const l of lists) if (l[i] && !list.includes(l[i])) list.push(l[i]);
      postMessage({ id, list: list.slice(0, 8), failed });
    }
  } catch (x) { postMessage({ id, ok: words && words.map(() => true), list: [], failed, error: String(x) }); }
}); };
