# Guide de Liseron

[English](../GUIDE.md) · **Français** · [Retour au README](../../README.fr.md)

## Lecture

- **Tap** n'importe où : affiche/masque les menus (fondu 200 ms, masquage auto après 4 s).
  Tourner les pages en touchant les bords (30 % / 70 %) est une option des Paramètres, désactivée par défaut.
- **Glisser** : la page suit le doigt et bascule au-delà de 50 dp (200 ms). Au bord d'un chapitre,
  toute la page se tire et glisse hors de l'écran (300 ms) avant d'afficher le chapitre voisin.
- **Barre du haut** : Rechercher, Aa (affichage), Signet, Sommaire, ⋮ (Rechercher et remplacer, Paramètres).
- **Barre du bas** : section courante, page dans le livre, curseur sur tout le livre (aperçu du chapitre en le faisant glisser).
- **Affichage (Aa)** : carte déroulante — flux Auto/Pages/Défilement, luminosité, thèmes Jour/Sépia/Nuit/Minuit,
  taille du texte, alignement ; ˅ pour les marges, l'interligne et la police.
- **Sommaire / Signets / Annotations** : tiroir à droite, ouvert par un glissement depuis le bord droit (ou l'icône Sommaire).
- **Recherche** plein écran avec historique.
- **Sélection** : barre flottante Copier | Partager | Rechercher | ⋮, couleurs + soulignement, note.
- Notes de bas de page en bulle, retour arrière après un saut (lien, sommaire, recherche), zoom sur les images.

## Statistiques

Menu latéral (☰) › Statistiques : le temps de lecture de chaque jour de la semaine, avec une couleur par livre, puis le détail jour par jour et les livres terminés (« Lu en 3 jours »). Les flèches montrent les autres semaines. La fiche d'un livre indique aussi son temps de lecture.

- Le temps ne compte que quand le livre est à l'écran, et s'arrête après 5 minutes sans tourner de page ni toucher l'écran.
- Le comptage commence avec la version 1.1.0 : le nombre de jours n'est pas affiché pour les livres commencés avant.
- Supprimer un livre supprime aussi son temps de lecture.

## Dossiers et accès aux fichiers

Paramètres › Dossiers analysés : ajouter des dossiers avec le sélecteur d'Android. Le sélecteur refuse la racine
du stockage et le dossier Téléchargements ; pour ceux-là, activer **Accès à tous les fichiers** (réglage Android),
qui ajoute le bouton **Ajouter le dossier Téléchargements** et l'option **Analyser tout le stockage**
(import uniquement : le rangement ne touche qu'aux dossiers listés).

## Rangement des fichiers

Paramètres › Rangement : choisir un **dossier de rangement**, puis **Ranger maintenant** déplace (sans copier) tous les
EPUB trouvés dans les dossiers analysés vers ce dossier. L'option **Ranger automatiquement** le fait après chaque analyse.
Les dossiers doivent avoir été ajoutés avec l'accès en écriture (ré-ajouter un ancien dossier si un fichier ne peut pas être déplacé).

## Rechercher & remplacer

⋮ › Rechercher et remplacer, ou sélectionner un mot › ⋮ › Remplacer partout.
Options : mot entier, casse, adaptation de la casse. Non destructif (appliqué à l'affichage, au sommaire et à la recherche) ;
export d'un EPUB modifié ou application définitive au fichier interne.

## Bibliothèque privée

Certains livres peuvent être gardés à part derrière un verrou, par exemple sur un téléphone ou une tablette qui sert à plusieurs personnes.

- **Ouvrir** : menu latéral (☰) puis appui long (≈ 1,5 s) sur « Liseron ».
  La première fois, l'app propose de créer le verrou.
- **Même interface** que la bibliothèque (Bibliothèque, Auteurs, Séries, Favoris), avec une barre teintée et un cadenas pour les distinguer.
- **Y ranger un livre** : appui long sur un livre pour ouvrir sa fiche, puis garder le doigt 2 s sur la couverture.
  Le verrou est demandé, puis le livre quitte la bibliothèque principale.
- À l'intérieur : import direct, « Remettre dans la bibliothèque » (fiche du livre), changer/supprimer le verrou
  et « Verrouiller et quitter » (⋮).
- **Verrous possibles** : schéma, mot de passe/PIN, ou verrouillage du téléphone (empreinte, visage, code).
- Captures d'écran bloquées, et reverrouillage en quittant l'espace ou après 10 s en arrière-plan.
