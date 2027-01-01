# Notizen: Programmierschnittstelle (API v1)

**Deutsch** · [English](API.en.md) · [Français](API.fr.md)

Für andere Programme im Heimnetz. Die API gibt es auf jedem Gerät, auf dem Notizen läuft (AppImage, Docker, Handy bei offener App); sinnvoll ist der Linux-PC, weil er immer erreichbar ist.

## Grundlagen

- Adresse: `http://<PC>:47800/api/v1/…` (ist der Port belegt, der nächste freie; steht in den Einstellungen)
- PC finden: UDP-Rundruf an Port 47800 mit `{"app":"notizen","k":"who","dev":"meinprogramm"}`. Antwort: `{"app":"notizen","k":"here","dev":"…","name":"…","port":47800}`
- Schlüssel anlegen: Einstellungen → „Zugang für andere Programme (API)“, wahlweise nur lesen oder lesen und schreiben. Mitschicken als `Authorization: Bearer nz_…`. Er wird nur einmal angezeigt.
- Alles ist JSON in UTF-8, Bilder sind Rohdaten. Zeiten sind Millisekunden seit 1970 (UTC).
- Die Verbindung ist normales HTTP, der Schlüssel also im Heimnetz mitlesbar. Es werden nur Heimnetz-Adressen bedient.

| Status | Bedeutung |
|---|---|
| 200 / 201 | erledigt / Notiz angelegt |
| 400 | falsche Anfrage, z. B. ungültiges JSON oder unbekanntes `view` |
| 401 | Schlüssel fehlt oder ist falsch |
| 403 | der Schlüssel darf nur lesen |
| 404 | Notiz, Bild oder Adresse gibt es nicht |
| 423 | die Notiz ist mit einem Passwort geschützt und nicht geöffnet |
| 429 | zu viele falsche Passwörter, eine Minute warten |

Fehler kommen als `{"error":"Text"}`. Der Text ist immer deutsch und kann sich ändern: nach dem Status entscheiden.

## Aufrufe

| Aufruf | Zweck |
|---|---|
| `GET /info` | Gerät, Benutzer, Version, `seq` |
| `GET /notes?view=notes&q=milch&label=Einkauf&since=0&full=1` | Liste, neueste zuerst, als `{"seq":…,"notes":[…]}`. Alle Angaben sind freiwillig |
| `GET /notes/ID` | eine Notiz komplett |
| `POST /notes` | neue Notiz, Antwort 201 mit der Notiz |
| `PATCH /notes/ID` | ändert nur die mitgeschickten Felder, Antwort: die Notiz |
| `POST /notes/ID/append` | hängt Zeilen an: `{"text":"[ ] Butter"}` oder `{"blocks":[…]}` |
| `DELETE /notes/ID` | in den Papierkorb, mit `?forever=1` endgültig |
| `POST /notes/ID/unlock` | geschützte Notiz öffnen: `{"password":"…"}`, Antwort: die lesbare Notiz mit `lock` (Marke) |
| `POST /notes/ID/lock` | Notiz schützen, oder mit Marke das Passwort ändern: `{"password":"…"}` (ab 4 Zeichen, nur der Besitzer) |
| `POST /notes/ID/free` | Schutz entfernen (mit Marke, nur der Besitzer) |
| `POST /notes/ID/close` | Marke ungültig machen |
| `GET /labels` | alle Labels |
| `POST /images` | Bild (JPEG, PNG, GIF, WebP; bis 40 MB) als Rohdaten, Antwort `{"image":"KENNUNG"}` |
| `GET /images/KENNUNG` | Bilddaten |
| `GET /changes?since=SEQ&wait=25` | wartet bis zu 25 s auf eine Änderung und liefert die neue `seq` |
| `GET /calendar.ics` | alle Termine als iCalendar-Datei; `?cal=Müllabfuhr` nur dieser Kalender, `?cal=` nur eigene, `?id=ID` ein Termin |
| `POST /calendar?cal=Müllabfuhr&color=braun&lead=360` | iCalendar-Datei (Rohdaten) einlesen. Alle Angaben sind freiwillig; ohne `lead` gelten die Erinnerungen der Datei, `silent=1` schaltet sie ab. Antwort: `{"added":…,"changed":…,"unchanged":…,"bad":…}`. Erneutes Einlesen legt nichts doppelt an |

