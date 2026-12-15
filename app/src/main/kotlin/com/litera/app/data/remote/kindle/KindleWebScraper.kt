package com.litera.app.data.remote.kindle

import android.content.Context
import com.google.gson.Gson
import com.litera.app.R
import com.litera.app.domain.util.localizedContext

data class KindleScraperMessages(
    val noSource: String = "Activez au moins une source Kindle (Store ou Documents personnels) dans les Réglages.",
    val scanSource: String = "Scan %1\$s (%2\$d)...",
    val scanStore: String = "Scan Kindle Store...",
    val scanPdocs: String = "Scan Documents personnels (Cloud)...",
    val scanMycdSource: String = "Scan Contenu Amazon — %1\$s (%2\$d)...",
    val scanMycdStore: String = "Scan Contenu Amazon — Kindle Store...",
    val scanMycdPdocs: String = "Scan Contenu Amazon — Documents personnels...",
    val extractingDom: String = "Extraction DOM depuis Contenu et appareils...",
    val wrongPagePdocs: String = "Cette page affiche des achats Kindle Store alors que seul « Documents personnels (Cloud) » est activé. Ouvrez « Documents personnels » ou activez Kindle Store dans les Réglages.",
    val wrongPageStore: String = "Cette page affiche des documents personnels alors que seul « Kindle Store » est activé. Basculez vers « Livres achetés » ou activez Documents personnels dans les Réglages.",
    val visualScan: String = "Analyse visuelle de la bibliothèque Kindle...",
    val loadingTitles: String = "Chargement des titres (%1\$d détectés)...",
    val sessionExpired: String = "Session Amazon expirée. Veuillez vous reconnecter puis relancer le scan.",
    val labelStore: String = "Kindle Store",
    val labelPdocs: String = "Documents personnels"
) {
    companion object {
        fun fromContext(context: Context): KindleScraperMessages {
            val ctx = context.localizedContext()
            return KindleScraperMessages(
                noSource = ctx.getString(R.string.kindle_no_source_error),
                scanSource = ctx.getString(R.string.kindle_js_scan_source),
                scanStore = ctx.getString(R.string.kindle_js_scan_store),
                scanPdocs = ctx.getString(R.string.kindle_js_scan_pdocs),
                scanMycdSource = ctx.getString(R.string.kindle_js_scan_mycd_source),
                scanMycdStore = ctx.getString(R.string.kindle_js_scan_mycd_store),
                scanMycdPdocs = ctx.getString(R.string.kindle_js_scan_mycd_pdocs),
                extractingDom = ctx.getString(R.string.kindle_js_extracting_dom),
                wrongPagePdocs = ctx.getString(R.string.kindle_js_wrong_page_pdocs),
                wrongPageStore = ctx.getString(R.string.kindle_js_wrong_page_store),
                visualScan = ctx.getString(R.string.kindle_js_visual_scan),
                loadingTitles = ctx.getString(R.string.kindle_js_loading_titles),
                sessionExpired = ctx.getString(R.string.kindle_js_session_expired),
                labelStore = "Kindle Store",
                labelPdocs = ctx.getString(R.string.kindle_portal_amazon_content)
            )
        }
    }
}

enum class KindlePortal(val label: String) {
    KINDLE_CLOUD("Kindle Cloud"),
    AMAZON_PDOCS("Contenu Amazon")
}

object KindleWebScraper {

    const val KINDLE_READER_URL = "https://lire.amazon.fr/kindle-library"
    const val KINDLE_READER_COM_URL = "https://read.amazon.com/kindle-library"
    const val AMAZON_MYCD_BOOKS_URL = "https://www.amazon.fr/hz/mycd/digital-console/contentlist/booksAll/dateDsc/"
    const val AMAZON_MYCD_PDOCS_URL = "https://www.amazon.fr/hz/mycd/digital-console/contentlist/pdocs/dateDsc/"

    fun visiblePortals(includeStore: Boolean, includePdocs: Boolean): List<KindlePortal> = when {
        includeStore && includePdocs -> listOf(KindlePortal.KINDLE_CLOUD, KindlePortal.AMAZON_PDOCS)
        includeStore -> listOf(KindlePortal.KINDLE_CLOUD)
        includePdocs -> listOf(KindlePortal.AMAZON_PDOCS)
        else -> emptyList()
    }

    fun initialUrlFor(portal: KindlePortal): String = when (portal) {
        KindlePortal.KINDLE_CLOUD -> KINDLE_READER_URL
        KindlePortal.AMAZON_PDOCS -> AMAZON_MYCD_PDOCS_URL
    }

    fun defaultMycdUrl(@Suppress("UNUSED_PARAMETER") includeStore: Boolean, @Suppress("UNUSED_PARAMETER") includePdocs: Boolean): String {
        // « Contenu Amazon » est exclusivement dédié aux Documents personnels (pdocs), même quand Store + Cloud sont cochés.
        return AMAZON_MYCD_PDOCS_URL
    }

    fun isAmazonAuthUrl(url: String?): Boolean {
        val u = url?.lowercase() ?: return false
        return u.contains("/ap/signin") ||
            u.contains("/ap/mfa") ||
            u.contains("/ap/cvf") ||
            u.contains("/ap/register") ||
            u.contains("/ap/forgotpassword") ||
            u.contains("openid.return_to")
    }

    fun upgradeCoverUrlToHd(rawUrl: String?): String? {
        val clean = rawUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val https = if (clean.startsWith("http://", ignoreCase = true)) {
            "https://" + clean.substring(7)
        } else {
            clean
        }
        return https.replace(
            Regex("""\._[A-Z]{2}\d+[^.]*\.(jpg|jpeg|png|webp)""", RegexOption.IGNORE_CASE),
            "._SL800_.$1"
        ).replace(
            Regex("""\._(AC_)?(UL|SX|SY|SL|SS|CR)\d+[^.]*\.(jpg|jpeg|png|webp)""", RegexOption.IGNORE_CASE),
            "._SL800_.$3"
        )
    }

