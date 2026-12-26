# La construire et la tester

[English](../DEVELOPMENT.md) · **Français** · [Retour au README](../../README.fr.md)

À chaque envoi sur `main`, GitHub Actions ([`build.yml`](../../.github/workflows/build.yml)) lance les tests et construit un APK d'essai, conservé avec l'exécution.

Pour faire la même chose sur sa machine, il faut un JDK 17 ou plus récent et le SDK Android, dont le chemin est donné par `ANDROID_HOME` ou par `local.properties` (`sdk.dir=…`). Gradle télécharge les parties manquantes du SDK si ses licences ont été acceptées.

```sh
./gradlew :app:testDebugUnitTest    # tests
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Chaque APK est signé avec la clé de débogage de la machine qui l'a construit, même en `release`. Android refuse une mise à jour signée avec une autre clé : un APK venu de GitHub ne s'installe donc pas par-dessus un APK construit chez soi. Il faudra une clé permanente avant de publier une première version. Ne la mettez jamais dans le dépôt.

## Où se trouve quoi

L'appli est écrite en Kotlin avec Jetpack Compose. Une WebView affiche le livre, lu directement dans le fichier EPUB.

| | |
|---|---|
| `app/src/main/java/app/liseron/epub/` | lecture des EPUB, remplacement de mots, export |
| `app/src/main/java/app/liseron/data/` | bibliothèque, réglages, accès aux dossiers |
| `app/src/main/java/app/liseron/security/` | verrou de la bibliothèque secrète |
| `app/src/main/java/app/liseron/ui/` | écrans |
| `app/src/main/assets/reader/` | pages, gestes et sélection dans la WebView |
| `app/src/test/` | tests du code EPUB |
