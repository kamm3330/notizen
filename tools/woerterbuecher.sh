#!/bin/bash
# EN: Builds web/dict/*.dict (gzip of "aff \0 dic") and web/spell/ from npm packages; needs npm and curl.
# DE: Baut web/dict/*.dict (gzip aus "aff \0 dic") und web/spell/ aus npm-Paketen; braucht npm und curl.
# FR: Construit web/dict/*.dict (gzip de « aff \0 dic ») et web/spell/ à partir de paquets npm ; nécessite npm et curl.
set -eo pipefail
cd "$(dirname "$0")/.."; C=cache/woerter; mkdir -p $C web/dict web/spell
hole() { [ -f "$C/$2/package.json" ] && return; mkdir -p "$C/$2"; curl -fsS "$(npm view "$1" dist.tarball)" | tar xz -C "$C/$2" --strip-components=1; }
hole hunspell-wasm engine
for l in de en en-gb fr; do
  hole dictionary-$l $l
  { cat $C/$l/index.aff; printf '\0'; cat $C/$l/index.dic; } | gzip -9n > web/dict/$l.dict
done
for f in Hunspell WasmMemoryManager TypedArray Utf8 Utilities; do sed -e "s#'../wasm/hunspell.js'#'./engine.js'#" -e '/sourceMappingURL/d' $C/engine/dist/$f.js > web/spell/$f.js; done
sed 's/"hunspell.wasm"/"engine.wasm"/g' $C/engine/wasm/hunspell.js > web/spell/engine.js; \cp -f $C/engine/wasm/hunspell.wasm web/spell/engine.wasm
{ echo "Hunspell (WebAssembly): $(node -p "require('./$C/engine/package.json').license")"; for l in $C/{de,en-gb,en,fr}/index.dic; do d=$(dirname $l); node -p "const p=require('./$d/package.json'); p.name+' '+p.version+': '+p.license+'  https://github.com/wooorm/dictionaries/tree/main/dictionaries/'+p.name.slice(11)"; done; } > web/dict/LIZENZEN.txt
du -sh web/dict web/spell
