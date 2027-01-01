#!/bin/bash
# EN: Tests API and login in Docker mode: api_test.sh ADDRESS PASSWORD
# DE: Prüft API und Anmeldung im Docker-Betrieb: api_test.sh ADRESSE PASSWORT
# FR: Teste l'API et la connexion en mode Docker : api_test.sh ADRESSE MOT_DE_PASSE
U=$1; n=0; f=0; J=$(mktemp); trap 'rm -f $J $J.png' EXIT
t() { n=$((n+1)); [[ "$2" == *"$3"* ]] || { f=$((f+1)); echo "FEHLER $1: $2"; }; }
c() { curl -s -m 10 "$@"; }
t "ohne Schluessel" "$(c $U/api/v1/notes)" Zugangs
t "Startseite = Anmeldung" "$(c $U/)" Passwort
t "falsches Passwort" "$(c -i -d pw=falsch $U/login)" falsch=1
c -c $J -d "pw=$2" $U/login >/dev/null; t "angemeldet" "$(c -b $J $U/)" editpane
t "ohne Kopfzeile" "$(c -b $J -d '{}' $U/ui/token/new)" Kopfzeile
K=$(c -b $J -H 'X-Notizen: 1' -d '{"name":"Test"}' $U/ui/token/new | grep -o 'nz_[0-9a-f]*'); R=$(c -b $J -H 'X-Notizen: 1' -d '{"name":"Lesen","readonly":true}' $U/ui/token/new | grep -o 'nz_[0-9a-f]*')
A="Authorization: Bearer $K"; P=$U/api/v1
t info "$(c -H "$A" $P/info)" '"app":"notizen"'
I=$(c -H "$A" -d '{"title":"Film","text":"[ ] Heute 20:15\n- arte ß €","color":"blau"}' $P/notes); t anlegen "$I" '"t":"k"'; ID=$(grep -o '"id":"[^"]*' <<<"$I" | cut -c7-)
t anhaengen "$(c -H "$A" -d '{"text":"[x] Butter"}' $P/notes/$ID/append)" '"done":true'
t aendern "$(c -H "$A" -X PATCH -d '{"pinned":true,"labels":["TV"]}' $P/notes/$ID)" '"pinned":true'
t suchen "$(c -H "$A" "$P/notes?q=arte%20%C3%9F")" "$ID"; t labels "$(c -H "$A" $P/labels)" TV; t leer "$(c -H "$A" "$P/notes?q=gibtsnicht")" '"notes":[]'
convert -size 40x30 xc:red $J.png; B=$(c -H "$A" --data-binary @$J.png $P/images); t bild "$B" image; BI=$(grep -o '[0-9a-f]\{40\}' <<<"$B"); t "bild lesen" "$(c -H "$A" $P/images/$BI | file -)" "PNG image data, 40 x 30"
D=$(( ($(date +%s) + 86400) * 1000 )); X=$(c -H "$A" -X PATCH -d "{\"due\":$D,\"lead\":60,\"repeat\":\"week\"}" $P/notes/$ID); t termin "$X" "\"due\":$D"; t vorlauf "$X" '"lead":60'
t "view=due" "$(c -H "$A" "$P/notes?view=due")" "$ID"; t "view falsch" "$(c -i -H "$A" "$P/notes?view=xx")" " 400 "
X=$(c -H "$A" -X PATCH -d '{"dueDone":true}' $P/notes/$ID); t weitergerueckt "$X" '"dueDone":false'; [[ "$X" != *"\"due\":$D"* ]] || t "due verschoben" alt neu
t "Termin weg" "$(c -H "$A" -X PATCH -d '{"due":0}' $P/notes/$ID)" '"due":0'
X=$(c -H "$A" -d '{"password":"geheim"}' $P/notes/$ID/lock); L=$(grep -o '"lock":"[0-9a-f]*' <<<"$X" | cut -c9-); t schuetzen "$X" '"unlocked":true'; X=$(c -H "$A" $P/notes/$ID); t "Text weg" "$X" '"text":""'; [[ "$X" != *20:15* ]] || t "Text zu sehen" alt neu
t "mit Marke lesbar" "$(c -H "$A" -H "X-Lock: $L" $P/notes/$ID)" 20:15; t "anhaengen gesperrt" "$(c -i -H "$A" -d '{"text":"x"}' $P/notes/$ID/append)" " 423 "; t "anhaengen mit Marke" "$(c -H "$A" -H "X-Lock: $L" -d '{"text":"dazu"}' $P/notes/$ID/append)" dazu; t "falsches Notizpasswort" "$(c -i -H "$A" -d '{"password":"nein"}' $P/notes/$ID/unlock)" " 403 "
BV=$(c -H "$A" -H "X-Lock: $L" --data-binary @$J.png $P/images | grep -o '[0-9a-f]\{40\}'); t "Bild gesperrt" "$(c -i -H "$A" $P/images/$BV | head -1)" " 423 "; t "Bild mit Marke" "$(c -H "$A" "$P/images/$BV?lock=$L" | file -)" "PNG image data, 40 x 30"
t "Nur-Lesen darf oeffnen" "$(c -H "Authorization: Bearer $R" -d '{"password":"geheim"}' $P/notes/$ID/unlock)" 20:15; c -H "$A" -H "X-Lock: $L" -d '{}' $P/notes/$ID/close >/dev/null; t "Marke ungueltig" "$(c -H "$A" -H "X-Lock: $L" $P/notes/$ID)" '"text":""'
L=$(c -H "$A" -d '{"password":"geheim"}' $P/notes/$ID/unlock | grep -o '"lock":"[0-9a-f]*' | cut -c9-); t "Schutz weg" "$(c -H "$A" -H "X-Lock: $L" -d '{}' $P/notes/$ID/free)" '"locked":false'
t "Sprache" "$(c -b $J $U/lang.js)" window.LANG; t "Woerterbuch" "$(c -b $J $U/dict/fr.dict | file -)" gzip
t "kein Bild" "$(c -H "$A" -d 'hallo' $P/images)" JPEG
t "nur lesen" "$(c -H "Authorization: Bearer $R" -d '{}' $P/notes)" "nur lesen"; t "lesen geht" "$(c -H "Authorization: Bearer $R" $P/notes)" "$ID"
t "Schluessel nicht fuer /ui" "$(c -H "$A" $U/ui/state)" anmelden; t "Pfad" "$(c --path-as-is $U/../state.json)" "gibt es nicht"; t "Unsinn" "$(c -H "$A" -d 'kein json' $P/notes)" error
S=$(c -H "$A" $P/info | grep -o '"seq":[0-9]*' | cut -c7-); (sleep 1; c -H "$A" -X DELETE $P/notes/$ID >/dev/null) & T=$(date +%s%N); X=$(c -H "$A" "$P/changes?since=$S&wait=8"); D=$(( ($(date +%s%N)-T)/1000000 )); t "warten $D ms" "$([ $D -gt 700 ] && [ $D -lt 4000 ] && echo ja)" ja
t papierkorb "$(c -H "$A" "$P/notes?view=trash")" "$ID"; c -b $J $U/ui/backup -o $J.png; t sicherung "$(unzip -l $J.png)" notizen.json
wait; echo "API: $n Pruefungen, $f Fehler"; exit $((f>0))
