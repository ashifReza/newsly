package com.example.newsly.data

import com.example.newsly.data.rank.OutletRegions
import com.example.newsly.data.rank.StoryRanker

/** How a feed's stories are ordered on screen. */
enum class SortOrder(val label: String, val description: String) {
    LATEST("Latest", "Newest stories first"),
    TOP_PICKS("Top picks", "Biggest stories first: covered by the most outlets"),
    BY_OUTLET("By outlet", "Grouped by publisher, A to Z");

    fun apply(articles: List<Article>): List<Article> = when (this) {
        // Feeds are saved newest first, led by the most significant story (StoryRanker).
        LATEST -> articles
        // Whole feed by significance: the biggest events first, each event's coverage together.
        TOP_PICKS -> StoryRanker.bySignificance(articles, OutletRegions::of)
        BY_OUTLET -> articles.sortedWith(
            compareBy<Article, String>(String.CASE_INSENSITIVE_ORDER) { it.sourceName.removePrefix("The ") }
                .thenByDescending { it.publishedAt }
        )
    }
}
