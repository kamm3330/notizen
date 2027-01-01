# Notizen: how it is built

[Deutsch](ARCHITEKTUR.de.md) · **English** · [Français](ARCHITECTURE.fr.md)

One core in Java and one interface in HTML/JavaScript are used everywhere. Android, the AppImage and Docker are only thin shells around them.

```
 Android app (WebView)     AppImage (Electron)     browser (Docker)
        └──────────────── web/  interface ───────────────┘
                              │ HTTP on the own device (/ui, /api/v1)
                          core/  Java core ── files in the data folder
                              │ encrypted, Wi-Fi only (/peer, /pair)
                          core of another device
```

## Folders

| Folder | Content |
|---|---|
| `core/de/notizen/` | `Core` store, `Merge` versions and merging, `Sync` sync and pairing, `Ics` calendar files, `Lock` notes with a password, `Reminders` appointments, `Api` and `Http` server, `Text`, `Lang` |
| `web/` | `app.js` list and frame, `editor.js` editor, `spell.js` + `spell/` spelling, `kalender.js` calendar, invitations, text sizes, `termin.js` appointments and camera, `modus.js` with server or alone, `schloss.js` notes with a password, `druck.js` printing, `settings.js` dialogs, `i18n.js` translation, `icons.js`, `alt.js` (old WebViews), `style.css` |
| `web/dict/`, `web/lang/` | dictionaries and languages (both generated) |
| `android/` | `App` holds the core, `MainActivity` window, `Bell` reminders, `SyncJob`, `LiveService`, `Wake`, `Bilder` picture exchange |
| `linux/` | `Main.java` start, `app/main.js` window, `app/preload.js` bridge |
| `i18n/` | translations, `tools/` making the dictionaries, `docker/`, `test/` |

## Data

```
state.json      identity, users, pairings (with keys), settings, API keys (only as checksum)
notes/ID.json   one file per note
images/…        pictures, named by checksum
```

A note has four parts, each with its own version vector `vv` (one counter per device):

| Part | Content | Who receives it |
|---|---|---|
| `c` | title, blocks | everybody sharing the note |
| `m` | colour, background, font, bin, appointment | everybody sharing the note |
| `s` | owner, shared with | everybody sharing the note |
| `p` | pinned, archived, labels | only devices of the same user |

Two versions are compared by their vectors. If one is newer it wins. If both have changed, `Merge` joins the contents line by line: equal lines stay once, differing places appear twice with user, device and time. The other parts take the later time. The result does not depend on the order, so all devices end up the same.

## Sync

1. Any device starts, as soon as something changes, otherwise every 30 seconds (on the phone while the app is open or "Always sync immediately" is on, otherwise about every 15 minutes). A UDP broadcast "I am here" speeds this up.
2. `digest`: compare one checksum. Equal: finished.
3. `heads`: exchange version vectors, fetch what is newer, merge, `push` the rest.
4. `getimage` / `putimage`: missing pictures.

Before sending, `Sync.view` decides what the other device may see; before accepting, `Sync.accept` checks what it may change.

**Encryption:** each pairing has its own 256-bit key (AES-256-GCM). An answer is bound to its request. **Pairing:** the 8-digit code and a key exchange (ECDH on P-256) together form the key, so the code cannot be read from the network. It is valid for 5 minutes and 5 attempts.

## Interface and core

The interface talks only to the core on the own device. Outside Docker it needs a session cookie that the shell passes on; changing calls also need the header `X-Notizen: 1`. `/ui/…` belongs to the interface and can change at any time; other programs use `/api/v1` ([description](API.en.md)).

**Spelling:** `spell.js` marks wrong words through the CSS Highlight API, so the text itself is never changed. A worker runs Hunspell (WebAssembly) with the dictionaries in `web/dict`. Nothing is sent to the internet.

**Reminders:** the appointment is synced in part `m`. Each device remembers for itself whether it has rung. Android sets an exact alarm for the next one (`Bell`), Linux checks every few seconds and shows a desktop notification. On Linux the program has to be running, in the window or in the background.

**Calendar:** Every appointment is a note, its fields are in part `m`. `kalender.js` draws week, month and year, `Ics.java` reads and writes files. Used are iCalendar (RFC 5545) and from iTIP (RFC 5546) `REQUEST`, `REPLY`, `CANCEL` and `PUBLISH`. iMIP (RFC 6047) and CalDAV (RFC 4791/6638) are not built in: the file goes to the mail program through “Share”, so the app needs neither a mail account nor a server. Rules the app cannot repeat itself (“last Friday of the month”, exceptions) become single appointments from one year back to two years ahead.

**With server or alone:** `settings.solo` is `true` (this device only), `false` (syncs) or missing (not chosen yet). Alone, the core sends nothing, does not answer searches and refuses syncs (`Sync.solo`); Android plans no background jobs. Pairings are kept, pairing again switches syncing back on. A server answers searches with `"server":true`.

**Notes with a password:** in part `c`, `blocks` is then empty and `lock` is added, a list of envelopes. Each holds the blocks, encrypted with a random key of the note (AES-256-GCM), and that key, encrypted with the password (PBKDF2-SHA256, 200,000 rounds). Pictures are encrypted the same way (files start with `NZL1`); every device deletes the readable files as soon as the protection arrives there. Syncing does not need the password: after changes at the same time all envelopes stay and are merged only on opening. The key of an opened note is kept in memory only; the interface knows it by a token and locks after 5 minutes without input. Title, colour, appointment and place stay readable. Older backups contain the earlier text. Devices with a version before 1.4 show protected notes as empty.

**Printing:** `druck.js` measures each note in the browser. With 3 × 3 it takes 1, 2 or 3 fields of a column; whatever does not fit continues in the next column.

## Languages

The German text is the key: `tr('Speichern')`. To change or add a text:

1. use `tr('…')` in the source, placeholders are `{0}`, `{1}`
2. `python3 i18n/build.py --keys` appends new texts to `i18n/keys.txt`
3. add the same line in each `i18n/xx.txt`
4. `python3 i18n/build.py` checks number of lines and placeholders and writes `web/lang` and the Android names

`tools/woerterbuecher.sh` makes the dictionaries.

## Building and testing

| Command | Result |
|---|---|
| `android/build.sh` | `dist/Notizen.apk`; needs the Android SDK (build-tools 35, platform 35) and JDK 11 or newer. On first use it creates a signing key: keep it, otherwise updates can no longer be installed |
| `linux/build.sh [x86_64\|aarch64]` | AppImages; needs mksquashfs and the parts named at the top of the script |
| `docker compose -f docker/compose.yml up -d --build` | server |
| `test/kern.sh` | core, sync, permissions, appointments, 1000 random changes |
| `test/ui_test.py FOLDER a\|b`, `test/ui_neu.py FOLDER` | interface in Chromium, with screenshots |
| `test/ui_kalender.py FOLDER` | calendar, import, invitation there and back, text sizes |
| `test/ui_schloss.py FOLDER` | notes with a password on PC and phone |
| `test/ui_modus.py FOLDER` | first start of the phone, with and without server |
| `test/ui_lang.py FOLDER PORT fr en` | languages: German leftovers, clipped texts |
| `test/api_test.sh ADDRESS PASSWORD` | API and login of a Docker server |
| `test/ui_docker.py FOLDER`, `test/docker_sync.py PORT PASSWORD`, `test/firefox.py …` | Docker mode: login and password, two phones via the server, Firefox (empty test server only) |

Useful variables: `NOTIZEN_DATEN` data folder, `NOTIZEN_SPRACHE` language, `NOTIZEN_NAME` device name and `NOTIZEN_PASSWORT` password (Docker).
