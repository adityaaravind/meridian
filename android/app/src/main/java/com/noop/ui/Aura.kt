package com.noop.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

// MARK: - Aura: the live card surface
//
// Every card is one shader (assets/aura/aura.sksl): a dark core with blurred sides over a colour
// field, a bright line along the outline, matte grain and a lit glass lip. The HTML designs in
// design/aura load the same file, so what was checked there is what draws here.

/**
 * One card look. Colours are 0xRRGGBB. The four reach values say how far colour comes in from the
 * left, top, right and bottom, as a fraction of the short side. Values match design/aura/presets.js.
 */
data class AuraPreset(
    val core: Int, val deep: Int, val mid: Int, val rim: Int, val rim2: Int,
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val blur: Float,
    val halo: Float = 0.25f,
    val flow: Float = 0.11f,
    val blob: Int = 0, val blobX: Float = 0.5f, val blobY: Float = 0.5f, val blobR: Float = 0.1f, val blobA: Float = 0f,
)

object Aura {
    val Charge = AuraPreset(0x26071D, 0x26071D, 0x67266F, 0xC35399, 0xD968A8, -0.094f, 0.13f, -0.079f, -0.35f, 0.34f, halo = 0.75f)
    val Rest = AuraPreset(0x000210, 0x040823, 0x141C62, 0x655D99, 0x4A49A0, 0.024f, 0.069f, 0.023f, -0.02f, 0.287f, halo = 0.4f)
    val Slate = AuraPreset(0x020202, 0x010101, 0x0F0E11, 0x2F2E35, 0x26252B, -0.004f, -0.01f, -0.008f, -0.005f, 0.342f)
    val Navy = AuraPreset(0x020214, 0x040822, 0x0B1143, 0x121C5F, 0x18267C, 0.068f, -0.6f, 0.077f, -0.038f, 0.562f)
    val Effort = AuraPreset(0x000000, 0x431E19, 0x904235, 0xC94735, 0xE0532F, -0.083f, -0.231f, -0.088f, 0.143f, 0.25f)
    val Wind = AuraPreset(0x171A26, 0x08164A, 0x013EB5, 0x85A1E5, 0xA298D5, 0.032f, 0.082f, 0.016f, 0.068f, 0.316f)
    val Weather = AuraPreset(0x9A0454, 0x4F0341, 0x900030, 0xE9353A, 0xD65A55, -0.042f, 0.086f, -0.049f, 0.067f, 0.317f, blob = 0x160D5F, blobX = 0.494f, blobY = 0.227f, blobR = 0.356f, blobA = 0.223f)
    val Heart = AuraPreset(0x000000, 0x000000, 0x440A09, 0x721616, 0x8A1D14, 0.006f, 0.019f, -0.004f, 0.01f, 0.373f)
    val Hrv = AuraPreset(0x000000, 0x000000, 0x42051E, 0x6D0F34, 0x85133F, 0.043f, 0.105f, 0.043f, 0.111f, 0.317f)
    val Spo2 = AuraPreset(0x000000, 0x000000, 0x1E0D4A, 0x361980, 0x4A22A6, 0.01f, 0.006f, 0.002f, 0.003f, 0.33f)
    val Resp = AuraPreset(0x090F0A, 0x000000, 0x042D1A, 0x09452C, 0x0B5B3A, 0.005f, 0.029f, 0.003f, 0.01f, 0.326f)
    val Body = AuraPreset(0x040405, 0x000000, 0x44180D, 0x6D2616, 0x8A2F1A, 0.154f, 0.037f, 0.146f, 0.039f, 0.392f)
    val Indigo = AuraPreset(0x050305, 0x151335, 0x201E52, 0x342D95, 0x4A40C0, -0.007f, -0.006f, -0.012f, -0.011f, 0.296f)
    val Forest = AuraPreset(0x050D18, 0x020B15, 0x0E2924, 0x2D7348, 0x3FAE6A, 0.024f, 0.046f, 0.033f, 0.028f, 0.114f, blob = 0x2459B1, blobX = 0.492f, blobY = 0.162f, blobR = 0.43f, blobA = 0.839f)
    val Ocean = AuraPreset(0x1F4585, 0x1F4685, 0x1E4E8A, 0x25818D, 0x2F8FA8, 0.029f, 0.017f, 0.032f, 0.352f, 0.16f)
    val Orange = AuraPreset(0xD3650C, 0xD1650E, 0xD46909, 0xE59650, 0xF0A050, 0.038f, 0.037f, 0.04f, 0.035f, 0.138f, blob = 0xF4CFA4, blobX = 0.637f, blobY = 0.578f, blobR = 0.2f, blobA = 0.557f)
    val Moss = AuraPreset(0x874300, 0x515A4E, 0x495B57, 0x3F709A, 0x5B6FAE, -0.024f, -0.001f, -0.039f, 0.481f, 0.307f, blob = 0xAA5D31, blobX = 0.308f, blobY = 0.134f, blobR = 0.453f, blobA = 0.723f)
    val LampW = AuraPreset(0x070A0A, 0x1D1A18, 0x877B6C, 0xFADEBD, 0xFFD2A0, -0.07f, 0.452f, -0.064f, -0.246f, 0.328f)
    val LampR = AuraPreset(0x0F100F, 0x673C35, 0xB06053, 0xF5816E, 0xFF9A7A, -0.082f, 0.445f, -0.084f, -0.231f, 0.225f)
    val LampB = AuraPreset(0x101010, 0x434465, 0x63679B, 0x8489D5, 0xA08CE6, -0.096f, 0.435f, -0.095f, -0.243f, 0.226f)
    val LampG = AuraPreset(0x0D0C0D, 0x363636, 0x525252, 0x636363, 0x56565C, -0.229f, -0.6f, -0.227f, 0.373f, 0.367f)
    val LampL = AuraPreset(0x000705, 0x893345, 0xD0606D, 0xEC968C, 0xE07A90, -0.276f, 0.25f, -0.282f, -0.6f, 0.441f)
    val Magenta = AuraPreset(0x0D0A1D, 0x670E45, 0xB2135B, 0xAE3C7A, 0xD84F8C, -0.059f, -0.422f, -0.029f, 0.217f, 0.378f)
    val Azure = AuraPreset(0x0A0642, 0x0D41B2, 0x2A87DD, 0x6D8AD2, 0x8FB2EE, -0.033f, 0.024f, -0.051f, 0.218f, 0.303f)
    val Dusk = AuraPreset(0x6C6CC7, 0x272A45, 0x1D1D28, 0x131313, 0x131313, -0.37f, 0.436f, -0.529f, -0.593f, 0.333f, blob = 0xA79BE6, blobX = 0.86f, blobY = 1.02f, blobR = 0.34f, blobA = 0.8f)
    val Blaze = AuraPreset(0xC1584E, 0x432926, 0x2B1F1E, 0x131313, 0x131313, -0.6f, 0.5f, -0.6f, -0.6f, 0.373f, blob = 0xCDB2AB, blobX = 0.94f, blobY = 1.0f, blobR = 0.26f, blobA = 0.7f)
    val Mint = AuraPreset(0x8FC1B0, 0x305248, 0x1F2A25, 0x141414, 0x141414, -0.437f, 0.468f, -0.6f, -0.6f, 0.418f, blob = 0x5FC3A2, blobX = 0.1f, blobY = 1.0f, blobR = 0.36f, blobA = 0.8f)
    val Sage = AuraPreset(0x04040F, 0x0B1218, 0x3F5C50, 0x86AE9A, 0x789F8C, 0.05f, 0.07f, 0.05f, 0.05f, 0.36f)
    val Orchid = AuraPreset(0x4C0F3A, 0xA42068, 0xD9569F, 0xCFA0C9, 0xDA82BC, 0.03f, 0.05f, 0.03f, 0.03f, 0.4f)
    val Ember = AuraPreset(0xB04F2B, 0xB04F2B, 0xB4532E, 0xBE5C38, 0xB24E2A, 0.0f, 0.0f, 0.0f, 0.0f, 0.2f, blob = 0x3246C8, blobX = 0.84f, blobY = 0.28f, blobR = 0.34f, blobA = 0.95f)
    val Glass = AuraPreset(0x111113, 0x131315, 0x17171A, 0x1C1C20, 0x1A1A1E, 0.0f, 0.05f, 0.0f, 0.0f, 0.4f, flow = 0f)
    val Dawn = AuraPreset(0x140A2C, 0x26145A, 0x7A3F96, 0xF09A78, 0xF6C08A, 0.02f, 0.06f, 0.02f, 0.10f, 0.34f, halo = 0.6f)
    val Lime = Color(0xFFD8F04A)

