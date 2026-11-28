package com.example.newsly.live

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.newsly.MainActivity
import com.example.newsly.R
import com.example.newsly.data.Article
import com.example.newsly.data.Category
import com.example.newsly.data.LiveScope
import com.example.newsly.location.LocationProvider
import com.example.newsly.location.UserLocation
import com.example.newsly.data.NewsRepository
import com.example.newsly.data.Settings
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant

/** A headline in the live notification, with the interest it was picked for. */
data class LiveItem(val article: Article, val topic: String)

/**
 * The "live headline" in the notification drawer: one story at a time from the user's
 * interests, with Next and Refresh buttons. Tapping it opens the story in Newsly.
 *
 * The picked stories are kept on disk so Next works even after the app has been closed.
 */
object LiveHeadlines {
    private const val CHANNEL_ID = "live_headlines"
    private const val NOTIFICATION_ID = 1001
    private const val PREFS = "live_headlines"
    private const val KEY_ITEMS = "items"
    private const val KEY_INDEX = "index"
    private const val MAX_ITEMS = 10
    private val MAX_AGE: Duration = Duration.ofHours(36)

    /** Fetches stories for the user's interests and shows the first one. */
    suspend fun refresh(context: Context, repository: NewsRepository, locationProvider: LocationProvider, settings: Settings) {
        val place = if (settings.liveScope == LiveScope.NEAR_ME) locationProvider.placeForBackground() else null
        val items = pick(repository, settings, place)
        if (items.isEmpty()) return // Keep whatever is showing rather than blanking it.
        save(context, items, index = 0)
        show(context)
    }

    /** Moves to the next stored story (wrapping around) and shows it. */
    fun next(context: Context) {
        val items = load(context)
        if (items.isEmpty()) return
        val index = (prefs(context).getInt(KEY_INDEX, 0) + 1) % items.size
        prefs(context).edit().putInt(KEY_INDEX, index).apply()
        show(context)
    }

    /** Removes the notification and forgets the stored stories. */
    fun clear(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        prefs(context).edit().clear().apply()
    }

    fun canPost(context: Context): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    /**
     * One list per interest (newest first), interleaved so every interest gets a turn,
     * with repeats and stale stories dropped. With a [place], stories come from the
     * Near you feeds for it, and typed topics are searched together with the place name.
     */
    private suspend fun pick(repository: NewsRepository, settings: Settings, place: UserLocation?): List<LiveItem> = coroutineScope {
        val placeName = place?.let { it.city ?: it.countryName }
        val sources = settings.interests.sortedBy { it.ordinal }.map { category ->
            async {
                val feed = if (place == null) {
                    repository.savedWorld(category)?.takeIf { it.isFresh() }
                        ?: runCatching { repository.refreshWorld(category) }.getOrNull()
                } else {
                    repository.savedLocal(category)?.takeIf { it.isFresh() && it.locationKey == repository.locationKey(place) }
                        ?: runCatching { repository.refreshLocal(place, category) }.getOrNull()
                }
                val name = if (category == Category.TOP) "Top stories" else category.label
                val label = placeName?.let { "$name · $it" } ?: name
                feed?.articles.orEmpty().map { LiveItem(it, label) }
            }
        } + settings.keywords.map { keyword ->
            async {
                val query = if (place == null) keyword else {
                    val names = listOfNotNull(place.city, place.countryName).distinct().joinToString(" OR ") { "\"$it\"" }
                    "$keyword ($names)"
                }
                runCatching { repository.search(query) }.getOrDefault(emptyList()).map { LiveItem(it, keyword) }
            }
        }
        val now = Instant.now()
        val lists = sources.awaitAll().map { list ->
            list.filter { it.article.publishedAt?.let { t -> Duration.between(t, now) < MAX_AGE } ?: true }
                .sortedByDescending { it.article.publishedAt }
        }
        val seen = HashSet<String>()
        val picked = mutableListOf<LiveItem>()
        var round = 0
        while (picked.size < MAX_ITEMS && lists.any { round < it.size }) {
            for (list in lists) {
                val item = list.getOrNull(round) ?: continue
                val key = item.article.title.lowercase().filter { it.isLetterOrDigit() }.take(60)
                if (seen.add(item.article.url) && seen.add(key)) picked += item
                if (picked.size == MAX_ITEMS) break
            }
            round++
        }
        picked
    }

    /** Posts (or updates) the notification for the current story. */
    fun show(context: Context) {
        val items = load(context)
        if (items.isEmpty() || !canPost(context)) return
        val index = prefs(context).getInt(KEY_INDEX, 0).coerceIn(0, items.lastIndex)
        val (article, topic) = items[index]
        createChannel(context)

        val open = PendingIntent.getActivity(
            context,
            article.url.hashCode(),
            MainActivity.openArticleIntent(context, article),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_newsly)
            .setContentTitle(article.sourceName)
            .setContentText(article.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(article.title))
            .setSubText("$topic · ${index + 1} of ${items.size}")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, "Next", LiveHeadlinesReceiver.pendingIntent(context, LiveHeadlinesReceiver.ACTION_NEXT))
            .addAction(0, "Refresh", LiveHeadlinesReceiver.pendingIntent(context, LiveHeadlinesReceiver.ACTION_REFRESH))
        article.publishedAt?.let { builder.setWhen(it.toEpochMilli()).setShowWhen(true) }

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // Permission was revoked between the check and the post.
        }
    }

    private fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Live headlines", NotificationManager.IMPORTANCE_LOW).apply {
            description = "A headline from your interests that stays in the notification drawer"
            setShowBadge(false)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun save(context: Context, items: List<LiveItem>, index: Int) {
        val json = JSONArray()
        items.forEach { (a, topic) ->
            json.put(
                JSONObject()
                    .put("title", a.title)
                    .put("url", a.url)
                    .put("source", a.sourceName)
                    .put("topic", topic)
                    .putOpt("description", a.description)
                    .putOpt("image", a.imageUrl)
                    .putOpt("logo", a.logoUrl)
                    .putOpt("published", a.publishedAt?.toEpochMilli())
            )
        }
        prefs(context).edit().putString(KEY_ITEMS, json.toString()).putInt(KEY_INDEX, index).apply()
    }

    private fun load(context: Context): List<LiveItem> {
        val raw = prefs(context).getString(KEY_ITEMS, null) ?: return emptyList()
        return runCatching {
            val json = JSONArray(raw)
            (0 until json.length()).map { i ->
                val o = json.getJSONObject(i)
                LiveItem(
                    Article(
                        title = o.getString("title"),
                        description = o.optString("description").ifEmpty { null },
                        url = o.getString("url"),
                        imageUrl = o.optString("image").ifEmpty { null },
                        logoUrl = o.optString("logo").ifEmpty { null },
                        sourceName = o.getString("source"),
                        publishedAt = if (o.has("published")) Instant.ofEpochMilli(o.getLong("published")) else null,
                    ),
                    o.getString("topic"),
                )
            }
        }.getOrDefault(emptyList())
    }
}
