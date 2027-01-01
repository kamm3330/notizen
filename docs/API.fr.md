# Notizen : interface de programmation (API v1)

[Deutsch](API.de.md) · [English](API.en.md) · **Français**

Pour d'autres programmes du réseau domestique. L'API existe sur chaque appareil où Notizen fonctionne (AppImage, Docker, téléphone quand l'application est ouverte) ; le PC Linux est le meilleur choix car il est toujours joignable.

## Principes

- Adresse : `http://<PC>:47800/api/v1/…` (si le port est occupé, le prochain libre ; il est indiqué dans les réglages)
- Trouver le PC : diffusion UDP sur le port 47800 avec `{"app":"notizen","k":"who","dev":"monprogramme"}`. Réponse : `{"app":"notizen","k":"here","dev":"…","name":"…","port":47800}`
- Créer une clé : Réglages → accès pour d'autres programmes (API), en lecture seule ou en lecture et écriture. L'envoyer sous la forme `Authorization: Bearer nz_…`. Elle n'est affichée qu'une fois.
- Tout est en JSON UTF-8, les images sont des données brutes. Les heures sont en millisecondes depuis 1970 (UTC).
- La connexion est en HTTP simple : la clé peut donc être lue sur le réseau domestique. Seules les adresses du réseau domestique sont servies.

| Statut | Signification |
|---|---|
| 200 / 201 | fait / note créée |
| 400 | requête incorrecte, p. ex. JSON invalide ou `view` inconnu |
| 401 | clé absente ou fausse |
| 403 | la clé ne permet que la lecture |
| 404 | la note, l'image ou l'adresse n'existe pas |
| 423 | la note est protégée par un mot de passe et n'est pas ouverte |
| 429 | trop de mots de passe erronés, attendre une minute |

Les erreurs arrivent sous la forme `{"error":"texte"}`. Le texte est toujours en allemand et peut changer : se fier au statut.

## Appels

| Appel | But |
|---|---|
| `GET /info` | appareil, utilisateur, version, `seq` |
| `GET /notes?view=notes&q=lait&label=Courses&since=0&full=1` | liste, plus récentes d'abord, sous la forme `{"seq":…,"notes":[…]}`. Tous les paramètres sont facultatifs |
| `GET /notes/ID` | une note complète |
| `POST /notes` | nouvelle note, réponse 201 avec la note |
| `PATCH /notes/ID` | ne modifie que les champs envoyés, réponse : la note |
| `POST /notes/ID/append` | ajoute des lignes : `{"text":"[ ] Beurre"}` ou `{"blocks":[…]}` |
| `DELETE /notes/ID` | dans la corbeille, définitivement avec `?forever=1` |
| `POST /notes/ID/unlock` | ouvrir une note protégée : `{"password":"…"}`, réponse : la note lisible avec `lock` (jeton) |
| `POST /notes/ID/lock` | protéger une note, ou avec un jeton changer le mot de passe : `{"password":"…"}` (4 caractères au moins, propriétaire seulement) |
| `POST /notes/ID/free` | retirer la protection (avec jeton, propriétaire seulement) |
| `POST /notes/ID/close` | invalider le jeton |
| `GET /labels` | toutes les étiquettes |
| `POST /images` | image (JPEG, PNG, GIF, WebP ; jusqu'à 40 Mo) en données brutes, réponse `{"image":"ID"}` |
| `GET /images/ID` | données de l'image |
| `GET /changes?since=SEQ&wait=25` | attend une modification jusqu'à 25 s et renvoie le nouveau `seq` |
| `GET /calendar.ics` | tous les rendez-vous en fichier iCalendar ; `?cal=Déchets` seulement cet agenda, `?cal=` seulement les propres, `?id=ID` un rendez-vous |
| `POST /calendar?cal=Déchets&color=braun&lead=360` | importer un fichier iCalendar (données brutes). Tout est facultatif ; sans `lead`, les rappels du fichier s'appliquent, `silent=1` les désactive. Réponse : `{"added":…,"changed":…,"unchanged":…,"bad":…}`. Un nouvel import ne crée pas de doublons |

**`view` :** `notes` (par défaut), `archive`, `trash`, `all`, `due` (seulement les notes avec rendez-vous, le prochain d'abord, les terminés à la fin). **`since` :** seulement les notes modifiées après cette heure. **Sans `full=1`**, `blocks` et `base` manquent et `text` est limité à 600 caractères.

## Champs d'une note

| Champ | Modifiable | Signification |
|---|---|---|
| `id`, `created`, `modified` | non | identifiant, création, dernière modification du contenu |
| `title` | oui | titre, jusqu'à 2000 caractères |
| `text` | oui | contenu en texte brut. **L'écriture remplace tout le contenu, mise en forme et images comprises** |
| `blocks` | oui | contenu avec mise en forme, voir plus bas |
| `base` | à renvoyer | version lue, voir « Modifications simultanées » |
| `color` | oui | vide, `rot` rouge, `orange`, `gelb` jaune, `gruen` vert, `tuerkis` turquoise, `blau` bleu, `lila` violet, `rosa` rose, `braun` marron, `grau` gris |
| `bg` | oui | vide, `linien` lignes, `karo` carreaux, `punkte` points, `streifen` rayures, `sonne` coucher de soleil, `himmel` ciel, `wiese` prairie, `berge` montagnes, `blumen` fleurs, `sterne` étoiles |
| `size` | oui | taille du texte de la note : `s`, vide, `l`, `x` |
| `font` | oui | vide, `serif`, `mono`, `hand` |
| `pinned`, `archived`, `labels` | oui | personnels : les autres utilisateurs ne les voient pas |
| `trashed` | oui | dans la corbeille. Pour la note d'un autre, `true` ne retire que vous-même |
| `shared` | propriétaire | liste d'identifiants d'utilisateurs, visibles dans `by`, `owner` et `shared` des notes existantes |
| `due` | oui | rendez-vous, `0` = aucun |
| `lead` | oui | rappeler tant de minutes avant, de -1440 à 43200 (négatif : après, p. ex. -480 = journée entière, 8 h) |
| `silent` | oui | ne pas rappeler |
| `repeat`, `every`, `until` | oui | vide, `day`, `week`, `month`, `year` ; tous les `every` (1 à 99) ; dernier moment, `0` = toujours |
| `end`, `allday` | oui | fin (`0` = aucune) ; journée entière : `due` est minuit, `end` le minuit après le dernier jour |
| `place`, `cal` | oui | lieu ; nom de l'agenda importé. Les entrées avec `cal` ne sont pas dans `view=notes` |
| `cancelled` | oui | rendez-vous annulé |
| `next` | non | date d'une répétition à afficher (aujourd'hui ou la suivante) |
| `guests`, `org`, `stat`, `rsvp` | non | invités avec réponse, organisateur, propre réponse, réponses des utilisateurs de la maison. `ACCEPTED`, `TENTATIVE`, `DECLINED` ou vide |
| `dueDone` | oui | terminé. Pour un rendez-vous répété, `true` déplace `due` à la date suivante et `dueDone` reste `false` |
| `by`, `byName`, `device` | non | dernière modification par |
| `owner`, `ownerName` | non | propriétaire |
| `conflict` | non | contient deux versions |
| `image` | non | identifiant de la première image |
| `open`, `done` | non | nombre de cases ouvertes et cochées |
| `locked`, `unlocked` | non | protégée par mot de passe ; actuellement ouverte |

### `text`

En début de ligne, `[ ] ` et `[x] ` deviennent des cases, `- ` une liste. Pour ajouter, utiliser `append` ; pour tout le reste, `blocks`.

### `blocks`

Une liste de paragraphes, p. ex. `{"t":"p","h":"<b>Texte</b>"}`.

| Clé | Signification |
|---|---|
| `t` | `p` paragraphe, `h` titre, `k` case, `l` liste, `n` numéro, `q` citation, `img` image |
| `h` | texte en HTML. Permis : `b i u s br a` et `span` avec la classe `fc-…` (couleur du texte) ou `hl-…` (surlignage) ; le reste est supprimé à l'affichage |
| `done` | case cochée |
| `img`, `w` | identifiant de l'image, largeur en pour cent |
| `in` | retrait de 0 à 6 |
| `sz`, `al` | taille `s`/`l`/`x`, alignement `c`/`r` |
| `v` | origine s'il y a deux versions : utilisateur `u`, appareil `d`, heure `t` |

### Rendez-vous

```json
{"title":"Dentiste","text":"Prendre la carte","due":1798790400000,"lead":60,"repeat":""}
```

Chaque appareil de toutes les personnes concernées sonne à l'heure `due` moins `lead`. Si `due` ou `lead` change, il sonne à nouveau. `due: 0` supprime le rendez-vous.

### Notes protégées

Sans ouverture, seul le titre est visible : `locked` vaut `true`, `text` et `blocks` sont vides, la recherche ne trouve que le titre. Modifier `title`, `text` ou `blocks` donne 423 ; couleur, rendez-vous, étiquettes, etc. restent possibles. Après `unlock`, envoyer le jeton de `lock` à chaque appel dans l'en-tête `X-Lock`, pour les images aussi avec `?lock=…`. Il vaut pour cette seule note, jusqu'à 10 minutes après le dernier appel ou jusqu'au redémarrage. Envoyer les images de la note avec `X-Lock` : elles sont alors chiffrées aussitôt. Comme la clé, le mot de passe passe par HTTP simple.

### Modifications simultanées

En modifiant `text` ou `blocks`, renvoyer le `base` lu. Si quelqu'un d'autre a écrit entre-temps, rien n'est perdu : les deux versions vont dans la note et la réponse contient le résultat (`conflict: true`). Sans `base`, le contenu est écrasé.

## Exemples

```sh
A="Authorization: Bearer nz_…"; U=http://192.168.0.20:47800/api/v1
curl -H "$A" "$U/notes?q=courses"
curl -H "$A" -d '{"title":"À retenir","text":"Enregistrer le film"}' "$U/notes"
curl -H "$A" -d '{"text":"[ ] Beurre"}' "$U/notes/ID/append"
curl -H "$A" -X PATCH -d '{"pinned":true}' "$U/notes/ID"
curl -H "$A" "$U/notes?view=due"
curl -H "$A" --data-binary @photo.jpg "$U/images"
```

Attendre les modifications (Python) :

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

`seq` prend une nouvelle valeur au redémarrage du programme : tester « différent », pas « plus grand ».
