# Notizen: programming interface (API v1)

[Deutsch](API.de.md) · **English** · [Français](API.fr.md)

For other programs in the home network. The API is available on every device running Notizen (AppImage, Docker, phone while the app is open); the Linux PC is the sensible choice because it is always reachable.

## Basics

- Address: `http://<PC>:47800/api/v1/…` (if the port is taken, the next free one; it is shown in the settings)
- Finding the PC: UDP broadcast to port 47800 with `{"app":"notizen","k":"who","dev":"myprogram"}`. Answer: `{"app":"notizen","k":"here","dev":"…","name":"…","port":47800}`
- Create a key: Settings → "Access for other programs (API)", either read only or read and write. Send it as `Authorization: Bearer nz_…`. It is shown only once.
- Everything is JSON in UTF-8, pictures are raw data. Times are milliseconds since 1970 (UTC).
- The connection is plain HTTP, so the key can be read by others in the home network. Only home network addresses are served.

| Status | Meaning |
|---|---|
| 200 / 201 | done / note created |
| 400 | wrong request, for example invalid JSON or an unknown `view` |
| 401 | key missing or wrong |
| 403 | the key may only read |
| 404 | note, picture or address does not exist |
| 423 | the note is protected by a password and not opened |
| 429 | too many wrong passwords, wait a minute |

Errors come as `{"error":"text"}`. The text is always German and may change: decide by the status.

## Calls

| Call | Purpose |
|---|---|
| `GET /info` | device, user, version, `seq` |
| `GET /notes?view=notes&q=milk&label=Shopping&since=0&full=1` | list, newest first, as `{"seq":…,"notes":[…]}`. All parameters are optional |
| `GET /notes/ID` | one complete note |
| `POST /notes` | new note, answer 201 with the note |
| `PATCH /notes/ID` | changes only the fields sent, answer: the note |
| `POST /notes/ID/append` | adds lines: `{"text":"[ ] Butter"}` or `{"blocks":[…]}` |
| `DELETE /notes/ID` | into the bin, with `?forever=1` permanently |
| `POST /notes/ID/unlock` | open a protected note: `{"password":"…"}`, answer: the readable note with `lock` (token) |
| `POST /notes/ID/lock` | protect a note, or with a token change the password: `{"password":"…"}` (4 characters or more, owner only) |
| `POST /notes/ID/free` | remove the protection (with token, owner only) |
| `POST /notes/ID/close` | invalidate the token |
| `GET /labels` | all labels |
| `POST /images` | picture (JPEG, PNG, GIF, WebP; up to 40 MB) as raw data, answer `{"image":"ID"}` |
| `GET /images/ID` | picture data |
| `GET /changes?since=SEQ&wait=25` | waits up to 25 s for a change and returns the new `seq` |
| `GET /calendar.ics` | all appointments as an iCalendar file; `?cal=Waste` only this calendar, `?cal=` only own ones, `?id=ID` one appointment |
| `POST /calendar?cal=Waste&color=braun&lead=360` | import an iCalendar file (raw data). Everything is optional; without `lead` the reminders of the file apply, `silent=1` turns them off. Answer: `{"added":…,"changed":…,"unchanged":…,"bad":…}`. Importing again creates no duplicates |

**`view`:** `notes` (default), `archive`, `trash`, `all`, `due` (only notes with an appointment, next one first, finished ones last). **`since`:** only notes changed after this time. **Without `full=1`** `blocks` and `base` are missing and `text` is cut to 600 characters.

## Fields of a note

