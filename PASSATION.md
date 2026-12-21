# Litera · Passation entre contributeurs et assistants IA

Ce fichier partage l’état du travail entre les personnes qui développent Litera et leurs outils, notamment Antigravity, Codex et Claude. Il peut être lu directement dans GitHub ou dans une copie locale du dépôt.

## Reprendre le travail

1. Lire la demande actuelle et [AGENTS.md](AGENTS.md). Le propriétaire demande de livrer systématiquement chaque développement applicatif terminé, sauf consigne contraire. Suivre la procédure jusqu’à la publication et à la vérification de l’APK sur GitHub Releases.
2. Vérifier la branche et les modifications locales avec `git status --short --branch` et `git log -8 --oneline`. Comparer les commits disponibles avec la référence applicative ci-dessous. En cas d’écart, vérifier les changements intervenus avant de reprendre une correction.
3. Choisir avec la demande en cours le périmètre à traiter. Si plusieurs personnes interviennent, indiquer ici le responsable, la branche et les fichiers concernés avant de travailler en parallèle.
4. En fin de session, mettre à jour l’état courant et ajouter une entrée au journal avec les résultats réellement observés. Conserver les points ouverts jusqu’à vérification. Ne copier ni secrets, ni données personnelles, ni chemins propres à une machine.

## État au 21 décembre 2026

