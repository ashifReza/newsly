package com.example.newsly.data.reader

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeVisitor

/** One piece of a story's text, in reading order. */
sealed interface StoryBlock {
    data class Paragraph(val text: String) : StoryBlock
    data class Heading(val text: String) : StoryBlock
    data class Quote(val text: String) : StoryBlock
    data class ListItem(val text: String) : StoryBlock
    data class Image(val url: String, val caption: String?) : StoryBlock
}

data class StoryText(
    val blocks: List<StoryBlock>,
    /** The page's preview photo, for stories whose feed had none. */
    val leadImage: String? = null,
    val byline: String? = null,
) {
    val words: Int get() = blocks.sumOf { b ->
        when (b) {
            is StoryBlock.Paragraph -> b.text
            is StoryBlock.Heading -> b.text
            is StoryBlock.Quote -> b.text
            is StoryBlock.ListItem -> b.text
            is StoryBlock.Image -> ""
        }.split(' ').count { it.isNotBlank() }
    }
}

sealed interface Extraction {
    data class Found(val story: StoryText) : Extraction
    /** The publisher marks this story as for subscribers. Newsly leaves it to the publisher's page. */
    data object Paywalled : Extraction
    data object NotFound : Extraction
}

/**
 * Finds the story in a news page and drops everything around it (menus, ads, "read more" boxes).
 *
 * 1. If the page's metadata says the story isn't free to read, stop: [Extraction.Paywalled].
 * 2. Take the element holding the most paragraph text, counting each paragraph towards its
 *    parent and, at half weight, its grandparent, and scoring link-heavy blocks down.
 * 3. If that yields too little, use the full text many publishers include for search engines
 *    (schema.org `articleBody`).
 */
object ArticleExtractor {
    private const val MIN_CHARS = 500
    private const val MIN_PARAGRAPHS = 3

    fun extract(html: String, url: String): Extraction {
        val doc = Jsoup.parse(html, url)
        val metadata = structuredData(doc)
        if (isPaywalled(doc, metadata)) return Extraction.Paywalled

        val leadImage = doc.select("meta[property=og:image], meta[name=og:image], meta[name=twitter:image]")
            .firstNotNullOfOrNull { it.absUrl("content").webImage() }
        val byline = byline(doc, metadata)
        val title = (doc.selectFirst("meta[property=og:title]")?.attr("content") ?: doc.title()).key()

        doc.select(JUNK_TAGS).remove()
        doc.select("[hidden], [aria-hidden=true]:not(img):not(picture)").remove()
        doc.body().allElements
            .filter { it.parent() != null && it.normalName() !in setOf("body", "main", "article") && isJunk(it) }
            .forEach { if (it.parent() != null) it.remove() }

        val fromPage = bestContainer(doc)?.let { blocksIn(it, title) }.orEmpty()
        val blocks = if (fromPage.isEnough() && !fromPage.isCookieNotice()) fromPage else fromArticleBody(metadata)
        if (!blocks.isEnough()) return Extraction.NotFound
        return Extraction.Found(StoryText(blocks, leadImage, byline))
    }

    private fun List<StoryBlock>.isEnough(): Boolean {
        val text = filterIsInstance<StoryBlock.Paragraph>()
        return text.size >= MIN_PARAGRAPHS && text.sumOf { it.text.length } >= MIN_CHARS
    }

    /** Some pages put a long consent notice where the story should be. */
    private fun List<StoryBlock>.isCookieNotice(): Boolean {
        val text = filterIsInstance<StoryBlock.Paragraph>()
        return text.count { it.text.contains("cookie", ignoreCase = true) } > text.size / 4
    }

    // ---- metadata ----

    /** Every schema.org object on the page, flattened out of lists and @graph. */
    private fun structuredData(doc: Document): List<JSONObject> {
        val found = mutableListOf<JSONObject>()
        fun add(value: Any?) {
            when (value) {
                is JSONArray -> for (i in 0 until value.length()) add(value.opt(i))
                is JSONObject -> {
                    found += value
                    add(value.opt("@graph"))
                }
            }
        }
        doc.select("script[type=application/ld+json]").forEach { script ->
            val json = script.data().trim()
            runCatching { if (json.startsWith("[")) add(JSONArray(json)) else add(JSONObject(json)) }
        }
        return found.filter { o -> types(o).any { it.endsWith("Article") || it.endsWith("Posting") || it == "Report" } }
    }

