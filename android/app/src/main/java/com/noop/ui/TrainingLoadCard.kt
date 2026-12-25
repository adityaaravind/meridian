package com.noop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import com.noop.R
import com.noop.analytics.TrainingLoadEngine
import com.noop.data.DailyMetric
import kotlin.math.max

/**
 * Training Load card (CTL / ATL / TSB) — the first UI surface for [TrainingLoadEngine], twin of the
 * Apple `TrainingLoadCard`. Shows chronic load (CTL, 42-day fitness proxy) and acute load (ATL, 7-day
 * fatigue proxy) as two dot rows on ONE shared scale, so the gap between them is the TSB / "form"
 * (CTL − ATL), which is also the headline number.
 *
 * Descriptive only: CTL/ATL/TSB never feed the Charge/Readiness score, and the load is NOOP's daily
 * Effort/strain — not TRIMP. Long-horizon by nature, so it models the full history (not the range
 * window) and shows an honest "needs N more days" state until 14+ contiguous days exist.
 */
@Composable
fun TrainingLoadCard(days: List<DailyMetric>, modifier: Modifier = Modifier) {
    // Model straight from the training-load engine — NOT the paired evaluateWithTrainingLoad, which
    // would also run the full Readiness synthesis this card never uses. DailyMetric.strain is the load.
    val loads = days.map { TrainingLoadEngine.DailyLoad(it.day, it.strain) }
    val result = TrainingLoadEngine.evaluate(loads)
    if (!result.isAvailable) return ExampleCard(
        stringResource(R.string.trends_training_load), stringResource(R.string.tl_need), modifier,
        steps = result.contiguousDays.coerceAtMost(TrainingLoadEngine.standard.minimumDays) to TrainingLoadEngine.standard.minimumDays,
    ) { LoadCard(stringResource(R.string.trends_tl_established), 46.0, 38.0) }
    val subtitle = if (result.state == TrainingLoadEngine.State.ESTABLISHED) stringResource(R.string.trends_tl_established)
    else stringResource(R.string.trends_tl_building, result.contiguousDays, TrainingLoadEngine.standard.establishedDays)
    val latest = result.points.last()
    LoadCard(subtitle, latest.chronicLoad, latest.acuteLoad, modifier)
}

/** Fitness and fatigue on one scale, and the form, which is the gap between them. */
@Composable
private fun LoadCard(subtitle: String, chronic: Double, acute: Double, modifier: Modifier = Modifier) = NoopCard(modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(Metrics.space12)) {
        CardHead(stringResource(R.string.trends_training_load))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(signed(chronic - acute), style = AuraType.dot(44f), color = Palette.textPrimary, maxLines = 1)
            Text(stringResource(R.string.trends_tl_form), style = NoopType.subhead, color = Palette.textSecondary)
        }
        val top = max(chronic, acute).coerceAtLeast(1.0)
        LoadRow(stringResource(R.string.trends_tl_legend_ctl), chronic, top, Palette.gold)
        LoadRow(stringResource(R.string.trends_tl_legend_atl), acute, top, Palette.metricAmber)
        Text(subtitle, style = NoopType.footnote, color = Palette.textSecondary)
    }
}

/** One of the two loads: its number and a row of dots. Both rows share [top], so the gap between them is the form. */
@Composable
private fun LoadRow(label: String, value: Double, top: Double, tint: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(Metrics.space4)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = NoopType.subhead, color = Palette.textSecondary, modifier = Modifier.weight(1f))
            Text(fmt(value), style = NoopType.title2, color = Palette.textPrimary)
        }
        LiquidTube(value / top, tint)
    }
}

private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)
private fun signed(v: Double): String = String.format(java.util.Locale.US, "%+.1f", v)