    /**
     * Observateur réseau passif en lecture seule injecté sur les pages Amazon MYCD
     * (/hz/mycd/...) pour capturer le csrfToken, le clientId et les réponses JSON
     * GetContentOwnershipData / OwnershipData déjà chargées par la console Amazon.
     */
    val MYCD_NETWORK_HOOK_JS: String = """
        (function() {
          if (window.__literaMycdHookInstalled) return;
          window.__literaMycdHookInstalled = true;
          window.__literaMycdState = window.__literaMycdState || {
            csrfToken: null,
            clientId: null,
            ajaxUrl: null,
            captured: { kindle_store: [], kindle_pdoc: [] }
          };

          function inferSourceFromPayload(payloadStr, pagePath) {
            var lower = String(payloadStr || '').toLowerCase();
            if (lower.indexOf('kindlepdoc') !== -1 || lower.indexOf('"pdocs"') !== -1 || lower.indexOf('pdocs') !== -1) {
              return 'kindle_pdoc';
            }
            if (lower.indexOf('kindleebook') !== -1 || lower.indexOf('"ebook"') !== -1 || lower.indexOf('booksall') !== -1) {
              return 'kindle_store';
            }
            return String(pagePath || '').toLowerCase().indexOf('/pdocs') !== -1 ? 'kindle_pdoc' : 'kindle_store';
          }

          function inspectRequestMeta(url, body) {
            try {
              var u = String(url || '');
              if (u.indexOf('/hz/mycd/') === -1) return null;
              var state = window.__literaMycdState;
              if (u.indexOf('/ajax') !== -1) {
                state.ajaxUrl = u.split('?')[0];
              }
              var bodyStr = '';
              if (typeof body === 'string') {
                bodyStr = body;
              } else if (body && typeof URLSearchParams !== 'undefined' && body instanceof URLSearchParams) {
                bodyStr = body.toString();
              } else if (body && typeof FormData !== 'undefined' && body instanceof FormData) {
                var parts = [];
                body.forEach(function(v, k) { parts.push(encodeURIComponent(k) + '=' + encodeURIComponent(String(v))); });
                bodyStr = parts.join('&');
              }
              var params = new URLSearchParams(bodyStr);
              var csrf = params.get('csrfToken');
              if (csrf) state.csrfToken = csrf;
              var cid = params.get('clientId');
              if (cid) state.clientId = cid;
              var act = params.get('activityInput') || params.get('data') || bodyStr;
              return inferSourceFromPayload(act, window.location.pathname);
            } catch (e) {
              return null;
            }
          }

          function captureOwnershipJson(data, sourceTag) {
            try {
              if (!data || typeof data !== 'object') return;
              var payload = data.GetContentOwnershipData || data.OwnershipData || data;
              var items = (payload && (payload.items || payload.contentItems)) || (data.items || null);
              if (!Array.isArray(items) || items.length === 0) return;
              var bucket = window.__literaMycdState.captured[sourceTag] || [];
              items.forEach(function(item) {
                if (bucket.length < 2000) bucket.push(item);
              });
              window.__literaMycdState.captured[sourceTag] = bucket;
            } catch (e) {}
          }

          if (typeof window.fetch === 'function') {
            var origFetch = window.fetch;
            window.fetch = function(input, init) {
              var url = typeof input === 'string' ? input : (input && input.url ? input.url : '');
              var body = init && init.body ? init.body : null;
              var sourceTag = inspectRequestMeta(url, body);
              var promise = origFetch.apply(this, arguments);
              if (sourceTag && String(url).indexOf('/ajax') !== -1) {
                promise.then(function(res) {
                  try {
                    if (res && res.ok && res.clone) {
                      res.clone().json().then(function(json) {
                        captureOwnershipJson(json, sourceTag);
                      }).catch(function() {});
                    }
                  } catch (e) {}
                }).catch(function() {});
              }
              return promise;
            };
          }

          if (typeof XMLHttpRequest !== 'undefined' && XMLHttpRequest.prototype) {
            var origOpen = XMLHttpRequest.prototype.open;
            var origSend = XMLHttpRequest.prototype.send;
            XMLHttpRequest.prototype.open = function(method, url) {
              this.__literaUrl = url;
              return origOpen.apply(this, arguments);
            };
            XMLHttpRequest.prototype.send = function(body) {
              var url = this.__literaUrl || '';
              var sourceTag = inspectRequestMeta(url, body);
              if (sourceTag && String(url).indexOf('/ajax') !== -1) {
                this.addEventListener('load', function() {
                  try {
                    if (this.status >= 200 && this.status < 300 && this.responseText) {
                      var json = JSON.parse(this.responseText);
                      captureOwnershipJson(json, sourceTag);
                    }
                  } catch (e) {}
                });
              }
              return origSend.apply(this, arguments);
            };
          }
        })();
    """.trimIndent()

    val KINDLE_EXTRACTION_JS: String
        get() = buildExtractionJs(includeStore = true, includePdocs = true)