| Repère | État vérifié |
| --- | --- |
| Code testé | Cinq lots à `babbca8` et palettes à `49f9a10`, regroupés pour la v6.0 |
| Application | Litera `6.0` (74), `com.litera.app`, Room 11, Kotlin, Compose et Hilt |
| Livraison | [Litera v6.0](https://github.com/Meresis/Litera/releases/tag/v6.0) · `Litera_v6.0.apk` · la dernière release GitHub fait foi pour les mises à jour |
| Prochaine étape proposée | Traiter les anomalies reproductibles ci-dessous, puis refaire les contrôles concernés et les essais sur appareil physique. |

### Anomalies à reproduire

| Priorité proposée | Parcours et résultat observé | Critère de validation |
| --- | --- | --- |
| Haute | Une seule envie et aucun livre possédé. Depuis Biblio, toucher « Voir mes envies (1) », puis l’onglet Biblio. La PAL reste affichée, même après redémarrage du processus. Retour Android fonctionne. Le trajet ordinaire Biblio → PAL → Biblio fonctionne aussi. | Les deux chemins permettent de revenir d’un appui sur Biblio. Examiner la navigation vers `pal?tab=wishlist` et la restauration de la pile dans [MainActivity.kt](app/src/main/kotlin/com/litera/app/MainActivity.kt). |
| Haute | Refuser deux fois la caméra. Le bouton d’autorisation reste sans effet et le lien vers les réglages apparaît seulement après avoir quitté puis rouvert le scanner. La saisie sans caméra reste disponible. | Proposer les réglages dès le refus permanent et actualiser la prévisualisation après autorisation. Voir [ScannerScreen.kt](app/src/main/kotlin/com/litera/app/ui/screens/scanner/ScannerScreen.kt). |
| Moyenne | Au premier lancement, « Importer un CSV » permet de choisir un faux ZIP de 16 octets puis termine l’accueil avec zéro livre, sans erreur visible. Le parcours ZIP des réglages le rejette correctement. | Refuser un fichier non CSV ou illisible avec un message localisé et permettre un nouvel essai. Tester aussi le CSV valide. Voir [OnboardingViewModel.kt](app/src/main/kotlin/com/litera/app/ui/screens/onboarding/OnboardingViewModel.kt). |
| Moyenne | À 360 dp et 160 %, des libellés de navigation et de formats sont abrégés en français et en arabe. Les descriptions d’accessibilité des trois types de média restent en français en arabe. | Vérifier les libellés, les actions principales et les descriptions accessibles en français et en arabe, avec TalkBack si disponible. |

## Journal

### 21 décembre 2026 · Codex · Livraison v6.0

- **Calcul de version** — Aucun déclencheur automatique. Quatre lots de correctifs (+4), ajustements visuels (+1), évolutions du centre de santé, des sagas et des fiches (+6), schéma Room avec migrations (+2). Score total de 13 points, version majeure de 5.15 (73) à 6.0 (74).
- **Validation** — 177 tests réussis, aucun ignoré. Compilation des tests instrumentés réussie. Lint affiche 0 erreur et 208 avertissements, sans alerte de traduction ou RTL. Signatures v2 et v3 vérifiées avec le même certificat que la v5.15.
- **Mise à niveau** — Sur Android 15, installation de la v6.0 par-dessus la v5.15 de GitHub sur émulateur. Les 900 livres et 300 souhaits restent visibles. La recherche `ete` retrouve le titre « Été » sans réimport. La version 6.0 et son journal sont visibles dans les réglages.
- **Reprise** — [Le script PowerShell](scripts/Build-LiteraRelease.ps1) exécute la compilation et les contrôles locaux. La publication sur GitHub reste une étape à effectuer par l’assistant chargé du développement, conformément à [AGENTS.md](AGENTS.md). Les clés de signature restent sur la machine de livraison.

### 21 décembre 2026 · Codex · Palettes de lecture

- **Commit** — `49f9a10`. Papier, Forêt, Océan et Iris dans l’accueil et les réglages. Les identifiants existants restent stables. En mode Système, les quatre nouveaux thèmes suivent Android et Anthracite conserve son mode sombre par défaut.
- **Implémentation** — [ReadingPalettes.kt](app/src/main/kotlin/com/litera/app/ui/theme/ReadingPalettes.kt) définit les couleurs Material 3. [Theme.kt](app/src/main/kotlin/com/litera/app/ui/theme/Theme.kt) partage le choix du mode entre les aperçus et l’application. Les modes passent en liste verticale au-delà de 120 % de taille de police.
- **Tests** — `:app:assembleDebug`, `:app:testDebugUnitTest` et `:app:lintDebug` réussis. 177 tests réussis, aucun ignoré, 0 erreur Lint et 207 avertissements. Le test de contraste des nouvelles palettes vérifie 44 couples de couleurs par variante, soit 352 contrôles au seuil de 4,5 pour 1.
- **Émulateur Android 15** — Huit variantes vérifiées sur un catalogue de 900 livres possédés. Persistance d’Iris au redémarrage, bascule système avec Océan, sélection en français et en arabe à 160 %. Les trois boutons système retrouvent un fond contrasté quand Litera est sombre sur Android clair. La navigation gestuelle reste transparente. À confirmer sur appareil physique.
- **Journal** — La note des palettes a été intégrée aux douze ressources `changelog_v6_0` avec les cinq lots. Le bloc de prévisualisation debug a été retiré.

### 20 et 21 décembre 2026 · Codex · Cinq lots et contrôle sur émulateur

| Commit | Contenu |
| --- | --- |
| `863fd1b` | Déduplication des souhaits, validation des ZIP, métadonnées des fichiers |
| `a779309` | Sauvegardes, provenance des prix et dépenses confirmées, migration 9 → 10 |
| `d2f4393` | Mode hors ligne, Audiobookshelf, localisation et ergonomie |
| `8f7272e` | Recherche FTS4 et migration 10 → 11, Sudoc, couvertures, clavier et caméra |
| `babbca8` | Doublons de souhaits, filtres, ajout groupé et enrichissement ISBN |

**Validation initiale des cinq lots** — Build debug réussi, 175 tests unitaires réussis, Lint sans erreur avec 207 avertissements. Le contrôle complémentaire sur Android 15 (API 35, 720 × 1600, densité 320) a réussi le test instrumenté [LiteraDatabaseMigrationTest](app/src/androidTest/kotlin/com/litera/app/data/local/LiteraDatabaseMigrationTest.kt) de Room 9 → 10 → 11, y compris les mises à jour et suppressions FTS.

**Scénarios vérifiés sur émulateur**

- CSV de 1 200 livres, export ZIP puis restauration sur base vide. L’aperçu indique le nom, la taille et la date. Les 400 entrées numériques gardent leur format physique et leur état à null. L’archive séparée de 1 202 fiches conserve `BROCHE` et `VERY_GOOD` pour les deux exemplaires du tome 11 de Cycle 001 QA.
- Sur 900 livres possédés, le filtre BD affiche 300 résultats, la vue enregistrée retrouve ces 300 livres et la recherche `ete` retrouve uniquement le titre commençant par « Été ». Le filtre Broché renvoie zéro sur ce CSV sans format physique renseigné.
- Serveur Audiobookshelf simulé, deux pages de 100 et 1 éléments. Sur 101 reçus, 100 sont traités et un titre vide est ignoré. Nouvelle synchronisation sans doublon. Résumé et statut de sauvegarde locale vérifiés en arabe puis en français, Drive déconnecté.
- Avec 900 achats à 10 €, 100 livres audio sans prix et un ajout rapide ISBN sans prix, les dépenses confirmées valent 9 000,00 €. Les 101 estimations séparées valent 1 502,60 € sur ce jeu de données.
- En mode avion, l’ISBN `9782070360024` reste dans le formulaire. Après reconnexion et action manuelle, la fiche affiche *L’Étranger* d’Albert Camus avec résumé et couverture. La modification du titre propose deux couvertures et permet d’en choisir une.
- Les deux raccourcis « Voir mes envies (1) » ouvrent la bonne section. Le centre de santé distingue les doublons internes et croisés. Avec les tomes 1 et 5 possédés et le 3 déjà souhaité, deux appuis sur l’ajout groupé ne créent que les tomes 2 et 4, chacun une fois.
- La scène virtuelle CameraX s’affiche. Les rafales de touches Entrée et Entrée du pavé numérique simulées par ADB laissent le champ de recherche dans l’écran d’ajout.

**Reste à mesurer sur téléphone** — Temps de démarrage et lecture d’un véritable code-barres par CameraX, gestion d’un clavier Bluetooth physique et contraste des barres selon le constructeur. Le serveur Audiobookshelf de test était local. Aucune connexion à un compte Drive réel.

## Vérifications pour la prochaine session

Avec JDK 17 et le SDK Android du projet, depuis la racine sous PowerShell, exécuter chaque commande adaptée à la tâche et vérifier `$LASTEXITCODE` après chacune.

```powershell
git status --short --branch
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --rerun-tasks
.\gradlew.bat :app:assembleDebugAndroidTest
adb devices -l
```

Pour rejouer la migration, sélectionner explicitement un émulateur de test dans `$serial`. Les deux APK debug partagent le nom de paquet de l’application installée. Utiliser une instance dédiée sans bibliothèque personnelle.

```powershell
adb -s $serial install -r app/build/outputs/apk/debug/app-debug.apk
adb -s $serial install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s $serial shell am instrument -w -r com.litera.app.test/androidx.test.runner.AndroidJUnitRunner
```

Vérifier le résultat JUnit dans la sortie. Préserver les schémas Room historiques et les tests d’intégrité, de migration et de traduction. En fin de développement, suivre le calcul de version, le changelog multilingue, la signature et la distribution décrits dans [AGENTS.md](AGENTS.md).

## Modèle à copier dans le journal

### AAAA-MM-JJ · Responsable ou outil · Sujet

- **Demande et périmètre** — objectif et exclusions.
- **État Git** — branche, base, commits, fichiers encore en cours et éventuelle PR.
- **Décisions** — changements, raisons, effet sur les données et la compatibilité.
- **Vérifications** — environnement, commandes, résultats mesurés et tests non exécutés.
- **Suite** — anomalies, étapes pour les reproduire, action suivante et responsable éventuel.
- **Livraison** — version, publication effective ou en attente et lien si disponible.
