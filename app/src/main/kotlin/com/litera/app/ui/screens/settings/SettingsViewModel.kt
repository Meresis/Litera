package com.litera.app.ui.screens.settings

import com.litera.app.domain.util.DocumentUriMetadataResolver
import com.litera.app.domain.model.InvalidBackupArchiveException
import com.litera.app.domain.model.InvalidBackupArchiveException.Reason
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.litera.app.BuildConfig
import com.litera.app.R
import com.litera.app.data.local.AudiobookshelfOriginNormalizer
import com.litera.app.data.local.AudiobookshelfSecretStore
import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.remote.audiobookshelf.AudiobookshelfSyncManager
import com.litera.app.data.remote.drive.AppUpdateManager
import com.litera.app.data.remote.drive.DriveAuthState
import com.litera.app.data.remote.drive.GoogleDriveAuthManager
import com.litera.app.data.remote.drive.UpdateUiState
import com.litera.app.data.remote.kindle.KindleSyncManager
import com.litera.app.domain.model.AppColorTheme
import com.litera.app.domain.model.AppFontStyle
import com.litera.app.domain.model.AudiobookshelfConfig
import com.litera.app.domain.model.AudiobookshelfSyncState
import com.litera.app.domain.model.BackupStatusInfo
import com.litera.app.domain.model.DriveBackupFileInfo
import com.litera.app.domain.model.KindleSyncConfig
import com.litera.app.domain.model.KindleSyncResult
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.ThemeMode
import com.litera.app.domain.model.VersionChangelogEntry
import com.litera.app.domain.repository.BackupRepository
import com.litera.app.domain.repository.BookRepository
import com.litera.app.domain.repository.ResalePriceEstimator
import com.litera.app.domain.util.BackupRestorePreview
import com.litera.app.domain.util.GoogleAuthErrorFormatter
import com.litera.app.domain.util.RetailPriceDefaults
import com.litera.app.domain.util.localizedContext
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesManager: PreferencesManager,
    private val backupRepository: BackupRepository,
    private val driveAuthManager: GoogleDriveAuthManager,
    private val appUpdateManager: AppUpdateManager,
    private val audiobookshelfSyncManager: AudiobookshelfSyncManager,
    private val absSecretStore: AudiobookshelfSecretStore,
    private val kindleSyncManager: KindleSyncManager,
    private val bookRepository: BookRepository,
    private val resalePriceEstimator: ResalePriceEstimator
) : ViewModel() {

    val updateState: StateFlow<UpdateUiState> = appUpdateManager.updateState

    val availableUpdateVersion: StateFlow<String?> = preferencesManager.availableUpdateVersion
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val absConfig: StateFlow<AudiobookshelfConfig> = preferencesManager.audiobookshelfConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AudiobookshelfConfig())

    val kindleConfig: StateFlow<KindleSyncConfig> = preferencesManager.kindleSyncConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), KindleSyncConfig())

    val absSyncState: StateFlow<AudiobookshelfSyncState> = audiobookshelfSyncManager.syncState

    private val _isSyncingKindle = MutableStateFlow(false)
    val isSyncingKindle: StateFlow<Boolean> = _isSyncingKindle

    private val _isRecalculatingResale = MutableStateFlow(false)
    val isRecalculatingResale: StateFlow<Boolean> = _isRecalculatingResale

    private val _absServerUrlInput = MutableStateFlow("")
    val absServerUrlInput: StateFlow<String> = _absServerUrlInput

    private val _absApiKeyInput = MutableStateFlow("")
    val absApiKeyInput: StateFlow<String> = _absApiKeyInput

    private val _isTestingAbsConnection = MutableStateFlow(false)
    val isTestingAbsConnection: StateFlow<Boolean> = _isTestingAbsConnection

    private val _absConnectionFeedback = MutableStateFlow<Pair<Boolean, String>?>(null)
    val absConnectionFeedback: StateFlow<Pair<Boolean, String>?> = _absConnectionFeedback

    init {
        viewModelScope.launch {
            val cfg = preferencesManager.audiobookshelfConfig.first()
            _absServerUrlInput.value = cfg.serverUrl
            _absApiKeyInput.value = absSecretStore.getApiKey().orEmpty()
        }
    }

    val themeMode: StateFlow<ThemeMode> = preferencesManager.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.SYSTEM)

    val colorTheme: StateFlow<AppColorTheme> = preferencesManager.colorTheme
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppColorTheme.ANTHRACITE_AMBER)

    val fontStyle: StateFlow<AppFontStyle> = preferencesManager.fontStyle
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppFontStyle.MODERN)

    val backupStatus: StateFlow<BackupStatusInfo> = backupRepository.observeBackupStatus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BackupStatusInfo())

    private val _pendingConsentIntent = MutableStateFlow<PendingIntent?>(null)
    val pendingConsentIntent: StateFlow<PendingIntent?> = _pendingConsentIntent

    private val _isConnectingDrive = MutableStateFlow(false)
    val isConnectingDrive: StateFlow<Boolean> = _isConnectingDrive

    private val _driveAuthError = MutableStateFlow<String?>(null)
    val driveAuthError: StateFlow<String?> = _driveAuthError

    private val _isLoadingDriveBackups = MutableStateFlow(false)
    val isLoadingDriveBackups: StateFlow<Boolean> = _isLoadingDriveBackups

    private val _isRestoringFromDrive = MutableStateFlow(false)
    val isRestoringFromDrive: StateFlow<Boolean> = _isRestoringFromDrive

    private val _availableDriveBackups = MutableStateFlow<List<DriveBackupFileInfo>?>(null)
    val availableDriveBackups: StateFlow<List<DriveBackupFileInfo>?> = _availableDriveBackups

    sealed class PendingRestoreTarget {
        data class Drive(val backupFileId: String) : PendingRestoreTarget()
        data class Zip(val uri: Uri) : PendingRestoreTarget()
    }

    data class RestoreDiffPreviewState(
        val target: PendingRestoreTarget,
        val preview: BackupRestorePreview
    )

    private val _isPreparingRestorePreview = MutableStateFlow(false)
    val isPreparingRestorePreview: StateFlow<Boolean> = _isPreparingRestorePreview

    private val _restorePreviewState = MutableStateFlow<RestoreDiffPreviewState?>(null)
    val restorePreviewState: StateFlow<RestoreDiffPreviewState?> = _restorePreviewState

    private val _feedbackMessage = MutableSharedFlow<String>()
    val feedbackMessage: SharedFlow<String> = _feedbackMessage

    private fun loc(): Context = context.localizedContext()

    val changelog = listOf(
        VersionChangelogEntry(
            version = "v5.8",
            date = "2026-12-15",
            changes = listOf(
                "Isolation stricte de la Wishlist : les livres, BD et livres audio en statut « À acheter (Wishlist) » n'apparaissent plus dans l'onglet Sagas, les Étagères, Biblio ni dans la file À lire",
                "Dans le détail d'une saga, les tomes manquants ajoutés en Wishlist ne sont pas comptés comme possédés et conservent l'indication « En Wishlist » jusqu'à leur achat"
            )
        ),
        VersionChangelogEntry(
            version = "v5.7",
            date = "2026-12-15",
            changes = listOf(
                "Migration des mises à jour automatiques et manuelles vers GitHub Releases (Meresis/Litera)",
                "Vérification silencieuse au lancement avec cache de 2h, dialogue Material Design 3 avec notes de version, téléchargement avec barre de progression et report « Plus tard » pendant 24h avec badge discret sur Réglages"
            )
        ),
        VersionChangelogEntry(
            version = "v5.6",
            date = "2026-12-14",
            changes = listOf(
                "Nouveau logo Android officiel Litera (icône adaptative toutes densités, icône ronde, icône monochrome Android 13+ et logo écran d'accueil)"
            )
        ),
        VersionChangelogEntry(
            version = "v5.5",
            date = "2026-12-14",
            changes = listOf(
                "Ajout du tri dans l'onglet Sagas (pour les Sagas et pour les Étagères) : Nom A-Z/Z-A, Ajout récent, Nombre de livres, Auteur, Année, Note, Prix d'achat, Valeur de revente et Progression"
            )
        ),
        VersionChangelogEntry(
            version = "v5.4",
            date = "2026-12-14",
            changes = listOf(
                "Options de tri complètes dans l'onglet PAL (identiques à Biblio : Titre A-Z, Auteur A-Z, Année, Note, Prix d'achat, Valeur de revente en plus de Priorité manuelle, Ajout récent, Durée/Pages, Genre et Support, sur À lire et À acheter)"
            )
        ),
        VersionChangelogEntry(
            version = "v5.3",
            date = "2026-12-14",
            changes = listOf(
                "Rétablissement complet de la mise à jour automatique au lancement (via Google Drive) et du bouton manuel « Vérifier » dans les Réglages"
            )
        ),
        VersionChangelogEntry(
            version = "v5.2",
            date = "2026-12-14",
            changes = listOf(
                "Ajout du genre littéraire « Romance de Noël » et de son étagère dédiée dans le catalogue (sélecteurs, normalisation API, détection auto, statistiques et filtre)"
            )
        ),
        VersionChangelogEntry(
            version = "v5.1",
            date = "2026-12-14",
            changes = listOf(
                "Identité de marque : affichage de « Litera » dans l'en-tête principal de la Bibliothèque et suppression de la pastille de version dans la fiche livre et l'UI courante",
                "Nouveaux filtres logiques dans la PAL : recherche/sélection par auteur, statut/disponibilité (À lire, En cours, Prêtés, À acheter), format (Physique, EPUB, Audio), longueur estimée (Court/Moyen/Long), saga et étagère avec compteur de résultats et bouton Réinitialiser",
                "Optimisation des performances : calculs analytiques de Stats et filtrages PAL/Sagas déportés sur Dispatchers.Default avec mise en cache, virtualisation LazyColumn et mémoïsation des graphiques pour éliminer les lags au changement d'onglet"
            )
        ),
        VersionChangelogEntry(
            version = "v5.0",
            date = "2026-12-14",
            changes = listOf(
                "Refonte complète Material Design 3 (charbon anthracite & ambre, typographie Plus Jakarta Sans, en-têtes rétractables au défilement et FAB dynamique)",
                "Bibliothèque : barre de recherche avec scan ISBN direct, puces Type/Support avec feuilles modales, couvertures adaptatives 1:1 (Audio) et 2:3 (Romans/BD), et badges sémantiques",
                "Pile à Lire (PAL) : gestes de balayage (Commencer / Marquer lu), réorganisation par glisser-déposer et état vide enrichi sur À acheter",
                "Sagas & Étagères : onglets harmonisés avec la PAL, FAB contextuel (Nouvelle saga / Nouvelle étagère), correction du titre sous les couvertures d'étagères",
                "Statistiques & Données : normalisation des genres (exclusion des formats Audio/EPUB via migration BDD), séparation Format vs Sources, palette Donut catégorielle et valeurs au-dessus des barres mensuelles",
                "Conformité Play Store & Onboarding : écran d'accueil interactif (formats, thème, scan/import) et liens Support, Politique de confidentialité, Conditions & Évaluation"
            )
        ),
        VersionChangelogEntry(
            version = "v4.18",
            date = "2026-12-14",
            changes = listOf(
                "Nouveaux thèmes de couleurs dans les Paramètres : Défaut (palette d'origine conservée), Neutre (ardoise douce & lin minéral), Bleu Nuit (bleu marine, sapin & cuir cognac) et Anthracite (charbon sombre avec accents jaune orangé / ambre)",
                "Choix de polices d'écriture personnalisable dans Apparence : Défaut (Playfair + Plus Jakarta Sans), Moderne (Plus Jakarta Sans intégrale), Classique (Playfair + Serif) et Studio (Monospace + Jakarta), appliqué à toute l'application"
            )
        ),
        VersionChangelogEntry(
            version = "v4.17",
            date = "2026-12-09",
            changes = listOf(
                "Mutualisation du moteur de recherche de couvertures (`searchBookCovers`) : l'import automatique du Contenu numérique (Documents personnels) réutilise exactement le moteur de « Rechercher une autre couverture » (Longitood Goodreads en #1 → Apple Books → Google Books → Open Library → ISBN) et enregistre localement la première couverture valide",
                "Cascade de requêtes progressives en 3 tentatives (partagée entre import auto et recherche manuelle) : titre complet + auteur → titre sans sous-titre + nom de famille → titre sans tome/série (titre seul) pour couvrir les livres introuvables"
            )
        ),
        VersionChangelogEntry(
            version = "v4.16",
            date = "2026-12-09",
            changes = listOf(
                "Documents personnels Kindle : correction du téléchargement des couvertures (encodage Google Books corrigé, priorité aux APIs rapides Apple Books / Google Books / Open Library avant Longitood, rejet des miniatures génériques MYCD)",
                "Pipeline progressif anti-timeout et anti rate-limiting (`findBestMatchForTitleAuthor`) : recherche séquentielle Google Books → Apple Books FR → Open Library → BnF pour récupérer résumé, éditeur, ISBN, pages, genres et titre officiel",
                "Nettoyage avancé `cleanBookTitleAndAuthor` : gestion des séparateurs par points, retrait des adresses email dans le champ auteur, découpage automatique « Auteur - Titre » et normalisation de casse même hors-ligne"
            )
        ),
        VersionChangelogEntry(
            version = "v4.15",
            date = "2026-12-09",
            changes = listOf(
                "Onglets Kindle corrigés : « Kindle Cloud » affiché en premier par défaut et « Contenu Amazon » ouvre toujours directement la vue Documents personnels (pdocs), avec masquage automatique de la barre d'onglets lorsqu'une seule source est activée",
                "Enrichissement automatique des Documents personnels : nettoyage avancé des titres/auteurs ([EPUB], (French Edition), underscores...), recherche de métadonnées complètes (résumé, éditeur, ISBN, pages, genres) via Google Books / Open Library / BnF et téléchargement local des couvertures HD avec progression en direct",
                "Bouton « Tout sélectionner / Tout désélectionner » dans la liste de scan (avec filtres Nouveaux / Déjà importés) et confirmation avant suppression groupée locale"
            )
        ),
        VersionChangelogEntry(
            version = "v4.14",
            date = "2026-12-09",
            changes = listOf(
                "Synchronisation Kindle : l'onglet « Contenu Amazon » (amazon.fr/hz/mycd) s'ouvre désormais par défaut sur la bonne rubrique (Documents personnels si seuls les docs Cloud sont cochés)",
                "Extraction Contenu Amazon fiabilisée : support du protocole moderne GetContentOwnershipData, observateur réseau passif en lecture seule et analyse DOM multi-stratégies compatible React Digital Console (même sans attribut data-asin)"
            )
        ),
        VersionChangelogEntry(
            version = "v4.13",
            date = "2026-12-09",
            changes = listOf(
                "Synchronisation Kindle mutualisée (Store + Cloud / Send to Kindle) : récupération des livres achetés (EBOK) et des documents personnels (PDOC) depuis une seule connexion Amazon",
                "Paramètres Kindle enrichis : sélection persistée des sources (Livres achetés / Documents personnels) depuis le bloc Amazon unique",
                "Liste de sélection unifiée : onglets de filtre « Tous / Kindle Store / Cloud (Send to Kindle) » avec compteurs et badges Store/Cloud, en réutilisant la liste d'exclusion et la suppression locale",
                "Nettoyage automatique des titres/auteurs bruts d'EPUB (.epub, underscores) et stockage sans collision des identifiants PDOC via migration Room transparente (v7 → v8)"
            )
        ),
        VersionChangelogEntry(
            version = "v4.12",
            date = "2026-12-09",
            changes = listOf(
                "Synchronisation Kindle 100 % manuelle en 2 étapes : bouton « Scanner / Récupérer la liste » ouvrant la liste des ebooks détectés (vignette, titre, case d'exclusion) avant le bouton « Synchroniser »",
                "Liste d'exclusion Kindle persistante (blacklist) : les livres cochés « Ne pas synchroniser / Exclure » sont mémorisés entre chaque synchro (possibilité de décocher ultérieurement et option pour retirer les exclus déjà en bibliothèque)",
                "Paramètres Audiobookshelf : statut de synchronisation verrouillé sur 1 seule ligne avec troncature en « ... » pour supprimer tout saut de mise en page pendant l'importation"
            )
        ),
        VersionChangelogEntry(
            version = "v4.11",
            date = "2026-12-07",
            changes = listOf(
                "Synchronisation Kindle portée sur un écran dédié dans la navigation principale (le bouton « Importer / Synchroniser ma bibliothèque » et un bouton rapide « Sync » en barre haute ne sont plus jamais tronqués sous la barre système)",
                "WebView Kindle dimensionnée en plein écran (MATCH_PARENT) avec bascule en 1 clic entre « Kindle Cloud » (lire.amazon.fr) et « Contenu Amazon » (amazon.fr/hz/mycd) + extraction compatible des deux portails"
            )
        ),
        VersionChangelogEntry(
            version = "v4.10",
            date = "2026-12-07",
            changes = listOf(
                "Correction de la WebView Kindle : barre inférieure et bouton « Importer / Synchroniser ma bibliothèque » entièrement dégagés au-dessus de la barre de navigation Android, chargement direct de lire.amazon.fr/kindle-library avec User-Agent desktop et bascule optionnelle vers read.amazon.com",
                "Extraction Kindle fiabilisée en 2 niveaux : interrogation directe paginée de l'API interne /kindle-library/search avec repli automatique sur l'analyse visuelle DOM et normalisation des auteurs Amazon (« Nom, Prénom: »)"
            )
        ),
        VersionChangelogEntry(
            version = "v4.9",
            date = "2026-12-07",
            changes = listOf(
                "Synchronisation Kindle (Amazon) via WebView intégrée sur lire.amazon.fr : persistance de session et 2FA, défilement automatique, extraction titre/auteur/ASIN/couverture/progression et fusion anti-doublons préservant vos notes, avis, étagère et prix",
                "Refonte ergonomique complète de l'écran Réglages en 4 groupes Material 3 (Comptes & Synchronisations, Bibliothèque & Données, Apparence, Application & À propos) avec BottomSheets dédiées et aucun champ technique exposé sur la page principale"
            )
        ),
        VersionChangelogEntry(
            version = "v4.8",
            date = "2026-12-07",
            changes = listOf(
                "Intégration complète de l'API Audiobookshelf : configuration chiffrée dans Réglages (clé API via AndroidKeyStore, test de connexion /api/me et choix des bibliothèques de livres audio)",
                "Moteur de synchronisation Audiobookshelf (import, correspondance anti-doublon par absItemId/ASIN/ISBN/Titre+Auteur, écrasement des métadonnées avec préservation de la note, des notes, de l'étagère et des prix, rattachement aux Sagas, couvertures locales + Drive et synchronisation non bloquante à l'ouverture)",
                "Suivi de lecture audio automatique depuis ABS (0 % / En cours avec temps restant / Terminé avec date), badge Audiobookshelf et raccourci « Ouvrir dans Audiobookshelf » sur la fiche livre",
                "Migration Room transparente (v6 → v7) ajoutant absItemId, progressPercent et lastAbsSyncAt"
            )
        ),
        VersionChangelogEntry(
            version = "v4.7",
            date = "2026-12-07",
            changes = listOf(
                "Onglet Sagas : nouveau sous-onglet « Étagères » listant toutes les étagères paramétrées (livres physiques et numériques), l'onglet Sagas restant affiché par défaut",
                "Correction : un livre audio ajouté apparaît désormais dans l'onglet « Audio » et non plus dans « Romans » (catégorie choisie conservée, réparation automatique des livres audio déjà enregistrés)"
            )
        ),
        VersionChangelogEntry(
            version = "v4.6",
            date = "2026-12-06",
            changes = listOf(
                "Onglet Sagas 100 % dédié aux Sagas et séries (les romans numériques/Kindle rattachés à une saga apparaissent directement dans l'onglet Sagas sans être isolés sur une étagère numérique)",
                "Les Étagères deviennent un filtre indépendant dans la Bibliothèque (barre de filtres rapides et fiche Filtres & Tris) et peuvent être attribuées aussi bien aux livres physiques qu'aux livres numériques"
            )
        ),
        VersionChangelogEntry(
            version = "v4.5",
            date = "2026-12-06",
            changes = listOf(
                "Protection des fiches ajoutées manuellement ou importées via Amazon : lors d'une actualisation de la fiche, seules les informations de prix (prix neuf cohérent et estimation de revente) sont recalculées sans jamais écraser le titre, le résumé, la couverture ou les métadonnées saisies",
                "Migration Room transparente (v4 → v5) ajoutant le drapeau `metadataLocked`"
            )
        ),
        VersionChangelogEntry(
            version = "v4.4",
            date = "2026-12-06",
            changes = listOf(
                "Correction de la gestion Titre / Sous-titre : évite qu'un sous-titre ou descripteur générique ne remplace le titre principal lors de l'import multi-sources",
                "Champ « Sous-titre » affiché directement sous le titre en édition (avec bouton rapide d'ajout et inversion Titre ↔ Sous-titre en 1 clic)",
                "Vérification stricte de la cohérence entre le prix neuf saisi/importé et le format sélectionné (Poche, Broché, Relié, BD, Manga, Kindle), avec alerte visuelle et correction automatique en 1 clic"
            )
        ),
        VersionChangelogEntry(
            version = "v4.3",
            date = "2026-12-06",
            changes = listOf(
                "Prix neuf de référence par défaut selon le format (Poche 8,50 €, Broché 19,90 €, Relié 24,90 €, BD 14,50 €, Manga 7,20 €, Kindle 9,99 €) avec mention « estimé » et pré-remplissage modifiable du prix payé",
                "Refonte du calcul du prix de revente : rejet des annonces aberrantes (< 0,50 € ou > 110 % du neuf), calcul par médiane, plafond strict à 75 % du prix neuf (hors Collector) et décote réaliste par état (55 % à 20 %, 0 € en numérique)",
                "Nouveau bouton « Recalculer toutes les estimations » dans les Statistiques pour assainir d'un clic les valeurs existantes",
                "Correction du blocage WebView « Ouvrir la fiche Amazon » sur les pages mobiles (/gp/aw/d/, /gp/product/, amzn.eu/d/) avec extraction directe depuis le DOM produit"
            )
        ),
        VersionChangelogEntry(
            version = "v4.2",
            date = "2026-12-06",
            changes = listOf(
                "Champ Genre remonté dans la fiche du livre et le formulaire principal avec menu déroulant des genres courants en français (Romance, Dark Romance, Romantasy, Thriller...) + saisie libre",
                "Sélecteur d'étagère aligné sur les styles de livres (avec création rapide et pré-sélection automatique selon le genre sélectionné ou détecté)",
                "Support numérique simplifié avec « Kindle » sélectionné par défaut",
                "Sagas : suppression des faux positifs éditeurs/collections (Pocket, J'ai Lu, Hugo Roman, Le Livre de Poche...) et correction de la duplication lors du renommage d'une saga existante (mise à jour sur place ou fusion propre)"
            )
        ),
        VersionChangelogEntry(
            version = "v4.1",
            date = "2026-12-01",
            changes = listOf(
                "Nouvel écran d'ajout guidé par média : sélectionnez d'abord Roman, BD/Manga ou Livre audio avant de scanner, rechercher ou saisir",
                "Suggestions en direct dès la saisie du titre (correspondances exactes et proches classées par pertinence et catégorie de média)",
                "Pipeline de métadonnées spécialisé par média (Google Books, BnF multi-résultats, Bedetheque par titre, Audible/Audnexus, Apple Books & Amazon.fr) avec lien direct « Ouvrir sur Amazon »",
                "Feuille d'ajout rapide enrichie avec sélecteur de format adapté au média (Broché, Poche, Relié, BD/Manga, Ebook, Livre audio) et source audio"
            )
        ),
        VersionChangelogEntry(
            version = "v4.0",
            date = "2026-11-29",
            changes = listOf(
                "Refonte complète des Sagas : vraie table dédiée (migration transparente), détection & création auto multi-sources (BnF 410/461, Amazon, Wikidata P179/P1545), création manuelle, fiche détaillée et ajout des tomes manquants en Wishlist",
                "Gestion native des Bandes Dessinées (BD / Comics / Manga) avec détection automatique, source Bedetheque et champs Scénario / Dessin / Couleurs",
                "Gestion native des Livres Audio via Audnexus (ASIN Audible), Apple Books Audio FR et Amazon.fr avec Narrateur, Durée formatée et Source audio",
                "Filtres rapides segmentés « Tous / Romans / BD / Audio » sur Biblio, PAL et Sagas + répartition par média et temps d'écoute total dans les Statistiques"
            )
        ),
        VersionChangelogEntry(
            version = "v3.8",
            date = "2026-11-29",
            changes = listOf(
                "Synchronisation réelle des suppressions : les couvertures des livres supprimés sont effacées automatiquement sur Google Drive et en local lors de la sauvegarde",
                "Restauration Drive fiabilisée : sélecteur de sauvegarde (principale + historique daté avec taille), repli automatique si la sauvegarde principale est vide, retry automatique du jeton Google et re-téléchargement des couvertures manquantes",
                "Protection de l'historique : une bibliothèque vidée n'écrase plus les sauvegardes incrémentales précédentes ni le Drive lors d'une connexion à vide"
            )
        ),
        VersionChangelogEntry(
            version = "v3.7",
            date = "2026-11-29",
            changes = listOf(
                "Organisation Google Drive plus propre : tous les fichiers JSON de sauvegarde sont regroupés dans le sous-dossier dédié « Sauvegardes » aux côtés de « Couvertures » dans /Litera"
            )
        ),
        VersionChangelogEntry(
            version = "v3.6",
            date = "2026-11-29",
            changes = listOf(
                "Sauvegarde Google Drive multi-utilisateurs : création et détection automatiques d'un dossier personnel « Litera » à la racine du Google Drive de chaque compte connecté",
                "Séparation stricte entre le dossier de données personnel (/Litera) et le dossier des mises à jour de l'application",
                "Suppression automatique des anciens APK sur Google Drive lors de chaque nouvelle publication"
            )
        ),
        VersionChangelogEntry(
            version = "v3.5",
            date = "2026-11-28",
            changes = listOf(
                "Navigation épurée : bouton flottant « Ajouter un livre » uniquement sur Biblio et PAL, avec rétractation automatique au défilement",
                "Scanner rapide à 3 raccourcis directs (Rechercher, Saisie manuelle, Ebook / ASIN) + BottomSheet d'aperçu express pour ajouter un livre en 1 clic",
                "Nouveau formulaire « Nouveau livre / Édition » à divulgation progressive : champs essentiels en haut, 3 accordéons repliables et bouton fixe « Enregistrer » en bas d'écran",
                "Écrans Biblio, PAL et Réglages allégés : filtres rapides essentiels, cartes PAL compactes, informations techniques masquées en diagnostic et nouveautés en fenêtre modale"
            )
        ),
        VersionChangelogEntry(
            version = "v3.4",
            date = "2026-11-28",
            changes = listOf(
                "Support complet des identifiants Amazon (ASIN B0...) : détection auto depuis code brut ou URL Amazon collée, pré-sélection Kindle, index Room + FTS4 via migration transparente (v2 → v3) et export/import JSON & CSV",
                "Connecteur AmazonMetadataSource (cascade prioritaire sur ASIN, fallback sur ISBN, couvertures HD) avec gestion silencieuse anti-CAPTCHA",
                "Import interactif « Importer depuis Amazon » via WebView intégrée (bouton « Récupérer cette fiche ») + option « Inclure Amazon » dans la recherche par Titre / Auteur",
                "Détection de doublons étendue à l'ASIN et affichage de l'ASIN Amazon sur la fiche livre"
            )
        ),
        VersionChangelogEntry(
            version = "v3.3",
            date = "2026-11-28",
            changes = listOf(
                "Cascade métadonnées 6 sources spécial livres français (Google Books, BnF UNIMARC bib.ean/bib.isbn, Sudoc/Abes, Open Library éditions+œuvres, Apple Books FR, Librairies FR JSON-LD)",
                "Décodage complet des entités HTML françaises dans les résumés et fusion multi-sources",
                "Zoom plein écran sur la couverture (pincement + double-tap) avec bouton fermer X en haut à droite",
                "Bouton dédié « Ajouter / Changer la couverture » séparé du zoom et section « Résumé » toujours affichée sur la fiche livre"
            )
        ),
        VersionChangelogEntry(
            version = "v3.2",
            date = "2026-11-28",
            changes = listOf(
                "Moteur multi-sources CoverResolver (Google Books, BnF ARK, Apple Books/iTunes HD, Open Library, Longitood/Goodreads) par ISBN puis Titre+Auteur",
                "Validation anti-placeholder stricte (> 3 Ko, ≥ 100×140 px, ratio portrait, Content-Type image/*)",
                "Secours rapide en 1 clic sur la fiche livre et en édition : 3 propositions alternatives, photo directe ou galerie + bouton Actualiser les infos"
            )
        ),
        VersionChangelogEntry(
            version = "v3.1",
            date = "2026-11-28",
            changes = listOf(
                "Correction du blocage « Connexion à Google... » : usage du contexte Activity, gestion de RESULT_CANCELED, timeout 15 s et affichage détaillé des codes ApiException"
            )
        ),
        VersionChangelogEntry(
            version = "v3.0",
            date = "2026-11-28",
            changes = listOf(
                "Système de mise à jour automatique (Auto-Updater) depuis le dossier Google Drive Litera",
                "Signature fixe dédiée (litera_release.jks) permettant les mises à jour sans perte de données",
                "Téléchargement streaming avec barre de progression, FileProvider sécurisé et gestion de l'autorisation sources inconnues"
            )
        ),
        VersionChangelogEntry(
            version = "v2.0",
            date = "2026-11-28",
            changes = listOf(
                "Écran d'accueil & connexion Google dès la première ouverture avec restauration auto + sous-dossier Drive Couvertures",
                "Téléchargement local validé & synchronisation Drive des couvertures (HTTPS, Open Library ?default=false, fallback Titre+Auteur)",
                "Filtrage strict BnF (suppression des mentions techniques type « code à barres commercial ») & fusion multi-sources",
                "Nouvel onglet dédié PAL à 2 listes : « À lire prochainement » & « À acheter prochainement »",
                "Estimation de revente multi-sources (Chasse-aux-livres, AbeBooks, Recyclivre, Momox) et boutons de vérification occasion",
                "Logo personnalisé Litera (Adaptive Icon & monochrome Android 13+)"
            )
        ),
        VersionChangelogEntry(
            version = "v1.0",
            date = "2026-11-28",
            changes = listOf(
                "Architecture Offline-First Room + FTS4 + Paging 3 (> 1 000 livres sans latence)",
                "Scanner caméra intelligent CameraX + ML Kit Code-barres EAN-13 & OCR ISBN",
                "Mode Unitaire, Mode Rafale et détection automatique des doublons",
                "Cascade métadonnées Google Books → Open Library → BnF SRU",
                "Estimation prix de revente & vérification Vinted, Leboncoin, Momox",
                "Sauvegarde incrémentale automatique + Google Drive REST API v3 & Export JSON/CSV/ZIP"
            )
        )
    )

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesManager.setThemeMode(mode) }
    }

    fun setColorTheme(theme: AppColorTheme) {
        viewModelScope.launch { preferencesManager.setColorTheme(theme) }
    }

    fun setFontStyle(font: AppFontStyle) {
        viewModelScope.launch { preferencesManager.setFontStyle(font) }
    }

    fun checkForUpdatesManually() {
        appUpdateManager.checkForUpdates(isManual = true)
    }

    fun acknowledgeUpdateFeedback() {
        appUpdateManager.dismiss()
    }

    fun connectGoogleDrive(activity: Activity?) {
        if (_isConnectingDrive.value) return
        viewModelScope.launch {
            _isConnectingDrive.value = true
            _driveAuthError.value = null
            val lCtx = loc()
            try {
                when (val auth = driveAuthManager.requestAuthorization(activity)) {
                    is DriveAuthState.Authorized -> {
                        _isConnectingDrive.value = false
                        _feedbackMessage.emit(lCtx.getString(R.string.settings_vm_drive_connected))
                        backupRepository.scheduleAppOpenBackup()
                    }
                    is DriveAuthState.NeedsResolution -> {
                        _isConnectingDrive.value = false
                        _pendingConsentIntent.value = auth.pendingIntent
                    }
                    is DriveAuthState.Error -> {
                        _isConnectingDrive.value = false
                        _driveAuthError.value = auth.message
                        _feedbackMessage.emit(auth.message)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _isConnectingDrive.value = false
                val msg = GoogleAuthErrorFormatter.formatThrowable(lCtx, t, BuildConfig.SIGNING_SHA1)
                _driveAuthError.value = msg
                _feedbackMessage.emit(msg)
            }
        }
    }

    fun consumePendingConsentIntent() {
        _pendingConsentIntent.value = null
    }

    fun onConsentLaunchFailed(error: Throwable) {
        _isConnectingDrive.value = false
        _pendingConsentIntent.value = null
        val msg = GoogleAuthErrorFormatter.formatThrowable(loc(), error, BuildConfig.SIGNING_SHA1)
        _driveAuthError.value = msg
        viewModelScope.launch { _feedbackMessage.emit(msg) }
    }

    fun onGoogleConsentResult(activity: Activity?, resultCode: Int, data: Intent?) {
        viewModelScope.launch {
            _isConnectingDrive.value = true
            _driveAuthError.value = null
            val lCtx = loc()
            try {
                when (val auth = driveAuthManager.handleIntentResult(activity, resultCode, data)) {
                    is DriveAuthState.Authorized -> {
                        _isConnectingDrive.value = false
                        _feedbackMessage.emit(lCtx.getString(R.string.settings_vm_drive_authorized))
                        backupRepository.scheduleAppOpenBackup()
                    }
                    is DriveAuthState.Error -> {
                        _isConnectingDrive.value = false
                        _driveAuthError.value = auth.message
                        _feedbackMessage.emit(auth.message)
                    }
                    is DriveAuthState.NeedsResolution -> {
                        _isConnectingDrive.value = false
                        val msg = lCtx.getString(R.string.onboarding_google_incomplete)
                        _driveAuthError.value = msg
                        _feedbackMessage.emit(msg)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _isConnectingDrive.value = false
                val msg = GoogleAuthErrorFormatter.formatThrowable(lCtx, t, BuildConfig.SIGNING_SHA1)
                _driveAuthError.value = msg
                _feedbackMessage.emit(msg)
            }
        }
    }

    fun disconnectGoogleDrive() {
        viewModelScope.launch {
            driveAuthManager.disconnect()
            _driveAuthError.value = null
            _feedbackMessage.emit(loc().getString(R.string.settings_vm_drive_disconnected))
        }
    }

    fun backupNow(forceOverwrite: Boolean = false) {
        backupRepository.triggerManualBackupNow(forceOverwrite = forceOverwrite)
        viewModelScope.launch { _feedbackMessage.emit(loc().getString(R.string.settings_vm_backup_started)) }
    }

    fun openDriveRestorePicker() {
        if (_isLoadingDriveBackups.value || _isRestoringFromDrive.value) return
        viewModelScope.launch {
            _isLoadingDriveBackups.value = true
            val result = backupRepository.listAvailableDriveBackups()
            _isLoadingDriveBackups.value = false
            val lCtx = loc()
            result.fold(
                onSuccess = { backups ->
                    if (backups.isEmpty()) {
                        _feedbackMessage.emit(lCtx.getString(R.string.settings_vm_no_drive_backup))
                    } else {
                        _availableDriveBackups.value = backups
                    }
                },
                onFailure = { err ->
                    _feedbackMessage.emit(
                        err.localizedMessage ?: lCtx.getString(R.string.settings_vm_list_backups_error)
                    )
                }
            )
        }
    }

    fun dismissDriveRestorePicker() {
        _availableDriveBackups.value = null
    }

    fun requestDriveRestorePreview(backupFileId: String) {
        if (_isPreparingRestorePreview.value || _isRestoringFromDrive.value) return
        _availableDriveBackups.value = null
        viewModelScope.launch {
            _isPreparingRestorePreview.value = true
            val lCtx = loc()
            val result = backupRepository.previewDriveRestore(backupFileId)
            _isPreparingRestorePreview.value = false
            result.fold(
                onSuccess = { preview ->
                    _restorePreviewState.value = RestoreDiffPreviewState(
                        target = PendingRestoreTarget.Drive(backupFileId),
                        preview = preview
                    )
                },
                onFailure = { err ->
                    _feedbackMessage.emit(
                        err.localizedMessage ?: lCtx.getString(R.string.settings_vm_restore_failed)
                    )
                }
            )
        }
    }

    private fun archiveError(err: Throwable): String? {
        val reason = (err as? InvalidBackupArchiveException)?.reason ?: return null
        return loc().getString(when (reason) {
            Reason.EMPTY_FILE -> R.string.restore_err_empty_file
            Reason.NOT_A_ZIP -> R.string.restore_err_not_a_zip
            Reason.MISSING_MANIFEST -> R.string.restore_err_missing_manifest
            Reason.CORRUPTED_JSON -> R.string.restore_err_corrupted_json
            Reason.OVERSIZED_ARCHIVE -> R.string.restore_err_oversized_archive
        })
    }

    fun requestZipRestorePreview(uri: Uri) {
        if (_isPreparingRestorePreview.value) return
        viewModelScope.launch {
            _isPreparingRestorePreview.value = true
            val lCtx = loc()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = DocumentUriMetadataResolver.resolve(context, uri, lCtx.getString(R.string.restore_source_fallback_zip))
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        backupRepository.previewZipRestore(input, file.displayName).getOrThrow().copy(
                            sourceSizeBytes = file.sizeBytes,
                            sourceLastModifiedAt = file.lastModifiedAt
                        )
                    } ?: error(lCtx.getString(R.string.settings_vm_read_zip_error))
                }
            }
            _isPreparingRestorePreview.value = false
            result.fold(
                onSuccess = { preview ->
                    _restorePreviewState.value = RestoreDiffPreviewState(
                        target = PendingRestoreTarget.Zip(uri),
                        preview = preview
                    )
                },
                onFailure = { err ->
                    _feedbackMessage.emit(
                        archiveError(err) ?: lCtx.getString(
                            R.string.settings_vm_import_zip_err,
                            err.localizedMessage ?: lCtx.getString(R.string.error_unknown)
                        )
                    )
                }
            )
        }
    }

    fun dismissRestorePreview() {
        _restorePreviewState.value = null
    }

    fun confirmPendingRestore() {
        val pending = _restorePreviewState.value ?: return
        if (pending.preview.isEmptyArchive) return
        _restorePreviewState.value = null
        when (val t = pending.target) {
            is PendingRestoreTarget.Drive -> restoreFromDriveBackup(t.backupFileId)
            is PendingRestoreTarget.Zip -> importZipFromUri(t.uri)
        }
    }

    fun restoreFromDriveBackup(backupFileId: String) {
        if (_isRestoringFromDrive.value) return
        _availableDriveBackups.value = null
        viewModelScope.launch {
            _isRestoringFromDrive.value = true
            val result = backupRepository.restoreLatestFromDrive(backupFileId)
            _isRestoringFromDrive.value = false
            val lCtx = loc()
            val msg = result.fold(
                onSuccess = { count ->
                    lCtx.resources.getQuantityString(R.plurals.restore_drive_success, count, count)
                },
                onFailure = { it.localizedMessage ?: lCtx.getString(R.string.settings_vm_restore_failed) }
            )
            _feedbackMessage.emit(msg)
        }
    }

    fun exportJsonToUri(uri: Uri) {
        viewModelScope.launch {
            val lCtx = loc()
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val json = backupRepository.exportJson()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error(lCtx.getString(R.string.settings_vm_open_target_error))
                }
            }
            _feedbackMessage.emit(
                if (res.isSuccess) {
                    lCtx.getString(R.string.settings_vm_export_json_ok)
                } else {
                    lCtx.getString(
                        R.string.settings_vm_export_json_err,
                        res.exceptionOrNull()?.localizedMessage ?: lCtx.getString(R.string.error_unknown)
                    )
                }
            )
        }
    }

    fun importJsonFromUri(uri: Uri) {
        viewModelScope.launch {
            val lCtx = loc()
            val (file, res) = withContext(Dispatchers.IO) {
                DocumentUriMetadataResolver.resolve(context, uri, "") to runCatching {
                    val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error(lCtx.getString(R.string.settings_vm_read_file_error))
                    if (json.isEmpty()) throw InvalidBackupArchiveException(Reason.EMPTY_FILE)
                    backupRepository.importJson(json)
                }
            }
            _feedbackMessage.emit(
                res.fold(
                    onSuccess = { count ->
                        listOf(file.displayName, lCtx.resources.getQuantityString(R.plurals.import_json_success, count, count))
                            .filter { it.isNotBlank() }.joinToString(" • ")
                    },
                    onFailure = { err ->
                        archiveError(err) ?: lCtx.getString(
                            R.string.settings_vm_import_json_err,
                            err.localizedMessage ?: lCtx.getString(R.string.error_unknown)
                        )
                    }
                )
            )
        }
    }

    fun exportCsvToUri(uri: Uri) {
        viewModelScope.launch {
            val lCtx = loc()
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val csv = backupRepository.exportCsv()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(csv.toByteArray(Charsets.UTF_8))
                    } ?: error(lCtx.getString(R.string.settings_vm_open_target_error))
                }
            }
            _feedbackMessage.emit(
                if (res.isSuccess) {
                    lCtx.getString(R.string.settings_vm_export_csv_ok)
                } else {
                    lCtx.getString(
                        R.string.settings_vm_export_csv_err,
                        res.exceptionOrNull()?.localizedMessage ?: lCtx.getString(R.string.error_unknown)
                    )
                }
            )
        }
    }

    fun importCsvFromUri(uri: Uri) {
        viewModelScope.launch {
            val lCtx = loc()
            val (file, res) = withContext(Dispatchers.IO) {
                DocumentUriMetadataResolver.resolve(context, uri, "") to runCatching {
                    val csv = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error(lCtx.getString(R.string.settings_vm_read_file_error))
                    backupRepository.importCsv(csv)
                }
            }
            _feedbackMessage.emit(
                res.fold(
                    onSuccess = { count ->
                        listOf(file.displayName, lCtx.resources.getQuantityString(R.plurals.import_csv_success, count, count))
                            .filter { it.isNotBlank() }.joinToString(" • ")
                    },
                    onFailure = { err ->
                        lCtx.getString(
                            R.string.settings_vm_import_csv_err,
                            err.localizedMessage ?: lCtx.getString(R.string.error_unknown)
                        )
                    }
                )
            )
        }
    }

    fun exportZipToUri(uri: Uri) {
        viewModelScope.launch {
            val lCtx = loc()
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        backupRepository.exportZipToStream(out)
                    } ?: error(lCtx.getString(R.string.settings_vm_open_zip_error))
                }
            }
            _feedbackMessage.emit(
                if (res.isSuccess) {
                    lCtx.getString(R.string.settings_vm_export_zip_ok)
                } else {
                    lCtx.getString(
                        R.string.settings_vm_export_zip_err,
                        res.exceptionOrNull()?.localizedMessage ?: lCtx.getString(R.string.error_unknown)
                    )
                }
            )
        }
    }

    fun importZipFromUri(uri: Uri) {
        viewModelScope.launch {
            val lCtx = loc()
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        backupRepository.importZipFromStream(input)
                    } ?: error(lCtx.getString(R.string.settings_vm_read_zip_error))
                }
            }
            _feedbackMessage.emit(
                res.fold(
                    onSuccess = { count ->
                        if (count == 0) lCtx.getString(R.string.settings_vm_import_zip_empty)
                        else lCtx.resources.getQuantityString(R.plurals.import_zip_success, count, count)
                    },
                    onFailure = { err ->
                        archiveError(err) ?: lCtx.getString(
                            R.string.settings_vm_import_zip_err,
                            err.localizedMessage ?: lCtx.getString(R.string.error_unknown)
                        )
                    }
                )
            )
        }
    }

    fun onAbsServerUrlChange(raw: String) {
        val prevOrigin = AudiobookshelfOriginNormalizer.extractOrigin(absConfig.value.serverUrl)
            ?: AudiobookshelfOriginNormalizer.extractOrigin(_absServerUrlInput.value)
        val newOrigin = AudiobookshelfOriginNormalizer.extractOrigin(raw)
        if (prevOrigin != null && newOrigin != null && prevOrigin != newOrigin) {
            _absApiKeyInput.value = ""
        }
        _absServerUrlInput.value = raw
        _absConnectionFeedback.value = null
    }

    fun onAbsApiKeyChange(raw: String) {
        _absApiKeyInput.value = raw
        _absConnectionFeedback.value = null
    }

    fun testAbsConnection() {
        val cleanUrl = PreferencesManager.normalizeServerUrl(_absServerUrlInput.value)
        _absServerUrlInput.value = cleanUrl
        val rawKey = _absApiKeyInput.value.trim()
        viewModelScope.launch {
            _isTestingAbsConnection.value = true
            _absConnectionFeedback.value = null
            val res = audiobookshelfSyncManager.testConnection(cleanUrl, rawKey)
            _isTestingAbsConnection.value = false
            val lCtx = loc()
            res.fold(
                onSuccess = { conn ->
                    val libsLabel = if (conn.libraries.isEmpty()) {
                        lCtx.getString(R.string.settings_vm_abs_no_audio_lib)
                    } else {
                        lCtx.resources.getQuantityString(
                            R.plurals.abs_libraries_count,
                            conn.libraries.size,
                            conn.libraries.size
                        )
                    }
                    _absConnectionFeedback.value = true to lCtx.getString(
                        R.string.settings_vm_abs_connected,
                        conn.username,
                        libsLabel
                    )
                },
                onFailure = { err ->
                    _absConnectionFeedback.value = false to (
                        err.localizedMessage ?: lCtx.getString(R.string.settings_vm_abs_connect_failed)
                    )
                }
            )
        }
    }

    fun toggleAbsLibrarySelection(libraryId: String) {
        viewModelScope.launch {
            val current = absConfig.value.selectedLibraryIds
            val next = if (libraryId in current) current - libraryId else current + libraryId
            preferencesManager.setAbsSelectedLibraryIds(next)
        }
    }

    fun setAbsAutoSyncOnLaunch(enabled: Boolean) {
        viewModelScope.launch {
            preferencesManager.setAbsAutoSyncOnLaunch(enabled)
        }
    }

    fun syncAudiobookshelfNow() {
        _absConnectionFeedback.value = null
        val cleanUrl = PreferencesManager.normalizeServerUrl(_absServerUrlInput.value)
        val rawKey = _absApiKeyInput.value.trim()
        viewModelScope.launch {
            val lCtx = loc()
            if (cleanUrl.isNotBlank()) {
                preferencesManager.setAbsServerUrl(cleanUrl)
            }
            if (rawKey.isNotBlank()) {
                val origin = AudiobookshelfOriginNormalizer.extractOrigin(
                    cleanUrl.ifBlank { absConfig.value.serverUrl }
                )
                val saveRes = absSecretStore.setApiKeyForOrigin(rawKey, origin)
                if (saveRes.isFailure) {
                    _feedbackMessage.emit(
                        lCtx.getString(
                            R.string.settings_vm_abs_error,
                            saveRes.exceptionOrNull()?.localizedMessage ?: lCtx.getString(R.string.error_unknown)
                        )
                    )
                    return@launch
                }
                preferencesManager.setAbsHasApiKey(true)
            }
            val res = audiobookshelfSyncManager.sync(isAutoLaunch = false)
            _feedbackMessage.emit(
                res.fold(
                    onSuccess = { it.summaryText },
                    onFailure = { err ->
                        lCtx.getString(
                            R.string.settings_vm_abs_error,
                            err.localizedMessage ?: lCtx.getString(R.string.error_unknown)
                        )
                    }
                )
            )
        }
    }

    fun disconnectAudiobookshelf() {
        viewModelScope.launch {
            absSecretStore.setApiKey(null)
            preferencesManager.clearAbsConnection()
            _absApiKeyInput.value = ""
            _absConnectionFeedback.value = null
            _feedbackMessage.emit(loc().getString(R.string.settings_vm_abs_reset))
        }
    }

    fun syncKindleLibraryJson(rawJson: String, onCompleted: (Result<KindleSyncResult>) -> Unit) {
        if (_isSyncingKindle.value) return
        viewModelScope.launch {
            _isSyncingKindle.value = true
            val result = kindleSyncManager.syncExtractedJson(
                rawJson = rawJson,
                enrichmentScope = viewModelScope
            )
            _isSyncingKindle.value = false
            val lCtx = loc()
            result.fold(
                onSuccess = { _feedbackMessage.emit(it.summaryText) },
                onFailure = { err ->
                    _feedbackMessage.emit(
                        lCtx.getString(
                            R.string.settings_vm_kindle_error,
                            err.localizedMessage ?: lCtx.getString(R.string.error_unknown)
                        )
                    )
                }
            )
            onCompleted(result)
        }
    }

    fun onKindleCookiesCleared() {
        viewModelScope.launch {
            preferencesManager.clearKindleSyncState()
            _feedbackMessage.emit(loc().getString(R.string.settings_vm_kindle_cookies_cleared))
        }
    }

    fun setKindleSyncStoreBooks(enabled: Boolean) {
        viewModelScope.launch {
            preferencesManager.setKindleSyncStoreBooks(enabled)
        }
    }

    fun setKindleSyncPersonalDocs(enabled: Boolean) {
        viewModelScope.launch {
            preferencesManager.setKindleSyncPersonalDocs(enabled)
        }
    }

    fun recalculateAllResaleEstimates() {
        if (_isRecalculatingResale.value) return
        viewModelScope.launch {
            _isRecalculatingResale.value = true
            val lCtx = loc()
            try {
                val updated = withContext(Dispatchers.IO) {
                    val allBooks = bookRepository.observeAllBooks().first()
                    val now = System.currentTimeMillis()
                    allBooks.map { book ->
                        val (ensuredRetail, _) = RetailPriceDefaults.validateOrDefaultRetailPrice(
                            apiPrice = book.publisherPrice,
                            mediaType = book.mediaType,
                            physicalFormat = book.physicalFormat,
                            category = book.category,
                            genres = book.genres,
                            title = book.title,
                            publisher = book.publisher
                        )
                        val enriched = book.copy(publisherPrice = ensuredRetail)
                        if (enriched.mediaType == MediaType.DIGITAL) {
                            enriched.copy(
                                estimatedResalePrice = 0.0,
                                resalePriceLastUpdated = now
                            )
                        } else {
                            val est = resalePriceEstimator.estimateResalePrice(enriched)
                            enriched.copy(
                                estimatedResalePrice = if (est.isResalable) est.averagePrice else 0.0,
                                resalePriceLastUpdated = now
                            )
                        }
                    }
                }
                if (updated.isNotEmpty()) {
                    bookRepository.upsertBooks(updated, triggerBackup = true)
                }
                _feedbackMessage.emit(
                    lCtx.resources.getQuantityString(R.plurals.recalculate_resale_done, updated.size, updated.size)
                )
            } catch (_: Throwable) {
                _feedbackMessage.emit(lCtx.getString(R.string.settings_vm_recalc_error))
            } finally {
                _isRecalculatingResale.value = false
            }
        }
    }
}
