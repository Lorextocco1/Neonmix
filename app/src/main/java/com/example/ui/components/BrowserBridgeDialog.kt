package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.LocalChannelIconStore
import com.example.data.remote.BrowserIconSource
import com.example.data.remote.openAppNetworkSettingsScreen
import com.example.logging.NeonWeatherLog
import com.example.ui.ArtistPlaylist
import kotlinx.coroutines.delay
import org.json.JSONObject

private class WebImageBridge(
    private val mainHandler: Handler,
    private val onImageDetected: (channelName: String?, payload: String) -> Unit,
    private val onImageLongPressed: (channelName: String?, payload: String) -> Unit,
    private val onAutoCaptured: (artistId: String, channelName: String?, payload: String) -> Unit,
    private val onAutoSkipped: (artistId: String, reason: String) -> Unit,
) {
    @JavascriptInterface
    fun onImageSelected(name: String?, payload: String?) {
        val cleanPayload = payload?.trim()?.takeIf { it.isNotBlank() } ?: return
        val cleanName = name?.trim()?.takeIf { it.isNotBlank() }
        mainHandler.post {
            onImageDetected(cleanName, cleanPayload)
        }
    }

    @JavascriptInterface
    fun onImageLongPressed(name: String?, payload: String?) {
        val cleanPayload = payload?.trim()?.takeIf { it.isNotBlank() } ?: return
        val cleanName = name?.trim()?.takeIf { it.isNotBlank() }
        mainHandler.post {
            onImageLongPressed(cleanName, cleanPayload)
        }
    }

    @JavascriptInterface
    fun onAutoImageReady(artistId: String?, name: String?, payload: String?) {
        val id = artistId?.trim()?.takeIf { it.isNotBlank() } ?: return
        val cleanPayload = payload?.trim()?.takeIf { it.isNotBlank() } ?: return
        val cleanName = name?.trim()?.takeIf { it.isNotBlank() }
        mainHandler.post {
            onAutoCaptured(id, cleanName, cleanPayload)
        }
    }

    @JavascriptInterface
    fun onAutoImageMissing(artistId: String?, reason: String?) {
        val id = artistId?.trim()?.takeIf { it.isNotBlank() } ?: return
        mainHandler.post {
            onAutoSkipped(id, reason ?: "not_found")
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserBridgeDialog(
    artists: List<ArtistPlaylist>,
    initialArtistIndex: Int,
    initialAutoDetectAll: Boolean = false,
    onCaptureIcon: (artist: ArtistPlaylist, channelTitle: String, dataUriOrUrl: String, showSnackbar: Boolean) -> Unit,
    onDetectAllComplete: (savedCount: Int, skippedCount: Int) -> Unit,
    onOpenImportFiles: (targetArtist: ArtistPlaylist?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    if (artists.isEmpty()) {
        onDismiss()
        return
    }

    // Freeze the batch queue for this dialog session so Room updates don't shift indices mid-loop
    val targetQueue = remember { artists }

    var currentIndex by remember {
        mutableIntStateOf(initialArtistIndex.coerceIn(0, targetQueue.lastIndex))
    }
    var isAutoDetecting by remember { mutableStateOf(initialAutoDetectAll) }
    var batchSavedCount by remember { mutableIntStateOf(0) }
    var batchSkippedCount by remember { mutableIntStateOf(0) }

    val invidiousSource = BrowserIconSource.INVIDIOUS
    var mirrorIndex by remember { mutableIntStateOf(0) }
    var autoRetriesUsed by remember(currentIndex) { mutableIntStateOf(0) }
    val currentArtist = targetQueue[currentIndex]

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageProgress by remember { mutableIntStateOf(0) }
    var isPageLoading by remember { mutableStateOf(true) }
    var networkErrorText by remember { mutableStateOf<String?>(null) }
    var detectedAvatarPayload by remember { mutableStateOf<String?>(null) }
    var pendingDownloadPayload by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    val currentArtistState by rememberUpdatedState(currentArtist)
    val isAutoDetectingState by rememberUpdatedState(isAutoDetecting)

    val targetUrl = remember(currentArtist.id, mirrorIndex, reloadNonce) {
        invidiousSource.buildSearchUrl(currentArtist.artistName, mirrorIndex)
    }

    fun advanceOrFinishBatch(wasSaved: Boolean) {
        if (wasSaved) batchSavedCount++ else batchSkippedCount++
        if (currentIndex < targetQueue.lastIndex) {
            currentIndex++
        } else {
            val saved = batchSavedCount
            val skipped = batchSkippedCount
            isAutoDetecting = false
            onDetectAllComplete(saved, skipped)
            onDismiss()
        }
    }

    LaunchedEffect(currentArtist.id, mirrorIndex, reloadNonce) {
        detectedAvatarPayload = null
        pendingDownloadPayload = null
        networkErrorText = null
        isPageLoading = true
        pageProgress = 5
    }

    // Timeout watchdog: advances or shows fallback if a page hangs
    LaunchedEffect(targetUrl, isPageLoading, networkErrorText, isAutoDetecting) {
        if (isPageLoading && networkErrorText == null) {
            delay(if (isAutoDetecting) 11_000L else 9_000L)
            if (isPageLoading && networkErrorText == null) {
                if (autoRetriesUsed < 1 && mirrorIndex < invidiousSource.mirrorCount() - 1) {
                    autoRetriesUsed++
                    mirrorIndex++
                } else if (isAutoDetecting) {
                    NeonWeatherLog.log("BROWSER", "DETECT_ALL_TIMEOUT_SKIP", "artist=\"${currentArtist.artistName}\"")
                    advanceOrFinishBatch(wasSaved = false)
                } else {
                    isPageLoading = false
                    networkErrorText = "Timeout su ${invidiousSource.currentMirrorHost(mirrorIndex)}"
                }
            }
        }
    }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val imageBridge = remember {
        WebImageBridge(
            mainHandler = mainHandler,
            onImageDetected = { _, payload ->
                detectedAvatarPayload = payload
            },
            onImageLongPressed = { _, payload ->
                isAutoDetecting = false
                detectedAvatarPayload = payload
                pendingDownloadPayload = payload
            },
            onAutoCaptured = { artistId, _, payload ->
                val active = currentArtistState
                if (!isAutoDetectingState || artistId != active.id) return@WebImageBridge
                onCaptureIcon(active, active.artistName, payload, false)
                advanceOrFinishBatch(wasSaved = true)
            },
            onAutoSkipped = { artistId, reason ->
                val active = currentArtistState
                if (!isAutoDetectingState || artistId != active.id) return@WebImageBridge
                NeonWeatherLog.log("BROWSER", "DETECT_ALL_SKIP", "artist=\"${active.artistName}\" reason=$reason")
                advanceOrFinishBatch(wasSaved = false)
            },
        )
    }

    fun handleMainFrameFailure(reason: String) {
        val isLocalSocketBlock = reason.contains("ERR_CONNECTION_REFUSED", ignoreCase = true) ||
            reason.contains("ERR_INTERNET_DISCONNECTED", ignoreCase = true) ||
            reason.contains("ERR_ADDRESS_UNREACHABLE", ignoreCase = true) ||
            reason.contains("ERR_NAME_NOT_RESOLVED", ignoreCase = true)
        if (!isLocalSocketBlock && autoRetriesUsed < 1 && mirrorIndex < invidiousSource.mirrorCount() - 1) {
            autoRetriesUsed++
            mirrorIndex++
            return
        }
        isPageLoading = false
        if (isAutoDetecting) {
            isAutoDetecting = false
        }
        networkErrorText = reason
    }

    fun installInvidiousHelperScripts(
        webView: WebView?,
        artistId: String,
        targetArtistName: String,
        autoMode: Boolean,
    ) {
        webView ?: return
        val quotedTarget = JSONObject.quote(targetArtistName)
        val quotedId = JSONObject.quote(artistId)
        val autoJsFlag = if (autoMode) "true" else "false"
        val js = """
            (function() {
              var TARGET_NAME = $quotedTarget.toLowerCase();
              var ARTIST_ID = $quotedId;
              var AUTO_MODE = $autoJsFlag;
              if (window.__neonAutoTimer) {
                clearInterval(window.__neonAutoTimer);
                window.__neonAutoTimer = null;
              }
              function toPayload(img) {
                if (!img) return '';
                var src = img.currentSrc || img.src || '';
                if (!src) return '';
                try {
                  var w = img.naturalWidth || img.width || 176;
                  var h = img.naturalHeight || img.height || 176;
                  if (w > 0 && h > 0) {
                    var canvas = document.createElement('canvas');
                    canvas.width = w;
                    canvas.height = h;
                    var ctx = canvas.getContext('2d');
                    ctx.drawImage(img, 0, 0, w, h);
                    var dataUrl = canvas.toDataURL('image/png');
                    if (dataUrl && dataUrl.indexOf('data:image/') === 0) return dataUrl;
                  }
                } catch (e) {}
                return src;
              }
              function bestTitleNearby(el) {
                var card = el && el.closest ? el.closest('.pure-u-1, .channel-profile, .h-box, a') : null;
                var h = card ? card.querySelector('.channel-name, p, h2, h3, span') : null;
                if (h && h.textContent) return h.textContent.trim().slice(0, 80);
                var alt = el && el.alt ? el.alt.trim() : '';
                return alt.slice(0, 80);
              }
              function findImgFromTarget(target) {
                if (!target) return null;
                if (target.tagName === 'IMG') return target;
                if (target.querySelector) {
                  var direct = target.querySelector('img');
                  if (direct) return direct;
                }
                if (target.closest) {
                  var box = target.closest('.channel-profile, .pure-u-1, .h-box, a');
                  if (box) return box.querySelector('img');
                }
                return null;
              }
              function highlightImg(img) {
                if (!img) return;
                if (window.__neonLastHighlight) { window.__neonLastHighlight.style.outline = ''; }
                img.style.outline = '3px solid #00E5FF';
                window.__neonLastHighlight = img;
              }
              function findTopChannelImage() {
                var channelCards = Array.from(document.querySelectorAll('.channel-profile, .pure-u-1 .h-box, a[href*="/channel/"], a[href*="/@"]'));
                var preferredCard = channelCards.find(function(card) {
                  var txt = (card.textContent || '').toLowerCase();
                  return txt.indexOf(TARGET_NAME) !== -1 && card.querySelector && card.querySelector('img');
                }) || channelCards.find(function(card) {
                  return card.querySelector && card.querySelector('img');
                });
                if (preferredCard && preferredCard.scrollIntoView) {
                  try { preferredCard.scrollIntoView({ behavior: 'smooth', block: 'center' }); } catch (e) {}
                }
                var preferredImg = preferredCard && preferredCard.querySelector ? preferredCard.querySelector('img') : null;
                if (preferredImg) return preferredImg;
                var imgs = Array.from(document.querySelectorAll('img'));
                return imgs.find(function(img) {
                  var s = img.currentSrc || img.src || '';
                  if (!s || s.indexOf('data:image/svg') === 0) return false;
                  return s.indexOf('/ggpht/') !== -1 || s.indexOf('yt3.') !== -1;
                }) || null;
              }
              window.__neonExportImageUrl = function(rawUrl) {
                var imgs = Array.from(document.querySelectorAll('img'));
                var match = imgs.find(function(i) {
                  return i.currentSrc === rawUrl || i.src === rawUrl;
                });
                var payload = match ? toPayload(match) : rawUrl;
                if (match) highlightImg(match);
                if (payload && window.NeonBridge) {
                  window.NeonBridge.onImageLongPressed(bestTitleNearby(match), payload);
                }
              };
              if (!window.__neonLongPressHooked) {
                window.__neonLongPressHooked = true;
                var pressTimer = null;
                var startX = 0, startY = 0;
                document.addEventListener('touchstart', function(ev) {
                  if (!ev.touches || ev.touches.length !== 1) return;
                  var t = ev.touches[0];
                  startX = t.clientX;
                  startY = t.clientY;
                  var img = findImgFromTarget(ev.target) || findImgFromTarget(document.elementFromPoint(startX, startY));
                  if (!img) return;
                  clearTimeout(pressTimer);
                  pressTimer = setTimeout(function() {
                    var payload = toPayload(img);
                    if (payload && window.NeonBridge) {
                      highlightImg(img);
                      window.NeonBridge.onImageLongPressed(bestTitleNearby(img), payload);
                    }
                  }, 420);
                }, { passive: true, capture: true });
                document.addEventListener('touchmove', function(ev) {
                  if (!ev.touches || !ev.touches.length) return;
                  var t = ev.touches[0];
                  if (Math.abs(t.clientX - startX) > 18 || Math.abs(t.clientY - startY) > 18) {
                    clearTimeout(pressTimer);
                  }
                }, { passive: true, capture: true });
                document.addEventListener('touchend', function() { clearTimeout(pressTimer); }, { passive: true, capture: true });
                document.addEventListener('touchcancel', function() { clearTimeout(pressTimer); }, { passive: true, capture: true });
                document.addEventListener('contextmenu', function(ev) {
                  var img = findImgFromTarget(ev.target);
                  if (img) {
                    ev.preventDefault();
                    var payload = toPayload(img);
                    if (payload && window.NeonBridge) {
                      highlightImg(img);
                      window.NeonBridge.onImageLongPressed(bestTitleNearby(img), payload);
                    }
                  }
                }, true);
                document.addEventListener('click', function(ev) {
                  var img = ev.target && ev.target.tagName === 'IMG' ? ev.target : null;
                  if (img) {
                    var p = toPayload(img);
                    if (p && window.NeonBridge) {
                      highlightImg(img);
                      window.NeonBridge.onImageSelected(bestTitleNearby(img), p);
                    }
                  }
                }, true);
              }
              if (AUTO_MODE) {
                var tries = 0;
                var maxTries = 15;
                window.__neonAutoTimer = setInterval(function() {
                  tries++;
                  var img = findTopChannelImage();
                  if (img) {
                    var ready = img.complete && img.naturalWidth > 0;
                    if (ready) {
                      clearInterval(window.__neonAutoTimer);
                      window.__neonAutoTimer = null;
                      var payload = toPayload(img);
                      if (payload && window.NeonBridge) {
                        highlightImg(img);
                        window.NeonBridge.onAutoImageReady(ARTIST_ID, bestTitleNearby(img), payload);
                        return;
                      }
                    }
                  }
                  var bodyText = document.body ? (document.body.innerText || '') : '';
                  var emptyHit = bodyText.indexOf('No results') !== -1 || bodyText.indexOf('Nessun risultato') !== -1;
                  if ((emptyHit && tries >= 3) || tries >= maxTries) {
                    clearInterval(window.__neonAutoTimer);
                    window.__neonAutoTimer = null;
                    if (img) {
                      var lastPayload = toPayload(img);
                      if (lastPayload && window.NeonBridge) {
                        window.NeonBridge.onAutoImageReady(ARTIST_ID, bestTitleNearby(img), lastPayload);
                        return;
                      }
                    }
                    if (window.NeonBridge) {
                      window.NeonBridge.onAutoImageMissing(ARTIST_ID, emptyHit ? 'no_results' : 'img_timeout');
                    }
                  }
                }, 400);
              } else {
                var candidate = findTopChannelImage();
                if (candidate) {
                  var payload = toPayload(candidate);
                  if (payload && window.NeonBridge) {
                    highlightImg(candidate);
                    window.NeonBridge.onImageSelected(bestTitleNearby(candidate), payload);
                  }
                }
              }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    // If user toggles Detect All ON while the page is already loaded, kick off auto-scan immediately
    LaunchedEffect(isAutoDetecting) {
        if (isAutoDetecting && !isPageLoading && networkErrorText == null) {
            installInvidiousHelperScripts(webViewRef, currentArtist.id, currentArtist.artistName, true)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.keepScreenOn = false
            webViewRef?.removeJavascriptInterface("NeonBridge")
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = {
            if (isAutoDetecting && (batchSavedCount > 0 || batchSkippedCount > 0)) {
                onDetectAllComplete(batchSavedCount, batchSkippedCount)
            }
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            color = colorScheme.background,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IconButton(
                        onClick = {
                            if (isAutoDetecting && (batchSavedCount > 0 || batchSkippedCount > 0)) {
                                onDetectAllComplete(batchSavedCount, batchSkippedCount)
                            }
                            onDismiss()
                        },
                        modifier = Modifier.testTag("browser_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.browser_close),
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.browser_bridge_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (isAutoDetecting) {
                                stringResource(
                                    R.string.browser_detect_all_progress,
                                    currentIndex + 1,
                                    targetQueue.size,
                                    currentArtist.artistName,
                                    batchSavedCount,
                                )
                            } else {
                                "${currentIndex + 1}/${targetQueue.size} · ${currentArtist.artistName}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (!isAutoDetecting) {
                        IconButton(
                            onClick = { if (currentIndex > 0) currentIndex-- },
                            enabled = currentIndex > 0,
                            modifier = Modifier.testTag("browser_prev_artist"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.previous_track),
                            )
                        }

                        IconButton(
                            onClick = { if (currentIndex < targetQueue.lastIndex) currentIndex++ },
                            enabled = currentIndex < targetQueue.lastIndex,
                            modifier = Modifier.testTag("browser_next_artist"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = stringResource(R.string.next_track),
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { advanceOrFinishBatch(wasSaved = false) },
                            modifier = Modifier.testTag("browser_skip_artist_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = stringResource(R.string.browser_detect_all_skip),
                            )
                        }
                    }
                }

                if (isAutoDetecting) {
                    LinearProgressIndicator(
                        progress = { (currentIndex + 1f) / targetQueue.size.coerceAtLeast(1) },
                        color = colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                    )
                }

                // Invidious mirror switcher + Detect All toggle / long-press guidance strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AssistChip(
                        onClick = { mirrorIndex = (mirrorIndex + 1) % invidiousSource.mirrorCount() },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = {
                            Text(
                                text = "Invidious · ${invidiousSource.currentMirrorHost(mirrorIndex)}",
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier.testTag("browser_switch_mirror_chip"),
                    )

                    AssistChip(
                        onClick = { isAutoDetecting = !isAutoDetecting },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isAutoDetecting) Icons.Rounded.Stop else Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(
                                    if (isAutoDetecting) R.string.browser_detect_all_stop else R.string.browser_detect_all_cta,
                                ),
                                maxLines = 1,
                            )
                        },
                        modifier = Modifier.testTag("browser_toggle_detect_all_chip"),
                    )

                    if (!isAutoDetecting) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TouchApp,
                                contentDescription = null,
                                tint = colorScheme.secondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.browser_longpress_banner, currentArtist.artistName),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (pageProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { pageProgress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.cacheMode = WebSettings.LOAD_DEFAULT
                                settings.userAgentString =
                                    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                                addJavascriptInterface(imageBridge, "NeonBridge")
                                keepScreenOn = isAutoDetecting

                                isLongClickable = true
                                setOnLongClickListener { view ->
                                    val wv = view as? WebView ?: return@setOnLongClickListener false
                                    val hit = wv.hitTestResult
                                    val extraUrl = hit.extra?.trim()
                                    val isImageHit = hit.type == WebView.HitTestResult.IMAGE_TYPE ||
                                        hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                                    if (isImageHit && !extraUrl.isNullOrBlank()) {
                                        isAutoDetecting = false
                                        wv.evaluateJavascript(
                                            "if(window.__neonExportImageUrl){window.__neonExportImageUrl(${JSONObject.quote(extraUrl)});}",
                                            null,
                                        )
                                        if (pendingDownloadPayload == null) {
                                            detectedAvatarPayload = extraUrl
                                            pendingDownloadPayload = extraUrl
                                        }
                                        true
                                    } else {
                                        false
                                    }
                                }

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        pageProgress = newProgress
                                        if (newProgress >= 100) {
                                            isPageLoading = false
                                        }
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        super.onPageStarted(view, url, favicon)
                                        isPageLoading = true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        isPageLoading = false
                                        val active = currentArtistState
                                        installInvidiousHelperScripts(
                                            webView = view,
                                            artistId = active.id,
                                            targetArtistName = active.artistName,
                                            autoMode = isAutoDetectingState,
                                        )
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?,
                                    ) {
                                        super.onReceivedError(view, request, error)
                                        if (request?.isForMainFrame == true) {
                                            val desc = error?.description?.toString().orEmpty()
                                            NeonWeatherLog.log(
                                                "BROWSER",
                                                "WEBVIEW_ERR",
                                                "source=INVIDIOUS code=${error?.errorCode} desc=$desc url=${request.url}",
                                                flushPublicNow = true,
                                            )
                                            handleMainFrameFailure(desc.ifBlank { "Errore di connessione WebView" })
                                        }
                                    }

                                    override fun onReceivedHttpError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        errorResponse: WebResourceResponse?,
                                    ) {
                                        super.onReceivedHttpError(view, request, errorResponse)
                                        if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
                                            val code = errorResponse?.statusCode ?: 0
                                            NeonWeatherLog.log(
                                                "BROWSER",
                                                "WEBVIEW_HTTP_ERR",
                                                "status=$code url=${request.url}",
                                                flushPublicNow = true,
                                            )
                                            handleMainFrameFailure("HTTP $code da ${invidiousSource.currentMirrorHost(mirrorIndex)}")
                                        }
                                    }

                                    override fun onReceivedSslError(
                                        view: WebView?,
                                        handler: SslErrorHandler?,
                                        error: SslError?,
                                    ) {
                                        handler?.cancel()
                                        NeonWeatherLog.log(
                                            "BROWSER",
                                            "WEBVIEW_SSL_ERR",
                                            "primaryError=${error?.primaryError}",
                                            flushPublicNow = true,
                                        )
                                        handleMainFrameFailure("Errore certificato SSL (${error?.primaryError})")
                                    }
                                }
                                webViewRef = this
                                tag = targetUrl
                                loadUrl(targetUrl)
                            }
                        },
                        update = { view ->
                            view.keepScreenOn = isAutoDetecting
                            if (view.tag != targetUrl) {
                                view.tag = targetUrl
                                networkErrorText = null
                                isPageLoading = true
                                view.loadUrl(targetUrl)
                            }
                        },
                    )

                    if (isPageLoading && networkErrorText == null) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp),
                            shape = CircleShape,
                            color = colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                            tonalElevation = 4.dp,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = stringResource(
                                        R.string.browser_loading_mirror,
                                        invidiousSource.currentMirrorHost(mirrorIndex),
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    if (networkErrorText != null) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(20.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(colorScheme.errorContainer)
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = stringResource(R.string.browser_webview_blocked_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colorScheme.onErrorContainer,
                            )
                            Text(
                                text = stringResource(R.string.browser_webview_blocked_desc, networkErrorText ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onErrorContainer,
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = {
                                        mirrorIndex = (mirrorIndex + 1) % invidiousSource.mirrorCount()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("browser_retry_next_mirror_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapHoriz,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "Cambia mirror",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = 6.dp),
                                    )
                                }
                                OutlinedButton(
                                    onClick = { openAppNetworkSettingsScreen(context) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("browser_unblock_app_network_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "Sblocca rete",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = 6.dp),
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = { onOpenImportFiles(currentArtist) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("browser_fallback_import_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.browser_import_icons),
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                        }
                    }
                }

                // Bottom Action Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorScheme.surfaceContainer)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isAutoDetecting) {
                        OutlinedButton(
                            onClick = { isAutoDetecting = false },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("browser_stop_detect_all_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.browser_detect_all_stop),
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }

                        Button(
                            onClick = { advanceOrFinishBatch(wasSaved = false) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("browser_skip_batch_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.browser_detect_all_skip),
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                installInvidiousHelperScripts(
                                    webView = webViewRef,
                                    artistId = currentArtist.id,
                                    targetArtistName = currentArtist.artistName,
                                    autoMode = false,
                                )
                                reloadNonce++
                            },
                            modifier = Modifier.testTag("browser_scan_dom_button"),
                        ) {
                            Icon(
                                imageVector = if (detectedAvatarPayload == null) Icons.Rounded.Search else Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.browser_detect_icon),
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }

                        Button(
                            onClick = {
                                val payload = detectedAvatarPayload ?: return@Button
                                pendingDownloadPayload = payload
                            },
                            enabled = detectedAvatarPayload != null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("browser_save_icon_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (detectedAvatarPayload != null) {
                                    stringResource(R.string.browser_save_for_artist, currentArtist.artistName)
                                } else {
                                    stringResource(R.string.browser_tap_image_hint)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    val downloadPayload = pendingDownloadPayload
    if (downloadPayload != null) {
        val exactFileName = remember(currentArtist.artistName) {
            "${LocalChannelIconStore.sanitizeFileName(currentArtist.artistName)}.png"
        }
        val decodedPreviewBitmap = remember(downloadPayload) {
            decodeDataUriToBitmap(downloadPayload)
        }

        AlertDialog(
            onDismissRequest = { pendingDownloadPayload = null },
            icon = {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .border(2.dp, colorScheme.primary, CircleShape)
                        .background(colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    if (decodedPreviewBitmap != null) {
                        Image(
                            bitmap = decodedPreviewBitmap,
                            contentDescription = currentArtist.artistName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        AsyncImage(
                            model = downloadPayload,
                            contentDescription = currentArtist.artistName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            },
            title = {
                Text(
                    text = stringResource(R.string.browser_download_dialog_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.browser_download_dialog_file, exactFileName),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(
                            R.string.browser_download_dialog_folder,
                            LocalChannelIconStore.DEDICATED_FOLDER_DISPLAY,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.secondary,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCaptureIcon(
                            currentArtist,
                            currentArtist.artistName,
                            downloadPayload,
                            true,
                        )
                        pendingDownloadPayload = null
                        detectedAvatarPayload = null
                        if (currentIndex < targetQueue.lastIndex) {
                            currentIndex++
                        } else {
                            onDismiss()
                        }
                    },
                    modifier = Modifier.testTag("browser_confirm_download_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.browser_download_confirm_cta),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDownloadPayload = null },
                    modifier = Modifier.testTag("browser_cancel_download_button"),
                ) {
                    Text(text = stringResource(R.string.browser_download_cancel))
                }
            },
        )
    }
}

private fun decodeDataUriToBitmap(dataUri: String): ImageBitmap? {
    if (!dataUri.startsWith("data:image/", ignoreCase = true)) return null
    val commaIdx = dataUri.indexOf(',')
    if (commaIdx <= 0) return null
    return runCatching {
        val rawBase64 = dataUri.substring(commaIdx + 1)
        val bytes = Base64.decode(rawBase64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}
