# Notizen: Aufbau

**Deutsch** · [English](ARCHITECTURE.en.md) · [Français](ARCHITECTURE.fr.md)

Ein Kern in Java und eine Oberfläche in HTML/JavaScript werden überall benutzt. Android, AppImage und Docker sind nur dünne Hüllen darum.

```
 Android-App (WebView)     AppImage (Electron)     Browser (Docker)
        └──────────────── web/  Oberfläche ──────────────┘
                              │ HTTP auf dem eigenen Gerät (/ui, /api/v1)
                          core/  Java-Kern ── Dateien im Datenordner
                              │ verschlüsselt, nur WLAN (/peer, /pair)
                          Kern eines anderen Geräts
```

## Ordner

| Ordner | Inhalt |
|---|---|
| `core/de/notizen/` | `Core` Speicher, `Merge` Versionen und Zusammenführen, `Sync` Abgleich und Koppeln, `Reminders` Termine, `Ics` Kalenderdateien, `Lock` Notizen mit Passwort, `Api` und `Http` Server, `Text`, `Lang` |
| `web/` | `app.js` Liste und Rahmen, `editor.js` Editor, `spell.js` + `spell/` Rechtschreibung, `termin.js` Termine und Kamera, `kalender.js` Kalender, Einladungen, Schriftgrößen, `modus.js` mit Server oder allein, `schloss.js` Notizen mit Passwort, `druck.js` Drucken, `settings.js` Dialoge, `i18n.js` Übersetzung, `icons.js`, `alt.js` (alte WebViews), `style.css` |
| `web/dict/`, `web/lang/` | Wörterbücher und Sprachen (beide erzeugt) |
| `android/` | `App` hält den Kern, `MainActivity` Fenster, `Bell` Erinnerungen, `SyncJob`, `LiveService`, `Wake`, `Bilder` Bildaustausch |
| `linux/` | `Main.java` Start, `app/main.js` Fenster, `app/preload.js` Brücke |
| `i18n/` | Übersetzungen, `tools/` Erzeugen der Wörterbücher, `docker/`, `test/` |

## Daten

```
state.json      Identität, Benutzer, Kopplungen (mit Schlüsseln), Einstellungen, API-Schlüssel (nur als Prüfsumme)
notes/ID.json   eine Datei je Notiz
images/…        Bilder, benannt nach Prüfsumme
```

Eine Notiz hat vier Teile, jeder mit eigenem Versionsvektor `vv` (ein Zähler je Gerät):

| Teil | Inhalt | Wer ihn bekommt |
|---|---|---|
| `c` | Titel, Absätze | alle, mit denen die Notiz geteilt ist |
| `m` | Farbe, Hintergrund, Schrift, Papierkorb, Termin | alle, mit denen die Notiz geteilt ist |
| `s` | Besitzer, geteilt mit | alle, mit denen die Notiz geteilt ist |
| `p` | angepinnt, Archiv, Labels | nur Geräte desselben Benutzers |

Zwei Fassungen werden über die Vektoren verglichen. Ist eine neuer, gewinnt sie. Haben sich beide geändert, führt `Merge` die Inhalte zeilenweise zusammen: Gleiche Zeilen bleiben einmal stehen, abweichende Stellen erscheinen doppelt mit Benutzer, Gerät und Zeit. Bei den anderen Teilen zählt die spätere Zeit. Das Ergebnis hängt nicht von der Reihenfolge ab, deshalb sind am Ende alle Geräte gleich.

## Abgleich

1. Jedes Gerät kann anfangen, sobald sich etwas ändert, sonst alle 30 Sekunden (am Handy, solange die App offen ist oder „Immer sofort abgleichen“ an ist, sonst etwa alle 15 Minuten). Ein UDP-Rundruf „Ich bin da“ beschleunigt das.
2. `digest`: eine Prüfsumme vergleichen. Gleich: fertig.
3. `heads`: Versionsvektoren austauschen, Neueres holen, zusammenführen, den Rest mit `push` senden.
4. `getimage` / `putimage`: fehlende Bilder.

Vor dem Senden entscheidet `Sync.view`, was das andere Gerät sehen darf; vor dem Annehmen prüft `Sync.accept`, was es ändern darf.

**Verschlüsselung:** Jede Kopplung hat einen eigenen 256-Bit-Schlüssel (AES-256-GCM). Eine Antwort ist an ihre Anfrage gebunden. **Koppeln:** Der 8-stellige Code und ein Schlüsseltausch (ECDH auf P-256) ergeben zusammen den Schlüssel, der Code lässt sich also nicht im Netz mitlesen. Er gilt 5 Minuten und 5 Versuche.

## Oberfläche und Kern

Die Oberfläche spricht nur mit dem Kern auf dem eigenen Gerät. Außerhalb von Docker braucht sie ein Sitzungs-Cookie, das die Hülle mitgibt; ändernde Aufrufe brauchen außerdem die Kopfzeile `X-Notizen: 1`. `/ui/…` gehört der Oberfläche und kann sich jederzeit ändern; andere Programme nehmen `/api/v1` ([Beschreibung](API.de.md)).

**Rechtschreibung:** `spell.js` markiert falsche Wörter über die CSS Highlight API, der Text selbst wird nie verändert. Ein Worker führt Hunspell (WebAssembly) mit den Wörterbüchern in `web/dict` aus. Nichts geht ins Internet.

