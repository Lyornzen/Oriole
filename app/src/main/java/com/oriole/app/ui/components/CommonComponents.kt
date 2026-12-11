package com.oriole.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.Album
import com.oriole.app.data.AppDestination
import com.oriole.app.data.ArtistRef
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.LocalAppStrings
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.Song
import com.oriole.app.data.SourceType
import kotlin.math.roundToInt
import com.oriole.app.ui.motion.AvoidanceAxis
import com.oriole.app.ui.motion.LocalMotionConfig
import com.oriole.app.ui.motion.MotionSpecs
import com.oriole.app.ui.motion.activeAvoidance
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.motion.elasticScale
import com.oriole.app.ui.motion.elasticSheetEnter
import com.oriole.app.ui.motion.elasticSheetExit
import com.oriole.app.ui.theme.CrColors
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrRadius
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.coverPaletteFor
import com.oriole.app.ui.theme.crShadow
import kotlinx.coroutines.flow.StateFlow

/**
 * Procedural album/playlist cover art matching `cover(i)` from `prototype/index.html`,
 * using [Modifier.drawWithCache] so brushes and gradients are never reallocated during scroll.
 */
@Composable
fun CoverArt(
    coverIndex: Int,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = CrShapes.sm,
    elevation: CrElevationLevel = CrElevationLevel.E0,
    isPlayingOverlay: Boolean = false,
    isPlaying: Boolean = true,
    showHeartOnNegative: Boolean = true,
    coverUrl: String? = null,
    maxSizePx: Int = if (size == Dp.Unspecified || size >= 110.dp) 1024 else 400,
    overlayContent: (@Composable BoxScope.() -> Unit)? = null
) {
    val palette = remember(coverIndex) { coverPaletteFor(coverIndex) }
    val motion = LocalMotionConfig.current
    val remoteBitmap = rememberRemoteCover(coverUrl, maxSizePx = maxSizePx)
    val imageAlpha by animateFloatAsState(
        targetValue = if (remoteBitmap != null) 1f else 0f,
        animationSpec = motion.tweenSpec(200),
        label = "coverCrossfade"
    )
    val sizeModifier = if (size == Dp.Unspecified) {
        modifier.aspectRatio(1f)
    } else {
        modifier.size(size)
    }
    Box(
        modifier = sizeModifier
            .crShadow(elevation, shape)
            .clip(shape)
    ) {
        if (remoteBitmap == null) {
            if (!coverUrl.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CrTheme.palette.canvas)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                    val w = this.size.width
                    val h = this.size.height
                    val minDim = this.size.minDimension
                    if (coverIndex < 0) {
                        val negBrush = Brush.linearGradient(
                            colors = listOf(palette.primary, palette.secondary),
                            start = Offset.Zero,
                            end = Offset(w, h)
                        )
                        onDrawBehind { drawRect(brush = negBrush) }
                    } else {
                        when (coverIndex % 4) {
                            0 -> {
                                val baseBrush = Brush.linearGradient(
                                    colors = listOf(
                                        palette.primary,
                                        palette.primary.copy(alpha = 0.87f),
                                        palette.secondary.copy(alpha = 0.53f)
                                    ),
                                    start = Offset.Zero,
                                    end = Offset(w, h)
                                )
                                val c1Center = Offset(w * 0.74f, h * 0.78f)
                                val c1Radius = minDim * 0.38f
                                val c2Center = Offset(w * 0.28f, h * 0.30f)
                                val c2Radius = minDim * 0.15f
                                onDrawBehind {
                                    drawRect(brush = baseBrush)
                                    drawCircle(color = palette.secondary, radius = c1Radius, center = c1Center)
                                    drawCircle(color = palette.highlight, radius = c2Radius, center = c2Center)
                                }
                            }

                            1 -> {
                                val baseBrush = Brush.linearGradient(
                                    colors = listOf(palette.secondary, palette.primary),
                                    start = Offset(w * 0.35f, 0f),
                                    end = Offset(w * 0.65f, h)
                                )
                                val glowCenter = Offset(w * 0.70f, h * 0.30f)
                                val glowRadius = minDim * 0.45f
                                val glowBrush = Brush.radialGradient(
                                    colors = listOf(palette.highlight.copy(alpha = 0.67f), Color.Transparent),
                                    center = glowCenter,
                                    radius = glowRadius
                                )
                                val step = (minDim * 0.22f).coerceAtLeast(8f)
                                val stripeColor = Color.White.copy(alpha = 0.07f)
                                onDrawBehind {
                                    drawRect(brush = baseBrush)
                                    drawCircle(brush = glowBrush, radius = glowRadius, center = glowCenter)
                                    rotate(degrees = 25f) {
                                        var x = -w
                                        while (x < w * 2f) {
                                            drawRect(
                                                color = stripeColor,
                                                topLeft = Offset(x, -h),
                                                size = Size(step * 0.48f, h * 3f)
                                            )
                                            x += step
                                        }
                                    }
                                }
                            }

                            2 -> {
                                val bottomTopLeft = Offset(0f, h * 0.60f)
                                val bottomSize = Size(w, h * 0.40f)
                                val sunCenter = Offset(w * 0.50f, h * 0.60f)
                                val sunRadius = minDim * 0.21f
                                onDrawBehind {
                                    drawRect(color = palette.primary)
                                    drawRect(color = palette.secondary, topLeft = bottomTopLeft, size = bottomSize)
                                    drawCircle(color = palette.highlight, radius = sunRadius, center = sunCenter)
                                }
                            }

                            else -> {
                                val c1 = Offset(w * 0.18f, h * 0.22f)
                                val r1 = minDim * 0.55f
                                val b1 = Brush.radialGradient(
                                    colors = listOf(palette.highlight, Color.Transparent),
                                    center = c1,
                                    radius = r1
                                )
                                val c2 = Offset(w * 0.82f, h * 0.80f)
                                val r2 = minDim * 0.60f
                                val b2 = Brush.radialGradient(
                                    colors = listOf(palette.secondary, Color.Transparent),
                                    center = c2,
                                    radius = r2
                                )
                                onDrawBehind {
                                    drawRect(color = palette.primary)
                                    drawCircle(brush = b1, radius = r1, center = c1)
                                    drawCircle(brush = b2, radius = r2, center = c2)
                                }
                            }
                        }
                    }
                }
                )
            }
        }

        if (remoteBitmap != null) {
            Image(
                bitmap = remoteBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (imageAlpha < 0.999f) {
                            Modifier.graphicsLayer { alpha = imageAlpha }
                        } else {
                            Modifier
                        }
                    )
            )
        }

        if (coverIndex < 0 && showHeartOnNegative && remoteBitmap == null) {
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(size * 0.42f)
            )
        }

        if (isPlayingOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CrColors.Ink900.copy(alpha = 0.38f)),
                contentAlignment = Alignment.Center
            ) {
                LiveEqualizerBars(isPlaying = isPlaying, color = Color.White)
            }
        }

        if (overlayContent != null) {
            overlayContent()
        }
    }
}

