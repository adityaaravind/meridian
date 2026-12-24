package com.noop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// MARK: - Fonts

/** Doto is the only face in the app. It is drawn in dots, so weights sit high to stay readable small. */
@OptIn(ExperimentalTextApi::class)
object AuraFonts {
    /** Text. Square dots touch at these weights, which keeps small sizes legible. */
    val ui = FontFamily(listOf(300 to 700, 400 to 800, 500 to 850, 600 to 900, 700 to 900).map { (asked, drawn) -> doto(asked, drawn, 0f) })

    /** Figures. Round dots for scores, square dots for readouts. */
    val dotRound = FontFamily(doto(700, 800, 100f))
    val dotSquare = FontFamily(doto(700, 800, 0f))

    private fun doto(asked: Int, drawn: Int, round: Float) = Font(
        R.font.doto, FontWeight(asked),
        variationSettings = FontVariation.Settings(FontVariation.weight(drawn), FontVariation.Setting("ROND", round)),
    )

    /** The same face for text drawn straight onto a canvas. */
    fun paint(context: android.content.Context, sizePx: Float, color: Color) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        typeface = context.resources.getFont(R.font.doto)
        fontVariationSettings = "'wght' 900, 'ROND' 100"
        textSize = sizePx
        letterSpacing = -0.04f
        this.color = color.toArgb()
    }
}

object AuraType {
    fun dot(size: Float, square: Boolean = false) = TextStyle(
        fontFamily = if (square) AuraFonts.dotSquare else AuraFonts.dotRound,
        fontWeight = FontWeight.Bold, fontSize = size.sp, letterSpacing = (-size * 0.02f).sp,
    )

    val cardTitle = TextStyle(fontFamily = AuraFonts.ui, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, letterSpacing = (-0.6).sp)
    val screenTitle = TextStyle(fontFamily = AuraFonts.ui, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, letterSpacing = (-1.2).sp)
}

// MARK: - Glass chrome

private val lip = listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.04f), Color.White.copy(alpha = 0.02f), Color.White.copy(alpha = 0.15f))

/** The lit edge on its own, for surfaces that bring their own fill. */
fun Modifier.matteLip(shape: Shape): Modifier = border(
    1.dp,
    if (Palette.isLight) Brush.linearGradient(listOf(Palette.hairline, Palette.hairline)) else Brush.linearGradient(lip),
    shape,
)

/** Matte glass fill with a lit edge, for round buttons, pills and the bottom bar. */
fun Modifier.matteGlass(shape: Shape, fill: Color = if (Palette.isLight) Palette.surfaceRaised else Color(0xFF141416)): Modifier =
    clip(shape).background(fill).matteLip(shape)

@Composable
fun RoundButton(icon: ImageVector, description: String?, modifier: Modifier = Modifier, size: Dp = 48.dp, onClick: () -> Unit) {
    Box(
        modifier.size(size).matteGlass(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = Palette.textPrimary, modifier = Modifier.size(size * 0.45f)) }
}

/** Back action for the current screen. Null on the bottom-bar tabs, which have nowhere to go back to. */
val LocalScreenBack = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * The header every screen shares. Pushed screens centre the title between round buttons. Tabs set it
 * large on the left. [subtitle] is not drawn: the cards speak for themselves.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun AuraHeader(title: String?, subtitle: String?, leading: (@Composable () -> Unit)?, trailing: (@Composable () -> Unit)?) {
    val back = LocalScreenBack.current
    val start: (@Composable () -> Unit)? = leading ?: back?.let {
        { RoundButton(Icons.AutoMirrored.Outlined.ArrowBack, uiString(R.string.l10n_onboarding_screen_back_b52b36b7), onClick = it) }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (start != null) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.align(Alignment.CenterStart)) { start() }
                if (title != null) {
                    Text(
                        title, style = if (title.length > 14) AuraType.screenTitle.copy(fontSize = 20.sp) else AuraType.screenTitle, color = Palette.textPrimary, textAlign = TextAlign.Center,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 60.dp).semantics { heading() },
                    )
                }
                if (trailing != null) Box(Modifier.align(Alignment.CenterEnd)) { trailing() }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (title != null) {
                    Text(
                        title, style = AuraType.screenTitle.copy(fontSize = 30.sp), color = Palette.textPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                }
                if (trailing != null) trailing()
            }
        }
    }
}

// MARK: - Dot-matrix drawing

/** A row of dots from [x0] to [x1]. [dot] gives radius (dp), opacity and colour for each index. */
fun DrawScope.dotRail(x0: Float, x1: Float, n: Int, y: (Float) -> Float, dot: (Int) -> Triple<Float, Float, Color>) {
    for (i in 0 until n) {
        val x = x0 + (x1 - x0) * i / (n - 1)
        val (r, a, c) = dot(i)
        if (a > 0f) drawCircle(c, r * density, Offset(x, y(x)), alpha = a)
    }
}

