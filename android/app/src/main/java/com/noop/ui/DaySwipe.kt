package com.noop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Moves between days with a sideways swipe. [index] counts back from the newest day, so pulling the card
 * to the right brings in the day before. [content] gets the [state] of the day it draws, so the day that
 * is leaving keeps its own numbers. Every screen that uses this also has buttons for the same step.
 */
@Composable
fun <T> DaySwipe(state: T, index: Int, lastIndex: Int, onIndex: (Int) -> Unit, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val pull = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val threshold = with(LocalDensity.current) { 64.dp.toPx() }
    val at by rememberUpdatedState(index)
    val last by rememberUpdatedState(lastIndex)
    AnimatedContent(
        index to state,
        modifier
            .draggable(
                rememberDraggableState { d ->
                    val blocked = pull.value + d > 0 && at >= last || pull.value + d < 0 && at <= 0
                    scope.launch { pull.snapTo(pull.value + d * if (blocked) 0.25f else 0.8f) }
                },
                Orientation.Horizontal,
                onDragStopped = { velocity ->
                    val go = abs(pull.value) > threshold || abs(velocity) > threshold * 10
                    val next = if (pull.value > 0) at + 1 else at - 1
                    if (go && next in 0..last) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onIndex(next)
                    }
                    pull.animateTo(0f, spring(0.8f, 320f))
                },
            )
            .graphicsLayer { translationX = pull.value; rotationZ = pull.value / size.width * 3f },
        transitionSpec = {
            val way = if (targetState.first > initialState.first) -1 else 1
            (slideInHorizontally(spring(0.85f, 260f)) { it * way } + fadeIn(tween(260))) togetherWith
                (slideOutHorizontally(tween(300)) { -it * way } + fadeOut(tween(220))) using
                SizeTransform(clip = false)
        },
        contentKey = { it.first },
    ) { content(it.second) }
}
