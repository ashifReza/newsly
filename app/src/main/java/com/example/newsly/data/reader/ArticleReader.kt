package com.example.newsly.data.reader

import com.example.newsly.data.cache.StoryTextDao
import com.example.newsly.data.cache.StoryTextEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import java.io.IOException
import java.nio.charset.Charset
import java.time.Duration
import java.util.concurrent.TimeUnit

sealed interface ReaderResult {
    data class Ready(val story: StoryText) : ReaderResult
    /** The publisher doesn't let the app read it (subscribers only, refused), or no story was found on the page. */
    data object Unavailable : ReaderResult
    /** Couldn't be reached; worth trying again. */
    data object Failed : ReaderResult
}

/**
 * Gets a story's full text from the publisher's page so it can be read inside the app, and keeps
 * it on the device for next time and for reading offline.
 *
 * It doesn't work around publishers: a subscriber-only story, or a site that refuses the request,
 * is [ReaderResult.Unavailable] and opens on the publisher's own page instead.
 */
class ArticleReader(
    client: OkHttpClient,
    private val dao: StoryTextDao,
    private val links: NewsLinkResolver,
) {
    private val client = client.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()

    suspend fun read(articleUrl: String): ReaderResult = withContext(Dispatchers.IO) {
        dao.find(articleUrl)?.let { StoryCodec.decode(it.story) }?.let { return@withContext ReaderResult.Ready(it) }
        try {
            // Plain http is blocked by Android; publishers that still list it all serve https too.
            val url = (links.publisherUrl(articleUrl) ?: return@withContext ReaderResult.Unavailable).replaceFirst("http://", "https://")
            val html = download(url) ?: return@withContext ReaderResult.Unavailable
            when (val result = ArticleExtractor.extract(html, url)) {
                is Extraction.Found -> {
                    dao.insert(StoryTextEntity(articleUrl, StoryCodec.encode(result.story), System.currentTimeMillis()))
                    ReaderResult.Ready(result.story)
                }
                Extraction.Paywalled, Extraction.NotFound -> ReaderResult.Unavailable
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ReaderResult.Failed
        } catch (e: Exception) {
            ReaderResult.Unavailable // A page the extractor can't handle must never crash the app.
        }
    }

    /** Drops text read more than [KEEP_FOR] ago, except for saved stories ([keep]). */
    suspend fun prune(keep: Set<String>) {
        dao.olderThan(System.currentTimeMillis() - KEEP_FOR.toMillis()).filter { it !in keep }.forEach { dao.delete(it) }
    }

    /** The page's HTML; null if the publisher refused or it isn't a web page. */
    private fun download(url: String): String? {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).header("Accept", "text/html").build()
        return client.newCall(request).execute().use { response ->
            if (response.code >= 500) throw IOException("HTTP ${response.code}")
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            val type = body.contentType()
            if (type != null && !type.subtype.contains("html")) return null
            val buffer = Buffer()
            val source = body.source()
            while (buffer.size < MAX_PAGE_BYTES && source.read(buffer, 64 * 1024) != -1L) Unit
            val bytes = buffer.readByteArray()
            String(bytes, type?.charset() ?: declaredCharset(bytes))
        }
    }

    /** From `<meta charset="...">`, for servers that don't say. */
    private fun declaredCharset(bytes: ByteArray): Charset {
        val start = String(bytes, 0, minOf(bytes.size, 2048), Charsets.ISO_8859_1)
        val name = Regex("charset=[\"']?([\\w-]+)", RegexOption.IGNORE_CASE).find(start)?.groupValues?.get(1)
        return name?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
    }

    companion object {
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
        private const val MAX_PAGE_BYTES = 5L * 1024 * 1024
        private val KEEP_FOR: Duration = Duration.ofDays(14)
    }
}
