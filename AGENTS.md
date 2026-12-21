# Règles du Projet Litera

## Consigne permanente de fin de développement

À la demande du propriétaire, **chaque développement applicatif terminé et validé inclut la publication d’une mise à jour sur GitHub Releases**, sans redemander confirmation. Sauf consigne contraire pour la session, aller jusqu’à la vérification du téléchargement. Une série de lots livrés ensemble donne lieu à une seule release. Une discussion, une vérification seule ou une modification purement documentaire ne déclenche pas de nouvelle version.

1. Lire [PASSATION.md](PASSATION.md) et comparer les changements à la dernière release publiée sur `Meresis/Litera`. Appliquer les sections 1 et 2 ci-dessous. Préparer le journal dans les 12 ressources et ajouter sa référence datée en tête de `changelogDefinitions` dans `LocalizedStrings.kt`.
2. Depuis la racine du dépôt avec JDK 17 et le SDK Android, exécuter `./scripts/Build-LiteraRelease.ps1` sous PowerShell. Le script construit et contrôle la livraison locale. Son option `-VerifyOnly` sert uniquement à contrôler les sorties d’une compilation complète qui vient de réussir. Corriger tout échec avant de poursuivre. Ne jamais substituer une clé ou un APK debug.
3. Mettre à jour la passation. Contrôler le diff, committer uniquement les sources et documents concernés, puis pousser sur `origin main` sans forcer. Exclure les secrets, clés, APK et fichiers de travail locaux. Confirmer que le commit poussé correspond au code testé.
4. Publier le tag de version sur ce commit avec l’APK signé et les notes françaises. Vérifier la dernière release, le tag, le nom du fichier et le SHA-256 de l’APK téléchargé par rapport à la copie locale. Si la publication est interrompue, examiner d’abord le tag et les fichiers existants avant de reprendre. Ne pas écraser une release existante.
5. Communiquer le calcul de version, les résultats des contrôles, le lien GitHub et le lien direct de l’APK. Si une étape reste bloquée, indiquer précisément où et conserver les résultats déjà vérifiés.

## 1. Algorithme strict de décision de versionning (`app/build.gradle.kts`)
Avant toute modification de version dans `app/build.gradle.kts`, exécuter **obligatoirement** cet algorithme de décision :

### Étape 1 — Déclencheurs « Majeur Automatique »
Vérifier si la livraison en cours contient **au moins un** des éléments suivants :
- **[A]** Refonte visuelle complète de l'application (changement global de charte, de navigation et de tous les écrans principaux).
- **[B]** Changement d'architecture majeur (changement de stack technique, de moteur de base de données ou de paradigme global).
- **[C]** Rupture de compatibilité ascendante (changement de schéma de base de données ou de format de sauvegarde incompatible avec les versions précédentes sans migration transparente).

- **Si OUI à [A], [B] ou [C] :** Version **MAJEURE (`X+1.0`)**. Arrêter l'évaluation ici.
- **Si NON :** Passer à l'Étape 2.

### Étape 2 — Calcul du Score d'Impact
Additionner les points correspondant aux changements réellement effectués dans le build :
- Correction de bug, crash, API, parsing ou performance : **+1 point** (par lot de correctifs).
- Ajustement UI/UX, changement de logo, icône, texte ou couleur : **+1 point**.
- Évolution d'un écran ou d'un module existant (ex. ajout d'un filtre, suppression d'un lien, amélioration du calcul de prix) : **+2 points**.
- Ajout d'un nouvel écran, d'un nouvel onglet ou d'un nouveau module autonome (ex. onglet PAL, Auto-Updater, écran de connexion Google) : **+3 points** par module.
- Évolution du schéma Room (nouvelle table ou nouvelles colonnes avec migration transparente) : **+2 points**.

### Étape 3 — Verdict
- **Score < 8 points** → Version **MINEURE** : incrémenter uniquement le deuxième chiffre (ex. `3.0` → `3.1`, `3.9` → `3.10`).
- **Score ≥ 8 points** → Version **MAJEURE** : incrémenter le premier chiffre et remettre le deuxième à zéro (ex. `3.4` → `4.0`).

---

## 2. Règles techniques & trace obligatoire
1. **`versionCode` :** Toujours incrémenté de **`+1`** à chaque build, que la version soit mineure ou majeure (ex. `30` → `31`).
2. **`versionName` :** Suit strictement le verdict `Majeur.Mineur` (sans `.0` artificiel) et s'affiche dans *Réglages → Mises à jour*, tout en restant masqué dans l'en-tête principal des écrans grand public.
3. **Trace obligatoire avant compilation :** Afficher systématiquement dans le résumé de fin de tâche :
   > **Calcul de versionning :** Déclencheur auto : Oui/Non | Score : X pts (détail) → **Version MINEURE/MAJEURE : `vA.B` → `vC.D`**

---

## 3. Invariants de build & distribution
- **Signature constante obligatoire :** Signer chaque build release avec le keystore fixe `app/keystore/litera_release.jks` via `keystore.properties` (ne jamais modifier l'alias ni la clé pour préserver les mises à jour OTA sans perte de données).
- **Changelog multilingue obligatoire (11 langues) :** À chaque future mise à jour / release, la nouvelle entrée du changelog (ressources in-app dans `res/values*/strings.xml`) doit **obligatoirement** être traduite dans les **11 langues** supportées (`fr`, `en`, `de`, `es`, `pt`, `it`, `ru`, `zh-rCN`, `ja`, `tr`, `ar`, plus le fallback `values/`) avant toute compilation.
- **Export, Git & GitHub Releases :** Exporter l'APK sous `dist/Litera_v<versionName>.apk` (`exportVersionedApk`), committer et pousser les sources sur `origin main`, puis publier l'APK signé via `gh release create v<versionName> dist/Litera_v<versionName>.apk --repo Meresis/Litera --target <SHA-du-commit> --title "Litera v<versionName>" --notes-file <notes-fr.md> --latest`. Aucun téléversement redondant sur Google Drive.