/**
 * Desaturated 6.dp square source dot + quiet source name.
 */
@Composable
fun SourceBadge(
    source: SourceType,
    modifier: Modifier = Modifier,
    textColor: Color = CrTheme.palette.inkMuted
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CrShapes.dot)
                .background(Color(source.dotColorHex))
        )
        Text(
            text = source.displayName,
            color = textColor,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 13.sp,
            maxLines = 1
        )
    }
}

/**
 * Compact mono quality badge (`Hi-Res` inverted ink pill, others subtle outline).
 */
@Composable
fun QualityTag(
    quality: AudioQuality,
    modifier: Modifier = Modifier,
    bitrateKbps: Int? = null
) {
    val palette = CrTheme.palette
    val shape = CrShapes.tag
    val bgColor = if (quality.isHighlighted) palette.inkPrimary else Color.Transparent
    val borderColor = if (quality.isHighlighted) palette.inkPrimary else palette.inkPlaceholder
    val textColor = if (quality.isHighlighted) palette.surface else palette.inkMuted
    val tagText = if (bitrateKbps != null && bitrateKbps > 0) {
        "${quality.label} · ${bitrateKbps}k"
    } else {
        quality.label
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(width = 1.dp, color = borderColor, shape = shape)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = tagText,
            color = textColor,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 12.sp,
            letterSpacing = 0.2.sp,
            maxLines = 1
        )
    }
}

/**
 * Descriptor for a single source chip inside [SourceFilterChips].
 */
@Immutable
data class SourceFilterChipItem(
    val source: SourceType?,
    val label: String,
    val count: Int? = null
)

/**
 * Horizontal row of elastic source filter chips with active avoidance on neighbor chips.
 */