**`view`:** `notes` (Standard), `archive`, `trash`, `all`, `due` (nur Notizen mit Termin, der nächste zuerst, erledigte am Ende). **`since`:** nur nach dieser Zeit geänderte Notizen. **Ohne `full=1`** fehlen `blocks` und `base`, und `text` ist auf 600 Zeichen gekürzt.

## Felder einer Notiz

| Feld | Schreibbar | Bedeutung |
|---|---|---|
| `id`, `created`, `modified` | nein | Kennung, angelegt, letzte Inhaltsänderung |
| `title` | ja | Titel, bis 2000 Zeichen |
| `text` | ja | Inhalt als reiner Text. **Schreiben ersetzt den ganzen Inhalt samt Formatierung und Bildern** |
| `blocks` | ja | Inhalt mit Formatierung, siehe unten |
| `base` | mitschicken | gelesener Stand, siehe „Gleichzeitige Änderungen“ |
| `color` | ja | leer, `rot`, `orange`, `gelb`, `gruen`, `tuerkis`, `blau`, `lila`, `rosa`, `braun`, `grau` |
| `bg` | ja | leer, `linien`, `karo`, `punkte`, `streifen`, `sonne`, `himmel`, `wiese`, `berge`, `blumen`, `sterne` |
| `size` | ja | Schriftgröße der Notiz: `s`, leer, `l`, `x` |
| `font` | ja | leer, `serif`, `mono`, `hand` |
| `pinned`, `archived`, `labels` | ja | persönlich: andere Benutzer sehen sie nicht |
| `trashed` | ja | im Papierkorb. Bei einer fremden Notiz trägt `true` nur dich selbst aus |
| `shared` | nur Besitzer | Liste von Benutzerkennungen. Kennungen stehen in `by`, `owner` und `shared` vorhandener Notizen |
| `due` | ja | Termin, `0` = keiner |
| `lead` | ja | so viele Minuten vorher erinnern, -1440 bis 43200 (negativ: danach, z. B. -480 = ganztägiger Termin, 8 Uhr) |
| `silent` | ja | nicht erinnern |
| `repeat`, `every`, `until` | ja | leer, `day`, `week`, `month`, `year`; alle `every` (1 bis 99) davon; letzter Zeitpunkt, `0` = immer |
| `end`, `allday` | ja | Ende (`0` = keins); ganztägig: `due` ist Mitternacht, `end` die Mitternacht nach dem letzten Tag |
| `place`, `cal` | ja | Ort; Name des eingelesenen Kalenders. Einträge mit `cal` stehen nicht in `view=notes` |
| `cancelled` | ja | Termin abgesagt |
| `next` | nein | anzuzeigender Termin einer Wiederholung (heute oder der nächste) |
| `guests`, `org`, `stat`, `rsvp` | nein | Gäste mit Antwort, Einladender, eigene Antwort, Antworten der Benutzer im Haus. `ACCEPTED`, `TENTATIVE`, `DECLINED` oder leer |
| `dueDone` | ja | erledigt. Bei wiederholten Terminen rückt `true` `due` auf das nächste Datum, `dueDone` bleibt `false` |
| `by`, `byName`, `device` | nein | zuletzt geändert von |
| `owner`, `ownerName` | nein | Besitzer |
| `conflict` | nein | enthält zwei Versionen |
| `image` | nein | Kennung des ersten Bildes |
| `open`, `done` | nein | Zahl der offenen und abgehakten Kästchen |
| `locked`, `unlocked` | nein | mit Passwort geschützt; gerade geöffnet |

