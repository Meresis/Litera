# Règles du Projet Litera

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
- **Export, Git & GitHub Releases :** Exporter l'APK sous `dist/Litera_v<versionName>.apk` (`exportVersionedApk`), committer et pousser les sources sur `origin main`, puis publier l'APK signé sur le dépôt **`Meresis/Litera`** via `gh release create v<versionName> dist/Litera_v<versionName>.apk --title "Litera v<versionName>" --notes "<changelog>"` (sans téléversement redondant sur Google Drive).
