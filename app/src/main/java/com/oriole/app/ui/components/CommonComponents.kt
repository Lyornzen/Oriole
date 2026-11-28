package com.oriole.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oriole.app.data.Album
import com.oriole.app.data.AppDestination
import com.oriole.app.data.AudioQuality
import com.oriole.app.data.MockCloudRepository
import com.oriole.app.data.Song
import com.oriole.app.data.SourceType
import com.oriole.app.ui.motion.AvoidanceAxis
import com.oriole.app.ui.motion.MotionSpecs
import com.oriole.app.ui.motion.activeAvoidance
import com.oriole.app.ui.motion.elasticClickable
import com.oriole.app.ui.motion.elasticScale
import com.oriole.app.ui.theme.CrColors
import com.oriole.app.ui.theme.CrElevationLevel
import com.oriole.app.ui.theme.CrShapes
import com.oriole.app.ui.theme.CrTextStyles
import com.oriole.app.ui.theme.CrTheme
import com.oriole.app.ui.theme.coverPaletteFor
import com.oriole.app.ui.theme.crShadow

/**
 * Procedural album/playlist cover art matching `cover(i)` from `prototype/index.html`.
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
    overlayContent: (@Composable BoxScope.() -> Unit)? = null
) {
    val palette = remember(coverIndex) { coverPaletteFor(coverIndex) }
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
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (coverIndex < 0) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(palette.primary, palette.secondary),
                        start = Offset.Zero,
                        end = Offset(this.size.width, this.size.height)
                    )
                )
            } else {
                when (coverIndex % 4) {
                    0 -> {
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    palette.primary,
                                    palette.primary.copy(alpha = 0.87f),
                                    palette.secondary.copy(alpha = 0.53f)
                                ),
                                start = Offset.Zero,
                                end = Offset(this.size.width, this.size.height)
                            )
                        )
                        drawCircle(
                            color = palette.secondary,
                            radius = this.size.minDimension * 0.38f,
                            center = Offset(this.size.width * 0.74f, this.size.height * 0.78f)
                        )
                        drawCircle(
                            color = palette.highlight,
                            radius = this.size.minDimension * 0.15f,
                            center = Offset(this.size.width * 0.28f, this.size.height * 0.30f)
                        )
                    }

                    1 -> {
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(palette.secondary, palette.primary),
                                start = Offset(this.size.width * 0.35f, 0f),
                                end = Offset(this.size.width * 0.65f, this.size.height)
                            )
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(palette.highlight.copy(alpha = 0.67f), Color.Transparent),
                                center = Offset(this.size.width * 0.70f, this.size.height * 0.30f),
                                radius = this.size.minDimension * 0.45f
                            ),
                            radius = this.size.minDimension * 0.45f,
                            center = Offset(this.size.width * 0.70f, this.size.height * 0.30f)
                        )
                        rotate(degrees = 25f) {
                            val step = this.size.minDimension * 0.22f
                            var x = -this.size.width
                            while (x < this.size.width * 2f) {
                                drawRect(
                                    color = Color.White.copy(alpha = 0.07f),
                                    topLeft = Offset(x, -this.size.height),
                                    size = Size(step * 0.48f, this.size.height * 3f)
                                )
                                x += step
                            }
                        }
                    }

                    2 -> {
                        drawRect(color = palette.primary)
                        drawRect(
                            color = palette.secondary,
                            topLeft = Offset(0f, this.size.height * 0.60f),
                            size = Size(this.size.width, this.size.height * 0.40f)
                        )
                        drawCircle(
                            color = palette.highlight,
                            radius = this.size.minDimension * 0.21f,
                            center = Offset(this.size.width * 0.50f, this.size.height * 0.60f)
                        )
                    }

                    else -> {
                        drawRect(color = palette.primary)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(palette.highlight, Color.Transparent),
                                center = Offset(this.size.width * 0.18f, this.size.height * 0.22f),
                                radius = this.size.minDimension * 0.55f
                            ),
                            radius = this.size.minDimension * 0.55f,
                            center = Offset(this.size.width * 0.18f, this.size.height * 0.22f)
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(palette.secondary, Color.Transparent),
                                center = Offset(this.size.width * 0.82f, this.size.height * 0.80f),
                                radius = this.size.minDimension * 0.60f
                            ),
                            radius = this.size.minDimension * 0.60f,
                            center = Offset(this.size.width * 0.82f, this.size.height * 0.80f)
                        )
                    }
                }
            }
        }

        if (coverIndex < 0 && showHeartOnNegative) {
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
                .clip(RoundedCornerShape(2.dp))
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
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    val shape = RoundedCornerShape(3.dp)
    val bgColor = if (quality.isHighlighted) palette.inkPrimary else Color.Transparent
    val borderColor = if (quality.isHighlighted) palette.inkPrimary else palette.inkPlaceholder
    val textColor = if (quality.isHighlighted) palette.surface else palette.inkMuted

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(width = 1.dp, color = borderColor, shape = shape)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = quality.label,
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
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) palette.inkPrimary else palette.surface,
                animationSpec = tween(durationMillis = 200, easing = MotionSpecs.EmphasizedEasing),
                label = "chipBg"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) palette.surface else palette.inkSecondary,
                animationSpec = tween(durationMillis = 200, easing = MotionSpecs.EmphasizedEasing),
                label = "chipText"
            )
            val countColor by animateColorAsState(
                targetValue = if (isSelected) palette.surface.copy(alpha = 0.65f) else palette.inkSubtle,
                animationSpec = tween(durationMillis = 200, easing = MotionSpecs.EmphasizedEasing),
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
 * Three-bar animated equalizer indicator. Settles smoothly when [isPlaying] is false.
 */