    /**
     * Génère le script d'extraction Kindle mutualisé (livres achetés + documents personnels) :
     * - Sur amazon.fr/hz/mycd ou amazon.com/hz/mycd :
     *   1. Appels paginés à /hz/mycd/digital-console/ajax (GetContentOwnershipData puis repli OwnershipData)
     *      pour Ebook/KindleEBook et/ou KindlePDoc + items capturés passivement par le hook réseau.
     *   2. Repli automatique sur l'extraction DOM multi-stratégies de la page courante (React Digital Console + classique).
     * - Sur lire.amazon.fr / read.amazon.com :
     *   1. API interne paginée (/kindle-library/search) pour BOOKS (kindle_store) et/ou PDOC (kindle_pdoc).
     *   2. Repli automatique sur défilement progressif + extraction DOM.
     */
    fun buildExtractionJs(
        includeStore: Boolean = true,
        includePdocs: Boolean = true,
        messages: KindleScraperMessages = KindleScraperMessages()
    ): String {
        val msgJson = Gson().toJson(messages)
        return """
        (function() {
          if (!window.LiteraKindleBridge) { return; }
          var INCLUDE_STORE = $includeStore;
          var INCLUDE_PDOCS = $includePdocs;
          var __L = $msgJson;
          function fmt(tpl, a, b) {
            var s = String(tpl || '');
            if (a !== undefined) s = s.replace('%1${'$'}s', String(a)).replace('%1${'$'}d', String(a));
            if (b !== undefined) s = s.replace('%2${'$'}s', String(b)).replace('%2${'$'}d', String(b));
            return s;
          }

          function reportProgress(msg) {
            try { window.LiteraKindleBridge.onProgress(msg); } catch(e) {}
          }
          function reportError(msg) {
            try { window.LiteraKindleBridge.onError(msg); } catch(e) {}
          }
          function finishWith(list) {
            window.LiteraKindleBridge.onBooksExtracted(JSON.stringify(list || []));
          }

          if (!INCLUDE_STORE && !INCLUDE_PDOCS) {
            reportError(__L.noSource);
            return;
          }

          var host = (window.location.hostname || '').toLowerCase();
          var pathname = (window.location.pathname || '').toLowerCase();
          var isMycdPage = pathname.indexOf('/hz/mycd') !== -1 || host.indexOf('www.amazon.') !== -1;

          function resolveSource(rawType, forcedSource) {
            if (forcedSource) return forcedSource;
            var upper = String(rawType || '').toUpperCase();
            if (upper.indexOf('PDOC') !== -1 || upper.indexOf('PERSONAL') !== -1) {
              return 'kindle_pdoc';
            }
            return 'kindle_store';
          }

          function normalizeAuthors(rawAuthors, rawAuthor) {
            if (Array.isArray(rawAuthors)) {
              return rawAuthors.map(function(a) {
                if (typeof a === 'string') return a.trim();
                if (a && typeof a === 'object') return String(a.name || a.author || a.displayName || '').trim();
                return '';
              }).filter(function(a) { return a.length > 0; });
            }
            if (typeof rawAuthors === 'string' && rawAuthors.trim()) {
              return [rawAuthors.trim()];
            }
            if (typeof rawAuthor === 'string' && rawAuthor.trim()) {
              return [rawAuthor.trim()];
            }
            return [];
          }

          function normalizeApiItem(it, acc, forcedSource) {
            if (!it) return false;
            var rawTitle = it.title || it.productTitle || it.name || it.displayTitle || '';
            var title = String(rawTitle).replace(/\s+/g, ' ').trim();
            if (!title) return false;

            var originType = String(it.originType || it.resourceType || it.contentType || it.category || '').toUpperCase();
            if (originType === 'SAMPLE') return false;

            var source = resolveSource(originType, forcedSource);
            if (source === 'kindle_store' && !INCLUDE_STORE) return false;
            if (source === 'kindle_pdoc' && !INCLUDE_PDOCS) return false;

            var rawIdVal = it.asin || it.contentId || it.digitalOrderItemId || it.id || null;
            var rawId = rawIdVal ? String(rawIdVal).trim().toUpperCase() : null;
            if (rawId && rawId.length === 0) rawId = null;

            var authors = normalizeAuthors(it.authors, it.author || it.contributor);
            var coverUrl = it.productImage || it.productUrl || it.coverImage || it.coverUrl || it.imageUrl || it.thumbnailUrl || null;
            var pct = typeof it.percentageRead === 'number'
              ? it.percentageRead
              : (typeof it.progress === 'number'
                ? it.progress
                : (typeof it.percentRead === 'number' ? it.percentRead : null));
            var readStatus = String(it.readStatus || it.readingState || (it.isRead ? 'READ' : '')).toUpperCase();
            var isRead = readStatus === 'READ' || readStatus === 'COMPLETED' || (pct !== null && pct >= 98);
            if (isRead && (pct === null || pct < 98)) pct = 100;

            var key = source + ':' + (rawId ? rawId : ('title:' + title.toLowerCase()));
            if (!acc[key] || (!acc[key].coverUrl && coverUrl)) {
              acc[key] = {
                asin: source === 'kindle_store' ? rawId : null,
                contentId: rawId,
                source: source,
                title: title,
                authors: authors,
                coverUrl: coverUrl,
                isRead: !!isRead,
                progressPercent: pct
              };
            }
            return true;
          }

          async function fetchInternalLibraryType(libType, sourceTag, label, acc) {
            var token = null;
            var pageCount = 0;
            var maxPages = 40;
            var sourceCount = 0;
            do {
              var url = window.location.origin + '/kindle-library/search?query=&libraryType=' +
                encodeURIComponent(libType) + '&sortType=recency&querySize=50' +
                (token ? '&paginationToken=' + encodeURIComponent(token) : '');
              var res = await fetch(url, {
                credentials: 'include',
                headers: { 'Accept': 'application/json' }
              });
              if (res.status === 401 || res.status === 403 || (res.url && res.url.toLowerCase().indexOf('/ap/signin') !== -1)) {
                var authErr = new Error('AUTH_EXPIRED');
                authErr.code = 'AUTH_EXPIRED';
                throw authErr;
              }
              if (!res.ok) {
                throw new Error('HTTP_' + res.status);
              }
              var data = await res.json();
              var items = Array.isArray(data.itemsList) ? data.itemsList : [];
              items.forEach(function(it) {
                if (normalizeApiItem(it, acc, sourceTag)) sourceCount++;
              });
              token = data.paginationToken || null;
              pageCount++;
              reportProgress(fmt(__L.scanSource, label, sourceCount));
            } while (token && pageCount < maxPages);
          }

          async function tryInternalApi() {
            var acc = {};
            var authExpired = false;

            if (INCLUDE_STORE) {
              reportProgress(__L.scanStore);
              try {
                await fetchInternalLibraryType('BOOKS', 'kindle_store', __L.labelStore, acc);
              } catch (errStore) {
                if (errStore && errStore.code === 'AUTH_EXPIRED') authExpired = true;
              }
            }

            if (INCLUDE_PDOCS && !authExpired) {
              reportProgress(__L.scanPdocs);
              try {
                await fetchInternalLibraryType('PDOC', 'kindle_pdoc', __L.labelPdocs, acc);
              } catch (errPdoc) {
                if (errPdoc && errPdoc.code === 'AUTH_EXPIRED') authExpired = true;
              }
            }

            if (authExpired && Object.keys(acc).length === 0) {
              return { authExpired: true, books: [] };
            }
            return {
              authExpired: false,
              books: Object.keys(acc).map(function(k) { return acc[k]; })
            };
          }

          function findMycdCsrfToken() {
            var state = window.__literaMycdState;
            if (state && state.csrfToken) return String(state.csrfToken);
            if (window.csrfToken) return String(window.csrfToken);
            var inputEl = document.querySelector('input[name="csrfToken"]');
            if (inputEl && inputEl.value) return String(inputEl.value);
            var metaEl = document.querySelector('meta[name="csrf-token"]');
            if (metaEl && metaEl.getAttribute('content')) return String(metaEl.getAttribute('content'));

            var aStates = document.querySelectorAll('script[type="a-state"]');
            for (var s = 0; s < aStates.length; s++) {
              try {
                var parsed = JSON.parse(aStates[s].textContent || '{}');
                if (parsed && parsed.csrfToken) return String(parsed.csrfToken);
              } catch(e) {}
            }

            var scripts = document.querySelectorAll('script');
            for (var i = 0; i < scripts.length; i++) {
              var txt = scripts[i].textContent || '';
              var m = txt.match(/(?:csrfToken|CSRF_TOKEN)["']?\s*[:=]\s*["']([^"']{8,})["']/);
              if (m && m[1]) return m[1];
            }
            return null;
          }

          async function fetchMycdGetContentOwnership(contentType, categoryRef, sourceTag, label, csrfToken, clientId, endpointPath, acc) {
            var startIndex = 0;
            var batchSize = 100;
            var maxBatches = 30;
            var batchCount = 0;
            var sourceCount = 0;
            var hasMore = true;

            while (hasMore && batchCount < maxBatches) {
              var activityInput = JSON.stringify({
                contentType: contentType,
                contentCategoryReference: categoryRef,
                itemStatusList: ['Active'],
                showSharedContent: true,
                originTypes: ['Purchase', 'KindleUnlimited', 'Prime', 'Shared', 'Personal', 'UserUpload'],
                fetchCriteria: {
                  sortOrder: 'DESCENDING',
                  sortIndex: 'DATE',
                  startIndex: startIndex,
                  batchSize: batchSize,
                  totalContentCount: -1
                },
                surfaceType: 'Desktop'
              });
              var body = 'activity=GetContentOwnershipData' +
                '&activityInput=' + encodeURIComponent(activityInput) +
                '&csrfToken=' + encodeURIComponent(csrfToken) +
                '&clientId=' + encodeURIComponent(clientId || 'MYCD_WebService');

              var res = await fetch(window.location.origin + endpointPath, {
                method: 'POST',
                credentials: 'include',
                headers: {
                  'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
                  'Accept': 'application/json, text/plain, */*'
                },
                body: body
              });
              if (res.status === 401 || res.status === 403 || (res.url && res.url.toLowerCase().indexOf('/ap/signin') !== -1)) {
                var authErr = new Error('AUTH_EXPIRED');
                authErr.code = 'AUTH_EXPIRED';
                throw authErr;
              }
              if (!res.ok) throw new Error('HTTP_' + res.status);
              var data = await res.json();
              var ownership = (data && data.GetContentOwnershipData)
                ? data.GetContentOwnershipData
                : (data && data.OwnershipData ? data.OwnershipData : data);
              var items = (ownership && Array.isArray(ownership.items))
                ? ownership.items
                : (ownership && Array.isArray(ownership.contentItems) ? ownership.contentItems : []);
              items.forEach(function(it) {
                if (normalizeApiItem(it, acc, sourceTag)) sourceCount++;
              });
              reportProgress(fmt(__L.scanMycdSource, label, sourceCount));
              batchCount++;
              startIndex += items.length;
              var totalCount = (ownership && typeof ownership.totalContentCount === 'number') ? ownership.totalContentCount : -1;
              var moreFlag = !!(ownership && (ownership.hasMoreItems || (totalCount > 0 && startIndex < totalCount)));
              hasMore = moreFlag && items.length > 0;
            }
            return sourceCount;
          }

          async function fetchMycdLegacyOwnership(contentType, sourceTag, label, csrfToken, endpointPath, acc) {
            var startIndex = 0;
            var batchSize = 100;
            var maxBatches = 30;
            var batchCount = 0;
            var sourceCount = 0;
            var hasMore = true;

            while (hasMore && batchCount < maxBatches) {
              var payload = JSON.stringify({
                param: {
                  OwnershipData: {
                    sortOrder: 'DESCENDING',
                    sortIndex: 'DATE',
                    startIndex: startIndex,
                    batchSize: batchSize,
                    contentType: contentType,
                    itemStatus: ['Active'],
                    isExtendedMYCD: false
                  }
                }
              });
              var body = 'csrfToken=' + encodeURIComponent(csrfToken) + '&data=' + encodeURIComponent(payload);
              var res = await fetch(window.location.origin + endpointPath, {
                method: 'POST',
                credentials: 'include',
                headers: {
                  'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
                  'Accept': 'application/json'
                },
                body: body
              });
              if (res.status === 401 || res.status === 403 || (res.url && res.url.toLowerCase().indexOf('/ap/signin') !== -1)) {
                var authErr = new Error('AUTH_EXPIRED');
                authErr.code = 'AUTH_EXPIRED';
                throw authErr;
              }
              if (!res.ok) throw new Error('HTTP_' + res.status);
              var data = await res.json();
              var ownership = data && data.OwnershipData ? data.OwnershipData : data;
              var items = ownership && Array.isArray(ownership.items) ? ownership.items : [];
              items.forEach(function(it) {
                if (normalizeApiItem(it, acc, sourceTag)) sourceCount++;
              });
              reportProgress(fmt(__L.scanMycdSource, label, sourceCount));
              batchCount++;
              startIndex += items.length;
              hasMore = !!(ownership && ownership.hasMoreItems && items.length > 0);
            }
            return sourceCount;
          }

          async function fetchMycdSource(sourceTag, label, csrfToken, clientId, endpoint, acc) {
            if (sourceTag === 'kindle_store') {
              var n1 = 0;
              try {
                n1 = await fetchMycdGetContentOwnership('Ebook', 'booksAll', 'kindle_store', label, csrfToken, clientId, endpoint, acc);
              } catch (e1) {
                if (e1 && e1.code === 'AUTH_EXPIRED') throw e1;
              }
              if (n1 === 0) {
                try {
                  n1 = await fetchMycdGetContentOwnership('KindleEBook', 'booksAll', 'kindle_store', label, csrfToken, clientId, endpoint, acc);
                } catch (e2) {
                  if (e2 && e2.code === 'AUTH_EXPIRED') throw e2;
                }
              }
              if (n1 === 0) {
                try {
                  n1 = await fetchMycdLegacyOwnership('KindleEBook', 'kindle_store', label, csrfToken, endpoint, acc);
                } catch (e3) {
                  if (e3 && e3.code === 'AUTH_EXPIRED') throw e3;
                }
              }
              return n1;
            } else {
              var n2 = 0;
              try {
                n2 = await fetchMycdGetContentOwnership('KindlePDoc', 'pdocs', 'kindle_pdoc', label, csrfToken, clientId, endpoint, acc);
              } catch (e4) {
                if (e4 && e4.code === 'AUTH_EXPIRED') throw e4;
              }
              if (n2 === 0) {
                try {
                  n2 = await fetchMycdLegacyOwnership('KindlePDoc', 'kindle_pdoc', label, csrfToken, endpoint, acc);
                } catch (e5) {
                  if (e5 && e5.code === 'AUTH_EXPIRED') throw e5;
                }
              }
              return n2;
            }
          }

          async function tryMycdAjax() {
            var acc = {};
            var authExpired = false;
            var state = window.__literaMycdState || {};

            // Fusionner d'abord d'éventuelles réponses capturées passivement pendant le chargement de la page
            if (state.captured) {
              if (INCLUDE_STORE && Array.isArray(state.captured.kindle_store)) {
                state.captured.kindle_store.forEach(function(it) { normalizeApiItem(it, acc, 'kindle_store'); });
              }
              if (INCLUDE_PDOCS && Array.isArray(state.captured.kindle_pdoc)) {
                state.captured.kindle_pdoc.forEach(function(it) { normalizeApiItem(it, acc, 'kindle_pdoc'); });
              }
            }

            var csrfToken = findMycdCsrfToken();
            if (!csrfToken) {
              return { authExpired: false, books: Object.keys(acc).map(function(k) { return acc[k]; }) };
            }

            var clientId = state.clientId || 'MYCD_WebService';
            var endpoint = state.ajaxUrl || '/hz/mycd/digital-console/ajax';

            if (INCLUDE_STORE) {
              reportProgress(__L.scanMycdStore);
              try {
                var storeCount = await fetchMycdSource('kindle_store', __L.labelStore, csrfToken, clientId, endpoint, acc);
                if (storeCount === 0 && endpoint !== '/hz/mycd/ajax') {
                  await fetchMycdSource('kindle_store', __L.labelStore, csrfToken, clientId, '/hz/mycd/ajax', acc);
                }
              } catch (eStore) {
                if (eStore && eStore.code === 'AUTH_EXPIRED') authExpired = true;
              }
            }

            if (INCLUDE_PDOCS && !authExpired) {
              reportProgress(__L.scanMycdPdocs);
              try {
                var pdocCount = await fetchMycdSource('kindle_pdoc', __L.labelPdocs, csrfToken, clientId, endpoint, acc);
                if (pdocCount === 0 && endpoint !== '/hz/mycd/ajax') {
                  await fetchMycdSource('kindle_pdoc', __L.labelPdocs, csrfToken, clientId, '/hz/mycd/ajax', acc);
                }
              } catch (ePdoc) {
                if (ePdoc && ePdoc.code === 'AUTH_EXPIRED') authExpired = true;
              }
            }

            if (authExpired && Object.keys(acc).length === 0) {
              return { authExpired: true, books: [] };
            }
            return {
              authExpired: false,
              books: Object.keys(acc).map(function(k) { return acc[k]; })
            };
          }

          function extractMycdBooks() {
            reportProgress(__L.extractingDom);
            var asinRegex = /\b(B0[A-Z0-9]{8}|[0-9]{9}[0-9X])\b/i;
            var idCleanRegex = /[^A-Z0-9_-]/gi;
            var pageSource = pathname.indexOf('/pdocs') !== -1
              ? 'kindle_pdoc'
              : (pathname.indexOf('/books') !== -1
                ? 'kindle_store'
                : ((!INCLUDE_STORE && INCLUDE_PDOCS) ? 'kindle_pdoc' : 'kindle_store'));

            var noiseLineRegex = /^(livrer ou supprimer|deliver or remove|supprimer|delete|plus d['’]actions|more actions|lire maintenant|read now|effacer|clear|sélectionner|select|tout sélectionner|select all|ajouter aux collections|add to collections|afficher|show|télécharger|download|exporter|export|gérer|manage|collections|livres|books|documents personnels|personal documents|nouveau|new|emprunté|borrowed|terminé|completed|lu|read)$/i;
            var dateLineRegex = /^(acquis(?: le)?|acquired(?: on)?|ajouté(?: le)?|added(?: on)?|date d['’]acquisition|emprunté le)\b/i;

            function cleanIdCandidate(raw) {
              if (!raw) return '';
              var s = String(raw).replace(/^checkbox-/i, '').replace(/:.*$/, '').trim();
              return s.toUpperCase().replace(idCleanRegex, '');
            }

            function cleanUiText(raw) {
              return String(raw || '').replace(/\s+/g, ' ').trim();
            }

            function isUsefulAuthorLine(line, title) {
              if (!line || line.length < 2 || line === title) return false;
              if (noiseLineRegex.test(line) || dateLineRegex.test(line)) return false;
              if (/^\d+\s+sur\s+\d+$/i.test(line) || /^page\s+\d+/i.test(line)) return false;
              return true;
            }

            var acc = {};
            var skippedOtherSourceCount = 0;

            function recordDomItem(title, author, coverUrl, asin, contentId, rowText) {
              var lowerText = String(rowText || '').toLowerCase();
              var isPdocRow = pageSource === 'kindle_pdoc' ||
                lowerText.indexOf('document personnel') !== -1 ||
                lowerText.indexOf('personal document') !== -1 ||
                lowerText.indexOf('send to kindle') !== -1;
              var source = isPdocRow ? 'kindle_pdoc' : 'kindle_store';
              if (source === 'kindle_store' && !INCLUDE_STORE) {
                skippedOtherSourceCount++;
                return;
              }
              if (source === 'kindle_pdoc' && !INCLUDE_PDOCS) {
                skippedOtherSourceCount++;
                return;
              }

              var isRead = /\b(lu|terminé|termine|read|completed|achevé)\b/i.test(lowerText);
              var effectiveId = asin || (contentId && contentId.length >= 4 ? contentId : null);
              var key = source + ':' + (effectiveId ? effectiveId : ('title:' + title.toLowerCase()));
              if (!acc[key] || (!acc[key].coverUrl && coverUrl)) {
                acc[key] = {
                  asin: source === 'kindle_store' ? (asin || null) : null,
                  contentId: effectiveId,
                  source: source,
                  title: title,
                  authors: author ? [author] : [],
                  coverUrl: coverUrl || null,
                  isRead: !!isRead,
                  progressPercent: isRead ? 100 : null
                };
              }
            }

            // Stratégie DOM A : sélecteurs React Digital Console + MYCD classique (sans exiger data-asin)
            var titleSelectors = [
              '[id^="content-title-"]',
              '.digital_entity_title',
              '[class*="digital_entity_title"]',
              '[class*="entity_title"]',
              '[class*="DigitalEntitySummary"] [class*="title"]',
              '[data-testid*="content-title"]'
            ].join(', ');
            var titleNodes = document.querySelectorAll(titleSelectors);
            titleNodes.forEach(function(titleNode) {
              var title = cleanUiText(titleNode.innerText || titleNode.textContent);
              if (!title || title.length < 2 || noiseLineRegex.test(title)) return;

              var row = titleNode.closest('[data-asin], [id^="content-row"], [class*="ListItem"], [class*="list-item"], [class*="digital_entity"], tr, li') ||
                (titleNode.parentElement ? (titleNode.parentElement.parentElement || titleNode.parentElement) : null);

              var idSuffix = (titleNode.id || '').indexOf('content-title-') === 0
                ? (titleNode.id || '').replace('content-title-', '').trim()
                : '';
              var checkbox = row ? row.querySelector('input[type="checkbox"][id]') : null;
              var cbId = checkbox ? cleanIdCandidate(checkbox.id) : '';
              var attrAsin = row ? cleanUiText(row.getAttribute('data-asin') || '') : '';
              var asin = (idSuffix && asinRegex.test(idSuffix) ? idSuffix.match(asinRegex)[1].toUpperCase() : null) ||
                (attrAsin && asinRegex.test(attrAsin) ? attrAsin.match(asinRegex)[1].toUpperCase() : null) ||
                (cbId && asinRegex.test(cbId) ? cbId.match(asinRegex)[1].toUpperCase() : null);

              var img = row ? row.querySelector('img[src*="amazon"], img') : null;
              var coverUrl = img ? cleanUiText(img.getAttribute('data-src') || img.currentSrc || img.src || '') : '';
              if (!asin && coverUrl && asinRegex.test(coverUrl)) {
                asin = coverUrl.match(asinRegex)[1].toUpperCase();
              }
              if (!asin && row) {
                var link = row.querySelector('a[href]');
                if (link && asinRegex.test(link.href)) asin = link.href.match(asinRegex)[1].toUpperCase();
              }

              var rawContentId = cleanIdCandidate(idSuffix) || cleanIdCandidate(attrAsin) || cbId || (img ? cleanIdCandidate(img.id) : '');

              var author = '';
              var authorNode = (idSuffix ? document.getElementById('content-author-' + idSuffix) : null) ||
                (row ? row.querySelector('[id^="content-author-"], [class*="author"]') : null);
              if (authorNode) {
                author = cleanUiText(authorNode.innerText || authorNode.textContent);
              }
              if (!isUsefulAuthorLine(author, title) && row) {
                author = '';
                var infoNodes = row.querySelectorAll('.information_row, [class*="information_row"], [class*="subtitle"], [class*="detail"]');
                for (var idx = 0; idx < infoNodes.length; idx++) {
                  var candidate = cleanUiText(infoNodes[idx].innerText || infoNodes[idx].textContent)
                    .replace(/^(?:par|by|auteur\s*:)\s+/i, '');
                  if (isUsefulAuthorLine(candidate, title)) {
                    author = candidate;
                    break;
                  }
                }
              }
              if (!isUsefulAuthorLine(author, title)) author = '';

              var rowText = row ? (row.innerText || '') : title;
              recordDomItem(title, author, coverUrl, asin, rawContentId, rowText);
            });

            // Stratégie DOM B : lignes ancrées par case à cocher ou couverture Amazon (si classes obfusquées)
            if (Object.keys(acc).length === 0 && skippedOtherSourceCount === 0) {
              var anchors = document.querySelectorAll('input[type="checkbox"], img[src*="media-amazon"], img[src*="images-amazon"], img[src*="ssl-images-amazon"]');
              var seenContainers = new Set();
              anchors.forEach(function(anchor) {
                var container = anchor.closest('[data-asin], [id^="content-"], tr, li, [class*="ListItem"], [class*="list-item"], [class*="row"]');
                if (!container) {
                  var p = anchor.parentElement;
                  for (var depth = 0; depth < 4 && p && p !== document.body; depth++) {
                    var txtLen = cleanUiText(p.innerText || '').length;
                    if (txtLen >= 6 && txtLen <= 900 && !p.querySelector('table')) {
                      container = p;
                      if (p.querySelector('img') && (p.innerText || '').indexOf('\n') !== -1) break;
                    }
                    p = p.parentElement;
                  }
                }
                if (!container || seenContainers.has(container)) return;
                seenContainers.add(container);

                // Évite l'en-tête "Tout sélectionner" ou une table parente entière
                if (container.querySelectorAll('input[type="checkbox"]').length > 2) return;

                var lines = (container.innerText || '')
                  .split(/\r?\n/)
                  .map(function(s) { return cleanUiText(s); })
                  .filter(function(s) { return s.length >= 2 && !noiseLineRegex.test(s) && !dateLineRegex.test(s); });
                if (lines.length === 0) return;

                var title = lines[0];
                if (title.length < 2 || /^(aucun|no content|filtrer|trier)/i.test(title)) return;
                var author = (lines.length > 1 && isUsefulAuthorLine(lines[1], title)) ? lines[1] : '';

                var cb = container.querySelector('input[type="checkbox"][id]');
                var cbId = cb ? cleanIdCandidate(cb.id) : '';
                var attrAsin = cleanUiText(container.getAttribute('data-asin') || '');
                var img = container.querySelector('img[src*="amazon"], img');
                var coverUrl = img ? cleanUiText(img.getAttribute('data-src') || img.currentSrc || img.src || '') : '';
                var asin = (attrAsin && asinRegex.test(attrAsin) ? attrAsin.match(asinRegex)[1].toUpperCase() : null) ||
                  (cbId && asinRegex.test(cbId) ? cbId.match(asinRegex)[1].toUpperCase() : null) ||
                  (coverUrl && asinRegex.test(coverUrl) ? coverUrl.match(asinRegex)[1].toUpperCase() : null);
                var rawContentId = cleanIdCandidate(attrAsin) || cbId || (img ? cleanIdCandidate(img.id) : '');

                recordDomItem(title, author, coverUrl, asin, rawContentId, container.innerText || '');
              });
            }

            var results = Object.keys(acc).map(function(k) { return acc[k]; });
            if (results.length === 0 && skippedOtherSourceCount > 0) {
              if (!INCLUDE_STORE && INCLUDE_PDOCS) {
                reportError(__L.wrongPagePdocs);
              } else {
                reportError(__L.wrongPageStore);
              }
              return;
            }
            finishWith(results);
          }

          function runDomFallback() {
            reportProgress(__L.visualScan);
            var asinRegex = /\b(B0[A-Z0-9]{8}|[0-9]{9}[0-9X])\b/i;
            var idCleanRegex = /[^A-Z0-9_-]/gi;
            var defaultDomSource = (!INCLUDE_STORE && INCLUDE_PDOCS) ? 'kindle_pdoc' : 'kindle_store';

            function findScrollContainer() {
              var candidates = [
                document.querySelector('[data-testid="library-container"]'),
                document.querySelector('#library'),
                document.querySelector('.library-content'),
                document.querySelector('main'),
                document.scrollingElement || document.documentElement
              ];
              for (var i = 0; i < candidates.length; i++) {
                var el = candidates[i];
                if (el && el.scrollHeight > el.clientHeight + 80) return el;
              }
              return document.scrollingElement || document.documentElement;
            }

            function collectCards() {
              var selectors = [
                '[data-testid="book-card"]',
                '[data-testid*="book-item"]',
                '[data-asin]',
                'li[id^="B0"]',
                'div[id^="title-"]',
                '.kp-notebook-library-each-book',
                '[role="listitem"]'
              ];
              var found = [];
              var seenNodes = new Set();
              selectors.forEach(function(sel) {
                document.querySelectorAll(sel).forEach(function(node) {
                  if (!seenNodes.has(node)) {
                    seenNodes.add(node);
                    found.push(node);
                  }
                });
              });
              return found;
            }

            function extractOne(card, acc) {
              var rawAttrId = (card.getAttribute('data-asin') || '').trim();
              if (!rawAttrId) {
                var nested = card.querySelector('[data-asin]');
                if (nested) rawAttrId = (nested.getAttribute('data-asin') || '').trim();
              }
              var asin = asinRegex.test(rawAttrId) ? rawAttrId.match(asinRegex)[1].toUpperCase() : '';
              if (!asin && card.id && asinRegex.test(card.id)) {
                asin = card.id.match(asinRegex)[1].toUpperCase();
              }
              var link = card.querySelector('a[href]');
              if (!asin && link && asinRegex.test(link.href)) {
                asin = link.href.match(asinRegex)[1].toUpperCase();
              }
              var img = card.querySelector('img');
              var coverUrl = '';
              if (img) {
                coverUrl = img.getAttribute('data-src') || img.currentSrc || img.src || '';
                if (!asin && coverUrl && asinRegex.test(coverUrl)) {
                  asin = coverUrl.match(asinRegex)[1].toUpperCase();
                }
              }

              var rawContentId = (rawAttrId || asin || '').toUpperCase().replace(idCleanRegex, '');

              var titleEl = card.querySelector('[id^="title"], [data-testid="book-title"], [data-testid*="title"], .title, h2, h3, strong, [aria-label]');
              var title = '';
              if (titleEl) {
                title = (titleEl.innerText || titleEl.textContent || '').trim();
                if (!title && img && img.alt) title = img.alt.trim();
              } else if (img && img.alt) {
                title = img.alt.trim();
              }

              var authorEl = card.querySelector('[id^="author"], [data-testid="book-author"], [data-testid*="author"], .author, .authors');
              var author = authorEl ? (authorEl.innerText || authorEl.textContent || '').trim() : '';

              if (!title) {
                var lines = (card.innerText || '').split('\n').map(function(s){ return s.trim(); }).filter(function(s){ return s.length > 0; });
                if (lines.length > 0) title = lines[0];
                if (!author && lines.length > 1) author = lines[1];
              }
              title = title.replace(/\s+/g, ' ').trim();
              author = author.replace(/\s+/g, ' ').trim();
              if (!title || title.length < 2) return;

              var cardText = (card.innerText || '').toLowerCase();
              var ariaAll = Array.prototype.map.call(card.querySelectorAll('[aria-label]'), function(e) {
                return (e.getAttribute('aria-label') || '').toLowerCase();
              }).join(' ');
              var combinedLabels = cardText + ' ' + ariaAll;

              var hasPdocMarker = combinedLabels.indexOf('document personnel') !== -1 ||
                combinedLabels.indexOf('personal document') !== -1 ||
                combinedLabels.indexOf('send to kindle') !== -1 ||
                /\bpdoc\b/i.test(combinedLabels) ||
                (!asin && rawContentId.length > 10);
              var source = hasPdocMarker ? 'kindle_pdoc' : defaultDomSource;
              if (source === 'kindle_store' && !INCLUDE_STORE) return;
              if (source === 'kindle_pdoc' && !INCLUDE_PDOCS) return;

              var isRead = /\b(lu|terminé|termine|read|completed|achevé)\b/i.test(combinedLabels);
              var progressPercent = null;

              var progressBar = card.querySelector('[role="progressbar"], progress, [aria-valuenow], [style*="width"]');
              if (progressBar) {
                var ariaVal = progressBar.getAttribute('aria-valuenow') || progressBar.getAttribute('value');
                if (ariaVal !== null && ariaVal !== '') {
                  var num = parseFloat(String(ariaVal).replace(',', '.'));
                  if (!isNaN(num)) progressPercent = num <= 1 && progressBar.tagName === 'PROGRESS' && !progressBar.getAttribute('max') ? num * 100 : num;
                }
                if (progressPercent === null && progressBar.style && progressBar.style.width && progressBar.style.width.indexOf('%') !== -1) {
                  var w = parseFloat(progressBar.style.width);
                  if (!isNaN(w)) progressPercent = w;
                }
              }
              if (progressPercent === null) {
                var pctMatch = combinedLabels.match(/(\d{1,3})\s*%/);
                if (pctMatch) {
                  var parsedPct = parseInt(pctMatch[1], 10);
                  if (parsedPct >= 0 && parsedPct <= 100) progressPercent = parsedPct;
                }
              }
              if (isRead && (progressPercent === null || progressPercent < 98)) {
                progressPercent = 100;
              }

              var effectiveId = asin || (rawContentId.length >= 4 ? rawContentId : null);
              var key = source + ':' + (effectiveId ? effectiveId : ('title:' + title.toLowerCase()));
              var existing = acc[key];
              if (!existing || (!existing.coverUrl && coverUrl)) {
                acc[key] = {
                  asin: source === 'kindle_store' ? (asin || null) : null,
                  contentId: effectiveId,
                  source: source,
                  title: title,
                  authors: author ? [author] : [],
                  coverUrl: coverUrl || null,
                  isRead: !!isRead,
                  progressPercent: progressPercent
                };
              }
            }

            var scroller = findScrollContainer();
            var collected = {};
            var step = 0;
            var maxSteps = 12;
            var stableTicks = 0;
            var prevCount = 0;

            function tick() {
              var cards = collectCards();
              cards.forEach(function(c) { extractOne(c, collected); });
              var count = Object.keys(collected).length;

              if (count === prevCount) stableTicks++; else stableTicks = 0;
              prevCount = count;

              var atBottom = scroller.scrollTop + scroller.clientHeight >= scroller.scrollHeight - 20;
              if (step < maxSteps && !atBottom && stableTicks < 3) {
                step++;
                reportProgress(fmt(__L.loadingTitles, count));
                scroller.scrollTop += Math.max(400, Math.floor(scroller.clientHeight * 0.8));
                setTimeout(tick, 250);
              } else {
                try { scroller.scrollTop = 0; } catch(e) {}
                finishWith(Object.keys(collected).map(function(k) { return collected[k]; }));
              }
            }

            setTimeout(tick, 120);
          }

          if (isMycdPage) {
            tryMycdAjax().then(function(res) {
              if (res && res.authExpired) {
                reportError(__L.sessionExpired);
              } else if (res && res.books && res.books.length > 0) {
                finishWith(res.books);
              } else {
                extractMycdBooks();
              }
            }).catch(function() {
              extractMycdBooks();
            });
          } else {
            tryInternalApi().then(function(res) {
              if (res && res.authExpired) {
                reportError(__L.sessionExpired);
              } else if (res && res.books && res.books.length > 0) {
                finishWith(res.books);
              } else {
                runDomFallback();
              }
            }).catch(function() {
              runDomFallback();
            });
          }
        })();
    """.trimIndent()
    }
}