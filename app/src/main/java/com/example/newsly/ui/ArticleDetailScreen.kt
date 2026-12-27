package com.example.newsly.ui

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.newsly.data.Article
import com.example.newsly.data.reader.StoryBlock
import com.example.newsly.data.reader.StoryText
import com.example.newsly.ui.components.FloatingIconButton
import com.example.newsly.ui.components.NewslyIcons
import com.example.newsly.ui.components.PrimaryButton
import com.example.newsly.ui.components.PublisherLogo
import com.example.newsly.ui.components.StoryImage
import com.example.newsly.ui.components.StoryTextSkeleton
import com.example.newsly.ui.theme.Newsly
import com.example.newsly.util.shareArticle
import java.net.URI

/** How far the app has got with a story's full text. */
sealed interface StoryState {
    data object Loading : StoryState
    data class Ready(val story: StoryText) : StoryState
    /** Only on the publisher's page: subscribers only, or the page couldn't be read. */
    data object Unavailable : StoryState
    data object Failed : StoryState
}

/**
 * A story, read inside the app: photo, headline and the full text from the publisher's page.
 * When the text can't be shown here, the feed's summary with a button to the publisher's page.
 */
@Composable
fun ArticleDetailScreen(
    article: Article,
    state: StoryState,
    saved: Boolean,
    onBack: () -> Unit,
    onReadFull: () -> Unit,
    onRetry: () -> Unit,
    onToggleBookmark: () -> Unit,
) {
    val context = LocalContext.current
    val hasPhoto = article.imageUrl != null
    val ready = state as? StoryState.Ready
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().background(Newsly.colors.surface)) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            if (hasPhoto) {
                StoryImage(article.imageUrl, Modifier.fillMaxWidth().height(380.dp))
            } else {
                Spacer(Modifier.statusBarsPadding().height(72.dp))
            }
            // The text sheet slides up over the bottom of the photo.
            Column(
                Modifier
                    .offset(y = if (hasPhoto) (-30).dp else 0.dp)
                    .fillMaxWidth()
                    .background(Newsly.colors.surface, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .padding(start = 22.dp, end = 22.dp, top = 26.dp, bottom = if (ready != null) 24.dp else 120.dp),
            ) {
                article.publishedAt?.let {
                    Text(
                        DateUtils.formatDateTime(
                            context, it.toEpochMilli(),
                            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or
                                DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Newsly.colors.muted,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                Text(article.title, style = MaterialTheme.typography.headlineLarge, color = Newsly.colors.ink)
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PublisherLogo(article, 32.dp, corner = 9.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(article.sourceName, style = MaterialTheme.typography.titleSmall, color = Newsly.colors.ink)
                        val host = runCatching { URI(article.url).host?.removePrefix("www.") }.getOrNull()?.takeUnless { it == "news.google.com" }
                        (ready?.story?.byline?.takeUnless { it.equals(article.sourceName, ignoreCase = true) }?.let { "By $it" } ?: host)
                            ?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Newsly.colors.muted) }
                    }
                }
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = Newsly.colors.line.copy(alpha = 0.6f))
                Spacer(Modifier.height(18.dp))
                if (ready != null) {
                    StoryBody(article, ready.story, onReadFull)
                } else {
                    article.description?.let {
                        Text(it, style = MaterialTheme.typography.bodyLarge, color = Newsly.colors.ink.copy(alpha = 0.9f))
                        Spacer(Modifier.height(24.dp))
                    }
                    when (state) {
                        StoryState.Failed -> Note("Couldn’t load the full story. Check your connection.", "Try again", onRetry)
                        StoryState.Unavailable -> Note("${article.sourceName} only shows the full story on its own page.")
                        else -> StoryTextSkeleton()
                    }
                }
            }
        }

        // Once the photo has scrolled away, keep the story's text from running under the clock.
        val photoHeight = with(LocalDensity.current) { 330.dp.roundToPx() }
        val pastPhoto by remember(hasPhoto) { derivedStateOf { !hasPhoto || scroll.value > photoHeight } }
        if (pastPhoto) {
            Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Newsly.colors.surface.copy(alpha = 0.95f)))
        }
        Row(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()) {
            FloatingIconButton(NewslyIcons.Back, "Back", onBack)
            Spacer(Modifier.weight(1f))
            FloatingIconButton(NewslyIcons.Share, "Share", { context.shareArticle(article.title, article.url) })
            Spacer(Modifier.width(10.dp))
            FloatingIconButton(
                if (saved) BookmarkFilled else NewslyIcons.Bookmark,
                if (saved) "Remove bookmark" else "Save story",
                onToggleBookmark,
                filled = saved,
            )
        }

        if (ready == null) {
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Newsly.colors.surface)) {
                HorizontalDivider(color = Newsly.colors.line.copy(alpha = 0.6f))
                PrimaryButton(
                    "Read the full story on ${article.sourceName}",
                    onReadFull,
                    Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun Note(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Newsly.colors.muted)
        if (action != null) {
            TextButton(onClick = onAction, contentPadding = PaddingValues(0.dp)) { Text(action, color = Newsly.colors.accentText) }
        }
    }
}

