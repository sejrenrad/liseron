# La construire, la tester, la publier

[English](../DEVELOPMENT.md) · **Français** · [Retour au README](../../README.fr.md)

À chaque envoi sur `main`, GitHub Actions ([`build.yml`](../../.github/workflows/build.yml)) lance les tests, construit l'APK, prend les captures d'écran, publie les nouvelles versions et met le site à jour.

Pour faire la même chose sur sa machine, il faut un JDK 17 ou plus récent et le SDK Android, dont le chemin est donné par `ANDROID_HOME` ou par `local.properties` (`sdk.dir=…`). Gradle télécharge les parties manquantes du SDK si ses licences ont été acceptées.

```sh
./gradlew :app:testDebugUnitTest    # tests
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Un APK construit chez soi porte la clé de débogage : Android refuse de l'installer par-dessus celui qui est publié.

## La publier

La version est dans `version.properties`. Augmentez les deux numéros et envoyez sur `main` : si les tests passent, GitHub signe l'APK et le publie dans les Releases. Une version déjà publiée n'est pas touchée.

Il faut deux secrets dans le dépôt : `SIGNING_KEY` (`base64 -w0 signing/liseron.keystore`) et `SIGNING_KEY_PASSWORD` (le contenu de `signing/keystore.pass`). Sans eux, seul un APK d'essai est construit. Gardez une copie du dossier `signing/` et ne le publiez jamais : les mises à jour doivent être signées avec la même clé.

## Les captures et le site

Les captures ne sont pas dans le dépôt. GitHub installe l'appli sur un émulateur Android, la remplit avec une bibliothèque de démonstration et photographie les vrais écrans : elles correspondent donc toujours à l'appli. Si un écran est introuvable, la construction s'arrête, et le fichier `screenshots` de l'exécution montre ce qui était affiché.

- `tools/screenshots.py` : une fonction par image. Si un bouton ou un titre change dans l'appli, il faut aussi y changer son nom.
- `tools/demo_library.py` : les livres de démonstration, tous dans le domaine public, et leurs couvertures.
- `tools/site.sh` : assemble le site à partir de `site/` et des captures.

La bibliothèque privée n'a pas d'image, car l'appli y bloque les captures d'écran.

## Où se trouve quoi

L'appli est écrite en Kotlin avec Jetpack Compose. Une WebView affiche le livre, lu directement dans le fichier EPUB.

| | |
|---|---|
| `app/src/main/java/app/liseron/epub/` | lecture des EPUB, remplacement de mots, export |
| `app/src/main/java/app/liseron/data/` | bibliothèque, réglages, accès aux dossiers |
| `app/src/main/java/app/liseron/security/` | verrou de la bibliothèque privée |
| `app/src/main/java/app/liseron/ui/` | écrans |
| `app/src/main/assets/reader/` | pages, gestes et sélection dans la WebView |
| `app/src/test/` | tests du code EPUB |
| `site/` | la page de présentation |
| `tools/` | captures, bibliothèque de démonstration, site |
