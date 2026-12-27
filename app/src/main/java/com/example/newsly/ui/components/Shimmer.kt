package com.example.newsly.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.newsly.ui.theme.Newsly

private val LocalShimmer = compositionLocalOf<State<Float>?> { null }

/**
 * Loading placeholders that share one moving highlight, so the whole screen shimmers together.
 * Screen readers hear [label] instead of the shapes. Still when the phone's animations are off.
 */
@Composable
fun Shimmer(label: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val progress = rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_300, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer sweep",
    )
    CompositionLocalProvider(LocalShimmer provides progress) {
        Column(
            modifier.clearAndSetSemantics {
                contentDescription = label
                liveRegion = LiveRegionMode.Polite
            },
            content = content,
        )
    }
}

/** One grey shape inside a [Shimmer]. */
@Composable
fun Bone(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(8.dp)) {
    val c = Newsly.colors
    val base = c.placeholder
    val highlight = if (c.isDark) Color(0xFF3D3D42) else Color(0xFFF3F1EC)
    val progress = LocalShimmer.current
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    var left by remember { mutableFloatStateOf(0f) }
    Box(
        modifier
            .onGloballyPositioned { left = it.positionInRoot().x }
            .clip(shape)
            .drawBehind {
                drawRect(base)
                if (progress == null) return@drawBehind
                // Read here, not in composition: only the drawing repeats each frame.
                val band = 180.dp.toPx()
                val x = progress.value * (screenWidth.toPx() + band) - band - left
                if (x < size.width && x + band > 0) {
                    drawRect(Brush.linearGradient(listOf(base, highlight, base), Offset(x, 0f), Offset(x + band, band * 0.25f)))
                }
            },
    )
}

/** A line of text. */
@Composable
fun BoneLine(widthFraction: Float, height: Dp = 14.dp, modifier: Modifier = Modifier) =
    Bone(modifier.fillMaxWidth(widthFraction).height(height), RoundedCornerShape(6.dp))

@Composable
private fun SkeletonCard(padding: Dp = 18.dp, corner: Dp = 24.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(corner)).background(Newsly.colors.surface).padding(padding),
        content = content,
    )
}

/** Stands in for a Home feed: the lead story, then rows with thumbnails. */
@Composable
fun FeedSkeleton() {
    // Scrollable so pulling down still works while loading.
    Shimmer(
        "Loading stories",
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Bone(Modifier.size(width = 92.dp, height = 12.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Newsly.colors.surface)) {
                Bone(Modifier.fillMaxWidth().aspectRatio(16f / 9.4f), RoundedCornerShape(0.dp))
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SourceBone()
                    Spacer(Modifier.height(2.dp))
                    BoneLine(0.95f, 22.dp)
                    BoneLine(0.7f, 22.dp)
                    BoneLine(1f)
                    BoneLine(0.8f)
                }
            }
            Bone(Modifier.padding(top = 10.dp).size(width = 110.dp, height = 20.dp))
            repeat(4) {
                SkeletonCard(padding = 14.dp, corner = 20.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            SourceBone()
                            BoneLine(1f, 16.dp)
                            BoneLine(0.9f, 16.dp)
                            BoneLine(0.5f, 16.dp)
                        }
                        Bone(Modifier.size(92.dp), RoundedCornerShape(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceBone() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Bone(Modifier.size(20.dp), RoundedCornerShape(5.dp))
        Spacer(Modifier.width(8.dp))
        Bone(Modifier.size(width = 120.dp, height = 12.dp))
    }
}

/** Stands in for search results. */
@Composable
fun ResultsSkeleton() {
    Shimmer("Searching", Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 6.dp)) {
        Bone(Modifier.padding(bottom = 14.dp).size(width = 110.dp, height = 20.dp))
        SkeletonCard(padding = 16.dp, corner = 22.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                repeat(6) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Bone(Modifier.size(40.dp), RoundedCornerShape(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            BoneLine(1f, 16.dp)
                            BoneLine(0.65f, 16.dp)
                            BoneLine(0.35f, 11.dp)
                        }
                    }
                }
            }
        }
    }
}

/** Stands in for the Saved grid. */
@Composable
fun SavedSkeleton() {
    Shimmer("Loading saved stories", Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(2) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(2) { Bone(Modifier.weight(1f).height(210.dp), RoundedCornerShape(22.dp)) }
                }
            }
        }
    }
}

/** Stands in for the Markets tab: price cards with their charts. */
@Composable
fun MarketsSkeleton() {
    Shimmer("Loading market prices", Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Bone(Modifier.padding(top = 8.dp, start = 4.dp).size(width = 200.dp, height = 12.dp))
            repeat(4) {
                SkeletonCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Bone(Modifier.size(42.dp), RoundedCornerShape(14.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            BoneLine(0.5f, 16.dp)
                            BoneLine(0.8f, 11.dp)
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Bone(Modifier.size(width = 96.dp, height = 18.dp))
                            Bone(Modifier.size(width = 74.dp, height = 11.dp))
                        }
                    }
                    Bone(Modifier.padding(top = 14.dp).fillMaxWidth().height(40.dp), RoundedCornerShape(12.dp))
                }
            }
        }
    }
}

/** Stands in for the Weather tab: now, the next hours, then the days. */
@Composable
fun WeatherSkeleton() {
    Shimmer("Loading the weather", Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SkeletonCard {
                Bone(Modifier.size(width = 120.dp, height = 14.dp))
                Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Bone(Modifier.size(width = 130.dp, height = 60.dp), RoundedCornerShape(16.dp))
                        BoneLine(0.6f)
                    }
                    Bone(Modifier.size(84.dp), CircleShape)
                }
            }
            SkeletonCard {
                Row(Modifier.fillMaxWidth().height(92.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(6) { Bone(Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(14.dp)) }
                }
            }
            SkeletonCard {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) { repeat(6) { BoneLine(1f, 18.dp) } }
            }
        }
    }
}

/** Stands in for a story's text while it's being fetched. */
@Composable
fun StoryTextSkeleton() {
    Shimmer("Loading the full story") {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            repeat(4) { i ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    BoneLine(1f, 15.dp)
                    BoneLine(0.96f, 15.dp)
                    if (i % 2 == 0) BoneLine(0.99f, 15.dp)
                    BoneLine(if (i % 2 == 0) 0.55f else 0.75f, 15.dp)
                }
            }
        }
    }
}