### `text`

Am Zeilenanfang werden `[ ] ` und `[x] ` zu Kästchen, `- ` zur Aufzählung. Zum Ergänzen `append` nehmen, für alles andere `blocks`.

### `blocks`

Eine Liste von Absätzen, z. B. `{"t":"p","h":"<b>Text</b>"}`.

| Schlüssel | Bedeutung |
|---|---|
| `t` | `p` Absatz, `h` Überschrift, `k` Kästchen, `l` Aufzählung, `n` Nummer, `q` Zitat, `img` Bild |
| `h` | Text als HTML. Erlaubt: `b i u s br a` und `span` mit Klasse `fc-…` (Schriftfarbe) oder `hl-…` (Textmarker); der Rest wird beim Anzeigen entfernt |
| `done` | Kästchen abgehakt |
| `img`, `w` | Bildkennung, Breite in Prozent |
| `in` | Einrückung 0 bis 6 |
| `sz`, `al` | Größe `s`/`l`/`x`, Ausrichtung `c`/`r` |
| `v` | Herkunft, wenn es zwei Versionen gibt: Benutzer `u`, Gerät `d`, Zeit `t` |

### Termine

```json
{"title":"Zahnarzt","text":"Karte mitnehmen","due":1798790400000,"lead":60,"repeat":""}
```

Jedes Gerät aller Beteiligten klingelt zur Zeit `due` minus `lead`. Wird `due` oder `lead` geändert, klingelt es erneut. `due: 0` entfernt den Termin.

### Geschützte Notizen

Ohne Öffnen ist nur der Titel zu sehen: `locked` ist `true`, `text` und `blocks` sind leer, die Suche findet nur den Titel. `title`, `text` und `blocks` zu ändern ergibt 423; Farbe, Termin, Labels usw. gehen auch so. Nach `unlock` die Marke aus `lock` bei jedem Aufruf als Kopfzeile `X-Lock` mitschicken, bei Bildern auch als `?lock=…`. Sie gilt für diese eine Notiz, bis 10 Minuten nach dem letzten Aufruf oder bis zum Neustart. Bilder für die Notiz mit `X-Lock` hochladen, dann werden sie gleich verschlüsselt. Das Passwort geht wie der Schlüssel über einfaches HTTP.

### Gleichzeitige Änderungen

Beim Ändern von `text` oder `blocks` das gelesene `base` mitschicken. Hat inzwischen jemand anderes geschrieben, geht nichts verloren: Beide Versionen kommen in die Notiz, die Antwort enthält das Ergebnis (`conflict: true`). Ohne `base` wird überschrieben.

## Beispiele

```sh
A="Authorization: Bearer nz_…"; U=http://192.168.0.20:47800/api/v1
curl -H "$A" "$U/notes?q=einkauf"
curl -H "$A" -d '{"title":"Merken","text":"Film aufnehmen"}' "$U/notes"
curl -H "$A" -d '{"text":"[ ] Butter"}' "$U/notes/ID/append"
curl -H "$A" -X PATCH -d '{"pinned":true}' "$U/notes/ID"
curl -H "$A" "$U/notes?view=due"
curl -H "$A" --data-binary @foto.jpg "$U/images"
```

Auf Änderungen warten (Python):

```python
import json, urllib.request
U, K = "http://192.168.0.20:47800/api/v1", "nz_…"
def get(path):
    q = urllib.request.Request(U + path, headers={"Authorization": "Bearer " + K})
    return json.load(urllib.request.urlopen(q, timeout=40))
seq = get("/info")["seq"]
while True:
    neu = get(f"/changes?since={seq}&wait=25")["seq"]
    if neu != seq:
        seq = neu
        print([n["title"] for n in get("/notes")["notes"]])
```

`seq` hat nach einem Neustart des Programms einen neuen Wert: auf „anders“ prüfen, nicht auf „größer“.
