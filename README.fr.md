# Notizen

[Deutsch](README.md) · [English](README.en.md) · **Français**

Application de notes pour Android et Linux qui se synchronise uniquement dans votre propre Wi-Fi. Sans compte, sans cloud, sans publicité.

- **Écrire :** cases à cocher, listes, titres, quatre tailles de texte, gras/italique/souligné, couleur du texte, surligneur, images et photos, 11 couleurs, 10 fonds, 4 polices, étiquettes, épingles, archives, corbeille, recherche, clair/sombre
- **Notes avec mot de passe :** la liste n'affiche que le titre. Texte et images sont chiffrés (AES-256), aussi sur le serveur et dans les sauvegardes. Sans le mot de passe, ils sont irrécupérables
- **Avec ou sans serveur :** au premier démarrage, l'application Android cherche elle-même le serveur. Elle fonctionne aussi bien seule sur un appareil, sans Docker ni synchronisation, avec sa propre sauvegarde
- **Orthographe :** les mots faux sont soulignés, un appui montre des suggestions. Fonctionne sans Internet, plusieurs langues à la fois
- **Rendez-vous :** date, heure, rappel à l'avance, répétition ; vue séparée des rendez-vous
- **Agenda :** semaine, mois, année ; rendez-vous avec couleur, fin, lieu, journée entière et répétition. Importer et exporter déchets, jours fériés, etc. en `.ics`
- **Inviter :** les utilisateurs de la maison directement, les autres par « Partager » : e-mail (les réponses reviennent en fichier d'agenda) ou messagerie instantanée
- **Taille du texte** de la liste et de l'agenda réglables séparément
- **Langues :** allemand, anglais, français
- **Liste :** tableau sur une ou deux lignes, ou cartes dans la couleur de la note, les plus récentes d'abord, avec date et (s'il y a plusieurs utilisateurs) nom
- **Menu de partage (Android) :** textes et images de toute application en nouvelle note
- **Synchronisation :** chiffrée, chaque appareil avec chaque autre. Modifié en même temps ? Les deux versions sont dans la note, marquées en couleur.
- **Plusieurs utilisateurs :** Linux gère utilisateurs et appareils. Après l'écriture, l'application demande si la note doit être partagée.
- **En plus sous Linux :** sauvegarde (quotidienne et manuelle) et impression : 3 × 3 notes par feuille A4, les longues notes occupent jusqu'à une colonne entière ; aussi en PDF
- **API** pour d'autres programmes : [docs/API.fr.md](docs/API.fr.md), structure du code : [docs/ARCHITECTURE.fr.md](docs/ARCHITECTURE.fr.md)

**Téléchargement :** APK et image Docker dans [Releases](https://github.com/kamm3330/notizen/releases/latest). Les dernières AppImages se trouvent dans [1.1.3](https://github.com/kamm3330/notizen/releases/tag/v1.1.3) ; le conteneur Docker les remplace. Android 8 ou plus récent, y compris les boîtiers TV avec une ancienne WebView (sans correction orthographique).

![Notizen sous Linux](docs/pc.png)

## Installation

1. De préférence Docker, voir plus bas. Ou la dernière AppImage : `chmod +x Notizen-1.1.3-x86_64.AppImage` puis démarrer (Raspberry Pi 4/5 en 64 bits : `aarch64`).
2. Téléphone : installer `Notizen.apk`.
3. Sur le PC, ouvrir la gestion des utilisateurs et appareils et associer un appareil à votre nom. Sur le téléphone, choisir l'association dans le menu et saisir le code.
4. Deuxième personne : créer un utilisateur sur le PC, puis y associer son appareil.

Avec un pare-feu : ouvrir le port 47800 TCP et UDP dans le réseau domestique (`sudo ufw allow from 192.168.0.0/24 to any port 47800`).

Le téléphone synchronise à l'ouverture, après chaque modification, à la connexion au Wi-Fi et toutes les 15 minutes environ. Pour une synchronisation toujours immédiate, il y a un interrupteur dans les réglages du téléphone.

Pour les utilisateurs créés sur le PC, leurs notes privées sont aussi stockées sur le PC (pour synchroniser leurs appareils et pour la sauvegarde). L'application du PC ne les montre pas, les fichiers de sauvegarde les contiennent.

## Rappels

Au premier rendez-vous, le téléphone demande l'autorisation d'afficher des notifications. Sous Linux, le programme doit fonctionner ; un réglage permet de le démarrer en arrière-plan à l'ouverture de session. « Notizen » reste alors visible dans la barre des tâches et comme icône près de l'horloge (désactivable dans les réglages). Docker ne sonne pas lui-même, les appareils oui. Pour les notes partagées, toutes les personnes concernées reçoivent le rappel.

## Sur un seul appareil

Installer `Notizen.apk`, saisir un nom et choisir « Seulement sur cet appareil ». L'application n'envoie alors rien et ne répond à aucun autre appareil. Une sauvegarde quotidienne est faite dans l'application ; « Sauvegarde » → « Enregistrer comme fichier » en place une copie ailleurs, et sur un nouvel appareil la restauration depuis un fichier la récupère. On peut changer à tout moment : « Se connecter au serveur » dans le menu emporte les notes existantes, et dans les réglages, sous « Synchronisation », un appareil associé peut être mis sur « Seulement sur cet appareil ». L'association est alors seulement en pause.

## Docker (recommandé)

Le conteneur fonctionne en permanence, offre toute l'interface dans le navigateur et synchronise tous les appareils. Aucun programme n'est alors nécessaire sur le PC.

1. `docker compose -f docker/compose.yml up -d --build`, puis ouvrir `http://<ordinateur>:47800`. Le premier mot de passe se trouve dans `docker logs notizen` ; le modifier dans Réglages → « Changer le mot de passe ».
2. Dans le navigateur « Utilisateurs et appareils » → « Associer un appareil », puis saisir le code sur le téléphone. Répéter pour chaque appareil. Les notes déjà présentes sur le téléphone sont copiées sur le serveur.
3. Pour les appareils qui doivent afficher chaque modification aussitôt (p. ex. un boîtier TV) : y activer la synchronisation immédiate dans les réglages.

Les rappels sonnent sur les téléphones ; dans le navigateur, ils apparaissent au-dessus de la liste et sous forme de cloche dans l'onglet. La liaison avec le navigateur est en HTTP simple : à utiliser uniquement sur le réseau domestique, ne pas l'exposer à Internet. Toutes les données, y compris la sauvegarde quotidienne, sont dans le volume `notizen-daten`.

## Données

Linux : `~/.local/share/notizen` (ailleurs avec `NOTIZEN_DATEN=…`). Ne pas copier ce dossier sur un second PC ; l'associer ou restaurer une sauvegarde.

## Construire

Voir [docs/ARCHITECTURE.fr.md](docs/ARCHITECTURE.fr.md). Licence MIT, composants et dictionnaires fournis : [LIZENZEN.txt](LIZENZEN.txt)
