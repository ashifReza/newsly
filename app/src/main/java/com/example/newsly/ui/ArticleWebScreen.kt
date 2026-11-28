package com.example.newsly.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import com.example.newsly.data.Article
import com.example.newsly.ui.components.BookmarkToggle
import com.example.newsly.ui.components.NewslyIcons
import com.example.newsly.ui.theme.Newsly
import androidx.compose.material3.TopAppBarDefaults
import com.example.newsly.util.openArticle
import com.example.newsly.util.shareArticle
import com.example.newsly.web.AdBlocker
import java.util.concurrent.atomic.AtomicInteger

/**
 * The publisher's page shown inside Newsly, exactly as the publisher serves it
 * (including its own ads and paywall), with Newsly's toolbar on top.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleWebScreen(
    article: Article,
    saved: Boolean,
    onBack: () -> Unit,
    onToggleBookmark: () -> Unit,
    blockAds: Boolean,
    onToggleBlockAds: () -> Unit,
) {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var currentUrl by remember { mutableStateOf(article.url) }
    var menuOpen by remember { mutableStateOf(false) }
    // Read from the WebView's background thread, so it always sees the latest choice.
    val blockAdsNow = rememberUpdatedState(blockAds)
    val blockedCounter = remember { AtomicInteger() }
    var blockedOnPage by remember { mutableIntStateOf(0) }

    fun goBack() {
        val view = webView
        if (view != null && view.canGoBackToArticle()) view.goBack() else onBack()
    }
    BackHandler { goBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(article.sourceName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            Uri.parse(currentUrl).host?.removePrefix("www.").orEmpty(),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = ::goBack) {
                        Icon(NewslyIcons.Back, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Newsly.colors.surface),
                actions = {
                    BookmarkToggle(saved = saved, onClick = onToggleBookmark)
                    IconButton(onClick = { context.shareArticle(article.title, currentUrl) }) {
                        Icon(NewslyIcons.Share, contentDescription = "Share")
                    }
                    Box {
                        IconButton(onClick = {
                            blockedOnPage = blockedCounter.get() // Ads can keep loading after the page has.
                            menuOpen = true
                        }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Open in browser") },
                                onClick = {
                                    menuOpen = false
                                    context.openArticle(currentUrl)
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(if (blockAds) "Ad blocker: on" else "Ad blocker: off")
                                        Text(
                                            if (blockAds) "$blockedOnPage blocked on this page · tap to turn off"
                                            else "Tap to block ads and trackers",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                                onClick = {
                                    menuOpen = false
                                    onToggleBlockAds()
                                    // Reload once the new setting is in place, so the page matches it.
                                    webView?.post { webView?.reload() }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Reload") },
                                onClick = {
                                    menuOpen = false
                                    webView?.reload()
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        configure(
                            onProgress = {
                                progress = it
                                blockedOnPage = blockedCounter.get()
                            },
                            onPageStarted = {
                                currentUrl = it
                                blockedCounter.set(0)
                                blockedOnPage = 0
                            },
                            blockAds = { blockAdsNow.value },
                            onBlocked = { blockedCounter.incrementAndGet() },
                        )
                        loadUrl(article.url)
                        webView = this
                    }
                },
                onRelease = { it.destroy() },
            )
            if (progress < 1f) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = Newsly.colors.accent, trackColor = Newsly.colors.soft)
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled") // News sites need JavaScript; no JS bridge is exposed.
private fun WebView.configure(
    onProgress: (Float) -> Unit,
    onPageStarted: (String) -> Unit,
    blockAds: () -> Boolean,
    onBlocked: () -> Unit,
) {
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        loadWithOverviewMode = true
        useWideViewPort = true
    }
    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) = onProgress(newProgress / 100f)
    }
    webViewClient = object : WebViewClient() {
        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) = onPageStarted(url)

        /** Ad blocker, network layer: ad and tracker requests get an empty reply. Runs off the main thread. */
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            if (request.isForMainFrame || !blockAds() || !AdBlocker.shouldBlock(request.url)) return null
            onBlocked()
            return AdBlocker.emptyResponse()
        }

        /** Ad blocker, cosmetic layer: hide the empty ad boxes. Early for a clean first paint, again once loaded. */
        override fun onPageCommitVisible(view: WebView, url: String) {
            if (blockAds()) view.evaluateJavascript(AdBlocker.HIDE_AD_SLOTS_JS, null)
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (blockAds()) view.evaluateJavascript(AdBlocker.HIDE_AD_SLOTS_JS, null)
        }

        /**
         * Web links stay in the app. A few safe non-web links (mailto:, tel:, market:) go to the
         * system, but only when the reader tapped them, so a page or ad can't open other apps
         * on its own. Everything else (intent:, javascript:, other apps' schemes) is blocked.
         */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            val scheme = uri.scheme?.lowercase()
            if (scheme == "http" || scheme == "https") return false
            if (!request.hasGesture() || scheme !in EXTERNAL_SCHEMES) return true
            runCatching {
                view.context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return true
        }
    }
}

/** Non-web link schemes a tap inside an article may hand to other apps. */
private val EXTERNAL_SCHEMES = setOf("mailto", "tel", "sms", "market")

/**
 * Google News links open a Google page that redirects to the publisher. Going
 * back to it would just redirect forward again, so treat it as the start.
 */
private fun WebView.canGoBackToArticle(): Boolean {
    if (!canGoBack()) return false
    val history = copyBackForwardList()
    val previous = history.getItemAtIndex(history.currentIndex - 1)?.url.orEmpty()
    return !previous.startsWith("https://news.google.com/")
}