    private val tinted = HashMap<Int, AuraPreset>()

    /** A quiet card in the hue of [tint], for cards that carry a metric colour but are not a hero. */
    fun tinted(tint: Color): AuraPreset {
        val argb = android.graphics.Color.argb(255, (tint.red * 255).toInt(), (tint.green * 255).toInt(), (tint.blue * 255).toInt())
        return tinted.getOrPut(argb) {
            fun at(k: Float, lift: Int): Int {
                fun c(shift: Int) = (((argb shr shift) and 0xFF) * k + lift).toInt().coerceIn(0, 255)
                return (c(16) shl 16) or (c(8) shl 8) or c(0)
            }
            // A grey tint has no hue to carry, so it gets a thinner rim and reads as glass.
            val rim = if (maxOf(tint.red, tint.green, tint.blue) - minOf(tint.red, tint.green, tint.blue) < 0.08f) 0.5f else 1f
            AuraPreset(at(0.02f, 12), at(0.05f * rim, 12), at(0.16f * rim, 12), at(0.36f * rim, 10), at(0.30f * rim, 10), 0f, 0f, 0f, 0f, 0.30f, halo = 0.2f)
        }
    }
}

data class FlowPreset(val a: Int, val b: Int, val c: Int, val base: Int)

object Flow {
    val Welcome = FlowPreset(0xC35399, 0x1B2A9A, 0xE0582F, 0x000000)
}