| Field | Writable | Meaning |
|---|---|---|
| `id`, `created`, `modified` | no | id, created, last content change |
| `title` | yes | title, up to 2000 characters |
| `text` | yes | content as plain text. **Writing replaces the whole content including formatting and pictures** |
| `blocks` | yes | content with formatting, see below |
| `base` | send along | version you have read, see "Changes at the same time" |
| `color` | yes | empty, `rot` red, `orange`, `gelb` yellow, `gruen` green, `tuerkis` turquoise, `blau` blue, `lila` purple, `rosa` pink, `braun` brown, `grau` grey |
| `bg` | yes | empty, `linien` lines, `karo` grid, `punkte` dots, `streifen` stripes, `sonne` sunset, `himmel` sky, `wiese` meadow, `berge` mountains, `blumen` flowers, `sterne` stars |
| `size` | yes | font size of the note: `s`, empty, `l`, `x` |
| `font` | yes | empty, `serif`, `mono`, `hand` |
| `pinned`, `archived`, `labels` | yes | personal: other users do not see them |
| `trashed` | yes | in the bin. For a note owned by somebody else, `true` removes only yourself |
| `shared` | owner only | list of user ids. Ids appear in `by`, `owner` and `shared` of existing notes |
| `due` | yes | appointment, `0` = none |
| `lead` | yes | remind this many minutes before, -1440 to 43200 (negative: after, e.g. -480 = all-day appointment, 8:00) |
| `silent` | yes | do not remind |
| `repeat`, `every`, `until` | yes | empty, `day`, `week`, `month`, `year`; every `every` (1 to 99) of them; last time, `0` = always |
| `end`, `allday` | yes | end (`0` = none); all-day: `due` is midnight, `end` the midnight after the last day |
| `place`, `cal` | yes | place; name of the imported calendar. Entries with `cal` are not in `view=notes` |
| `cancelled` | yes | appointment cancelled |
| `next` | no | date of a repetition to show (today or the next one) |
| `guests`, `org`, `stat`, `rsvp` | no | guests with answer, organiser, own answer, answers of the users at home. `ACCEPTED`, `TENTATIVE`, `DECLINED` or empty |
| `dueDone` | yes | finished. For a repeating appointment, `true` moves `due` to the next date and `dueDone` stays `false` |
| `by`, `byName`, `device` | no | last changed by |
| `owner`, `ownerName` | no | owner |
| `conflict` | no | contains two versions |
| `image` | no | id of the first picture |
| `open`, `done` | no | number of open and ticked boxes |
| `locked`, `unlocked` | no | protected by a password; currently open |

### `text`

At the start of a line `[ ] ` and `[x] ` become boxes, `- ` becomes a list. To add something use `append`, for everything else `blocks`.

### `blocks`

A list of paragraphs, for example `{"t":"p","h":"<b>Text</b>"}`.

| Key | Meaning |
|---|---|
| `t` | `p` paragraph, `h` heading, `k` box, `l` list, `n` number, `q` quote, `img` picture |
| `h` | text as HTML. Allowed: `b i u s br a` and `span` with class `fc-…` (text colour) or `hl-…` (marker); anything else is removed when shown |
| `done` | box ticked |
| `img`, `w` | picture id, width in percent |
| `in` | indentation 0 to 6 |
| `sz`, `al` | size `s`/`l`/`x`, alignment `c`/`r` |
| `v` | origin if there are two versions: user `u`, device `d`, time `t` |

### Appointments

```json
{"title":"Dentist","text":"Bring the card","due":1798790400000,"lead":60,"repeat":""}
```

Every device of everybody sharing the note rings at `due` minus `lead`. Changing `due` or `lead` makes it ring again. `due: 0` removes the appointment.

### Protected notes

Without opening, only the title is visible: `locked` is `true`, `text` and `blocks` are empty, search only finds the title. Changing `title`, `text` or `blocks` gives 423; colour, appointment, labels and so on work anyway. After `unlock`, send the token from `lock` with every call as the header `X-Lock`, for pictures also as `?lock=…`. It is valid for this one note, until 10 minutes after the last call or until a restart. Upload pictures for the note with `X-Lock`, then they are encrypted at once. Like the key, the password travels over plain HTTP.

### Changes at the same time

When changing `text` or `blocks`, send the `base` you have read. If somebody else has written in the meantime, nothing is lost: both versions go into the note and the answer contains the result (`conflict: true`). Without `base` the content is overwritten.

## Examples

```sh
A="Authorization: Bearer nz_…"; U=http://192.168.0.20:47800/api/v1
curl -H "$A" "$U/notes?q=shopping"
curl -H "$A" -d '{"title":"Remember","text":"Record the film"}' "$U/notes"
curl -H "$A" -d '{"text":"[ ] Butter"}' "$U/notes/ID/append"
curl -H "$A" -X PATCH -d '{"pinned":true}' "$U/notes/ID"
curl -H "$A" "$U/notes?view=due"
curl -H "$A" --data-binary @photo.jpg "$U/images"
```

Watching for changes (Python):

```python
import json, urllib.request
U, K = "http://192.168.0.20:47800/api/v1", "nz_…"
def get(path):
    q = urllib.request.Request(U + path, headers={"Authorization": "Bearer " + K})
    return json.load(urllib.request.urlopen(q, timeout=40))
seq = get("/info")["seq"]
while True:
    new = get(f"/changes?since={seq}&wait=25")["seq"]
    if new != seq:
        seq = new
        print([n["title"] for n in get("/notes")["notes"]])
```

`seq` has a new value after the program restarts: compare for "different", not for "greater".
