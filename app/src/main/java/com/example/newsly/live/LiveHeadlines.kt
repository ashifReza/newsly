package com.example.newsly.live

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Scale
import com.example.newsly.data.remote.StoryImageFinder
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.security.MessageDigest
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

/**
 * A headline in the live notification, with the interest it was picked for and, once
 * downloaded, its photo and publisher logo saved on the device (so Next works offline).
 */
data class LiveItem(val article: Article, val topic: String, val imageFile: String? = null, val logoFile: String? = null)

/**
 * The "live headline" in the notification drawer: one story at a time from the user's
 * interests, with Next and Refresh buttons. Tapping it opens the story in Newsly.
 *
 * The picked stories are kept on disk so Next works even after the app has been closed.
 */
object LiveHeadlines {
    // A new channel id, because a channel's sound and importance can't change once created.
    // "live_headlines" was the original silent channel; it's deleted on first use.
    private const val CHANNEL_ID = "live_headlines_sound"
    private const val OLD_CHANNEL_ID = "live_headlines"
    private const val NOTIFICATION_ID = 1001
    private const val PREFS = "live_headlines"
    private const val KEY_ITEMS = "items"
    private const val KEY_INDEX = "index"
    private const val MAX_ITEMS = 10
    private val MAX_AGE: Duration = Duration.ofHours(36)

    /** Fetches stories for the user's interests, downloads their photos, and shows the top story. */
    suspend fun refresh(
        context: Context,
        repository: NewsRepository,
        locationProvider: LocationProvider,
        imageFinder: StoryImageFinder,
        settings: Settings,
    ) {
        val place = if (settings.liveScope == LiveScope.NEAR_ME) locationProvider.placeForBackground() else null
        val picked = pick(repository, settings, place)
        if (picked.isEmpty()) return // Keep whatever is showing rather than blanking it.
        val items = withImages(context, picked, imageFinder)
        // Chime only for a genuinely new top story: not the first time it's shown, not on a
        // refresh that finds the same story, and never for Next.
        val previousTop = load(context).firstOrNull()?.article?.url
        val newTop = previousTop != null && previousTop != items.first().article.url
        save(context, items, index = 0)
        deleteUnusedImages(context, items)
        show(context, chime = newTop && settings.liveSound)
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
        val raw = sources.awaitAll()
        val now = Instant.now()
        // The top story is the lead story of the first interest's feed, exactly as the app's
        // Home shows it, not just the newest one.
        val topStory = raw.take(settings.interests.size).firstOrNull { it.isNotEmpty() }?.first()
            ?.let { it.copy(topic = it.topic.replaceFirst("Top stories", "Top story")) }
        val lists = raw.map { list ->
            list.filter { it.article.publishedAt?.let { t -> Duration.between(t, now) < MAX_AGE } ?: true }
                .sortedByDescending { it.article.publishedAt }
        }
        val seen = HashSet<String>()
        val picked = mutableListOf<LiveItem>()
        fun titleKey(item: LiveItem) = item.article.title.lowercase().filter { it.isLetterOrDigit() }.take(60)
        topStory?.let {
            seen.add(it.article.url)
            seen.add(titleKey(it))
            picked += it
        }
        var round = 0
        while (picked.size < MAX_ITEMS && lists.any { round < it.size }) {
            for (list in lists) {
                val item = list.getOrNull(round) ?: continue
                if (seen.add(item.article.url) && seen.add(titleKey(item))) picked += item
                if (picked.size == MAX_ITEMS) break
            }
            round++
        }
        picked
    }

    /**
     * Saves each story's photo (from the feed, or the article page's preview image) and its
     * publisher's logo, sized for notifications. Stories without either still show, as text.
     */
    private suspend fun withImages(context: Context, items: List<LiveItem>, finder: StoryImageFinder): List<LiveItem> = coroutineScope {
        val dir = imageDir(context).apply { mkdirs() }
        val permits = Semaphore(3)
        items.map { item ->
            async {
                permits.withPermit {
                    val a = item.article
                    val photoUrl = a.imageUrl ?: if (finder.canFind(a.url)) runCatching { finder.find(a.url) }.getOrNull() else null
                    val photo = photoUrl?.let { download(context, it, File(dir, hash(a.url) + ".jpg"), maxSide = 1024) }
                    val logo = if (photo == null) a.logoUrl?.let { download(context, it, File(dir, hash(it) + ".png"), maxSide = 256) } else null
                    item.copy(imageFile = photo?.path, logoFile = logo?.path)
                }
            }
        }.awaitAll()
    }

