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
    val latest = result.points.lastOrNull()

    val subtitle = when (result.state) {
        TrainingLoadEngine.State.ESTABLISHED -> stringResource(R.string.trends_tl_established)
        TrainingLoadEngine.State.BUILDING ->
            stringResource(R.string.trends_tl_building, result.contiguousDays, TrainingLoadEngine.standard.establishedDays)
        TrainingLoadEngine.State.UNAVAILABLE -> stringResource(R.string.trends_tl_unavailable)
    }

    NoopCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(Metrics.space12)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.trends_training_load), style = AuraType.cardTitle, color = Palette.textPrimary)
                    Text(subtitle, style = NoopType.footnote, color = Palette.textTertiary)
                }
                if (latest != null) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(signed(latest.balance), style = AuraType.dot(34f), color = Palette.textPrimary, maxLines = 1)
                        Text(stringResource(R.string.trends_tl_form), style = NoopType.footnote, color = Palette.textSecondary)
                    }
                }
            }

            if (!result.isAvailable) {
                Text(
                    stringResource(
                        R.string.trends_tl_needs,
                        TrainingLoadEngine.standard.minimumDays,
                        result.contiguousDays,
                    ),
                    style = NoopType.body,
                    color = Palette.textTertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = Metrics.space12),
                )
            } else {
                val top = max(latest!!.chronicLoad, latest.acuteLoad).coerceAtLeast(1.0)
                LoadRow(stringResource(R.string.trends_tl_legend_ctl), latest.chronicLoad, top, Palette.gold)
                LoadRow(stringResource(R.string.trends_tl_legend_atl), latest.acuteLoad, top, Palette.metricAmber)
            }
        }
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