/** Shared time and tilt. One frame loop drives every card, so cards never run their own. */
object AuraClock {
    var time by mutableFloatStateOf(6f)
        private set
    var tiltX by mutableFloatStateOf(0f)
        private set
    var tiltY by mutableFloatStateOf(0f)
        private set

    private const val FRAME_NS = 32_000_000L

    /** Runs while the app is on screen. Stops for reduced motion, quiet motion and battery saver. */
    @Composable
    fun Run() {
        if (rememberPoseStill()) return
        val context = LocalContext.current
        DisposableEffect(context) {
            LiquidMotion.acquire(context)
            onDispose { LiquidMotion.release() }
        }
        LaunchedEffect(Unit) {
            var last = withFrameNanos { it }
            while (true) {
                withFrameNanos { now ->
                    // About 30 updates a second: the drift is slow, so more only costs battery.
                    val dt = now - last
                    if (dt >= FRAME_NS) {
                        last = now
                        time += min(dt / 1e9f, 0.1f)
                        tiltX = LiquidMotion.tilt.toFloat() * 1.3f
                        tiltY = LiquidMotion.lean.toFloat() * 1.3f
                    }
                }
            }
        }
    }
}

/** Card outline with superellipse corners, the same curve the shader uses for its edge light. */
class Squircle(private val radius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(squirclePath(size, with(density) { radius.toPx() }))

    override fun equals(other: Any?) = other is Squircle && other.radius == radius
    override fun hashCode() = radius.hashCode()
}

private const val CORNER_STEPS = 14

internal fun squirclePath(size: Size, radiusPx: Float): Path {
    val r = min(radiusPx, min(size.width, size.height) / 2f)
    val e = 2.0 / 2.6
    val path = Path()
    var first = true
    fun corner(cx: Float, cy: Float, from: Double) {
        for (i in 0..CORNER_STEPS) {
            val a = from + i.toDouble() / CORNER_STEPS * PI / 2
            val x = cx + (sign(cos(a)) * abs(cos(a)).pow(e)).toFloat() * r
            val y = cy + (sign(sin(a)) * abs(sin(a)).pow(e)).toFloat() * r
            if (first) path.moveTo(x, y) else path.lineTo(x, y)
            first = false
        }
    }
    corner(size.width - r, size.height - r, 0.0)
    corner(r, size.height - r, PI / 2)
    corner(r, r, PI)
    corner(size.width - r, r, PI * 1.5)
    path.close()
    return path
}

private object AuraSource {
    private var aura: String? = null
    private var flow: String? = null
    private fun read(context: Context, name: String) =
        context.applicationContext.assets.open("aura/$name").bufferedReader().use { it.readText() }