@Composable
fun SourceFilterChips(
    items: List<SourceFilterChipItem>,
    selectedSource: SourceType?,
    onSelect: (SourceType?) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val selectedIndex = items.indexOfFirst { it.source == selectedSource }.takeIf { it >= 0 }
    val interactionSources = remember(items.size) { List(items.size) { MutableInteractionSource() } }
    val pressedStates = interactionSources.map { it.collectIsPressedAsState().value }
    val activeAvoidanceIndex = pressedStates.indexOfFirst { it }.takeIf { it >= 0 } ?: selectedIndex

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { index, item ->
            val isSelected = item.source == selectedSource
            val colorSpec = motion.tweenSpec<Color>(200, MotionSpecs.EmphasizedEasing)
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) palette.inkPrimary else palette.surface,
                animationSpec = colorSpec,
                label = "chipBg"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) palette.surface else palette.inkSecondary,
                animationSpec = colorSpec,
                label = "chipText"
            )
            val countColor by animateColorAsState(
                targetValue = if (isSelected) palette.surface.copy(alpha = 0.65f) else palette.inkSubtle,
                animationSpec = colorSpec,
                label = "chipCount"
            )

            Row(
                modifier = Modifier
                    .height(30.dp)
                    .activeAvoidance(
                        index = index,
                        activeIndex = activeAvoidanceIndex,
                        axis = AvoidanceAxis.Horizontal,
                        maxShiftDp = 4.dp,
                        falloff = 0.5f
                    )
                    .crShadow(
                        level = if (isSelected) CrElevationLevel.E2 else CrElevationLevel.E1,
                        shape = CrShapes.sm
                    )
                    .clip(CrShapes.sm)
                    .background(bgColor)
                    .elasticClickable(
                        interactionSource = interactionSources[index],
                        pressScale = 0.93f,
                        onClick = { onSelect(item.source) }
                    )
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.label,
                    color = textColor,
                    fontSize = 12.5.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
                if (item.count != null) {
                    Text(
                        text = item.count.toString(),
                        color = countColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Three-bar equalizer indicator. Only instantiates [rememberInfiniteTransition] when
 * [isPlaying] is true and motion is enabled, avoiding idle infinite animation overhead during scroll.
 */
@Composable
fun LiveEqualizerBars(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    color: Color = CrTheme.palette.accent
) {
    val motion = LocalMotionConfig.current
    if (isPlaying && motion.isEnabled) {
        val transition = rememberInfiniteTransition(label = "eqTransition")
        val bar1 by transition.animateFloat(
            initialValue = 0.28f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(
                    durationMillis = motion.tweenDuration(480),
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "eqBar1"
        )
        val bar2 by transition.animateFloat(
            initialValue = 0.92f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(
                    durationMillis = motion.tweenDuration(410),
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "eqBar2"
        )
        val bar3 by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.88f,
            animationSpec = infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(
                    durationMillis = motion.tweenDuration(540),
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "eqBar3"
        )
        EqualizerBarRow(bar1, bar2, bar3, color, modifier)
    } else {
        val h1 = if (isPlaying) 0.72f else 0.35f
        val h2 = if (isPlaying) 0.92f else 0.55f
        val h3 = if (isPlaying) 0.48f else 0.28f
        EqualizerBarRow(h1, h2, h3, color, modifier)
    }
}

@Composable
private fun EqualizerBarRow(
    h1: Float,
    h2: Float,
    h3: Float,
    color: Color,
    modifier: Modifier
) {
    val barShape = remember { RoundedCornerShape(1.dp) }
    Row(
        modifier = modifier.height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight(h1.coerceIn(0.2f, 1f))
                .clip(barShape)
                .background(color)
        )
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight(h2.coerceIn(0.2f, 1f))
                .clip(barShape)
                .background(color)
        )
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight(h3.coerceIn(0.2f, 1f))
                .clip(barShape)
                .background(color)
        )
    }
}

/**
 * Standard section header with optional inline leading accessory and right-side action link.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    leadingExtra: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val palette = CrTheme.palette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                text = title,
                style = CrTextStyles.Title,
                color = palette.inkPrimary
            )
            if (leadingExtra != null) {
                leadingExtra()
            }
        }
        when {
            trailingContent != null -> trailingContent()
            actionLabel != null -> {
                Row(
                    modifier = Modifier
                        .clip(CrShapes.xs)
                        .then(
                            if (onActionClick != null) {
                                Modifier.elasticClickable(pressScale = 0.94f, onClick = onActionClick)
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = actionLabel,
                        fontSize = 12.sp,
                        color = palette.inkMuted,
                        fontWeight = FontWeight.Medium
                    )
                    if (onActionClick != null) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = palette.inkMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Reusable 64.dp-feel track row supporting track-number mode, lifted active track elevation,
 * neighbor active avoidance, query bolding, and optional drag grip.
 */
@Composable
fun SongRow(
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trackNumber: Int? = null,
    showDuration: Boolean = false,
    showAlbumInSubtitle: Boolean = true,
    liftWhenCurrent: Boolean = false,
    showDragGrip: Boolean = false,
    highlightQuery: String? = null,
    avoidanceIndex: Int? = null,
    activeAvoidanceIndex: Int? = null,
    gripModifier: Modifier = Modifier,
    isLiked: Boolean = false,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onToggleLike: (() -> Unit)? = null,
    onGoToArtist: (() -> Unit)? = null,
    onGoToAlbum: (() -> Unit)? = null,
    onMoreClick: (() -> Unit)? = null
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val isLifted = isCurrent && liftWhenCurrent
    val horizontalMargin = if (isLifted) 8.dp else 0.dp
    val verticalMargin = if (isLifted) 4.dp else 0.dp
    val innerHorizontal = if (isLifted) 10.dp else 16.dp
    val titleColor by animateColorAsState(
        targetValue = if (isCurrent) palette.accent else palette.inkPrimary,
        animationSpec = motion.tweenSpec(200),
        label = "songRowTitle"
    )

    val avoidanceMod = if (avoidanceIndex != null && activeAvoidanceIndex != null) {
        Modifier.activeAvoidance(
            index = avoidanceIndex,
            activeIndex = activeAvoidanceIndex,
            axis = AvoidanceAxis.Vertical,
            maxShiftDp = 4.dp,
            falloff = 0.5f
        )
    } else {
        Modifier
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(avoidanceMod)
            .padding(horizontal = horizontalMargin, vertical = verticalMargin)
            .then(
                if (isLifted) {
                    Modifier
                        .crShadow(CrElevationLevel.E2, CrShapes.md)
                        .clip(CrShapes.md)
                        .background(palette.surface)
                } else {
                    Modifier
                }
            )
            .elasticClickable(pressScale = 0.98f, onClick = onClick)
            .padding(horizontal = innerHorizontal, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (trackNumber != null) {
            Box(
                modifier = Modifier.width(24.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isCurrent) {
                    LiveEqualizerBars(isPlaying = isPlaying, color = palette.accent)
                } else {
                    Text(
                        text = trackNumber.toString().padStart(2, '0'),
                        color = palette.inkSubtle,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        } else {
            CoverArt(
                coverIndex = song.coverIndex,
                size = 44.dp,
                shape = CrShapes.xs,
                isPlayingOverlay = isCurrent,
                isPlaying = isPlaying,
                coverUrl = song.coverUrl
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            if (!highlightQuery.isNullOrBlank()) {
                val highlighted = remember(song.title, highlightQuery, palette.inkPrimary) {
                    buildHighlightedText(song.title, highlightQuery, palette.inkPrimary)
                }
                Text(
                    text = highlighted,
                    color = if (isCurrent) palette.accent else palette.inkSecondary,
                    fontSize = 14.5.sp,
                    lineHeight = 20.sp,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                )
            } else {
                Text(
                    text = song.title,
                    style = CrTextStyles.Body,
                    color = titleColor,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QualityTag(quality = song.quality, bitrateKbps = song.bitrateKbps)
                SourceBadge(source = song.source)
                val subtitleSuffix = if (showAlbumInSubtitle) "${song.artist} · ${song.album}" else song.artist
                Text(
                    text = subtitleSuffix,
                    style = CrTextStyles.Caption,
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (showDuration) {
            Text(
                text = remember(song.durationSec) { MockCloudRepository.formatDuration(song.durationSec) },
                fontSize = 12.sp,
                color = palette.inkSubtle
            )
        }

        if (showDragGrip) {
            Box(
                modifier = gripModifier
                    .size(width = 36.dp, height = 36.dp)
                    .clip(CrShapes.xs),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DragIndicator,
                    contentDescription = "Reorder track",
                    tint = palette.inkMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        } else {
            SongOptionsMenuButton(
                song = song,
                isLiked = isLiked,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onToggleLike = onToggleLike,
                onGoToArtist = onGoToArtist,
                onGoToAlbum = onGoToAlbum,
                onMoreClick = onMoreClick
            )
        }
    }
}

/**
 * Reusable localized `⋮` options button + dropdown menu for any song row.
 * Tapping `⋮` always opens the options menu rather than playing the row.
 */
@Composable
fun SongOptionsMenuButton(
    song: Song,
    isLiked: Boolean = false,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onToggleLike: (() -> Unit)? = null,
    onGoToArtist: (() -> Unit)? = null,
    onGoToAlbum: (() -> Unit)? = null,
    onMoreClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val strings = LocalAppStrings.current
    var expanded by remember(song.id) { mutableStateOf(false) }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CrShapes.xs)
                .elasticClickable(
                    pressScale = 0.90f,
                    onClick = {
                        if (onMoreClick != null) {
                            onMoreClick()
                        } else {
                            expanded = true
                        }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "More options",
                tint = palette.inkSubtle,
                modifier = Modifier.size(18.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = CrShapes.md,
            containerColor = palette.surface
        ) {
            onPlayNext?.let { action ->
                DropdownMenuItem(
                    text = { Text(strings.playNext, fontSize = 13.5.sp, color = palette.inkPrimary) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.PlaylistPlay,
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        expanded = false
                        action()
                    }
                )
            }
            onAddToQueue?.let { action ->
                DropdownMenuItem(
                    text = { Text(strings.addToQueue, fontSize = 13.5.sp, color = palette.inkPrimary) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.PlaylistAdd,
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        expanded = false
                        action()
                    }
                )
            }
            onToggleLike?.let { action ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (isLiked) strings.unlikeSong else strings.likeSong,
                            fontSize = 13.5.sp,
                            color = palette.inkPrimary
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = if (isLiked) palette.accent else palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        expanded = false
                        action()
                    }
                )
            }
            if (onGoToArtist != null && song.artist.isNotBlank()) {
                DropdownMenuItem(
                    text = { Text(strings.goToArtist, fontSize = 13.5.sp, color = palette.inkPrimary) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        expanded = false
                        onGoToArtist()
                    }
                )
            }
            if (onGoToAlbum != null && song.album.isNotBlank()) {
                DropdownMenuItem(
                    text = { Text(strings.goToAlbum, fontSize = 13.5.sp, color = palette.inkPrimary) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Album,
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = {
                        expanded = false
                        onGoToAlbum()
                    }
                )
            }
        }
    }
}

private fun buildHighlightedText(text: String, query: String, highlightColor: Color): AnnotatedString {
    val startIndex = text.indexOf(query, ignoreCase = true)
    if (startIndex < 0) return AnnotatedString(text)
    val endIndex = startIndex + query.length
    return buildAnnotatedString {
        append(text.substring(0, startIndex))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = highlightColor)) {
            append(text.substring(startIndex, endIndex))
        }
        append(text.substring(endIndex))
    }
}

/**
 * Album cover tile used in Search results and Library Saved Albums grid.
 */
@Composable
fun AlbumCard(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    coverSize: Dp = 124.dp
) {
    val palette = CrTheme.palette
    val widthModifier = if (coverSize == Dp.Unspecified) {
        modifier.fillMaxWidth()
    } else {
        modifier.width(coverSize)
    }
    Column(
        modifier = widthModifier
            .elasticClickable(pressScale = 0.95f, onClick = onClick)
    ) {
        CoverArt(
            coverIndex = album.coverIndex,
            size = coverSize,
            modifier = if (coverSize == Dp.Unspecified) Modifier.fillMaxWidth() else Modifier,
            shape = CrShapes.md,
            elevation = CrElevationLevel.E2,
            coverUrl = album.coverUrl
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = album.title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = palette.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = album.artist,
                fontSize = 11.5.sp,
                color = palette.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            SourceBadge(source = album.source)
        }
    }
}

/**
 * Minimalist rounded-square switch matching `.sw` in `prototype/index.html`.
 */
@Composable
fun CrSwitch(
    checked: Boolean,
    onCheckedChange: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) palette.inkPrimary else palette.inkBorder,
        animationSpec = motion.tweenSpec(200),
        label = "switchTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 19.dp else 3.dp,
        animationSpec = motion.elasticDpSpring,
        label = "switchThumb"
    )

    Box(
        modifier = modifier
            .size(width = 38.dp, height = 22.dp)
            .clip(CrShapes.sm)
            .background(trackColor)
            .elasticClickable(pressScale = 0.94f, onClick = onCheckedChange),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(16.dp)
                .crShadow(CrElevationLevel.E1, CrShapes.xs)
                .clip(CrShapes.xs)
                .background(palette.surface)
        )
    }
}

/**
 * Segmented control with spring-animated sliding pill indicator.
 */
@Composable
fun CrSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val safeIndex = selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))
    val padding = if (compact) 2.dp else 3.dp
    val horizontalOptionPadding = if (compact) 6.dp else 10.dp
    val verticalOptionPadding = if (compact) 4.dp else 6.dp
    val animatedIndex by animateFloatAsState(
        targetValue = safeIndex.toFloat(),
        animationSpec = motion.elasticSpring,
        label = "segIndex"
    )
    val pillColor = palette.surface
    val pillBorder = palette.inkBorder.copy(alpha = 0.65f)
    val pillRadius = if (compact) CrRadius.tag else CrRadius.xs

    Row(
        modifier = modifier
            .clip(if (compact) CrShapes.xs else CrShapes.sm)
            .background(palette.canvas)
            .padding(padding)
            .drawBehind {
                if (options.isNotEmpty()) {
                    val segWidth = size.width / options.size.toFloat()
                    val left = segWidth * animatedIndex
                    val radiusPx = pillRadius.toPx()
                    val corner = CornerRadius(radiusPx, radiusPx)
                    drawRoundRect(
                        color = pillColor,
                        topLeft = Offset(left, 0f),
                        size = Size(segWidth, size.height),
                        cornerRadius = corner
                    )
                    drawRoundRect(
                        color = pillBorder,
                        topLeft = Offset(left, 0f),
                        size = Size(segWidth, size.height),
                        cornerRadius = corner,
                        style = Stroke(width = 0.75.dp.toPx())
                    )
                }
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, label ->
            val isSelected = index == safeIndex
            val textColor by animateColorAsState(
                targetValue = if (isSelected) palette.inkPrimary else palette.inkMuted,
                animationSpec = motion.tweenSpec(180),
                label = "segText"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CrShapes.xs)
                    .elasticClickable(pressScale = 0.96f, onClick = { onSelect(index) })
                    .padding(horizontal = horizontalOptionPadding, vertical = verticalOptionPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = textColor,
                    fontSize = if (compact) 10.5.sp else 12.5.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Elevated e3 floating mini-player bar with elastic press and an isolated [playbackPositionFlow]
 * progress strip so 250ms playback ticks never recompose the mini-player row or surrounding screens.
 */
@Composable
fun FloatingMiniPlayer(
    song: Song,
    isPlaying: Boolean,
    playbackPositionFlow: StateFlow<Float>,
    onOpenPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    FloatingMiniPlayerShell(
        song = song,
        isPlaying = isPlaying,
        onOpenPlayer = onOpenPlayer,
        onTogglePlayPause = onTogglePlayPause,
        onNext = onNext,
        modifier = modifier,
        progressBar = {
            MiniPlayerLiveProgressStrip(
                song = song,
                playbackPositionFlow = playbackPositionFlow,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }
    )
}

/**
 * Compatibility overload accepting a static [progressFraction] when no flow is provided.
 */
@Composable
fun FloatingMiniPlayer(
    song: Song,
    isPlaying: Boolean,
    progressFraction: Float,
    onOpenPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction.coerceIn(0f, 1f),
        animationSpec = motion.tweenSpec(220, LinearEasing),
        label = "miniPlayerStaticProgress"
    )
    FloatingMiniPlayerShell(
        song = song,
        isPlaying = isPlaying,
        onOpenPlayer = onOpenPlayer,
        onTogglePlayPause = onTogglePlayPause,
        onNext = onNext,
        modifier = modifier,
        progressBar = {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp)
                    .drawBehind {
                        drawRect(color = palette.line)
                        drawRect(
                            color = palette.accent,
                            size = Size(size.width * animatedProgress, size.height)
                        )
                    }
            )
        }
    )
}

@Composable
private fun FloatingMiniPlayerShell(
    song: Song,
    isPlaying: Boolean,
    onOpenPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    progressBar: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .crShadow(CrElevationLevel.E3, CrShapes.md)
            .clip(CrShapes.md)
            .background(palette.surface)
            .elasticClickable(pressScale = 0.98f, onClick = onOpenPlayer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 9.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CoverArt(
                coverIndex = song.coverIndex,
                size = 40.dp,
                shape = CrShapes.sm,
                elevation = CrElevationLevel.E1,
                coverUrl = song.coverUrl
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = song.artist,
                        style = CrTextStyles.Caption,
                        color = palette.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    SourceBadge(source = song.source)
                }
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CrShapes.xs)
                    .elasticClickable(pressScale = 0.88f, onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = isPlaying,
                    transitionSpec = {
                        if (!motion.isEnabled) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            (fadeIn(motion.tweenSpec(150)) +
                                scaleIn(initialScale = 0.8f, animationSpec = motion.snappySpring))
                                .togetherWith(
                                    fadeOut(motion.tweenSpec(120)) + scaleOut(targetScale = 0.8f)
                                )
                        }
                    },
                    label = "miniPlayIcon"
                ) { playing ->
                    Icon(
                        imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play",
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CrShapes.xs)
                    .elasticClickable(pressScale = 0.88f, onClick = onNext),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next track",
                    tint = palette.inkPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        progressBar()
    }
}

@Composable
private fun MiniPlayerLiveProgressStrip(
    song: Song,
    playbackPositionFlow: StateFlow<Float>,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val positionSec by playbackPositionFlow.collectAsState()
    val targetFraction = MockCloudRepository.progressFractionFor(positionSec, song)
    val animatedProgress by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = motion.tweenSpec(220, LinearEasing),
        label = "miniPlayerLiveProgress"
    )
    Box(
        modifier = modifier.drawBehind {
            drawRect(color = palette.line)
            drawRect(
                color = palette.accent,
                size = Size(size.width * animatedProgress, size.height)
            )
        }
    )
}

private data class NavTabItem(
    val destination: AppDestination,
    val icon: ImageVector
)

private val BottomNavTabs = listOf(
    NavTabItem(AppDestination.HOME, Icons.Rounded.Home),
    NavTabItem(AppDestination.SEARCH, Icons.Rounded.Search),
    NavTabItem(AppDestination.LIBRARY, Icons.Rounded.LibraryMusic),
    NavTabItem(AppDestination.ME, Icons.Rounded.Person)
)

/**
 * 4-tab bottom navigation bar with a single calm sliding elevated-shadow pill indicator,
 * localized labels, and double-tap scroll-to-top across all 4 tabs.
 */
@Composable
fun BottomNavBar(
    currentDestination: AppDestination,
    onSelectDestination: (AppDestination) -> Unit,
    modifier: Modifier = Modifier,
    onDoubleTapHome: () -> Unit = {},
    onDoubleTapTab: (AppDestination) -> Unit = {}
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current
    val selectedIndex = BottomNavTabs.indexOfFirst { it.destination == currentDestination }.coerceIn(0, 3)
    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = motion.snappySpring,
        label = "navSlidingPillIndex"
    )
    var lastTapDestination by remember { mutableStateOf<AppDestination?>(null) }
    var lastTapAtMs by remember { mutableLongStateOf(0L) }
    val pillWidth = 56.dp
    val pillHeight = 30.dp
    val pillColor = if (palette.isDark) palette.navIndicator else palette.surface

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.navBackground)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(thickness = 1.dp, color = palette.line)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(top = 6.dp, bottom = 6.dp)
        ) {
            val slotWidth = maxWidth / BottomNavTabs.size.toFloat()
            val pillCenterX = slotWidth * (animatedIndex + 0.5f)
            val pillStart = pillCenterX - (pillWidth / 2f)

            // Single elevated shadow pill sliding with restrained low-overshoot spring
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = pillStart.toPx().roundToInt(),
                            y = 0
                        )
                    }
                    .size(width = pillWidth, height = pillHeight)
                    .crShadow(CrElevationLevel.E2, CrShapes.sm)
                    .clip(CrShapes.sm)
                    .background(pillColor)
                    .border(0.5.dp, palette.line, CrShapes.sm)
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomNavTabs.forEach { tab ->
                    val isSelected = currentDestination == tab.destination
                    val label = when (tab.destination) {
                        AppDestination.HOME -> strings.navHome
                        AppDestination.SEARCH -> strings.navSearch
                        AppDestination.LIBRARY -> strings.navLibrary
                        AppDestination.ME -> strings.navMe
                        else -> ""
                    }
                    val labelColor by animateColorAsState(
                        targetValue = if (isSelected) palette.inkPrimary else palette.inkSubtle,
                        animationSpec = motion.tweenSpec(180),
                        label = "navLabelColor"
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .elasticClickable(
                                pressScale = 0.94f,
                                onClick = {
                                    val now = System.currentTimeMillis()
                                    val isDoubleTap = lastTapDestination == tab.destination &&
                                        now - lastTapAtMs <= 400L
                                    if (isDoubleTap) {
                                        lastTapAtMs = 0L
                                        lastTapDestination = null
                                        if (currentDestination != tab.destination) {
                                            onSelectDestination(tab.destination)
                                        }
                                        onDoubleTapTab(tab.destination)
                                        if (tab.destination == AppDestination.HOME) {
                                            onDoubleTapHome()
                                        }
                                    } else {
                                        lastTapDestination = tab.destination
                                        lastTapAtMs = now
                                        if (currentDestination != tab.destination) {
                                            onSelectDestination(tab.destination)
                                        }
                                    }
                                }
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(width = pillWidth, height = pillHeight),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = label,
                                tint = labelColor,
                                modifier = Modifier
                                    .size(22.dp)
                                    .elasticScale(
                                        active = isSelected,
                                        activeScale = 1.05f,
                                        inactiveScale = 1.0f,
                                        spec = motion.snappySpring
                                    )
                            )
                        }
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = labelColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Reusable modal bottom sheet triggered by long-pressing any Like heart button to sync a track
 * across App Liked Songs and connected NetEase / Bilibili / QQ Music accounts.
 */
@Composable
fun SyncLikePlatformSheet(
    visible: Boolean,
    song: Song?,
    isAppLiked: Boolean,
    netEaseConnected: Boolean,
    biliConnected: Boolean,
    qqConnected: Boolean = false,
    onConfirm: (appLiked: Boolean, syncNetEase: Boolean, syncBilibili: Boolean, syncQqMusic: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current

    val activeSong = song
    val canNetEase = activeSong != null && netEaseConnected && activeSong.source == SourceType.NETEASE
    val canBili = activeSong != null && biliConnected && activeSong.source == SourceType.BILIBILI
    val canQq = activeSong != null && qqConnected && activeSong.source == SourceType.QQMUSIC

    var appChecked by remember(visible, activeSong?.id, isAppLiked) { mutableStateOf(true) }
    var netEaseChecked by remember(visible, activeSong?.id, canNetEase) { mutableStateOf(canNetEase) }
    var biliChecked by remember(visible, activeSong?.id, canBili) { mutableStateOf(canBili) }
    var qqChecked by remember(visible, activeSong?.id, canQq) { mutableStateOf(canQq) }

    AnimatedVisibility(
        visible = visible && activeSong != null,
        enter = fadeIn(motion.tweenSpec(200)),
        exit = fadeOut(motion.tweenSpec(180))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CrColors.ScrimDark)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDismiss() })
                }
        )
    }

    AnimatedVisibility(
        visible = visible && activeSong != null,
        enter = elasticSheetEnter(motion),
        exit = elasticSheetExit(motion),
        modifier = Modifier.fillMaxSize()
    ) {
        if (activeSong != null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .crShadow(CrElevationLevel.E4, CrShapes.sheetTop)
                        .clip(CrShapes.sheetTop)
                        .background(palette.surface)
                        .pointerInput(Unit) { detectTapGestures(onTap = {}) }
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 8.dp, bottom = 4.dp)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CrShapes.xs)
                            .background(palette.inkPlaceholder)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.syncLikeTitle,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CrShapes.sm)
                                .elasticClickable(pressScale = 0.90f, onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = palette.line)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CoverArt(
                            coverIndex = activeSong.coverIndex,
                            size = 42.dp,
                            shape = CrShapes.xs,
                            coverUrl = activeSong.coverUrl
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeSong.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = activeSong.artist,
                                    style = CrTextStyles.Caption,
                                    color = palette.inkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                SourceBadge(source = activeSong.source)
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(CrShapes.md)
                            .background(palette.canvas)
                    ) {
                        SyncLikeOptionRow(
                            title = strings.syncLikeApp,
                            dotColor = palette.accent,
                            checked = appChecked,
                            enabled = true,
                            onToggle = { appChecked = !appChecked }
                        )
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                        SyncLikeOptionRow(
                            title = strings.syncLikeNetEase,
                            dotColor = Color(SourceType.NETEASE.dotColorHex),
                            checked = netEaseChecked && canNetEase,
                            enabled = canNetEase,
                            onToggle = { if (canNetEase) netEaseChecked = !netEaseChecked }
                        )
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                        SyncLikeOptionRow(
                            title = strings.syncLikeBilibili,
                            dotColor = Color(SourceType.BILIBILI.dotColorHex),
                            checked = biliChecked && canBili,
                            enabled = canBili,
                            onToggle = { if (canBili) biliChecked = !biliChecked }
                        )
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                        SyncLikeOptionRow(
                            title = strings.syncLikeQqMusic,
                            dotColor = Color(SourceType.QQMUSIC.dotColorHex),
                            checked = qqChecked && canQq,
                            enabled = canQq,
                            onToggle = { if (canQq) qqChecked = !qqChecked }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(44.dp)
                            .crShadow(CrElevationLevel.E1, CrShapes.sm)
                            .clip(CrShapes.sm)
                            .background(palette.inkPrimary)
                            .elasticClickable(
                                pressScale = 0.97f,
                                onClick = {
                                    onConfirm(
                                        appChecked,
                                        netEaseChecked && canNetEase,
                                        biliChecked && canBili,
                                        qqChecked && canQq
                                    )
                                    onDismiss()
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = strings.syncLikeConfirm,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.surface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncLikeOptionRow(
    title: String,
    dotColor: Color,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    val palette = CrTheme.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .elasticClickable(
                enabled = enabled,
                pressScale = 0.985f,
                onClick = onToggle
            )
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CrShapes.dot)
                .background(if (enabled) dotColor else palette.inkPlaceholder)
        )
        Text(
            text = title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled) palette.inkPrimary else palette.inkSubtle,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CrShapes.xs)
                .background(
                    when {
                        !enabled -> palette.surface.copy(alpha = 0.5f)
                        checked -> palette.inkPrimary
                        else -> palette.surface
                    }
                )
                .border(
                    width = 1.dp,
                    color = if (checked && enabled) palette.inkPrimary else palette.inkBorder,
                    shape = CrShapes.xs
                ),
            contentAlignment = Alignment.Center
        ) {
            if (checked && enabled) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = palette.surface,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * Reusable modal bottom sheet allowing users to pick an individual artist from a multi-artist
 * track (`song.resolvedArtists()`) before navigating to Artist detail.
 */
@Composable
fun ArtistPickerSheet(
    visible: Boolean,
    artists: List<ArtistRef>,
    source: SourceType,
    avatarResolver: (suspend (SourceType, List<ArtistRef>) -> Map<String, String>)? = null,
    onSelectArtist: (ArtistRef) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = CrTheme.palette
    val motion = LocalMotionConfig.current
    val strings = LocalAppStrings.current
    var resolvedAvatars by remember(source, artists) {
        mutableStateOf(
            artists.mapNotNull { artist ->
                artist.avatarUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    artist.avatarLookupKey() to url
                }
            }.toMap()
        )
    }
    var isResolvingAvatars by remember(source, artists) { mutableStateOf(false) }

    LaunchedEffect(visible, source, artists) {
        if (visible && artists.isNotEmpty() && avatarResolver != null) {
            isResolvingAvatars = true
            val fetched = runCatching { avatarResolver(source, artists) }.getOrDefault(emptyMap())
            if (fetched.isNotEmpty()) {
                resolvedAvatars = resolvedAvatars + fetched
            }
            isResolvingAvatars = false
        } else if (!visible) {
            isResolvingAvatars = false
        }
    }

    AnimatedVisibility(
        visible = visible && artists.isNotEmpty(),
        enter = fadeIn(motion.tweenSpec(200)),
        exit = fadeOut(motion.tweenSpec(180))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CrColors.ScrimDark)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDismiss() })
                }
        )
    }

    AnimatedVisibility(
        visible = visible && artists.isNotEmpty(),
        enter = elasticSheetEnter(motion),
        exit = elasticSheetExit(motion),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.48f)
                    .crShadow(CrElevationLevel.E4, CrShapes.sheetTop)
                    .clip(CrShapes.sheetTop)
                    .background(palette.surface)
                    .pointerInput(Unit) { detectTapGestures(onTap = {}) }
                    .navigationBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 8.dp, bottom = 4.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CrShapes.xs)
                        .background(palette.inkPlaceholder)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = strings.selectArtistTitle,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        SourceBadge(source = source)
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CrShapes.sm)
                            .elasticClickable(pressScale = 0.90f, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = palette.line)

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    items(
                        items = artists,
                        key = { "${it.id}_${it.name}" },
                        contentType = { "artist_picker_row" }
                    ) { artist ->
                        val avatarUrl = artist.avatarUrl?.takeIf { it.isNotBlank() }
                            ?: resolvedAvatars[artist.avatarLookupKey()]
                        val avatarBitmap = rememberRemoteCover(avatarUrl, maxSizePx = 256)
                        val avatarAlpha by animateFloatAsState(
                            targetValue = if (avatarBitmap != null) 1f else 0f,
                            animationSpec = motion.tweenSpec(200),
                            label = "artistPickerAvatar"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .elasticClickable(
                                    pressScale = 0.985f,
                                    onClick = {
                                        onSelectArtist(artist.copy(avatarUrl = avatarUrl))
                                        onDismiss()
                                    }
                                )
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(palette.canvas),
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    avatarBitmap != null -> {
                                        Image(
                                            bitmap = avatarBitmap,
                                            contentDescription = artist.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer { alpha = avatarAlpha }
                                        )
                                    }
                                    avatarUrl.isNullOrBlank() && !isResolvingAvatars -> {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = null,
                                            tint = palette.inkSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = artist.name,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = palette.inkPlaceholder,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        HorizontalDivider(thickness = 1.dp, color = palette.line)
                    }
                }
            }
        }
    }
}
