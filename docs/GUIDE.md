# Liseron guide

**English** · [Français](fr/GUIDE.md) · [Back to the README](../README.md)

The app is in French only for now: the names in quotes are the ones shown on screen.

## Reading

- **Tap** anywhere to show or hide the menus. They hide by themselves after 4 seconds.
  Turning pages by touching the edges (30% / 70%) is an option in the settings, off by default.
- **Drag**: the page follows the finger and turns after 50 dp. At the end of a chapter, the whole page is pulled
  and slides off the screen before the next chapter appears.
- **Top bar**: search, Aa (display), bookmark, contents, ⋮ (find and replace, settings).
- **Bottom bar**: current section, page in the book, and a slider over the whole book that previews the chapter while you drag it.
- **Display (Aa)**: automatic, paged or scrolling text, brightness, four themes (“Jour”, “Sépia”, “Nuit”, “Minuit”),
  text size and alignment; ˅ opens margins, line spacing and font.
- **Contents, bookmarks and annotations**: a drawer on the right, opened by swiping from the right edge or with the contents icon.
- **Search**: full screen, with a history.
- **Selection**: a floating bar to copy, share, search, highlight in colour, underline or add a note.
- Footnotes open in a bubble, the Back button returns after a jump (link, contents, search), and pictures can be zoomed.

## Statistics

Side menu (☰) › “Statistiques”: the reading time of each day of the week, with one colour per book, then the details day by day and the finished books (“Lu en 3 jours”). The arrows show the other weeks. The page of a book also shows its reading time.

- Time only counts while the book is on screen, and stops after 5 minutes without turning a page or touching the screen.
- Counting starts with version 1.1.0: the number of days is not shown for books started before.
- Deleting a book also deletes its reading time.

## Folders and access to files

“Paramètres › Dossiers analysés” adds folders to scan with the Android picker. The picker refuses the root of the storage and the
Download folder. For those, turn on **all files access** (an Android setting): it adds a button for the Download folder and an
option to scan the whole storage. That option only imports books: tidying never touches folders that are not in the list.

## Tidying files

“Paramètres › Rangement”: choose a folder, then “Ranger maintenant” moves (does not copy) every EPUB found in the scanned folders
into it. “Ranger automatiquement” does it after each scan. The folders must have been added with write access: add an old folder
again if one of its files cannot be moved.

## Find and replace

⋮ › “Rechercher et remplacer”, or select a word › ⋮ › “Remplacer partout”.
Options: whole word, match case, adapt the case. The book file is not changed: replacements apply to the text, the contents and the
search. You can also export a modified EPUB, or apply the changes for good to the copy kept by the app.

## Private library

Some books can be kept apart behind a lock, for example on a phone or tablet that several people use.

- **Open it**: side menu (☰), then hold “Liseron” for about 1.5 seconds.
  The first time, the app offers to create the lock.
- **Same interface** as the library, with a tinted bar and a padlock to tell them apart.
- **Put a book there**: long-press a book to open its page, then hold the cover for 2 seconds.
  The app asks for the lock, then the book leaves the main library.
- Inside: import directly, put a book back in the library (“Remettre dans la bibliothèque”), change or remove the lock,
  and lock and leave (“Verrouiller et quitter”).
- **Locks**: a pattern, a password or PIN, or the phone's own lock (fingerprint, face, code).
- Screenshots are blocked, and the space locks again when you leave it
  or after 10 seconds in the background.