    fun aura(context: Context) = aura ?: read(context, "aura.sksl").also { aura = it }
    fun flow(context: Context) = flow ?: read(context, "flow.sksl").also { flow = it }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun RuntimeShader.color(name: String, rgb: Int) =
    setFloatUniform(name, ((rgb shr 16) and 0xFF) / 255f, ((rgb shr 8) and 0xFF) / 255f, (rgb and 0xFF) / 255f)

private var seeds = 0

/** Shaders run at half size and are scaled up. The colour is soft, so it looks the same for a quarter of the work. */
private const val SHADER_SCALE = 0.5f

/** A half-size texture for one shader. It is redrawn when the clock ticks, so scrolling only moves it. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ShaderTexture(shader: RuntimeShader, size: Size, alpha: Float = 1f) {
    private val paint = Paint().also { it.shader = shader }
    private val node = RenderNode("aura").apply {
        // Rounded up so the texture always covers the last pixel row.
        setPosition(0, 0, ceil(size.width * SHADER_SCALE).toInt(), ceil(size.height * SHADER_SCALE).toInt())
        setPivotX(0f)
        setPivotY(0f)
        setScaleX(1f / SHADER_SCALE)
        setScaleY(1f / SHADER_SCALE)
        setAlpha(alpha)
        setUseCompositingLayer(true, null)
    }

    fun draw(canvas: Canvas) {
        node.beginRecording().drawPaint(paint)
        node.endRecording()
        canvas.nativeCanvas.drawRenderNode(node)
    }
}

/**
 * Draws [preset] behind the content and clips to a squircle. [alpha] fades the surface only.
 * Off-screen cards do not read the clock, so they cost nothing while scrolled away.
 */
fun Modifier.aura(preset: AuraPreset, radius: Dp = 40.dp, edge: Float = 0.16f, alpha: Float = 1f): Modifier = composed {
    val shape = remember(radius) { Squircle(radius) }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return@composed clip(shape).drawWithCache {
            val image = auraStill(preset, size.width / size.height).asImageBitmap()
            onDrawBehind {
                drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = alpha, filterQuality = FilterQuality.High)
            }
        }
    }
    val context = LocalContext.current
    val shader = remember { RuntimeShader(AuraSource.aura(context)) }
    val seed = remember { (seeds++ % 40) * 7.3f }
    var visible by remember { mutableStateOf(true) }
    this
        .onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }
        .drawWithCache {
            val rPx = radius.toPx()
            val path = squirclePath(size, rPx)
            with(shader) {
                setFloatUniform("uSize", size.width * SHADER_SCALE, size.height * SHADER_SCALE)
                setFloatUniform("uRadius", min(rPx, min(size.width, size.height) / 2f) * SHADER_SCALE)
                setFloatUniform("uPx", density * SHADER_SCALE)
                setFloatUniform("uInset", preset.left, preset.top, preset.right, preset.bottom)
                setFloatUniform("uBlur", preset.blur)
                setFloatUniform("uFlow", preset.flow)
                color("uCore", preset.core)
                color("uDeep", preset.deep)
                color("uMid", preset.mid)
                color("uRim", preset.rim)
                color("uRim2", preset.rim2)
                color("uBlob", preset.blob)
                setFloatUniform("uBlobAt", preset.blobX, preset.blobY, preset.blobR, preset.blobA)
                setFloatUniform("uGrain", 0.032f)
                setFloatUniform("uEdge", edge)
                setFloatUniform("uHalo", preset.halo)
            }
            val texture = ShaderTexture(shader, size, alpha)
            onDrawBehind {
                val live = visible && preset.flow > 0f
                shader.setFloatUniform("uTime", seed + if (live) AuraClock.time else 6f)
                shader.setFloatUniform("uTilt", if (live) AuraClock.tiltX else 0f, if (live) AuraClock.tiltY else 0f)
                clipPath(path) { drawIntoCanvas(texture::draw) }
            }
        }
        .clip(shape)
}