    private fun types(o: JSONObject): List<String> = when (val t = o.opt("@type")) {
        is JSONArray -> (0 until t.length()).map { t.optString(it) }
        null -> emptyList()
        else -> listOf(t.toString())
    }

    private fun isPaywalled(doc: Document, metadata: List<JSONObject>): Boolean {
        if (metadata.any { it.opt("isAccessibleForFree")?.toString().equals("false", ignoreCase = true) }) return true
        // Subscriber-only text sent with the page but hidden from other readers.
        if (doc.select("[class*=paywall-hid], [class*=paywall-lock], [class*=paywalled]").any { it.text().length > 200 }) return true
        return doc.selectFirst("meta[property=article:content_tier]")?.attr("content")?.lowercase() in setOf("locked", "metered")
    }

    private fun byline(doc: Document, metadata: List<JSONObject>): String? {
        fun names(value: Any?): List<String> = when (value) {
            is JSONArray -> (0 until value.length()).flatMap { names(value.opt(it)) }
            is JSONObject -> names(value.opt("name"))
            is String -> listOf(value)
            else -> emptyList()
        }
        val authors = metadata.firstNotNullOfOrNull { names(it.opt("author")).takeIf { n -> n.isNotEmpty() } }
            ?: listOfNotNull(doc.selectFirst("meta[name=author]")?.attr("content"))
        return authors.map { Jsoup.parse(it).text().removePrefix("By ").trim() }
            .filter { it.length in 3..80 && !it.startsWith("http") }
            .distinct().take(3).joinToString(", ").ifEmpty { null }
    }

    private fun fromArticleBody(metadata: List<JSONObject>): List<StoryBlock> {
        val body = metadata.map { it.optString("articleBody") }.maxByOrNull { it.length }.orEmpty()
        if (body.length < MIN_CHARS) return emptyList()
        val lines = if (body.contains("<p")) {
            Jsoup.parse(body).select("p").map { it.text() }
        } else {
            body.split(Regex("\\s*\\n+\\s*")).map { Jsoup.parse(it).text() }
        }.filter { it.isNotBlank() }
        // Some publishers run the whole story together; break it every few sentences.
        val paragraphs = if (lines.size >= MIN_PARAGRAPHS) lines else {
            lines.joinToString(" ").split(Regex("(?<=[.!?][\"”’]?)\\s+(?=[\"“‘A-Z])")).chunked(3).map { it.joinToString(" ") }
        }
        return paragraphs.map { StoryBlock.Paragraph(it) }
    }

    // ---- finding the story ----

    private const val JUNK_TAGS =
        "script, style, noscript, template, nav, footer, aside, form, button, input, select, textarea, iframe, svg, video, audio, dialog, object"

    private val JUNK_NAME = Regex(
        "(^|[-_ ])(ads?|advert\\w*|sponsor\\w*|promo\\w*|newsletter\\w*|subscri\\w*|related\\w*|recommend\\w*|recirc\\w*|" +
            "share|sharing|social\\w*|comments?|breadcrumbs?|cookie\\w*|consent\\w*|paywall\\w*|sidebar|toolbar|" +
            "most-?(read|popular|viewed)|read-?(more|next|also)|more-?(stories|on|from)|trending\\w*|tags?|topics?|" +
            "author-?(bio|box|info)|signup|sign-up|outbrain\\w*|taboola\\w*|menu|skip-?link\\w*)([-_ ]|$)",
        RegexOption.IGNORE_CASE,
    )

    private fun isJunk(e: Element): Boolean {
        val name = CAMEL.replace(e.className() + " " + e.id(), "$1-$2")
        if (!JUNK_NAME.containsMatchIn(name)) return false
        // Page-wide wrappers carry names like "has-sidebar" or "tag-politics": keep anything holding real text.
        val prose = e.select("p").sumOf { p -> p.text().length.takeIf { it > 80 } ?: 0 }
        return prose < 1_000
    }

    private val CAMEL = Regex("([a-z])([A-Z])")

