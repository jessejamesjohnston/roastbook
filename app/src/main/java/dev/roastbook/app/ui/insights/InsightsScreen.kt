package dev.roastbook.app.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.roastbook.app.R
import dev.roastbook.app.ui.components.focusRing
import dev.roastbook.app.ui.settings.SectionLabel
import dev.roastbook.app.ui.theme.RatingStyle
import dev.roastbook.app.ui.theme.RowTitleStyle
import dev.roastbook.app.util.English
import dev.roastbook.app.util.englishPlural
import dev.roastbook.app.util.englishString

/**
 * What the ratings add up to: the clearest favorite in one sentence, then the average score by
 * country, process, roaster and roast level. Choosing one opens the journal on every coffee that
 * shares it, the ones still to rate included ([onShowCoffees]).
 */
@Composable
fun InsightsScreen(onBack: () -> Unit, onShowCoffees: () -> Unit, vm: InsightsViewModel = hiltViewModel()) {
    val state by vm.state.collectAsState()
    InsightsPage(state, onBack) { trait, value -> vm.show(trait, value); onShowCoffees() }
}

@Composable
internal fun InsightsPage(state: InsightsViewModel.Loaded?, onBack: () -> Unit, onShow: (Trait, String) -> Unit) {
    Scaffold(containerColor = MaterialTheme.colorScheme.surface) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val side = if (maxWidth < 600.dp) 16.dp else 24.dp
            // Two cards abreast where each keeps a phone's width, one column otherwise.
            val twoColumns = maxWidth >= 840.dp
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    Modifier.widthIn(max = if (twoColumns) 1120.dp else 720.dp).fillMaxWidth()
                        .padding(horizontal = side).padding(top = 16.dp, bottom = 24.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(modifier = Modifier.focusRing(CircleShape), onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.detail_back))
                        }
                        Text(
                            stringResource(R.string.insights_title), style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(start = 8.dp).semantics { heading() },
                        )
                    }
                    if (state == null) return@Column
                    Spacer(Modifier.height(12.dp))
                    Summary(state.insights)
                    val breakdowns = state.insights?.breakdowns.orEmpty()
                    if (twoColumns) {
                        // Dealt left and right, so the two most telling cards share the first row.
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            for (column in 0..1) Column(Modifier.weight(1f)) {
                                breakdowns.filterIndexed { i, _ -> i % 2 == column }.forEach { BreakdownCard(it, onShow) }
                            }
                        }
                    } else {
                        breakdowns.forEach { BreakdownCard(it, onShow) }
                    }
                }
            }
        }
    }
}

