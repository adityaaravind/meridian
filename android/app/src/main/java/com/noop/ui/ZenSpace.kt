package com.noop.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.noop.R
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The Zen space: colour to stir with the fingers, laid over whatever is on screen. It is no page. It grows out
 * of the thing that was touched, leaves the page and any sound under it as they are, and shrinks back into it.
 */
object Zen {
    /** What it grows out of. Null while it is closed. */
    internal var from by mutableStateOf<Rect?>(null)
        private set

    /** True while it hides everything else, so nothing behind it needs drawing. */
    internal var covers by mutableStateOf(false)

    fun open(from: Rect?) { this.from = from ?: Rect.Zero }
    internal fun closed() { from = null; covers = false }
}

/** The way in, on the Mind page. */
@Composable
internal fun ZenCard() {
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val press = remember { MutableInteractionSource() }
    Column(
        Modifier.fillMaxWidth().trackBounds { bounds = it }.liquidPress(press).aura(Aura.Magenta, radius = Metrics.cardRadius)
            .clickable(press, indication = null, role = Role.Button) { Zen.open(bounds) }
            .heightIn(min = 168.dp).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom),
    ) {
        Text(uiString(R.string.zen_title), style = NoopType.title1, color = Color.White)
        Text(uiString(R.string.zen_about), style = NoopType.subhead, color = Color.White.copy(alpha = 0.85f))
    }
}

/** Sits above the whole app and draws nothing until [Zen.open]. */
@Composable
internal fun ZenSpace() {
    val from = Zen.from ?: return
    val still = rememberPoseStill()
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val grow = remember { Animatable(0f) }
    val veil = remember { Animatable(1f) }
    var running by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf(true) }
    val millis = if (still) 0 else 520

    LaunchedEffect(Unit) { grow.animateTo(1f, tween(millis, easing = ZenEase)); Zen.covers = true; running = true }
    LaunchedEffect(ready) { if (ready) { veil.animateTo(0f, tween(if (still) 0 else 700)); delay(3500); hint = false } }
    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            veil.animateTo(1f, tween(if (still) 0 else 220))
            running = false; Zen.covers = false
            grow.animateTo(0f, tween(millis, easing = ZenEase))
            Zen.closed()
        }
    }
    BackHandler { close() }
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false; Zen.closed() }
    }

    Box(
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) {}.drawBehind {
            if (!running) {
                val at = if (from == Rect.Zero) center else from.center
                val far = maxOf(hypot(at.x, at.y), hypot(size.width - at.x, at.y), hypot(at.x, size.height - at.y), hypot(size.width - at.x, size.height - at.y))
                drawCircle(Color.Black, far * grow.value, Offset(at.x, at.y))
            }
        },
    ) {
        if (!running) return@Box
        if (failed) Box(Modifier.fillMaxSize().auraFlow(Group.Mind.flow))
        else {
            val fluid = remember { FluidView(view.context, still, { ready = true }, { failed = true; ready = true }) }
            val owner = LocalLifecycleOwner.current
            DisposableEffect(owner) {
                val follow = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) fluid.onResume() else if (e == Lifecycle.Event.ON_PAUSE) fluid.onPause() }
                owner.lifecycle.addObserver(follow)
                onDispose { owner.lifecycle.removeObserver(follow) }
            }
            // Strokes start at the edges too, where a swipe would mean Back.
            AndroidView({ fluid }, Modifier.fillMaxSize().systemGestureExclusion())
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = veil.value }.background(Color.Black))
        Box(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp)) {
            RoundButton(Icons.Filled.Close, uiString(R.string.zen_close), Modifier.align(Alignment.TopEnd)) { close() }
            FadeAway(hint, Modifier.align(Alignment.BottomCenter)) {
                Text(uiString(R.string.zen_hint), style = NoopType.headline, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 24.dp))
            }
        }
    }
}

@Composable
private fun FadeAway(shown: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    androidx.compose.animation.AnimatedVisibility(shown, modifier, exit = androidx.compose.animation.fadeOut(tween(1200))) { content() }
}

private val ZenEase = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)