/** Progress as dots: filled up to [fraction], then faint, with a lime marker at the value. */
fun DrawScope.dotProgress(x0: Float, x1: Float, y: Float, n: Int, fraction: Float, color: Color = Color.White, marker: Color? = Aura.Lime) {
    val f = fraction.coerceIn(0f, 1f)
    dotRail(x0, x1, n, { y }) { i -> if (i.toFloat() / (n - 1) <= f) Triple(2.1f, 0.95f, color) else Triple(0.9f, 0.5f, color) }
    if (marker != null) {
        val x = x0 + (x1 - x0) * f
        drawRoundRect(
            marker, Offset(x - 1.7f * density, y - 8 * density), Size(3.4f * density, 16 * density),
            androidx.compose.ui.geometry.CornerRadius(density),
        )
    }
}

fun DrawScope.dottedCircle(center: Offset, radius: Float, alpha: Float, color: Color = Color.White) {
    drawCircle(
        color, radius, center, alpha,
        Stroke(1.1f * density, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 4.2f * density))),
    )
}

data class Tick(val alpha: Float, val color: Color = Color.White, val width: Float = 1.6f, val extra: Float = 0f)

/** [n] radial ticks, starting at the top and going clockwise. A null tick is not drawn. */
fun DrawScope.tickRing(center: Offset, inner: Float, outer: Float, n: Int, tick: (Int) -> Tick?) {
    for (i in 0 until n) {
        val t = tick(i) ?: continue
        val a = -PI / 2 + i.toDouble() / n * 2 * PI
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        val out = outer + t.extra * density
        drawLine(
            t.color, Offset(center.x + c * inner, center.y + s * inner), Offset(center.x + c * out, center.y + s * out),
            t.width * density, StrokeCap.Round, alpha = t.alpha,
        )
    }
}

// MARK: - Heroes

/** Secondary text that stays readable on a coloured hero card. */
val heroText: Color get() = if (Palette.isLight) Palette.textSecondary else Color.White.copy(alpha = 0.78f)

/** The big coloured card at the top of a screen. The light theme keeps its plain frosted surface. */
fun Modifier.heroSurface(preset: AuraPreset, radius: Dp = 52.dp): Modifier = composed {
    val op = CardAppearance.opacity
    if (!Palette.isLight) return@composed aura(preset, radius = radius, alpha = op)
    val shape = RoundedCornerShape(radius)
    clip(shape).background(Palette.heroFill.copy(alpha = Palette.heroFill.alpha * op))
        .border(1.dp, Palette.heroBorder.copy(alpha = Palette.heroBorder.alpha * op), shape)
}

/** A ring of ticks filled to [value] (0..1), with a lime marker at the reading. Null draws it unlit. */
@Composable
fun AuraDial(value: Double?, modifier: Modifier = Modifier, onTap: (() -> Unit)? = null) {
    val f = animatedValue((value ?: 0.0).coerceIn(0.0, 1.0)).toFloat()
    val ink = Palette.textPrimary
    Canvas(modifier.then(if (onTap != null) Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap) else Modifier)) {
        val r = size.minDimension / 2
        val large = r > 60 * density
        val n = if (r > 90 * density) 72 else if (large) 56 else 32
        val w = if (large) 1.7f else 1.3f
        val at = (f * n).roundToInt()
        tickRing(center, r * if (large) 0.85f else 0.72f, r * 0.95f, n) { i ->
            when {
                value != null && f > 0f && i == at % n -> Tick(1f, Aura.Lime, w * 1.7f, if (large) 4f else 1f)
                value != null && i < at -> Tick(0.95f, ink, w)
                else -> Tick(0.26f, ink, w)
            }
        }
        if (large) dottedCircle(center, r * 0.74f, 0.4f, ink)
    }
}

/** [AuraDial] with the reading in dot-matrix figures at its centre. A null [value] shows a dash. */
@Composable
fun DialReading(
    value: Double?, fraction: Double, format: (Double) -> String, diameter: Dp, modifier: Modifier = Modifier,
    unit: String? = null, square: Boolean = false, scale: Float = 0.30f, onTap: (() -> Unit)? = null,
) {
    Box(modifier.size(diameter), contentAlignment = Alignment.Center) {
        AuraDial(if (value == null) null else fraction, Modifier.matchParentSize(), onTap)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (value == null) "—" else format(animatedValue(value)),
                style = if (value == null) NoopType.number(diameter.value * 0.2f) else AuraType.dot(diameter.value * scale, square),
                color = Palette.textPrimary, maxLines = 1, softWrap = false,
            )
            if (unit != null) Text(unit, style = if (diameter > 150.dp) NoopType.body else NoopType.caption, color = heroText, maxLines = 1)
        }
    }
}
