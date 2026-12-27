package com.example.newsly.data.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleExtractorTest {
    private fun para(n: Int) =
        "Paragraph number $n reports what happened in the city today, with officials describing the events in some detail " +
            "and residents explaining how the day had unfolded around them, street by street."

    private fun p(range: IntRange) = range.joinToString("") { "<p>${para(it)}</p>" }

    private fun page(body: String, head: String = "") = "<html><head><title>The headline</title>$head</head><body>$body</body></html>"

    private fun read(html: String) = ArticleExtractor.extract(html, "https://news.example.com/world/story")

    private fun story(html: String): StoryText {
        val r = read(html)
        assertTrue("expected a story but got $r", r is Extraction.Found)
        return (r as Extraction.Found).story
    }

    private fun StoryText.text() = blocks.filterIsInstance<StoryBlock.Paragraph>().map { it.text }

    @Test
    fun keepsTheStoryAndDropsEverythingAroundIt() {
        val s = story(page(
            "<nav><p>${para(90)}</p></nav><main><article><h1>The headline</h1>${p(1..3)}" +
                "<div class='newsletter-signup'><p>Get our newsletter</p></div><p><a href='/x'>Another story you may like to read today</a></p>" +
                "<h2>What next</h2>${p(4..6)}<div class='relatedStories'><p>${para(91)}</p></div></article></main><footer><p>${para(92)}</p></footer>",
        ))
        assertEquals((1..6).map(::para), s.text())
        assertEquals(StoryBlock.Heading("What next"), s.blocks[3])
    }

    @Test
    fun joinsAStorySplitAcrossSections() {
        val sections = (1..6).joinToString("") { "<section><div><div><p>${para(it)}</p></div></div></section>" }
        assertEquals((1..6).map(::para), story(page("<div id='story'>$sections</div>")).text())
    }

    @Test
    fun readsParagraphsInsideCustomTags() {
        val s = story(page("<article><p>${para(1)}</p><gu-island><div>${p(2..5)}<p>Sign up to our newsletter</p></div></gu-island></article>"))
        assertEquals((1..5).map(::para), s.text())
    }

    @Test
    fun leavesSubscriberStoriesToThePublisher() {
        val marked = "<script type='application/ld+json'>{\"@graph\":[{\"@type\":\"NewsArticle\",\"isAccessibleForFree\":\"False\",\"articleBody\":\"${para(1)}\"}]}</script>"
        assertEquals(Extraction.Paywalled, read(page("<article>${p(1..6)}</article>", marked)))
        assertEquals(Extraction.Paywalled, read(page("<article>${p(1..4)}<div class='article-paywall-hide'>${p(5..8)}</div></article>")))
    }

    @Test
    fun fallsBackToTheTextGivenToSearchEngines() {
        val body = (1..5).joinToString("\\n\\n", transform = ::para)
        val head = "<script type='application/ld+json'>{\"@type\":\"NewsArticle\",\"author\":{\"name\":\"A Reporter\"},\"articleBody\":\"$body\"}</script>"
        val s = story(page("<div id='app'></div>", head))
        assertEquals((1..5).map(::para), s.text())
        assertEquals("A Reporter", s.byline)
    }

    @Test
    fun aCookieNoticeIsNotAStory() {
        val notice = (1..5).joinToString("") { "<p>We use cookies, part $it: ${para(it)}</p>" }
        assertEquals(Extraction.NotFound, read(page("<div>$notice</div>")))
    }

    @Test
    fun shortPagesAreNotStories() {
        assertEquals(Extraction.NotFound, read(page("<article><p>${para(1)}</p></article>")))
        assertEquals(Extraction.NotFound, read(""))
    }

    @Test
    fun picksRealPhotosAndSkipsStandIns() {
        val s = story(page(
            "<article>${p(1..2)}<figure><img src='data:image/gif;base64,x' data-srcset='/a-400.jpg 400w,/a-800.jpg 800w, /a-1600.jpg 1600w'>" +
                "<figcaption>The scene</figcaption></figure><img src='/pixel.gif' width='1'>${p(3..5)}</article>",
            "<meta property='og:image' content='/lead.jpg'>",
        ))
        assertEquals(listOf(StoryBlock.Image("https://news.example.com/a-800.jpg", "The scene")), s.blocks.filterIsInstance<StoryBlock.Image>())
        assertEquals("https://news.example.com/lead.jpg", s.leadImage)
    }

    @Test
    fun savedStoriesReadBackTheSame() {
        val s = StoryText(
            listOf(StoryBlock.Paragraph("One \"two\""), StoryBlock.Heading("H"), StoryBlock.Quote("Q"), StoryBlock.ListItem("L"),
                StoryBlock.Image("https://x/a.jpg", null), StoryBlock.Image("https://x/b.jpg", "Cap")),
            leadImage = null, byline = "Someone",
        )
        assertEquals(s, StoryCodec.decode(StoryCodec.encode(s)))
        assertFalse(StoryCodec.encode(s).isEmpty())
        assertEquals(null, StoryCodec.decode("not json"))
    }
}