/** The finding in one sentence, with the numbers behind it. */
@Composable
private fun Summary(insights: Insights?) {
    val favorite = insights?.favorite
    val title = when {
        insights == null -> stringResource(R.string.insights_none_title)
        favorite == null -> stringResource(R.string.insights_no_favorite_title)
        else -> englishString(favorite.trait.favoriteLine(), favorite.trait.midSentence(favorite.value.label))
    }
    val body = when {
        insights == null -> stringResource(R.string.insights_none_body)
        favorite == null -> englishString(
            R.string.insights_no_favorite_body, englishPlural(R.plurals.coffees, insights.rated), English.score(insights.average),
        )
        else -> englishString(
            R.string.insights_favorite_body,
            English.score(favorite.value.average), englishPlural(R.plurals.coffees, favorite.value.count), English.score(insights.average),
        )
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.tertiaryContainer)
            .padding(horizontal = 20.dp, vertical = 20.dp).semantics(mergeDescendants = true) {},
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
        if (insights != null && insights.buyAgain > 0) {
            Text(
                englishString(R.string.insights_buy_again, insights.buyAgain, insights.rated),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}

private fun Trait.favoriteLine(): Int = when (this) {
    Trait.ORIGIN -> R.string.insights_favorite_origin
    Trait.PROCESS -> R.string.insights_favorite_process
    Trait.ROASTER -> R.string.insights_favorite_roaster
    Trait.ROAST_LEVEL -> R.string.insights_favorite_roast
}

/** "Washed" is "washed" inside a sentence; a name keeps its capitals ("Swiss Water", a country, a roaster). */
private fun Trait.midSentence(label: String): String = when (this) {
    Trait.ORIGIN, Trait.ROASTER -> label
    Trait.PROCESS -> label.unlessAName()
    // The sentence says "roasts" itself.
    Trait.ROAST_LEVEL -> label.replace(Regex("\\s+roast$", RegexOption.IGNORE_CASE), "").unlessAName()
}

private fun String.unlessAName(): String = if (drop(1).any { it.isUpperCase() || it.isDigit() }) this else replaceFirstChar { it.lowercase() }

private fun Trait.title(): Int = when (this) {
    Trait.ORIGIN -> R.string.field_origin_country
    Trait.PROCESS -> R.string.field_process
    Trait.ROASTER -> R.string.field_roaster
    Trait.ROAST_LEVEL -> R.string.field_roast_level
}

/** One trait: a row per value with its average, then the values tried only once. */
@Composable
private fun BreakdownCard(breakdown: Breakdown, onShow: (Trait, String) -> Unit) {
    SectionLabel(stringResource(breakdown.trait.title()))
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
        // The bar goes under its name where large text or a narrow card leaves it no room beside.
        val stacked = maxWidth / LocalDensity.current.fontScale < 300.dp
        Column {
            breakdown.averages.forEachIndexed { i, value ->
                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                AverageRow(value, stacked) { onShow(breakdown.trait, value.label) }
            }
            if (breakdown.ratedOnce.isNotEmpty()) {
                if (breakdown.averages.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
                Text(
                    englishString(R.string.insights_rated_once, breakdown.ratedOnce.joinToString(", ")),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun AverageRow(value: TraitAverage, stacked: Boolean, onClick: () -> Unit) {
    val count = englishString(R.string.insights_rated, value.count)
    val spoken = englishString(R.string.insights_row_description, value.label, English.score(value.average), count)
    val showLabel = stringResource(R.string.insights_show_coffees)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).focusRing()
            .clickable(onClickLabel = showLabel, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick(showLabel) { onClick(); true }
            }
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(value.label, style = RowTitleStyle, color = MaterialTheme.colorScheme.onSurface)
            Text(count, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (stacked) ScoreBar(value.average, Modifier.padding(top = 6.dp).fillMaxWidth())
        }
        Spacer(Modifier.width(12.dp))
        if (!stacked) {
            ScoreBar(value.average, Modifier.weight(1.1f))
            Spacer(Modifier.width(12.dp))
        }
        // As wide as the widest score, so every bar in the card ends at the same place.
        val measurer = rememberTextMeasurer()
        val widest = remember(measurer) { (0..9).maxOf { measurer.measure("$it.$it", RatingStyle).size.width } }
        Text(
            English.score(value.average), style = RatingStyle, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false,
            textAlign = TextAlign.End, modifier = Modifier.widthIn(min = with(LocalDensity.current) { widest.toDp() }),
        )
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * An average on the scale it was rated on: five cells, one for each dot of a rating, filled up to
 * the score. One color for every bar, since the length alone carries the number.
 */
@Composable
internal fun ScoreBar(score: Float, modifier: Modifier = Modifier) {
    val fill = MaterialTheme.colorScheme.tertiary
    val track = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.20f)
    Row(modifier.height(10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        for (cell in 0 until 5) {
            val shape = when (cell) {
                0 -> RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp)
                4 -> RoundedCornerShape(topEnd = 5.dp, bottomEnd = 5.dp)
                else -> RoundedCornerShape(0.dp)
            }
            Box(Modifier.weight(1f).fillMaxHeight().clip(shape).background(track)) {
                val part = (score - cell).coerceIn(0f, 1f)
                if (part > 0f) Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(fill))
            }
        }
    }
}