@Composable
fun LiveEqualizerBars(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    color: Color = CrTheme.palette.accent
) {
    val transition = rememberInfiniteTransition(label = "eqTransition")
    val bar1Anim by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 480, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eqBar1"
    )
    val bar2Anim by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 410, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eqBar2"
    )
    val bar3Anim by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 540, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eqBar3"
    )

    val h1 by animateFloatAsState(
        targetValue = if (isPlaying) bar1Anim else 0.35f,
        animationSpec = MotionSpecs.SnappySpring,
        label = "eqH1"
    )
    val h2 by animateFloatAsState(
        targetValue = if (isPlaying) bar2Anim else 0.55f,
        animationSpec = MotionSpecs.SnappySpring,
        label = "eqH2"
    )
    val h3 by animateFloatAsState(
        targetValue = if (isPlaying) bar3Anim else 0.28f,
        animationSpec = MotionSpecs.SnappySpring,
        label = "eqH3"
    )

    Row(
        modifier = modifier.height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        listOf(h1, h2, h3).forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(fraction.coerceIn(0.2f, 1f))
                    .clip(RoundedCornerShape(1.dp))
                    .background(color)
            )
        }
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
    onMoreClick: (() -> Unit)? = null
) {
    val palette = CrTheme.palette
    val isLifted = isCurrent && liftWhenCurrent
    val horizontalMargin = if (isLifted) 8.dp else 0.dp
    val verticalMargin = if (isLifted) 4.dp else 0.dp
    val innerHorizontal = if (isLifted) 10.dp else 16.dp
    val titleColor by animateColorAsState(
        targetValue = if (isCurrent) palette.accent else palette.inkPrimary,
        animationSpec = tween(durationMillis = 200),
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
                isPlaying = isPlaying
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            if (!highlightQuery.isNullOrBlank()) {
                Text(
                    text = buildHighlightedText(song.title, highlightQuery, palette.inkPrimary),
                    color = if (isCurrent) palette.accent else palette.inkSecondary,
                    fontSize = 14.5.sp,
                    lineHeight = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = song.title,
                    style = CrTextStyles.Body,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QualityTag(quality = song.quality)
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
                text = MockCloudRepository.formatDuration(song.durationSec),
                fontSize = 12.sp,
                color = palette.inkSubtle
            )
        }

        if (showDragGrip) {
            Icon(
                imageVector = Icons.Rounded.DragIndicator,
                contentDescription = null,
                tint = palette.inkPlaceholder,
                modifier = Modifier.size(18.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CrShapes.xs)
                    .elasticClickable(pressScale = 0.90f, onClick = { onMoreClick?.invoke() ?: onClick() }),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "More options",
                    tint = palette.inkSubtle,
                    modifier = Modifier.size(18.dp)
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
            elevation = CrElevationLevel.E2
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
    val trackColor by animateColorAsState(
        targetValue = if (checked) palette.inkPrimary else palette.inkBorder,
        animationSpec = tween(durationMillis = 200),
        label = "switchTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 19.dp else 3.dp,
        animationSpec = MotionSpecs.ElasticDpSpring,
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
    val safeIndex = selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))
    val padding = if (compact) 2.dp else 3.dp
    val horizontalOptionPadding = if (compact) 8.dp else 10.dp
    val verticalOptionPadding = if (compact) 4.dp else 6.dp

    BoxWithConstraints(
        modifier = modifier
            .clip(if (compact) CrShapes.xs else CrShapes.sm)
            .background(palette.canvas)
            .padding(padding)
    ) {
        if (options.isNotEmpty()) {
            val segmentWidth = maxWidth / options.size
            val indicatorOffset by animateDpAsState(
                targetValue = segmentWidth * safeIndex,
                animationSpec = MotionSpecs.ElasticDpSpring,
                label = "segOffset"
            )
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(segmentWidth)
                    .matchParentSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .crShadow(CrElevationLevel.E1, CrShapes.xs)
                        .clip(CrShapes.xs)
                        .background(palette.surface)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, label ->
                val isSelected = index == safeIndex
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) palette.inkPrimary else palette.inkMuted,
                    animationSpec = tween(durationMillis = 180),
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
}

/**
 * Elevated e3 floating mini-player bar with elastic press and animated coral progress line.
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
    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220, easing = LinearEasing),
        label = "miniPlayerProgress"
    )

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
                elevation = CrElevationLevel.E1
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    fontSize = 13.5.sp,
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
                        (fadeIn(tween(150)) + scaleIn(initialScale = 0.8f, animationSpec = MotionSpecs.SnappySpring))
                            .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.8f))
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

        // Thin 2.dp accent progress track along the bottom edge
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(2.dp)
                .background(palette.line)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedProgress)
                    .fillMaxHeight()
                    .background(palette.accent)
            )
        }
    }
}

private data class NavTabItem(
    val destination: AppDestination,
    val label: String,
    val icon: ImageVector
)

private val BottomNavTabs = listOf(
    NavTabItem(AppDestination.HOME, "Home", Icons.Rounded.Home),
    NavTabItem(AppDestination.SEARCH, "Search", Icons.Rounded.Search),
    NavTabItem(AppDestination.LIBRARY, "Library", Icons.Rounded.LibraryMusic),
    NavTabItem(AppDestination.ME, "Me", Icons.Rounded.Person)
)

/**
 * 4-tab bottom navigation bar with spring pill indicator and elastic icon bounce.
 */
@Composable
fun BottomNavBar(
    currentDestination: AppDestination,
    onSelectDestination: (AppDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CrTheme.palette
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.navBackground)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(thickness = 1.dp, color = palette.line)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomNavTabs.forEach { tab ->
                val isSelected = currentDestination == tab.destination
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) palette.inkPrimary else palette.inkSubtle,
                    animationSpec = tween(durationMillis = 180),
                    label = "navLabelColor"
                )
                val pillColor by animateColorAsState(
                    targetValue = if (isSelected) palette.navIndicator else Color.Transparent,
                    animationSpec = tween(durationMillis = 200),
                    label = "navPillBg"
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .elasticClickable(pressScale = 0.92f, onClick = { onSelectDestination(tab.destination) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 52.dp, height = 28.dp)
                            .elasticScale(
                                active = isSelected,
                                activeScale = 1.0f,
                                inactiveScale = 0.94f,
                                spec = MotionSpecs.SnappySpring
                            )
                            .clip(CrShapes.sm)
                            .background(pillColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = labelColor,
                            modifier = Modifier
                                .size(22.dp)
                                .elasticScale(
                                    active = isSelected,
                                    activeScale = 1.06f,
                                    inactiveScale = 1.0f,
                                    spec = MotionSpecs.ElasticSpring
                                )
                        )
                    }
                    Text(
                        text = tab.label,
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