    private fun bestContainer(doc: Document): Element? {
        val scores = LinkedHashMap<Element, Double>()
        doc.body().select("p, div").forEach { e ->
            // Some publishers use bare <div>s as paragraphs.
            if (e.normalName() == "div" && (e.children().any { it.isBlock } || e.ownText().length < 80)) return@forEach
            val text = e.text()
            if (text.length < 40) return@forEach
            val linkShare = e.select("a").sumOf { it.text().length } / text.length.toDouble()
            val score = text.length * (1 - linkShare).coerceAtLeast(0.0)
            var up = e.parent()
            var weight = 1.0
            // Up four levels: many sites wrap every paragraph in its own few <div>s.
            repeat(4) {
                val p = up ?: return@repeat
                if (p.normalName() == "html") return@repeat
                scores.merge(p, score * weight, Double::plus)
                weight *= 0.75
                up = p.parent()
            }
        }
        var best = scores.maxByOrNull { it.value }?.key ?: return null
        // Publishers often split a story into sections around photos and ads. Widen to any parent that
        // adds real text, unless it also takes in another story.
        for (parent in best.parents()) {
            // The whole page would bring in search boxes and footers.
            if (parent.normalName() in setOf("html", "body")) break
            if (parent.select("h1").size > 1 || parent.select("article").count { proseLength(it) > 1_000 } > 1) break
            if (proseLength(parent) > proseLength(best) * 1.05) best = parent
            if (parent.normalName() in setOf("article", "main") || parent.attr("role") == "main") break
        }
        return best
    }

    /** Text in proper paragraphs, leaving out link lists and teasers for other stories. */
    private fun proseLength(e: Element) = e.select("p").sumOf { p ->
        val length = p.text().length
        if (length < 60 || p.closest("a, figure") != null || p.select("a").sumOf { it.text().length } > length / 2) 0 else length
    }

    // ---- turning it into blocks ----

    private fun blocksIn(root: Element, titleKey: String): List<StoryBlock> {
        val out = mutableListOf<StoryBlock>()
        val seen = HashSet<String>()
        fun addText(text: String, make: (String) -> StoryBlock) {
            val t = text.replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()
            if (t.length < 2 || t.none { it.isLetterOrDigit() } || BOILERPLATE.containsMatchIn(t)) return
            val key = t.key()
            if (key == titleKey || !seen.add(key)) return
            out += make(t)
        }
        fun visit(e: Element) {
            when (e.normalName()) {
                "p" -> {
                    e.select("img").forEach { addImage(it, null, out) }
                    if (!e.isLinkOnly()) addText(e.text(), StoryBlock::Paragraph)
                }
                "h2", "h3", "h4" -> addText(e.text(), StoryBlock::Heading)
                "h1", "header" -> e.select("p").filter { it.text().length > 200 }.forEach(::visit)
                "blockquote" -> if (!e.className().contains("twitter")) addText(e.text(), StoryBlock::Quote)
                "ul", "ol" -> {
                    val items = e.children().filter { it.normalName() == "li" }
                    if (items.none { it.isLinkOnly() }) items.forEach { li -> if (li.text().length > 3) addText(li.text(), StoryBlock::ListItem) }
                }
                "figure" -> {
                    val caption = e.selectFirst("figcaption")?.text()?.removePrefix("Image caption,")?.trim()?.takeIf { it.isNotEmpty() }
                    e.selectFirst("img")?.let { addImage(it, caption, out) }
                }
                "img" -> addImage(e, null, out)
                "table", "figcaption", "time" -> Unit
                else -> {
                    val children = e.children()
                    // Looks all the way down: sites wrap paragraphs in custom tags (<gu-island>) that
                    // count as inline text.
                    if (e.select("*").none { it !== e && (it.isBlock || it.normalName() in setOf("picture", "img")) }) {
                        if ((e.isBlock || e.normalName().contains('-')) && e.text().length >= 80 && !e.isLinkOnly()) addText(e.text(), StoryBlock::Paragraph)
                    } else {
                        // Text sitting loose between <br>s, rather than in paragraphs.
                        if (e.childNodes().filterIsInstance<TextNode>().sumOf { it.text().trim().length } > 200) {
                            looseText(e).forEach { addText(it, StoryBlock::Paragraph) }
                        }
                        children.forEach(::visit)
                    }
                }
            }
        }
        visitRoot(root, ::visit)
        // A heading with nothing under it introduced something that was removed.
        return out.filterIndexed { i, b -> b !is StoryBlock.Heading || (out.getOrNull(i + 1).let { it != null && it !is StoryBlock.Heading }) }
    }

