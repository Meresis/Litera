# Litera

Pour reprendre le développement, consulter la [passation entre contributeurs et assistants IA](PASSATION.md) et les [règles du projet](AGENTS.md).

Application Android hors-ligne d'abord (*Offline-First*) pour gérer votre bibliothèque personnelle : **Romans**, **Bandes Dessinées / Comics / Manga** et **Livres Audio**, avec suivi de Pile à Lire (PAL), Wishlist, Sagas & Étagères, statistiques patrimoniales et synchronisations multi-appareils.

## Fonctionnalités principales

- **Multi-médias** : prise en charge native des livres papier, ebooks (EPUB / Kindle) et livres audio (Audible, Audiobookshelf, MP3/M4B) avec ratios de couvertures adaptatifs (`2:3` / `1:1`).
- **Acquisition & métadonnées** : scanner code-barres CameraX + ML Kit (ISBN / ASIN), cascade multi-sources (Google Books, BnF UNIMARC, Open Library, Audnexus, Apple Books, Bedetheque, Amazon), validation stricte des couvertures et verrouillage des fiches manuelles.
- **Sagas, PAL & Étagères** : table `Saga` normalisée avec détection automatique des tomes manquants (liés à la Wishlist), réorganisation de PAL par glisser-déposer / gestes de balayage, étagères alignées par genres et vues de filtres enregistrées.
- **Statistiques & Valeur** : suivi annuel et mensuel, répartition par formats/sources/genres, suivi des prêts, coût d'acquisition, valeur neuve et estimation de revente médiane plafonnée.
- **Centre de santé de la bibliothèque** : détection des doublons (ISBN, ASIN, Titre + Auteur) et des fiches incomplètes (couverture, synopsis, genre, identifiants, prix).
- **Sauvegardes & Synchronisations** :
  - **Google Drive REST v3** : sauvegarde atomique JSON + couvertures avec contrôle de révision, détection de pertes massives et aperçu comparatif (diff) avant restauration.
  - **Exports / Imports manuels** : JSON, CSV (`;` UTF-8 BOM), archives ZIP isolées et vérifiées avec aperçu des différences avant import.
  - **Audiobookshelf** : synchronisation différentielle avec indexation `O(1)`, clé Bearer chiffrée liée à l'origine, HTTPS obligatoire hors réseau local.
  - **Kindle (Amazon)** : WebView durcie pour livres achetés (`EBOK`) et documents personnels (`PDOC`), avec liste d'exclusion persistante.
  - **Mises à jour OTA vérifiées** : vérification via GitHub Releases avec contrôle strict de l'URL HTTPS, du paquet, du `versionCode`, du SHA-256 et du certificat officiel de signature.
- **Internationalisation complète** : interface et journal des versions traduits idiomatiquement en **11 langues** (`fr`, `en`, `de`, `es`, `pt`, `it`, `ru`, `zh-rCN`, `ja`, `tr`, `ar` avec support RTL complet).

## Architecture technique

- **UI** : Jetpack Compose Material Design 3 (`androidx.compose`, Navigation Compose, Material Icons Extended).
- **Données locales** : Room (`version = 9`, FTS4 plein texte, Paging 3, schémas exportés dans `app/schemas/`), DataStore Preferences et stockage chiffré des secrets ABS.
- **Injection & Tâches** : Hilt, Coroutines / Flow (`WhileSubscribed(5_000)`, projections SQL dédiées), WorkManager (`ExistingWorkPolicy.KEEP` / `APPEND_OR_REPLACE` sur file unique).
- **Qualité** : Kotlin 2.0, AGP 8.9, JDK 17, CI GitHub Actions (`.github/workflows/ci.yml`).

## Compiler & Tester

```bash
# Tests unitaires + Lint + compilation des tests d'instrumentation
./gradlew lintDebug testDebugUnitTest compileDebugAndroidTestKotlin

# Build release signé (nécessite keystore.properties + keystore officiel à la racine)
./gradlew assembleRelease exportVersionedApk
```

> Les règles de versionning (`versionCode` + algorithme d'impact), de signature fixe et de traduction obligatoire du changelog dans les 11 langues sont définies dans [`AGENTS.md`](AGENTS.md).
