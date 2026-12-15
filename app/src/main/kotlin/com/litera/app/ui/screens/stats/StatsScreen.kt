package com.litera.app.ui.screens.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.litera.app.domain.model.CategoryStat
import com.litera.app.domain.model.LibraryStats
import com.litera.app.domain.model.MonthlyReadStat
import com.litera.app.domain.repository.BookRepository
import com.litera.app.domain.util.LibraryAnalytics
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.ui.components.LiteraSectionTopBar
import com.litera.app.ui.theme.LocalLiteraDisplayFont
import com.litera.app.ui.theme.LocalLiteraExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.text.NumberFormat
import java.util.Locale
import javax.inject.Inject

data class StatsUiState(
    val isLoading: Boolean = true,
    val stats: LibraryStats = LibraryStats()
)

@HiltViewModel
class StatsViewModel @Inject constructor(
    bookRepository: BookRepository
) : ViewModel() {

    // Calcul asynchrone sur Dispatchers.Default + mise en cache tant que la bibliothèque ne change pas
    val uiState: StateFlow<StatsUiState> = bookRepository.observeAllBooks()
        .distinctUntilChanged()
        .map { books ->
            StatsUiState(
                isLoading = false,
                stats = LibraryAnalytics.computeStats(books)
            )
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, StatsUiState(isLoading = true))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    viewModel: StatsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val stats = uiState.stats
    val currency = remember { NumberFormat.getCurrencyInstance(Locale.FRANCE) }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val listState = rememberLazyListState()

    val formattedFinance = remember(
        stats.totalPublisherValue,
        stats.totalPurchaseSpent,
        stats.totalSavings,
        stats.totalEstimatedResale
    ) {
        FinanceFormattedValues(
            publisher = currency.format(stats.totalPublisherValue),
            spent = currency.format(stats.totalPurchaseSpent),
            savings = currency.format(stats.totalSavings),
            resale = currency.format(stats.totalEstimatedResale)
        )
    }

    val listeningLabel = remember(stats.totalListeningMinutes) {
        SagaNameNormalizer.formatDurationMinutes(stats.totalListeningMinutes)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LiteraSectionTopBar(
                title = "Statistiques",
                subtitle = "Tableau de bord lecture & patrimoine",
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                item(key = "kpi_row_1") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            title = "Total livres",
                            value = "${stats.totalBooks}",
                            subtitle = "${stats.physicalCount} phys. • ${stats.digitalCount} num.",
                            modifier = Modifier.weight(1f)
                        )
                        KpiCard(
                            title = "Lus cette année",
                            value = "${stats.readThisYearCount}",
                            subtitle = "${stats.readCount} lus au total",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                item(key = "kpi_row_2") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            title = "Pile à Lire (PAL)",
                            value = "${stats.toReadCount}",
                            subtitle = "${stats.readingCount} en cours • ${stats.wishlistCount} envies",
                            modifier = Modifier.weight(1f)
                        )
                        KpiCard(
                            title = "Note moyenne",
                            value = if (stats.averageRating > 0f) {
                                String.format(Locale.FRANCE, "%.1f ★", stats.averageRating)
                            } else {
                                "—"
                            },
                            subtitle = if (stats.ratedCount > 0) {
                                "${stats.ratedCount} livre${if (stats.ratedCount > 1) "s" else ""} noté${if (stats.ratedCount > 1) "s" else ""}"
                            } else {
                                "Aucune note"
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (stats.lentCount > 0) {
                    item(key = "kpi_lent") {
                        KpiCard(
                            title = "Livres prêtés",
                            value = "${stats.lentCount}",
                            subtitle = "Actuellement en prêt",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                item(key = "finance") {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Bilan financier de la bibliothèque",
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = LocalLiteraDisplayFont.current
                            )
                            FinanceRow("Valeur à neuf totale", formattedFinance.publisher)
                            FinanceRow("Coût réel payé", formattedFinance.spent)
                            FinanceRow(
                                "Économies réalisées (occasion & cadeaux)",
                                formattedFinance.savings,
                                highlightColor = LocalLiteraExtraColors.current.readStatusFg
                            )
                            FinanceRow(
                                "Valeur estimée à la revente",
                                formattedFinance.resale,
                                highlightColor = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                item(key = "monthly_pace") {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("Rythme de lecture (12 derniers mois)", style = MaterialTheme.typography.titleMedium)
                            MonthlyReadingBarChart(data = stats.monthlyReadingPace)
                        }
                    }
                }

                if (stats.mediaCategoryDistribution.isNotEmpty() || stats.totalListeningMinutes > 0) {
                    item(key = "media_donut") {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Types de médias", style = MaterialTheme.typography.titleMedium)
                                    listeningLabel?.let { listenStr ->
                                        Text(
                                            text = "Écoute : $listenStr",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                if (stats.mediaCategoryDistribution.isNotEmpty()) {
                                    DonutBreakdownChart(stats = stats.mediaCategoryDistribution)
                                } else {
                                    Text(
                                        text = "${stats.novelCount} romans • ${stats.comicCount} BD • ${stats.audiobookCount} audio",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (stats.genreDistribution.isNotEmpty()) {
                    item(key = "genre_donut") {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("Répartition par genre", style = MaterialTheme.typography.titleMedium)
                                DonutBreakdownChart(stats = stats.genreDistribution)
                            }
                        }
                    }
                }

                if (stats.formatDistribution.isNotEmpty()) {
                    item(key = "format_breakdown") {
                        HorizontalBreakdownCard(
                            title = "Répartition par format",
                            items = stats.formatDistribution
                        )
                    }
                }

                if (stats.sourceDistribution.isNotEmpty()) {
                    item(key = "source_breakdown") {
                        HorizontalBreakdownCard(
                            title = "Sources",
                            items = stats.sourceDistribution
                        )
                    }
                }
            }
        }
    }
}

private data class FinanceFormattedValues(
    val publisher: String,
    val spent: String,
    val savings: String,
    val resale: String
)

private data class DonutSlice(
    val label: String,
    val count: Int,
    val pct: Int,
    val startAngle: Float,
    val sweepAngle: Float,
    val color: Color
)

@Composable
private fun HorizontalBreakdownCard(
    title: String,
    items: List<CategoryStat>
) {
    val palette = LocalLiteraExtraColors.current.chartPalette
    val maxCount = remember(items) { (items.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1) }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            items.forEachIndexed { idx, item ->
                val accent = palette[idx % palette.size]
                val fraction = (item.count.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(item.label, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "${item.count}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                RoundedCornerShape(50)
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .height(8.dp)
                                .background(accent, RoundedCornerShape(50))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = LocalLiteraDisplayFont.current,
                color = MaterialTheme.colorScheme.primary
            )
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FinanceRow(
    label: String,
    value: String,
    highlightColor: Color? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = highlightColor ?: MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun MonthlyReadingBarChart(data: List<MonthlyReadStat>) {
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val maxVal = remember(data) { (data.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1) }
    val ratios = remember(data, maxVal) { data.map { it.count.toFloat() / maxVal.toFloat() } }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            data.forEach { item ->
                Text(
                    text = if (item.count > 0) "${item.count}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
        ) {
            val count = ratios.size.coerceAtLeast(1)
            val slotWidth = size.width / count
            val barWidth = (slotWidth * 0.55f).coerceAtLeast(6f)
            val corner = CornerRadius(10f, 10f)

            for (idx in ratios.indices) {
                val x = idx * slotWidth + (slotWidth - barWidth) / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(x, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = corner
                )
                val barHeight = ratios[idx] * size.height
                if (barHeight > 0f) {
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, size.height - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = corner
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            data.forEach { item ->
                Text(
                    text = item.monthLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun DonutBreakdownChart(stats: List<CategoryStat>) {
    val palette = LocalLiteraExtraColors.current.chartPalette
    val computed = remember(stats, palette) {
        val total = stats.sumOf { it.count }.coerceAtLeast(1)
        var angle = -90f
        val slices = stats.mapIndexed { idx, item ->
            val sweep = (item.count.toFloat() / total.toFloat()) * 360f
            val slice = DonutSlice(
                label = item.label,
                count = item.count,
                pct = ((item.count * 100f) / total.toFloat()).toInt(),
                startAngle = angle,
                sweepAngle = (sweep - 2f).coerceAtLeast(1f),
                color = palette[idx % palette.size]
            )
            angle += sweep
            slice
        }
        val dominantPct = slices.maxOfOrNull { it.pct } ?: 0
        Triple(total, dominantPct, slices)
    }
    val (total, dominantPct, slices) = computed

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(120.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = Stroke(width = 22f, cap = StrokeCap.Round)
                for (slice in slices) {
                    drawArc(
                        color = slice.color,
                        startAngle = slice.startAngle,
                        sweepAngle = slice.sweepAngle,
                        useCenter = false,
                        style = stroke
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$total",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (slices.size > 1) {
                    Text(
                        text = "$dominantPct %",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            slices.forEach { slice ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(slice.color, CircleShape)
                    )
                    Text(
                        text = "${slice.label} (${slice.count} • ${slice.pct}%)",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