    private fun visitRoot(root: Element, visit: (Element) -> Unit) {
        if (root.children().isEmpty()) visit(root) else root.children().forEach(visit)
    }

    /** The element's own text, not that of its block children, split where <br>s are. */
    private fun looseText(e: Element): List<String> {
        val copy = e.clone()
        copy.children().filter { it.isBlock }.forEach { it.remove() }
        val sb = StringBuilder()
        copy.traverse(object : NodeVisitor {
            override fun head(node: org.jsoup.nodes.Node, depth: Int) {
                if (node is TextNode) sb.append(node.text())
                if (node is Element && node.normalName() == "br") sb.append('\n')
            }
            override fun tail(node: org.jsoup.nodes.Node, depth: Int) = Unit
        })
        return sb.split('\n').map { it.trim() }.filter { it.length > 40 }
    }

    /** A paragraph that is nothing but a link is a "read also" pointer, not part of the story. */
    private fun Element.isLinkOnly(): Boolean {
        val text = text()
        return text.isNotEmpty() && select("a").sumOf { it.text().length } >= text.length * 0.9
    }

    private fun addImage(img: Element, caption: String?, out: MutableList<StoryBlock>) {
        val width = img.attr("width").toIntOrNull()
        if (width != null && width in 1..150) return // Icons and tracking pixels.
        val url = imageUrl(img) ?: return
        if (out.any { it is StoryBlock.Image && it.url.substringBefore('?') == url.substringBefore('?') }) return
        out += StoryBlock.Image(url, caption)
    }

    /** Pages load photos lazily, so `src` is often a blank stand-in and the photo is elsewhere. */
    private fun imageUrl(img: Element): String? {
        val sets = listOf(img.attr("srcset"), img.attr("data-srcset")) +
            (img.parent()?.takeIf { it.normalName() == "picture" }?.select("source")?.map { it.attr("srcset").ifEmpty { it.attr("data-srcset") } }.orEmpty())
        val fromSet = sets.firstNotNullOfOrNull { set ->
            SRCSET.findAll(set).mapNotNull { m -> m.groupValues[2].toIntOrNull()?.let { m.groupValues[1] to it } }
                .toList().sortedBy { it.second }
                .let { list -> list.firstOrNull { it.second >= 700 } ?: list.lastOrNull() }?.first
        }
        val base = img.baseUri()
        return listOfNotNull(fromSet, img.attr("data-src"), img.attr("data-original"), img.attr("data-lazy-src"), img.attr("src"))
            .filter { it.isNotBlank() && !it.startsWith("data:") }
            .firstNotNullOfOrNull { org.jsoup.internal.StringUtil.resolve(base, it).webImage() }
    }

    private val SRCSET = Regex("([^\\s,]\\S*)\\s+(\\d+)w")

    private fun String.webImage(): String? =
        takeIf { (it.startsWith("https://") || it.startsWith("http://")) && !NOT_A_PHOTO.containsMatchIn(it) }

    private val NOT_A_PHOTO = Regex("\\.svg(\\?|$)|placeholder|spacer|blank\\.|pixel|grey-?(default|placeholder)|/1x1", RegexOption.IGNORE_CASE)

    private val BOILERPLATE = Regex(
        "^(advertisement|sponsored|read more|read also|also read|related( stories| articles)?|share this|follow us|sign up|subscribe|" +
            "story continues below|continue reading|skip (to|past)|copyright|©|all rights reserved|click here|watch:|recommended stories|" +
            "listen to this|disclaimer: the views|save article|loading\\b|download the .* app)" +
            "|enable javascript|newsletter|(follow|join) .{0,40}(whatsapp|telegram|facebook|google news)|^stay connected$|^how does this make you feel|^contact: \\[?email|this site is protected by recaptcha",
        RegexOption.IGNORE_CASE,
    )

    private fun String.key() = lowercase().filter { it.isLetterOrDigit() }.take(160)
}
