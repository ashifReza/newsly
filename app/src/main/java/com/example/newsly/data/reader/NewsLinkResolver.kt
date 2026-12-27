package com.example.newsly.data.reader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Finds the publisher's address behind a Google News link. Those links open a Google page that
 * forwards to the publisher, so this opens the story the reader tapped in an off-screen browser,
 * exactly as the in-app page does, and notes where it is sent. The publisher's page isn't loaded
 * here. If Google shows something else instead (a consent page, a check), it gives up.
 */
class NewsLinkResolver(private val context: Context) {

    /** [articleUrl] itself if it already points at the publisher; null if the publisher can't be found. */
    suspend fun publisherUrl(articleUrl: String): String? {
        if (!isGoogle(articleUrl)) return articleUrl
        return withContext(Dispatchers.Main) {
            withTimeoutOrNull(TIMEOUT_MS) { follow(articleUrl) }
        }
    }

    @SuppressLint("SetJavaScriptEnabled") // Google's page forwards with JavaScript; no JS bridge is exposed.
    private suspend fun follow(url: String): String? {
        val found = CompletableDeferred<String?>()
        val view = WebView(context)
        try {
            view.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                blockNetworkImage = true
            }
            view.webViewClient = object : WebViewClient() {
                private fun arrived(to: String): Boolean {
                    if (to.toHttpUrlOrNull() == null) return true // Never follow links into other apps.
                    if (isGoogle(to)) return false
                    found.complete(to)
                    return true
                }

                override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean =
                    request.isForMainFrame && arrived(request.url.toString())

                override fun onPageStarted(v: WebView, started: String, favicon: Bitmap?) {
                    if (started.toHttpUrlOrNull() != null && arrived(started)) v.stopLoading()
                }
            }
            view.loadUrl(url)
            return found.await()
        } finally {
            view.stopLoading()
            view.destroy()
        }
    }

    private fun isGoogle(url: String): Boolean {
        val host = url.toHttpUrlOrNull()?.host ?: return false
        return host == "news.google.com" || host == "consent.google.com" || host == "www.google.com" || host == "accounts.google.com"
    }

    private companion object {
        const val TIMEOUT_MS = 12_000L
    }
}
