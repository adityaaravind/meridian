package com.noop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * A ruler you slide under a fixed lime mark. It holds [count] positions and settles on one, with a small
 * tap felt at each step. Screen readers get it as an adjustable value named [name], read out as [spoken].
 */
@Composable
fun RulerPicker(
    index: Int, count: Int, onIndex: (Int) -> Unit, name: String, spoken: String,
    modifier: Modifier = Modifier, longEvery: Int = 10, stepWidth: Dp = 9.dp,
) {
    val position = remember { Animatable(index.toFloat()) }
    var settled by remember { mutableIntStateOf(index) }
    val report by rememberUpdatedState(onIndex)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val stepPx = with(LocalDensity.current) { stepWidth.toPx() }
    val ink = Palette.textPrimary
    position.updateBounds(0f, (count - 1).toFloat())
    LaunchedEffect(index) { if (index != settled) { settled = index; position.snapTo(index.toFloat()) } }
    fun follow() {
        val now = position.value.roundToInt()
        if (now != settled) {
            settled = now
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            report(now)
        }
    }
    Canvas(
        modifier.fillMaxWidth().height(58.dp)
            .draggable(
                rememberDraggableState { d -> scope.launch { position.snapTo(position.value - d / stepPx); follow() } },
                Orientation.Horizontal,
                onDragStarted = { position.stop() },
                onDragStopped = { velocity ->
                    position.animateDecay(-velocity / stepPx, exponentialDecay(1.6f)) { follow() }
                    position.animateTo(position.value.roundToInt().toFloat(), spring(stiffness = 500f)) { follow() }
                },
            )
            .semantics {
                contentDescription = name
                stateDescription = spoken
                progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..(count - 1).toFloat(), (count - 2).coerceAtLeast(0))
                setProgress { target -> report(target.roundToInt().coerceIn(0, count - 1)); true }
            },
    ) {
        val cx = size.width / 2
        val floor = size.height - 14 * density
        val reach = (cx / stepPx).toInt() + 1
        val now = position.value
        for (i in (now - reach).toInt().coerceAtLeast(0)..(now + reach).toInt().coerceAtMost(count - 1)) {
            val away = i - now
            val x = cx + away * stepPx
            val near = (1f - abs(away) / 5f).coerceAtLeast(0f)
            val h = (if (i % longEvery == 0) 24f else 14f) * density + near * near * 12f * density
            val edge = (1f - abs(x - cx) / cx).coerceIn(0f, 1f)
            drawRoundRect(ink, Offset(x - density, floor - h), Size(2f * density, h), CornerRadius(density), alpha = (0.35f + 0.65f * near) * edge)
        }
        drawRoundRect(Aura.Lime, Offset(cx - 1.8f * density, floor - 40 * density), Size(3.6f * density, 40 * density), CornerRadius(1.8f * density))
        triangle(cx, floor + 4 * density, Aura.Lime)
    }
}

/** A row of choices with a coloured glass bead that slides to the chosen one. Every option is the same width. */
@Composable
fun <T> BeadChoice(items: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier, tint: Color = LocalGroup.current.tint, height: Dp = 48.dp) {
    val shape = RoundedCornerShape(50)
    val ink = Palette.textPrimary
    BoxWithConstraints(modifier.height(height).clip(shape).background(ink.copy(alpha = 0.09f)).padding(4.dp).selectableGroup()) {
        val slot = maxWidth / items.size
        val at = items.indexOf(selected).coerceAtLeast(0)
        val x by animateDpAsState(slot * at, spring(dampingRatio = 0.75f, stiffness = 420f), label = "bead")
        Box(Modifier.offset(x = x).width(slot).fillMaxHeight().bead(tint))
        Row {
            items.forEach { item ->
                val on = item == selected
                Box(
                    Modifier.width(slot).fillMaxHeight().clip(shape)
                        .selectable(on, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.RadioButton) { onSelect(item) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label(item), style = NoopType.subhead, color = if (on) Color.White else ink.copy(alpha = 0.6f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

/** The lit glass bead behind a chosen option. */
fun Modifier.bead(tint: Color): Modifier {
    val shape = RoundedCornerShape(50)
    fun shade(k: Float) = Color(tint.red * k, tint.green * k, tint.blue * k)
    return clip(shape).background(Brush.verticalGradient(listOf(shade(1f), shade(0.55f), shade(0.32f))))
        .matteLip(shape)
}

/** An on/off pill: the bead sits left when off, right when on, with the word beside it. */
@Composable
fun BeadSwitch(on: Boolean, label: String, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val x by animateDpAsState(if (on) 26.dp else 0.dp, tween(260), label = "switch")
    val ink = if (Palette.isLight) Palette.textPrimary else Color.White
    Box(
        modifier.size(width = 62.dp, height = 36.dp).clip(CircleShape)
            .background(ink.copy(alpha = if (!on) 0.10f else if (Palette.isLight) 0.85f else 0.30f))
            .selectable(on, enabled = enabled, role = Role.Switch) { onChange(!on) }
            .semantics { contentDescription = label }.padding(4.dp),
    ) { Box(Modifier.offset(x = x).size(28.dp).background(if (on) Color.White else ink.copy(alpha = 0.55f), CircleShape)) }
}

/** The main action of a page: one solid button, its icon and its name side by side in the middle. */
@Composable
fun AuraCta(text: String, modifier: Modifier = Modifier, icon: ImageVector = Icons.AutoMirrored.Filled.ArrowForward, enabled: Boolean = true, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val fill = if (Palette.isLight) Palette.textPrimary else Color.White
    val ink = if (Palette.isLight) Color.White else Color.Black
    Row(
        modifier.liquidPress(press).heightIn(min = 60.dp).clip(Squircle(24.dp)).background(if (enabled) fill else fill.copy(alpha = 0.35f))
            .clickable(press, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(24.dp))
        AutoSizeValue(text, style = NoopType.headline, color = ink, textAlign = TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
    }
}
