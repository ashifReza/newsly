package com.example.newsly

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.newsly.data.Article
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.Instant
import com.example.newsly.ui.NewsApp
import com.example.newsly.ui.NewsViewModel
import com.example.newsly.ui.components.LocalStoryImageFinder
import com.example.newsly.ui.onboarding.Onboarding
import com.example.newsly.ui.theme.Newsly
import com.example.newsly.ui.theme.NewslyTheme

class MainActivity : ComponentActivity() {
    /** A story to open, from a tap on the live headline notification. */
    private val pendingArticle = MutableStateFlow<Article?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) pendingArticle.value = articleFrom(intent)
        enableEdgeToEdge()
        val container = (application as NewsApplication).container
        val appSettings = container.appSettings
        setContent {
            val settings by appSettings.settings.collectAsStateWithLifecycle()
            // Created up front so feeds start loading while a first-time user is onboarding.
            val viewModel: NewsViewModel = viewModel(factory = NewsViewModel.Factory)
            NewslyTheme(settings) {
                CompositionLocalProvider(LocalStoryImageFinder provides container.storyImageFinder) {
                // Status and navigation bar icons follow the app's theme, not just the phone's.
                val dark = Newsly.colors.isDark
                LaunchedEffect(dark) {
                    val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
                    val toOpen by pendingArticle.collectAsStateWithLifecycle()
                    LaunchedEffect(toOpen, settings.onboardingDone) {
                        val article = toOpen ?: return@LaunchedEffect
                        if (!settings.onboardingDone) return@LaunchedEffect
                        viewModel.openArticle(article)
                        pendingArticle.value = null
                    }
                    if (settings.onboardingDone) NewsApp(viewModel, appSettings) else Onboarding(settings, appSettings)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        articleFrom(intent)?.let { pendingArticle.value = it }
    }

    companion object {
        private const val EXTRA_URL = "newsly.article.url"
        private const val EXTRA_TITLE = "newsly.article.title"
        private const val EXTRA_SOURCE = "newsly.article.source"
        private const val EXTRA_DESCRIPTION = "newsly.article.description"
        private const val EXTRA_IMAGE = "newsly.article.image"
        private const val EXTRA_LOGO = "newsly.article.logo"
        private const val EXTRA_PUBLISHED = "newsly.article.published"

        /** Opens Newsly on [article] (used by the live headline notification). */
        fun openArticleIntent(context: Context, article: Article): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_URL, article.url)
                .putExtra(EXTRA_TITLE, article.title)
                .putExtra(EXTRA_SOURCE, article.sourceName)
                .putExtra(EXTRA_DESCRIPTION, article.description)
                .putExtra(EXTRA_IMAGE, article.imageUrl)
                .putExtra(EXTRA_LOGO, article.logoUrl)
                .putExtra(EXTRA_PUBLISHED, article.publishedAt?.toEpochMilli() ?: 0L)

        /**
         * This activity is exported (it's the launcher), so any app could send these extras.
         * Only web links are accepted, the same rule as for links read from feeds.
         */
        private fun articleFrom(intent: Intent?): Article? {
            val url = intent?.getStringExtra(EXTRA_URL)?.takeIf { it.toHttpUrlOrNull() != null } ?: return null
            fun web(s: String?) = s?.takeIf { it.toHttpUrlOrNull() != null }
            return Article(
                title = intent.getStringExtra(EXTRA_TITLE)?.take(500) ?: return null,
                description = intent.getStringExtra(EXTRA_DESCRIPTION)?.take(5000),
                url = url,
                imageUrl = web(intent.getStringExtra(EXTRA_IMAGE)),
                logoUrl = web(intent.getStringExtra(EXTRA_LOGO)),
                sourceName = intent.getStringExtra(EXTRA_SOURCE)?.take(200) ?: "Newsly",
                publishedAt = intent.getLongExtra(EXTRA_PUBLISHED, 0L).takeIf { it > 0 }?.let(Instant::ofEpochMilli),
            )
        }
    }
}
