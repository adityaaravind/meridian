package com.noop.ui

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.noop.R

/** What is written on a card: white on a coloured one, the theme's own ink on a quiet one. */
internal fun inkOn(preset: AuraPreset?): Color = if (preset != null) Color.White else Palette.textPrimary

/**
 * The card every page is built from: one corner, one margin, and the whole card is the button. With a [preset]
 * it stands out in that colour, which is the colour of the page it opens; without one it is a quiet card in the
 * colour of the page it is on.
 */
@Composable
internal fun AuraCard(
    preset: AuraPreset? = null, modifier: Modifier = Modifier, onOpen: (() -> Unit)? = null, openLabel: String? = null,
    gap: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val group = LocalGroup.current
    Column(
        modifier.fillMaxWidth().trackBounds { bounds = it }.then(if (onOpen != null) Modifier.liquidPress(press) else Modifier)
            .then(if (preset != null) Modifier.aura(preset, radius = Metrics.cardRadius) else Modifier.frostedCardSurface())
            .then(
                if (onOpen == null) Modifier else Modifier.clickable(press, indication = null, role = Role.Button, onClickLabel = openLabel) {
                    CardMorph.tap(bounds, preset ?: group.hero)
                    onOpen()
                },
            )
            .padding(Metrics.cardPadding),
        verticalArrangement = Arrangement.spacedBy(gap), content = content,
    )
}

/** The top line of a card: its name, and on the right one short fact or an arrow when the card opens a page. */
@Composable
internal fun CardHead(title: String, preset: AuraPreset? = null, trailing: String? = null, arrow: Boolean = false) {
    val ink = inkOn(preset)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = AuraType.cardTitle, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = NoopType.footnote, color = ink.copy(alpha = 0.75f), maxLines = 1)
        if (arrow) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = ink.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
    }
}

/** Half a row: a name, one reading and one line about it. The same height wherever it stands. */
@Composable
internal fun HalfCard(
    title: String, value: String, note: String, modifier: Modifier, preset: AuraPreset? = null, icon: ImageVector? = null,
    art: (DrawScope.() -> Unit)? = null, onOpen: (() -> Unit)? = null,
) {
    val ink = inkOn(preset)
    val press = remember { MutableInteractionSource() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val group = LocalGroup.current
    Column(
        modifier.height(Metrics.halfCardHeight).trackBounds { bounds = it }.then(if (onOpen != null) Modifier.liquidPress(press) else Modifier)
            .then(if (preset != null) Modifier.aura(preset, radius = Metrics.cardRadius) else Modifier.frostedCardSurface())
            .then(if (onOpen == null) Modifier else Modifier.clickable(press, indication = null, role = Role.Button) { CardMorph.tap(bounds, preset ?: group.hero); onOpen() })
            .then(if (art != null) Modifier.drawBehind(art) else Modifier)
            .padding(horizontal = 22.dp, vertical = 20.dp).semantics(mergeDescendants = true) {},
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AutoSizeValue(title, style = AuraType.cardTitle, color = ink, modifier = Modifier.weight(1f))
            if (icon != null) Icon(icon, null, tint = ink.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.weight(1f))
        AutoSizeValue(value, style = AuraType.dot(40f), color = ink, minScale = 0.45f)
        Text(note, style = NoopType.footnote, color = ink.copy(alpha = 0.78f), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Progress as [need] dots, [have] of them lit. */
@Composable
internal fun StepDots(have: Int, need: Int, modifier: Modifier = Modifier, color: Color = Color.White) {
    Canvas(modifier.width((need * 16).dp).height(10.dp)) {
        for (i in 0 until need) drawCircle(
            if (i < have) Aura.Lime else color, (if (i < have) 4.2f else 2.4f) * density, Offset((i * 16 + 8) * density, center.y), alpha = if (i < have) 1f else 0.6f,
        )
    }
}

/** Marks the blurred figures of an [ExampleCard], which its words are meant to lie over. */
internal const val EXAMPLE_TAG = "example"

/**
 * A card that has nothing to show yet still shows what it will be: [content], drawn from made-up numbers, out of
 * focus, under its name and what it still needs. The made-up numbers cannot be read, are never spoken, and take no taps.
 */
@Composable
internal fun ExampleCard(name: String, needs: String, modifier: Modifier = Modifier, steps: Pair<Int, Int>? = null, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().clip(Squircle(Metrics.cardRadius)), contentAlignment = Alignment.Center) {
        Box(
            // Before Android 12 nothing can blur, so the figures are faded until they cannot be read.
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(11.dp, BlurredEdgeTreatment(Squircle(Metrics.cardRadius))) else Modifier.alpha(0.12f))
                .clearAndSetSemantics { testTag = EXAMPLE_TAG }
        ) { content() }
        // Darkest behind the words, so the picture stays visible around them.
        Box(Modifier.matchParentSize().background(Brush.radialGradient(listOf(Color.Black.copy(alpha = if (Palette.isLight) 0.80f else 0.55f), Color.Black.copy(alpha = if (Palette.isLight) 0.62f else 0.10f)))))
        // Lies over the example, so its buttons cannot be pressed.
        Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, indication = null) { }.clearAndSetSemantics { })
        Column(
            Modifier.padding(horizontal = 28.dp, vertical = 20.dp).semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(uiString(R.string.example_tag), style = NoopType.footnote, color = Aura.Lime)
            Text(name, style = NoopType.title2, color = Color.White, textAlign = TextAlign.Center)
            Text(needs, style = NoopType.subhead, color = Color.White.copy(alpha = 0.88f), textAlign = TextAlign.Center)
            if (steps != null) StepDots(steps.first, steps.second, Modifier.padding(top = 4.dp), Color.White)
        }
    }
}
