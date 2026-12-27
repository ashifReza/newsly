package com.example.newsly.data.reader

import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Tries the extractor on current stories from every listed outlet and writes a report to
 * build/reader-check.txt. Needs the network, so it only runs when asked:
 *
 *     NEWSLY_LIVE=1 ./gradlew testDebugUnitTest --tests '*LivePublisherCheck'
 */
class LivePublisherCheck {
    private val client = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()

    private fun get(url: String): Pair<Int, String> =
        client.newCall(Request.Builder().url(url).header("User-Agent", ArticleReader.USER_AGENT).build()).execute()
            .use { it.code to it.body!!.string() }

    @Test
    fun everyOutlet() {
        assumeTrue(System.getenv("NEWSLY_LIVE") == "1")
        val source = File("src/main/java/com/example/newsly/data/remote/PublisherFeeds.kt").readText()
        val feeds = Regex("(?:TOP|TECHNOLOGY|SPORTS) to \"(https[^\"]+)\"|(?:world|local)\\(\"[^\"]+\", \"[^\"]+\", \"(https[^\"]+)\"")
            .findAll(source).map { it.groupValues[1] + it.groupValues[2] }.distinct().toList()
        val pool = Executors.newFixedThreadPool(12)
        val report = feeds.map { feed ->
            pool.submit<String> {
                runCatching {
                    val items = Jsoup.parse(get(feed).second, feed, Parser.xmlParser()).select("item").take(3)
                    items.joinToString("\n") { item ->
                        val link = item.selectFirst("link")!!.text().trim()
                        runCatching {
                            val (code, html) = get(link)
                            when (val r = if (code in 200..299) ArticleExtractor.extract(html, link) else null) {
                                null -> "HTTP $code  $link"
                                is Extraction.Found -> "OK ${r.story.words}w ${r.story.blocks.count { it is StoryBlock.Image }}img  $link\n" +
                                    "     first: ${r.story.blocks.first().toString().take(130)}\n      last: ${r.story.blocks.last().toString().take(130)}"
                                else -> "$r  $link"
                            }
                        }.getOrElse { "ERROR $it  $link" }
                    }.ifEmpty { "NO ITEMS $feed" }
                }.getOrElse { "FEED ERROR $it $feed" }
            }
        }.joinToString("\n") { it.get() }
        pool.shutdown()
        File("build/reader-check.txt").writeText(report)
    }
}
