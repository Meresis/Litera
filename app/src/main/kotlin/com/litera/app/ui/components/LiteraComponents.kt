package com.litera.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.StarHalf
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import com.litera.app.R
import com.litera.app.ui.i18n.localizedBadgeLabel
import com.litera.app.ui.i18n.localizedLabel
import com.litera.app.ui.i18n.localizedShortLabel
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.ui.theme.LocalLiteraDisplayFont
import com.litera.app.ui.theme.LocalLiteraExtraColors
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiteraTopAppBar(
    subtitle: String? = null,
    onNavigateBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onBackground
        ),
        navigationIcon = {
            if (onNavigateBack != null) {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back)
                    )
                }
            }
        },
        title = {
            Column {
                Text(
                    text = stringResource(R.string.app_name),
                    fontFamily = LocalLiteraDisplayFont.current,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        actions = actions
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiteraSectionTopBar(
    title: String,
    subtitle: String? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        scrollBehavior = scrollBehavior,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            scrolledContainerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface
        ),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        actions = actions
    )
}

@Composable
fun AdaptiveCoverBox(
    book: Book,
    width: Dp,
    cornerRadius: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    val height = if (book.category == BookCategory.AUDIOBOOK) width else width * 1.5f
    BookCoverImage(
        title = book.title,
        coverUrl = book.coverUrl,
        localCoverPath = book.localCoverPath,
        cornerRadius = cornerRadius,
        modifier = modifier
            .size(width = width, height = height)
    )
}

@Composable
fun BookCoverImage(
    title: String,
    coverUrl: String?,
    localCoverPath: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp
) {
    val context = LocalContext.current
    val modelData: Any? = when {
        !localCoverPath.isNullOrBlank() && File(localCoverPath).exists() -> File(localCoverPath)
        !coverUrl.isNullOrBlank() -> coverUrl
        else -> null
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (modelData != null) {
            val cacheKey = if (modelData is File) "${modelData.absolutePath}_${modelData.lastModified()}" else null
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(modelData)
                    .apply {
                        if (cacheKey != null) {
                            memoryCacheKey(cacheKey)
                            diskCacheKey(cacheKey)
                        }
                    }
                    .crossfade(true)
                    .build(),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = { CoverFallback(title = title) },
                loading = { CoverFallback(title = title) }
            )
        } else {
            CoverFallback(title = title)
        }
    }
}

