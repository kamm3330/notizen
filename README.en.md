# Notizen

[Deutsch](README.md) · **English** · [Français](README.fr.md)

Notes app for Android and Linux that syncs only within your own Wi-Fi. No account, no cloud, no ads.

- **Writing:** boxes to tick, lists, headings, four font sizes, bold/italic/underlined, text colour, marker, pictures and camera photos, 11 colours, 10 backgrounds, 4 fonts, labels, pinning, archive, bin, search, light/dark
- **Spelling:** wrong words are underlined, tapping shows suggestions. Works without internet, several languages at once
- **Appointments:** date, time, reminder in advance, repetition; separate view "Appointments"
- **Languages:** German, English, French
- **List:** table with one or two lines, or cards in the colour of the note, newest first, with date and (once there are several users) name
- **Share menu (Android):** text and pictures from any app as a new note
- **Sync:** encrypted, every device with every other. Changed at the same time? Then both versions are in the note, marked with colour.
- **Several users:** Linux manages users and devices. After writing, the app asks whether the note should be shared.
- **Linux in addition:** backup (daily and by hand) and printing: 3 × 3 notes on an A4 sheet, long notes get up to a whole column; also as PDF
- **API** for other programs: [docs/API.en.md](docs/API.en.md), structure of the source: [docs/ARCHITECTURE.en.md](docs/ARCHITECTURE.en.md)

**Download:** APK and Docker image from [Releases](https://github.com/kamm3330/notizen/releases/latest). The last AppImages are in [1.1.3](https://github.com/kamm3330/notizen/releases/tag/v1.1.3); the Docker container replaces them. Android 8 or newer, also TV boxes with an old WebView (no spell checking there).

![Notizen on Linux](docs/pc.png)

## Setting up

1. Preferably Docker, see below. Or the last AppImage: `chmod +x Notizen-1.1.3-x86_64.AppImage` and start it (Raspberry Pi 4/5 with 64 bit: `aarch64`).
2. Phone: install `Notizen.apk`.
3. On the PC open "Users and devices" and pair a device at your own name. On the phone choose "Pair devices" in the menu and type in the code.
4. Second person: create a user on the PC, then pair the device there.

With a firewall: open port 47800 TCP and UDP in the home network (`sudo ufw allow from 192.168.0.0/24 to any port 47800`).

The phone syncs when the app is opened, after every change, when it connects to the Wi-Fi and about every 15 minutes. For immediate sync at all times there is a switch in the settings of the phone.

For users created on the PC, their private notes are also stored on the PC (to sync their devices and for the backup). The app on the PC does not show them, the backup files contain them.

## Reminders

At the first appointment the phone asks whether the app may show notifications. On Linux the program must be running; there is a setting to start it in the background at login. “Notizen” then stays visible as an entry in the taskbar and as an icon next to the clock (can be switched off in the settings). Docker itself does not ring, the devices do. For shared notes everybody involved is reminded.

## Docker (recommended)

The container runs around the clock, offers the whole interface in the browser and syncs all devices. No PC program is needed then.

1. `docker compose -f docker/compose.yml up -d --build`, then open `http://<computer>:47800`. The first password is in `docker logs notizen`; change it under Settings → “Change password”.
2. In the browser “Users & devices” → “Pair device”, on the phone “Pair devices” → “Enter code”. Repeat for every device. Notes already on the phone are copied to the server.
3. Devices that should show every change at once (e.g. a TV box): switch on “Always sync immediately” in their settings.

Reminders ring on the phones; in the browser they appear above the list and as a bell in the tab. The browser connection is plain HTTP: use it only in the home network, do not expose it to the internet. All data including the daily backup is in the volume `notizen-daten`.

## Data

Linux: `~/.local/share/notizen` (elsewhere with `NOTIZEN_DATEN=…`). Do not copy this folder to a second PC; pair it or restore a backup instead.

## Building

See [docs/ARCHITECTURE.en.md](docs/ARCHITECTURE.en.md). MIT licence, included parts and dictionaries: [LIZENZEN.txt](LIZENZEN.txt)