    /** Downloads [url] (through the app's image cache) into [file]; null if it can't be loaded. */
    private suspend fun download(context: Context, url: String, file: File, maxSide: Int): File? {
        if (file.exists() && file.length() > 0) return file
        val request = ImageRequest.Builder(context).data(url).size(maxSide).scale(Scale.FIT).allowHardware(false).build()
        val bitmap = (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap ?: return null
        if (bitmap.width < 48 || bitmap.height < 48) return null // Tracking pixels and spacers.
        return runCatching {
            file.outputStream().use { out ->
                bitmap.compress(if (file.name.endsWith(".png")) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 85, out)
            }
            file
        }.getOrNull()
    }

    private fun deleteUnusedImages(context: Context, items: List<LiveItem>) {
        val keep = items.flatMap { listOfNotNull(it.imageFile, it.logoFile) }.toSet()
        imageDir(context).listFiles()?.forEach { if (it.path !in keep) it.delete() }
    }

    private fun imageDir(context: Context) = File(context.cacheDir, "live_headline_images")

    private fun hash(s: String) =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(20)

    /** A centred square from [source], for the small picture on the collapsed notification. */
    private fun squareThumb(source: Bitmap, side: Int = 256): Bitmap {
        val edge = minOf(source.width, source.height)
        val square = Bitmap.createBitmap(source, (source.width - edge) / 2, (source.height - edge) / 2, edge, edge)
        return Bitmap.createScaledBitmap(square, side, side, true)
    }

    /**
     * Posts (or updates) the notification for the current story.
     *  - Collapsed: publisher and headline, with the story's photo as a square thumbnail.
     *  - Expanded: the photo full width, with the headline and publisher under it.
     * Stories without a photo show the publisher's logo and the full headline instead.
     */
    fun show(context: Context, chime: Boolean = false) {
        val items = load(context)
        if (items.isEmpty() || !canPost(context)) return
        val index = prefs(context).getInt(KEY_INDEX, 0).coerceIn(0, items.lastIndex)
        val item = items[index]
        val (article, topic) = item
        createChannel(context)
        val photo = item.imageFile?.let { runCatching { BitmapFactory.decodeFile(it) }.getOrNull() }
        val logo = item.logoFile?.let { runCatching { BitmapFactory.decodeFile(it) }.getOrNull() }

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
            .setSubText("$topic · ${index + 1} of ${items.size}")
            .setContentIntent(open)
            .setOngoing(true)
            // Updates (Next, the same story refreshed) stay quiet; only a new top story chimes.
            .setOnlyAlertOnce(!chime)
            .setSilent(!chime)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, "Next", LiveHeadlinesReceiver.pendingIntent(context, LiveHeadlinesReceiver.ACTION_NEXT))
            .addAction(0, "Refresh", LiveHeadlinesReceiver.pendingIntent(context, LiveHeadlinesReceiver.ACTION_REFRESH))
        article.publishedAt?.let { builder.setWhen(it.toEpochMilli()).setShowWhen(true) }
        if (photo != null) {
            builder
                .setLargeIcon(squareThumb(photo))
                .setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(photo)
                        .bigLargeIcon(null as Bitmap?) // The full picture replaces the thumbnail when expanded.
                        .setBigContentTitle(article.title)
                        .setSummaryText(article.sourceName),
                )
        } else {
            logo?.let { builder.setLargeIcon(it) }
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(article.title))
        }

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // Permission was revoked between the check and the post.
        }
    }

    private fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.deleteNotificationChannel(OLD_CHANNEL_ID)
        val sound = android.net.Uri.parse("android.resource://${context.packageName}/${R.raw.newsly_chime}")
        val channel = NotificationChannel(CHANNEL_ID, "Live headlines", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "A headline from your interests that stays in the notification drawer, with a short chime when a new top story arrives"
            setShowBadge(false)
            enableVibration(false)
            setSound(
                sound,
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
        }
        manager.createNotificationChannel(channel)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun save(context: Context, items: List<LiveItem>, index: Int) {
        val json = JSONArray()
        items.forEach { item ->
            val (a, topic) = item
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
                    .putOpt("imageFile", item.imageFile)
                    .putOpt("logoFile", item.logoFile)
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
                    imageFile = o.optString("imageFile").ifEmpty { null },
                    logoFile = o.optString("logoFile").ifEmpty { null },
                )
            }
        }.getOrDefault(emptyList())
    }
}