@Composable
private fun CoverFallback(title: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(8.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
            modifier = Modifier.size(26.dp)
        )
        Text(
            text = title.ifBlank { "Litera" },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
fun StarRatingBar(
    rating: Float,
    modifier: Modifier = Modifier,
    starSize: Dp = 22.dp,
    onRatingChanged: ((Float) -> Unit)? = null
) {
    val starColor = LocalLiteraExtraColors.current.starColor

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 1..5) {
            val icon = when {
                rating >= i -> Icons.Rounded.Star
                rating >= i - 0.5f -> Icons.AutoMirrored.Rounded.StarHalf
                else -> Icons.Rounded.StarBorder
            }
            Box(
                modifier = Modifier
                    .size(starSize + 4.dp)
                    .clip(CircleShape)
                    .then(
                        if (onRatingChanged != null) {
                            Modifier.clickable {
                                val full = i.toFloat()
                                val half = i - 0.5f
                                val next = when {
                                    rating == full -> half
                                    rating == half -> (i - 1).toFloat()
                                    else -> full
                                }
                                onRatingChanged(next.coerceIn(0f, 5f))
                            }
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = stringResource(R.string.label_star_rating_cd, i),
                    tint = starColor,
                    modifier = Modifier.size(starSize)
                )
            }
        }
    }
}

@Composable
fun PillBadge(
    text: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun ReadingStatusBadge(status: ReadingStatus) {
    val extra = LocalLiteraExtraColors.current
    val (bg, fg) = when (status) {
        ReadingStatus.READ -> extra.readStatusBg to extra.readStatusFg
        ReadingStatus.READING -> extra.readingStatusBg to extra.readingStatusFg
        ReadingStatus.TO_READ -> extra.toReadStatusBg to extra.toReadStatusFg
        ReadingStatus.WISHLIST -> extra.toReadStatusBg to MaterialTheme.colorScheme.onSurfaceVariant
        ReadingStatus.ABANDONED -> extra.toReadStatusBg to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val label = status.localizedBadgeLabel()
    PillBadge(text = label, containerColor = bg, contentColor = fg)
}

@Composable
fun FormatBadge(text: String) {
    val extra = LocalLiteraExtraColors.current
    PillBadge(
        text = text,
        containerColor = extra.formatBadgeBg,
        contentColor = extra.formatBadgeFg
    )
}

@Composable
fun MediaTypeBadge(mediaType: MediaType, formatLabel: String) {
    FormatBadge(text = formatLabel)
}

@Composable
fun BookCategoryBadge(
    category: BookCategory,
    durationLabel: String? = null,
    modifier: Modifier = Modifier
) {
    val extra = LocalLiteraExtraColors.current
    val (bg, fg, icon) = when (category) {
        BookCategory.BOOK -> Triple(
            extra.formatBadgeBg,
            extra.formatBadgeFg,
            Icons.AutoMirrored.Rounded.MenuBook
        )
        BookCategory.COMIC -> Triple(
            extra.formatBadgeBg,
            extra.formatBadgeFg,
            Icons.Rounded.ChatBubbleOutline
        )
        BookCategory.AUDIOBOOK -> Triple(
            extra.formatBadgeBg,
            extra.formatBadgeFg,
            Icons.Rounded.Headphones
        )
    }
    val text = when {
        category == BookCategory.AUDIOBOOK && !durationLabel.isNullOrBlank() ->
            stringResource(R.string.label_audio_with_duration, durationLabel)
        else -> category.localizedShortLabel()
    }
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(50)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaCategorySegmentedBar(
    selected: BookCategory?,
    onSelect: (BookCategory?) -> Unit,
    modifier: Modifier = Modifier
) {
    val options: List<Pair<BookCategory?, String>> = listOf(
        null to stringResource(R.string.category_all),
        BookCategory.BOOK to BookCategory.BOOK.localizedShortLabel(),
        BookCategory.COMIC to BookCategory.COMIC.localizedShortLabel(),
        BookCategory.AUDIOBOOK to BookCategory.AUDIOBOOK.localizedShortLabel()
    )
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        options.forEachIndexed { index, (cat, label) ->
            val icon = when (cat) {
                null -> Icons.AutoMirrored.Rounded.LibraryBooks
                BookCategory.BOOK -> Icons.AutoMirrored.Rounded.MenuBook
                BookCategory.COMIC -> Icons.Rounded.ChatBubbleOutline
                BookCategory.AUDIOBOOK -> Icons.Rounded.Headphones
            }
            SegmentedButton(
                selected = selected == cat,
                onClick = { onSelect(cat) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                icon = {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                }
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun AudiobookshelfBadge(
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(50)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Headphones,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = "Audiobookshelf",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1
            )
        }
    }
}

@Composable
fun AudiobookProgressSection(
    progressPercent: Float,
    remainingLabel: String?,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val clamped = progressPercent.coerceIn(0f, 100f)
    val pctInt = kotlin.math.round(clamped).toInt()
    val label = if (!remainingLabel.isNullOrBlank()) {
        stringResource(R.string.label_audiobook_progress_remaining, pctInt, remainingLabel)
    } else {
        stringResource(R.string.label_audiobook_progress_pct, pctInt)
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)
    ) {
        LinearProgressIndicator(
            progress = { (clamped / 100f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 4.dp else 6.dp)
                .clip(RoundedCornerShape(50))
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
