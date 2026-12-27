package com.example.newsly

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import com.example.newsly.data.AppSettings
import com.example.newsly.data.NewsRepository
import com.example.newsly.data.RecentSearches
import com.example.newsly.data.bookmarks.BookmarkDatabase
import com.example.newsly.data.bookmarks.BookmarkRepository
import com.example.newsly.data.cache.FeedCacheDatabase
import com.example.newsly.data.reader.ArticleReader
import com.example.newsly.data.reader.NewsLinkResolver
import com.example.newsly.data.remote.GoogleNewsRss
import com.example.newsly.data.remote.PublisherFeeds
import com.example.newsly.data.remote.RssClient
import com.example.newsly.data.remote.StoryImageFinder
import com.example.newsly.data.weather.WeatherRepository
import com.example.newsly.data.markets.MarketRepository
import com.example.newsly.data.markets.RatesStore
import com.example.newsly.live.LiveHeadlinesSchedule
import com.example.newsly.location.LocationProvider
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class NewsApplication : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        DebugLocationReceiver.registerIfDebuggable(this, container.locationProvider)
        // Keep the live headline in step with its settings: on/off, interests and keywords.
        MainScope().launch {
            container.appSettings.settings
                .map { listOf(it.liveHeadlines, it.interests, it.keywords, it.liveScope) }
                .distinctUntilChanged()
                .collect { LiveHeadlinesSchedule.sync(this@NewsApplication, container.appSettings.settings.value) }
        }
    }

    /**
     * Keeps story photos and logos on disk, and serves them from there even when
     * the publisher's cache headers say they're stale, so saved feeds have
     * pictures offline.
     */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(150L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .build()
}

/** Keeps the last BAJUS rates read successfully, so they can be shown when the site is down. */
private class PrefsRatesStore(context: android.content.Context) : RatesStore {
    private val prefs = context.getSharedPreferences("bajus_rates", android.content.Context.MODE_PRIVATE)
    override fun load(): String? = prefs.getString("rates", null)
    override fun save(value: String) = prefs.edit().putString("rates", value).apply()
}

/** Manual dependency container. Swap for Hilt once the app grows. */
class AppContainer(app: Application) {
    private val httpClient = OkHttpClient()
    private val rssClient = RssClient(httpClient)
    private val feedCache = FeedCacheDatabase.create(app)
    val newsRepository = NewsRepository(
        PublisherFeeds(rssClient),
        GoogleNewsRss(rssClient),
        feedCache.feedCacheDao(),
    )
    val storyImageFinder = StoryImageFinder(httpClient, feedCache.storyImageDao())
    val articleReader = ArticleReader(httpClient, feedCache.storyTextDao(), NewsLinkResolver(app))
    val locationProvider = LocationProvider(app)
    val bookmarkRepository = BookmarkRepository(BookmarkDatabase.create(app).bookmarkDao())
    val recentSearches = RecentSearches(app)
    val appSettings = AppSettings(app)
    val weatherRepository = WeatherRepository(httpClient)
    val marketRepository = MarketRepository(httpClient, PrefsRatesStore(app))
}
