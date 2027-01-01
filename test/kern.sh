#!/bin/bash
# EN: Tests core and sync with simulated devices (five parts at the same time).
# DE: Prüft Kern und Abgleich mit simulierten Geräten (fünf Teile gleichzeitig).
# FR: Teste le noyau et la synchronisation avec des appareils simulés (cinq parties en parallèle).
set -e; cd "$(dirname "$0")/.."
mkdir -p build/core build/test
javac -nowarn -encoding UTF-8 --release 11 -cp libs/android-json.jar -d build/core core/de/notizen/*.java linux/Main.java 2>&1 | grep -v Hinweis || true
javac -encoding UTF-8 -cp libs/android-json.jar:build/core -d build/test test/KernTest.java test/de/notizen/*.java
# im Arbeitsspeicher, weil jede Notiz einzeln auf die Platte gesichert wird; fuenf unabhaengige Teile gleichzeitig
T=$(mktemp -d -p /dev/shm); trap 'rm -rf "$T"' EXIT
r=0; ps=()
for w in "" zufall verwaltung kalender schloss; do mkdir "$T/d$w"; timeout 100 java -cp libs/android-json.jar:build/core:build/test KernTest "$T/d$w" $w & ps+=($!); done
for p in "${ps[@]}"; do wait $p || r=1; done
exit $r
