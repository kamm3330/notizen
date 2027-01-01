# Notizen : structure

[Deutsch](ARCHITEKTUR.de.md) · [English](ARCHITECTURE.en.md) · **Français**

Un noyau en Java et une interface en HTML/JavaScript servent partout. Android, l'AppImage et Docker ne sont que de fines enveloppes.

```
 Application Android (WebView)   AppImage (Electron)   navigateur (Docker)
        └──────────────── web/  interface ───────────────┘
                              │ HTTP sur l'appareil même (/ui, /api/v1)
                          core/  noyau Java ── fichiers du dossier de données
                              │ chiffré, Wi-Fi uniquement (/peer, /pair)
                          noyau d'un autre appareil
```

## Dossiers

| Dossier | Contenu |
|---|---|
| `core/de/notizen/` | `Core` stockage, `Merge` versions et fusion, `Sync` synchronisation et association, `Ics` fichiers d'agenda, `Lock` notes avec mot de passe, `Reminders` rendez-vous, `Api` et `Http` serveur, `Text`, `Lang` |
| `web/` | `app.js` liste et cadre, `editor.js` éditeur, `spell.js` + `spell/` orthographe, `kalender.js` agenda, invitations, tailles de texte, `termin.js` rendez-vous et appareil photo, `modus.js` avec serveur ou seul, `schloss.js` notes avec mot de passe, `druck.js` impression, `settings.js` dialogues, `i18n.js` traduction, `icons.js`, `alt.js` (anciennes WebView), `style.css` |
| `web/dict/`, `web/lang/` | dictionnaires et langues (générés) |
| `android/` | `App` contient le noyau, `MainActivity` fenêtre, `Bell` rappels, `SyncJob`, `LiveService`, `Wake`, `Bilder` échange d'images |
| `linux/` | `Main.java` démarrage, `app/main.js` fenêtre, `app/preload.js` pont |
| `i18n/` | traductions, `tools/` création des dictionnaires, `docker/`, `test/` |

## Données

```
state.json      identité, utilisateurs, associations (avec clés), réglages, clés d'API (somme de contrôle seulement)
notes/ID.json   un fichier par note
images/…        images, nommées par somme de contrôle
```

Une note a quatre parties, chacune avec son vecteur de version `vv` (un compteur par appareil) :

| Partie | Contenu | Qui la reçoit |
|---|---|---|
| `c` | titre, blocs | tous ceux avec qui la note est partagée |
| `m` | couleur, fond, police, corbeille, rendez-vous | tous ceux avec qui la note est partagée |
| `s` | propriétaire, partagé avec | tous ceux avec qui la note est partagée |
| `p` | épinglé, archivé, étiquettes | seulement les appareils du même utilisateur |

Deux versions sont comparées par leurs vecteurs. Si l'une est plus récente, elle l'emporte. Si les deux ont changé, `Merge` réunit les contenus ligne par ligne : les lignes identiques restent une fois, les passages différents apparaissent deux fois avec utilisateur, appareil et heure. Pour les autres parties, l'heure la plus tardive compte. Le résultat ne dépend pas de l'ordre : à la fin, tous les appareils sont identiques.

## Synchronisation

