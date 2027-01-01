# Notizen

**Deutsch** · [English](README.en.md) · [Français](README.fr.md)

Notiz-App für Android und Linux, die sich nur im eigenen WLAN abgleicht. Kein Konto, keine Cloud, keine Werbung.

- **Schreiben:** Kästchen zum Abhaken, Listen, Überschriften, vier Schriftgrößen, fett/kursiv/unterstrichen, Schriftfarbe, Textmarker, Bilder und Kamerafotos, 11 Farben, 10 Hintergründe, 4 Schriftarten, Labels, Anpinnen, Archiv, Papierkorb, Suche, hell/dunkel
- **Notizen mit Passwort:** In der Übersicht steht nur die Überschrift. Text und Bilder sind verschlüsselt (AES-256), auch auf dem Server und in Sicherungen. Ohne das Passwort lassen sie sich nicht wiederherstellen
- **Mit oder ohne Server:** Beim ersten Start sucht die Android-App den Server selbst. Ebenso gut läuft sie allein auf einem Gerät, ohne Docker und ohne Abgleich, mit eigener Sicherung
- **Rechtschreibung:** falsche Wörter werden unterstrichen, Antippen zeigt Vorschläge. Läuft ohne Internet, mehrere Sprachen gleichzeitig möglich
- **Termine:** Datum, Uhrzeit, Erinnerung vorher, Wiederholung; eigene Ansicht „Termine“
- **Kalender:** Woche, Monat, Jahr; Termine mit Farbe, Ende, Ort, ganztägig und Wiederholung. Müllabfuhr, Feiertage usw. als `.ics` einlesen und ausgeben
- **Einladen:** Benutzer im Haus direkt, alle anderen über „Teilen“ per E-Mail (Zu- und Absagen kommen als Kalenderdatei zurück) oder Messenger
- **Schriftgröße** von Notizliste und Kalender getrennt einstellbar
- **Sprachen:** Deutsch, Englisch, Französisch
- **Liste:** ein- oder zweizeilige Tabelle oder Karten in der Farbe der Notiz, neueste oben, mit Datum und (sobald es mehrere Benutzer gibt) Name
- **Teilen-Menü (Android):** Text und Bilder aus jeder App als neue Notiz
- **Abgleich:** verschlüsselt, jedes Gerät mit jedem. Gleichzeitig geändert? Dann stehen beide Versionen farbig markiert in der Notiz.
- **Mehrere Benutzer:** Linux verwaltet Benutzer und Geräte. Nach dem Schreiben fragt die App, ob die Notiz geteilt werden soll.
- **Linux zusätzlich:** Sicherung (täglich und von Hand) und Drucken: 3 × 3 Notizen auf ein A4-Blatt, lange Notizen bekommen bis zu einer ganzen Spalte; auch als PDF
- **API** für andere Programme: [docs/API.de.md](docs/API.de.md), Aufbau des Quelltextes: [docs/ARCHITEKTUR.de.md](docs/ARCHITEKTUR.de.md)

**Download:** APK und Docker-Image unter [Releases](https://github.com/kamm3330/notizen/releases/latest). Die AppImages gibt es zuletzt in [1.1.3](https://github.com/kamm3330/notizen/releases/tag/v1.1.3), der Docker-Container ersetzt sie. Android ab Version 8, auch TV-Boxen mit alter WebView (dort ohne Rechtschreibprüfung).

![Notizen unter Linux](docs/pc.png)

## Einrichten

1. Am besten Docker, siehe unten. Oder das letzte AppImage: `chmod +x Notizen-1.1.3-x86_64.AppImage` und starten (Raspberry Pi 4/5 mit 64 Bit: `aarch64`).
2. Handy: `Notizen.apk` installieren.
3. Am PC „Benutzer & Geräte“ → beim eigenen Namen „Gerät koppeln“. Die App am Handy findet den Server beim ersten Start selbst und fragt dann nach dem Code (später: im Menü „Geräte koppeln“ → „Code eingeben“).
4. Zweite Person: am PC „Benutzer anlegen“, dann bei ihr „Gerät koppeln“.

Mit Firewall: Port 47800 TCP und UDP im Heimnetz freigeben (`sudo ufw allow from 192.168.0.0/24 to any port 47800`).

Das Handy gleicht beim Öffnen der App, nach jeder Änderung, beim Verbinden mit dem WLAN und etwa alle 15 Minuten ab. Wer es immer sofort möchte, schaltet am Handy „Immer sofort abgleichen“ ein.

Bei Benutzern, die am PC angelegt wurden, liegen auch die privaten Notizen auf dem PC (für den Abgleich ihrer Geräte und die Sicherung). In der App am PC sind sie nicht zu sehen, in den Sicherungsdateien schon.

## Nur auf einem Gerät

`Notizen.apk` installieren, Namen eingeben und „Nur auf diesem Gerät“ wählen. Die App sendet dann nichts und antwortet keinem anderen Gerät. Gesichert wird täglich in der App; unter „Sicherung“ → „Als Datei speichern“ kommt eine Kopie an einen anderen Ort, auf einem neuen Gerät holt „Aus Datei zurückholen“ sie zurück. Wechseln geht jederzeit: „Mit Server verbinden“ im Menü nimmt die vorhandenen Notizen mit, und in den Einstellungen unter „Abgleich“ lässt sich ein gekoppeltes Gerät auf „Nur auf diesem Gerät“ stellen. Die Kopplung ruht dann nur.

## Docker (empfohlen)

Der Container läuft rund um die Uhr, hat die ganze Oberfläche im Browser und gleicht alle Geräte ab. Ein PC-Programm ist dann nicht nötig.

1. `docker compose -f docker/compose.yml up -d --build`, dann `http://<Rechner>:47800` öffnen. Das erste Passwort steht in `docker logs notizen`; ändern unter Einstellungen → „Passwort ändern“.
2. Im Browser „Benutzer & Geräte“ → „Gerät koppeln“, am Handy „Geräte koppeln“ → „Code eingeben“. Für jedes Gerät wiederholen. Notizen, die schon auf dem Handy sind, kommen dabei auf den Server.
3. Geräte, die jede Änderung sofort zeigen sollen (z. B. eine TV-Box): dort in den Einstellungen „Immer sofort abgleichen“ einschalten.

Erinnerungen klingeln auf den Handys; im Browser erscheinen sie oben in der Liste und als Glocke im Reiter. Die Verbindung zum Browser ist einfaches HTTP: nur im Heimnetz benutzen, nicht ins Internet freigeben. Alle Daten samt täglicher Sicherung liegen im Volume `notizen-daten`.

## Daten

Linux: `~/.local/share/notizen` (anders mit `NOTIZEN_DATEN=…`). Diesen Ordner nicht auf einen zweiten PC kopieren, dort lieber koppeln oder eine Sicherung zurückholen.

## Erinnerungen

Am Handy fragt die App beim ersten Termin, ob sie Benachrichtigungen zeigen darf. Unter Linux muss das Programm laufen; mit „Beim Anmelden im Hintergrund starten“ ist das immer so. Dabei bleibt „Notizen“ als Eintrag in der Taskleiste und als Symbol neben der Uhr sichtbar (abschaltbar in den Einstellungen). Docker klingelt nicht selbst, die Geräte schon. Bei geteilten Notizen werden alle Beteiligten erinnert.

## Bauen

Siehe [docs/ARCHITEKTUR.de.md](docs/ARCHITEKTUR.de.md). MIT-Lizenz, mitgelieferte Bausteine und Wörterbücher: [LIZENZEN.txt](LIZENZEN.txt)