@Composable
private fun StoryBody(article: Article, story: StoryText, onOpenOriginal: () -> Unit) {
    val c = Newsly.colors
    val blocks = remember(article, story) { blocksToShow(article, story) }
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            blocks.forEach { block ->
                when (block) {
                    is StoryBlock.Paragraph -> Text(block.text, style = MaterialTheme.typography.bodyLarge, color = c.ink.copy(alpha = 0.92f))
                    is StoryBlock.Heading -> Text(
                        block.text,
                        style = MaterialTheme.typography.headlineSmall,
                        color = c.ink,
                        modifier = Modifier.padding(top = 6.dp).semantics { heading() },
                    )
                    is StoryBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                        Box(Modifier.width(3.dp).fillMaxHeight().background(c.accent, RoundedCornerShape(2.dp)))
                        Text(
                            block.text,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = c.ink,
                            modifier = Modifier.padding(start = 16.dp),
                        )
                    }
                    is StoryBlock.ListItem -> Row {
                        Text("•", style = MaterialTheme.typography.bodyLarge, color = c.accentText, modifier = Modifier.width(18.dp))
                        Text(block.text, style = MaterialTheme.typography.bodyLarge, color = c.ink.copy(alpha = 0.92f))
                    }
                    is StoryBlock.Image -> StoryPhoto(block)
                }
            }
        }
    }
    Spacer(Modifier.height(28.dp))
    HorizontalDivider(color = c.line.copy(alpha = 0.6f))
    Spacer(Modifier.height(16.dp))
    Text("Story and photos: ${article.sourceName}", style = MaterialTheme.typography.bodySmall, color = c.muted)
    Spacer(Modifier.height(12.dp))
    PrimaryButton("View on ${article.sourceName}", onOpenOriginal, Modifier.navigationBarsPadding())
}

/** Photo at its own shape; gone if it can't be loaded, rather than an empty box. */
@Composable
private fun StoryPhoto(image: StoryBlock.Image) {
    var shape by remember(image.url) { mutableStateOf<Float?>(null) }
    var failed by remember(image.url) { mutableStateOf(false) }
    if (failed) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio((shape ?: (16f / 9f)).coerceIn(0.6f, 3f))
                .clip(RoundedCornerShape(18.dp)).background(Newsly.colors.placeholder),
        ) {
            AsyncImage(
                model = image.url,
                contentDescription = image.caption,
                contentScale = ContentScale.Crop,
                onSuccess = { s -> s.result.drawable.let {
                    // Too small to be a story photo: an icon for a game or a section.
                    if (it.intrinsicWidth in 1..299) failed = true
                    else if (it.intrinsicHeight > 0) shape = it.intrinsicWidth / it.intrinsicHeight.toFloat()
                } },
                onError = { failed = true },
                modifier = Modifier.matchParentSize(),
            )
        }
        image.caption?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Newsly.colors.muted) }
    }
}

/**
 * The story's blocks, less a photo that repeats the one at the top of the screen, plus the page's
 * lead photo when neither the feed nor the text has one, and the feed's summary if it's a real
 * standfirst rather than a copy of the opening paragraph.
 */
private fun blocksToShow(article: Article, story: StoryText): List<StoryBlock> {
    fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    // Publishers open with the same photo, often just after a one-line summary.
    val opener = if (article.imageUrl == null) null else story.blocks.take(2).firstOrNull { it is StoryBlock.Image }
    val body = story.blocks.filter { it !== opener }
    return buildList {
        val summary = article.description?.takeIf { it.length in 20..320 }
        val opening = key(body.filterIsInstance<StoryBlock.Paragraph>().take(4).joinToString("") { it.text })
        if (summary != null && key(summary).take(60) !in opening) add(StoryBlock.Quote(summary))
        if (article.imageUrl == null && body.none { it is StoryBlock.Image }) story.leadImage?.let { add(StoryBlock.Image(it, null)) }
        addAll(body)
    }
}