1. N'importe quel appareil commence dès qu'il y a un changement, sinon toutes les 30 secondes (sur le téléphone tant que l'application est ouverte ou que la synchronisation immédiate est activée, sinon toutes les 15 minutes environ). Une diffusion UDP « Je suis là » accélère les choses.
2. `digest` : comparer une somme de contrôle. Égale : terminé.
3. `heads` : échanger les vecteurs, récupérer le plus récent, fusionner, envoyer le reste avec `push`.
4. `getimage` / `putimage` : images manquantes.

Avant l'envoi, `Sync.view` décide de ce que l'autre appareil peut voir ; avant l'acceptation, `Sync.accept` vérifie ce qu'il peut modifier.

**Chiffrement :** chaque association a sa propre clé de 256 bits (AES-256-GCM). Une réponse est liée à sa requête. **Association :** le code à 8 chiffres et un échange de clés (ECDH sur P-256) forment ensemble la clé ; le code ne peut donc pas être lu sur le réseau. Il est valable 5 minutes et 5 essais.

## Interface et noyau

L'interface ne parle qu'au noyau de son propre appareil. Hors Docker, elle a besoin d'un cookie de session fourni par l'enveloppe ; les appels qui modifient exigent aussi l'en-tête `X-Notizen: 1`. `/ui/…` est réservé à l'interface et peut changer à tout moment ; les autres programmes utilisent `/api/v1` ([description](API.fr.md)).

**Orthographe :** `spell.js` souligne les mots faux avec l'API CSS Highlight, le texte n'est jamais modifié. Un worker exécute Hunspell (WebAssembly) avec les dictionnaires de `web/dict`. Rien n'est envoyé sur Internet.

**Rappels :** le rendez-vous est synchronisé dans la partie `m`. Chaque appareil retient lui-même s'il a déjà sonné. Android règle une alarme exacte pour le prochain (`Bell`), Linux vérifie toutes les quelques secondes et affiche une notification. Sous Linux, le programme doit fonctionner, en fenêtre ou en arrière-plan.

**Agenda :** chaque rendez-vous est une note, ses champs sont dans la partie `m`. `kalender.js` dessine semaine, mois et année, `Ics.java` lit et écrit les fichiers. Sont utilisés iCalendar (RFC 5545) et, d'iTIP (RFC 5546), `REQUEST`, `REPLY`, `CANCEL` et `PUBLISH`. iMIP (RFC 6047) et CalDAV (RFC 4791/6638) ne sont pas intégrés : le fichier passe par « Partager » vers la messagerie, l'application n'a donc besoin ni de compte ni de serveur. Les règles que l'application ne sait pas répéter (« dernier vendredi du mois », exceptions) deviennent des rendez-vous isolés, d'un an en arrière à deux ans en avant.

**Avec serveur ou seul :** `settings.solo` vaut `true` (cet appareil seulement), `false` (synchronise) ou est absent (pas encore choisi). Seul, le noyau n'envoie rien, ne répond pas aux recherches et refuse les synchronisations (`Sync.solo`) ; Android ne planifie aucune tâche de fond. Les associations restent, une nouvelle association réactive la synchronisation. Un serveur répond aux recherches avec `"server":true`.

**Notes avec mot de passe :** dans la partie `c`, `blocks` est alors vide et `lock` s'ajoute, une liste d'enveloppes. Chacune contient les blocs, chiffrés avec une clé aléatoire de la note (AES-256-GCM), et cette clé, chiffrée avec le mot de passe (PBKDF2-SHA256, 200 000 tours). Les images sont chiffrées de même (les fichiers commencent par `NZL1`) ; chaque appareil supprime les fichiers lisibles dès que la protection y arrive. La synchronisation n'a pas besoin du mot de passe : après des modifications simultanées, toutes les enveloppes restent et ne sont fusionnées qu'à l'ouverture. La clé d'une note ouverte reste en mémoire ; l'interface la connaît par un jeton et verrouille après 5 minutes sans saisie. Titre, couleur, rendez-vous et lieu restent lisibles. Les anciennes sauvegardes contiennent le texte d'avant. Les appareils en version antérieure à 1.4 affichent les notes protégées vides.

**Impression :** `druck.js` mesure chaque note dans le navigateur. En 3 × 3, elle occupe 1, 2 ou 3 cases d'une colonne ; ce qui ne tient pas continue dans la colonne suivante.

## Langues

Le texte allemand est la clé : `tr('Speichern')`. Pour modifier ou ajouter un texte :

1. utiliser `tr('…')` dans le code, les paramètres sont `{0}`, `{1}`
2. `python3 i18n/build.py --keys` ajoute les nouveaux textes à `i18n/keys.txt`
3. ajouter la même ligne dans chaque `i18n/xx.txt`
4. `python3 i18n/build.py` vérifie le nombre de lignes et les paramètres et écrit `web/lang` et les noms Android

`tools/woerterbuecher.sh` crée les dictionnaires.

## Construire et tester

| Commande | Résultat |
|---|---|
| `android/build.sh` | `dist/Notizen.apk` ; nécessite le SDK Android (build-tools 35, plateforme 35) et un JDK 11 ou plus récent. La première fois, une clé de signature est créée : la conserver, sinon les mises à jour ne pourront plus être installées |
| `linux/build.sh [x86_64\|aarch64]` | AppImages ; nécessite mksquashfs et les composants cités en tête du script |
| `docker compose -f docker/compose.yml up -d --build` | serveur |
| `test/kern.sh` | noyau, synchronisation, droits, rendez-vous, 1000 modifications aléatoires |
| `test/ui_test.py DOSSIER a\|b`, `test/ui_neu.py DOSSIER` | interface dans Chromium, avec captures d'écran |
| `test/ui_kalender.py DOSSIER` | agenda, import, invitation aller et retour, tailles de texte |
| `test/ui_schloss.py DOSSIER` | notes avec mot de passe sur PC et téléphone |
| `test/ui_modus.py DOSSIER` | premier démarrage du téléphone, avec et sans serveur |
| `test/ui_lang.py DOSSIER PORT fr en` | langues : restes allemands, textes coupés |
| `test/api_test.sh ADRESSE MOT_DE_PASSE` | API et connexion d'un serveur Docker |
| `test/ui_docker.py DOSSIER`, `test/docker_sync.py PORT MOT_DE_PASSE`, `test/firefox.py …` | mode Docker : connexion et mot de passe, deux téléphones via le serveur, Firefox (serveur de test vide uniquement) |

Variables utiles : `NOTIZEN_DATEN` dossier de données, `NOTIZEN_SPRACHE` langue, `NOTIZEN_NAME` nom de l'appareil et `NOTIZEN_PASSWORT` mot de passe (Docker).