/** Full-screen flowing colour. [orb] is centre x, centre y, radius, softness; null fills the area. */
fun Modifier.auraFlow(preset: FlowPreset, orb: FloatArray? = null, fadeFrom: Float = 2f, fadeTo: Float = 3f, orbScale: () -> Float = { 1f }): Modifier = composed {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        // No runtime shaders before Android 13: a soft two-colour glow that still follows [orbScale].
        return@composed drawBehind {
            val ink = { c: Int -> Color(0xFF000000.toInt() or c) }
            val o = orb ?: floatArrayOf(0.5f, 0.3f, 0.7f, 0.4f)
            val r = o[2] * (1f + o[3]) * size.minDimension * orbScale()
            drawRect(ink(preset.base))
            drawRect(Brush.radialGradient(listOf(ink(preset.b), ink(preset.a), ink(preset.c), ink(preset.base)), Offset(size.width * o[0], size.height * o[1]), r.coerceAtLeast(1f)))
        }
    }
    val context = LocalContext.current
    val shader = remember { RuntimeShader(AuraSource.flow(context)) }
    drawWithCache {
        with(shader) {
            setFloatUniform("uSize", size.width * SHADER_SCALE, size.height * SHADER_SCALE)
            setFloatUniform("uPx", density * SHADER_SCALE)
            color("uA", preset.a)
            color("uB", preset.b)
            color("uC", preset.c)
            color("uBase", preset.base)
            setFloatUniform("uFade", fadeFrom, fadeTo)
            setFloatUniform("uGrain", 0.04f)
        }
        val texture = ShaderTexture(shader, size)
        onDrawBehind {
            shader.setFloatUniform("uTime", AuraClock.time)
            shader.setFloatUniform("uTilt", AuraClock.tiltX, AuraClock.tiltY)
            val o = orb ?: floatArrayOf(0f, 0f, 0f, 0f)
            shader.setFloatUniform("uOrb", o[0], o[1], o[2] * orbScale(), o[3])
            drawIntoCanvas(texture::draw)
        }
    }
}

/** The black canvas with a faint dot grid that sits behind every screen. */
@Composable
fun AuraCanvas(modifier: Modifier = Modifier) {
    Box(
        modifier.background(Palette.surfaceBase).drawWithCache {
            val cell = (13f * density).toInt().coerceAtLeast(4)
            val bmp = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = if (Palette.isLight) 0x14000000 else 0x12FFFFFF
            }
            android.graphics.Canvas(bmp).drawCircle(cell / 2f, cell / 2f, 0.75f * density, paint)
            val dots = ShaderBrush(ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
            onDrawBehind { drawRect(dots) }
        },
    )
}

// MARK: - Still version for Android 8 to 12, which cannot run UI shaders

private fun side(d: Float, inset: Float, blur: Float): Float =
    1f - exp(-max0((d - inset) / blur + 0.35f).pow(1.6f))

private fun max0(v: Float) = if (v > 0f) v else 0f

private fun step(a: Float, b: Float, x: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/** The shader's colour at ([u], [v]) with motion and grain off. [aspect] is width over height. */
internal fun auraColorAt(p: AuraPreset, u: Float, v: Float, aspect: Float): Int {
    val sx = if (aspect > 1f) aspect else 1f
    val sy = if (aspect > 1f) 1f else 1f / aspect
    val x = u * sx
    val y = v * sy
    val f = 1f - side(x, p.left, p.blur) * side(y, p.top, p.blur) * side(sx - x, p.right, p.blur) * side(sy - y, p.bottom, p.blur)
    val bx = (u - p.blobX) * sx / p.blobR
    val by = (v - p.blobY) * sy / p.blobR
    val blob = exp(-(bx * bx + by * by) * 1.6f) * p.blobA
    fun ch(s: Int): Int {
        fun c(rgb: Int) = ((rgb shr s) and 0xFF).toFloat()
        var k = c(p.core)
        k += (c(p.deep) - k) * step(0f, 0.42f, f)
        k += (c(p.mid) - k) * step(0.28f, 0.74f, f)
        k += (c(p.rim) - k) * step(0.62f, 1f, f)
        k += (c(p.blob) - k) * blob
        return (k + 0.5f).toInt().coerceIn(0, 255)
    }
    return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}

private fun auraStill(p: AuraPreset, aspect: Float): Bitmap {
    val n = 64
    val px = IntArray(n * n) { auraColorAt(p, (it % n + 0.5f) / n, (it / n + 0.5f) / n, aspect) }
    return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
}