**Erinnerungen:** Der Termin wird im Teil `m` abgeglichen. Ob schon geklingelt wurde, merkt sich jedes Gerät selbst. Android stellt für die nächste einen genauen Wecker (`Bell`), Linux sieht alle paar Sekunden nach und zeigt eine Desktop-Meldung. Unter Linux muss das Programm dafür laufen, im Fenster oder im Hintergrund.

**Kalender:** Jeder Termin ist eine Notiz, die Felder stehen im Teil `m`. `kalender.js` zeichnet Woche, Monat und Jahr, `Ics.java` liest und schreibt Dateien. Verwendet werden iCalendar (RFC 5545) und aus iTIP (RFC 5546) `REQUEST`, `REPLY`, `CANCEL` und `PUBLISH`. iMIP (RFC 6047) und CalDAV (RFC 4791/6638) sind nicht eingebaut: Die Datei geht über „Teilen“ an das Mailprogramm, die App braucht dadurch weder Mailkonto noch Server. Regeln, die die App nicht selbst wiederholen kann („letzter Freitag im Monat“, Ausnahmen), werden für ein Jahr zurück bis zwei Jahre voraus zu Einzelterminen.

**Mit Server oder allein:** `settings.solo` ist `true` (nur dieses Gerät), `false` (gleicht ab) oder fehlt (noch nicht gewählt). Allein sendet der Kern nichts, antwortet nicht auf die Suche und weist Abgleiche ab (`Sync.solo`); Android plant keine Hintergrundaufträge. Kopplungen bleiben erhalten, neu Koppeln schaltet den Abgleich wieder ein. Ein Server meldet sich bei der Suche mit `"server":true`.

**Notizen mit Passwort:** Im Teil `c` sind `blocks` dann leer, dazu kommt `lock`, eine Liste von Umschlägen. Jeder enthält die Absätze, verschlüsselt mit einem zufälligen Schlüssel der Notiz (AES-256-GCM), und diesen Schlüssel, verschlüsselt mit dem Passwort (PBKDF2-SHA256, 200 000 Runden). Auch die Bilder sind so verschlüsselt (Dateien beginnen mit `NZL1`); die lesbaren Dateien löscht jedes Gerät, sobald der Schutz dort ankommt. Der Abgleich braucht das Passwort nicht: Bei gleichzeitigen Änderungen bleiben alle Umschläge und werden erst beim Öffnen zusammengeführt. Der Schlüssel einer geöffneten Notiz liegt nur im Arbeitsspeicher, die Oberfläche kennt ihn über eine Marke und sperrt nach 5 Minuten ohne Eingabe. Titel, Farbe, Termin und Ort bleiben lesbar. Ältere Sicherungen enthalten den Text von vorher. Geräte mit einer Version vor 1.4 zeigen geschützte Notizen leer an.

**Drucken:** `druck.js` misst jede Notiz im Browser aus. Bei 3 × 3 belegt sie 1, 2 oder 3 Felder einer Spalte; was nicht passt, geht in der nächsten Spalte weiter.

## Sprachen

Der deutsche Text ist der Schlüssel: `tr('Speichern')`. Text ändern oder ergänzen:

1. im Quelltext `tr('…')` benutzen, Platzhalter sind `{0}`, `{1}`
2. `python3 i18n/build.py --keys` hängt neue Texte an `i18n/keys.txt` an
3. dieselbe Zeile in jeder `i18n/xx.txt` ergänzen
4. `python3 i18n/build.py` prüft Zeilenzahl und Platzhalter und schreibt `web/lang` und die Android-Namen

`tools/woerterbuecher.sh` erzeugt die Wörterbücher.

## Bauen und Testen

| Befehl | Ergebnis |
|---|---|
| `android/build.sh` | `dist/Notizen.apk`; braucht das Android-SDK (build-tools 35, Plattform 35) und JDK ab 11. Beim ersten Mal entsteht ein Signaturschlüssel: aufheben, sonst lassen sich keine Updates mehr installieren |
| `linux/build.sh [x86_64\|aarch64]` | AppImages; braucht mksquashfs und die oben im Skript genannten Bausteine |
| `docker compose -f docker/compose.yml up -d --build` | Server |
| `test/kern.sh` | Kern, Abgleich, Rechte, Termine, 1000 zufällige Änderungen |
| `test/ui_test.py ORDNER a\|b`, `test/ui_neu.py ORDNER` | Oberfläche in Chromium, mit Bildschirmfotos |
| `test/ui_kalender.py ORDNER` | Kalender, Einlesen, Einladung hin und zurück, Schriftgrößen |
| `test/ui_schloss.py ORDNER` | Notizen mit Passwort am PC und am Handy |
| `test/ui_modus.py ORDNER` | erster Start am Handy, mit und ohne Server |
| `test/ui_lang.py ORDNER PORT fr en` | Sprachen: deutsche Reste, abgeschnittene Texte |
| `test/api_test.sh ADRESSE PASSWORT` | API und Anmeldung eines Docker-Servers |
| `test/ui_docker.py ORDNER`, `test/docker_sync.py PORT PASSWORT`, `test/firefox.py …` | Docker-Betrieb: Anmeldung und Passwort, zwei Handys über den Server, Firefox (nur mit leerem Testserver) |

Nützliche Variablen: `NOTIZEN_DATEN` Datenordner, `NOTIZEN_SPRACHE` Sprache, `NOTIZEN_NAME` Gerätename und `NOTIZEN_PASSWORT` Passwort (Docker).
