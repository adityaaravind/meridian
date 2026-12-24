package com.noop.ui

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import com.noop.R
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Coloured fluid that every finger stirs. The flow is the one of Pavel Dobryakov's WebGL Fluid Simulation
 * (MIT, `assets/licenses/MIT-webgl-fluid.txt`), run on the phone's own graphics chip instead of in a web page.
 * [quiet] leaves out the strokes it draws by itself while nobody touches it.
 */
@SuppressLint("ViewConstructor")
internal class FluidView(context: Context, quiet: Boolean, onReady: () -> Unit, onFailed: () -> Unit) : GLSurfaceView(context) {
    private val fluid = Fluid(quiet, { post(onReady) }, { post(onFailed) })

    init {
        setEGLContextClientVersion(3)
        setRenderer(fluid)
        contentDescription = context.getString(R.string.zen_about)
    }

    @SuppressLint("ClickableViewAccessibility")   // Colour under a finger: there is nothing to click.
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (width == 0 || height == 0) return true
        fun at(i: Int) = Triple(e.getPointerId(i), e.getX(i) / width, 1f - e.getY(i) / height)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> at(e.actionIndex).let { (id, x, y) -> queueEvent { fluid.down(id, x, y) } }
            MotionEvent.ACTION_MOVE -> List(e.pointerCount, ::at).let { all -> queueEvent { all.forEach { (id, x, y) -> fluid.move(id, x, y) } } }
            MotionEvent.ACTION_POINTER_UP -> e.getPointerId(e.actionIndex).let { id -> queueEvent { fluid.up(id) } }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> queueEvent { fluid.up(null) }
        }
        return true
    }
}

/** The colour at [phase] on the way round the app's own colours, dim enough that strokes can pile up. */
internal fun fluidColor(phase: Float): FloatArray {
    val at = (phase % 1f + 1f) % 1f * FLUID_COLORS.size
    val a = FLUID_COLORS[at.toInt() % FLUID_COLORS.size]
    val b = FLUID_COLORS[(at.toInt() + 1) % FLUID_COLORS.size]
    return FloatArray(3) { i ->
        val shift = 16 - 8 * i
        val from = (a shr shift and 0xFF) / 255f
        val to = (b shr shift and 0xFF) / 255f
        // Squared, or a soft colour turns white where strokes meet.
        (from + (to - from) * (at - at.toInt())).pow(2) * 0.16f
    }
}

private val FLUID_COLORS = intArrayOf(0xF0407E, 0xF0602A, 0xF2B24A, 0x3FC08A, 0x2A9BF0, 0x5B50F0, 0xA24BF0)

private const val FLOW_SIZE = 128
private const val COLOR_SIZE = 640
private const val BLOOM_SIZE = 256
private const val BLOOM_STEPS = 6
private const val RAYS_SIZE = 160
private const val PRESSURE_STEPS = 20
private const val FORCE = 5200f
private const val IDLE_AFTER = 3f

private class Finger(var x: Float, var y: Float, val hue: Float) {
    var dx = 0f
    var dy = 0f
    /** A tap leaves colour too, not only a stroke. */
    var fresh = true
}

/** Everything in here runs on the GL thread. */
private class Fluid(private val quiet: Boolean, private val onReady: () -> Unit, private val onFailed: () -> Unit) : GLSurfaceView.Renderer {
    private class Target(val w: Int, val h: Int, val texture: Int, val frame: Int)
    private class Pair(var read: Target, var write: Target) {
        fun swap() { val t = read; read = write; write = t }
    }
    private class Program(val id: Int) {
        private val places = HashMap<String, Int>()
        fun at(name: String) = places.getOrPut(name) { glGetUniformLocation(id, name) }
    }

    private val programs = HashMap<String, Program>()
    private var using = Program(0)
    private var targets = emptyList<Target>()
    private lateinit var flow: Pair
    private lateinit var color: Pair
    private lateinit var pressure: Pair
    private lateinit var divergence: Target
    private lateinit var curl: Target
    private lateinit var bloom: List<Target>
    private lateinit var rays: Pair
    private val corners = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); position(0) }
    private var width = 0
    private var height = 0
    private var last = 0L
    private var time = 0f
    private var idle = 0f
    private var working = true
    private var told = false
    private val fingers = HashMap<Int, Finger>()

    fun down(id: Int, x: Float, y: Float) { fingers[id] = Finger(x, y, time * 0.03f + fingers.size * 0.23f); idle = 0f }
    fun move(id: Int, x: Float, y: Float) = fingers[id]?.run { dx += x - this.x; dy += y - this.y; this.x = x; this.y = y }
    /** Null lifts every finger. */
    fun up(id: Int?) { if (id == null) fingers.clear() else fingers.remove(id) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        programs.clear(); targets = emptyList(); working = true   // A new context holds nothing of the old one.
        width = 0
        try {
            FRAGMENTS.forEach { (name, body) -> programs[name] = build(body) }
        } catch (e: IllegalStateException) {
            fail()
        }
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, corners)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        if (!working || w == width && h == height) return
        width = w; height = h
        targets.forEach { glDeleteTextures(1, intArrayOf(it.texture), 0); glDeleteFramebuffers(1, intArrayOf(it.frame), 0) }
        targets = emptyList()
        try {
            flow = pair(FLOW_SIZE, GL_RG16F, GL_RG)
            pressure = pair(FLOW_SIZE, GL_R16F, GL_RED)
            divergence = target(FLOW_SIZE, GL_R16F, GL_RED)
            curl = target(FLOW_SIZE, GL_R16F, GL_RED)
            color = pair(COLOR_SIZE, GL_RGBA16F, GL_RGBA)
            rays = pair(RAYS_SIZE, GL_R16F, GL_RED)
            bloom = List(BLOOM_STEPS) { target(BLOOM_SIZE shr it, GL_RGBA16F, GL_RGBA) }
        } catch (e: IllegalStateException) {
            return fail()
        }
        repeat(7) { i ->
            val turn = i * 2.4f
            splat(0.5f + 0.32f * cos(turn), 0.5f + 0.34f * sin(turn * 1.3f), -900f * sin(turn), 900f * cos(turn), fluidColor(i / 7f).map { it * 7f })
        }
        last = 0L
    }

    override fun onDrawFrame(gl: GL10?) {
        if (!working) { glClearColor(0f, 0f, 0f, 1f); return glClear(GL_COLOR_BUFFER_BIT) }
        val now = System.nanoTime()
        val dt = if (last == 0L) 1f / 60 else ((now - last) / 1e9f).coerceIn(0.001f, 1f / 60)
        last = now; time += dt
        glDisable(GL_BLEND)
        stir(dt)
        step(dt)
        glow()
        show()
        if (!told) { told = true; onReady() }
    }

    private fun stir(dt: Float) {
        // As much colour in a second on a 120 Hz screen as on a 60 Hz one.
        val share = dt * 60
        fingers.values.forEach { f ->
            if (f.fresh || f.dx != 0f || f.dy != 0f) {
                val c = fluidColor(f.hue + time * 0.09f).map { it * if (f.fresh) 4f else share * 0.8f }
                splat(f.x, f.y, f.dx * FORCE, f.dy * FORCE, c)
            }
            f.dx = 0f; f.dy = 0f; f.fresh = false
        }
        idle = if (fingers.isEmpty()) idle + dt else 0f
        if (!quiet && idle > IDLE_AFTER) {
            // One slow finger of its own, on a path that never quite repeats.
            val t = time * 0.45f
            val x = 0.5f + 0.36f * sin(t * 1.31f)
            val y = 0.5f + 0.38f * sin(t + PI.toFloat() / 3)
            splat(x, y, 0.36f * 1.31f * cos(t * 1.31f) * 340f, 0.38f * cos(t + PI.toFloat() / 3) * 340f, fluidColor(time * 0.04f).map { it * share * 0.55f })
        }
    }

    private fun splat(x: Float, y: Float, dx: Float, dy: Float, c: List<Float>) {
        use("splat")
        glUniform1f(using.at("aspectRatio"), width / height.toFloat())
        glUniform2f(using.at("point"), x, y)
        glUniform1f(using.at("radius"), 0.0026f * max(1f, width / height.toFloat()))
        glUniform3f(using.at("color"), dx, dy, 0f)
        read("uTarget", flow.read, 0); draw(flow.write); flow.swap()
        glUniform3f(using.at("color"), c[0], c[1], c[2])
        read("uTarget", color.read, 0); draw(color.write); color.swap()
    }

    private fun step(dt: Float) {
        use("curl", flow.read); read("uVelocity", flow.read, 0); draw(curl)

        use("vorticity", flow.read); read("uVelocity", flow.read, 0); read("uCurl", curl, 1)
        glUniform1f(using.at("curl"), 22f); glUniform1f(using.at("dt"), dt)
        draw(flow.write); flow.swap()

        use("divergence", flow.read); read("uVelocity", flow.read, 0); draw(divergence)

        use("clear"); read("uTexture", pressure.read, 0); glUniform1f(using.at("value"), 0.8f)
        draw(pressure.write); pressure.swap()

        use("pressure", flow.read); read("uDivergence", divergence, 0)
        repeat(PRESSURE_STEPS) { read("uPressure", pressure.read, 1); draw(pressure.write); pressure.swap() }

        use("gradient", flow.read); read("uPressure", pressure.read, 0); read("uVelocity", flow.read, 1)
        draw(flow.write); flow.swap()

        use("advection", flow.read); glUniform1f(using.at("dt"), dt)
        read("uVelocity", flow.read, 0); read("uSource", flow.read, 1); glUniform1f(using.at("dissipation"), 0.25f)
        draw(flow.write); flow.swap()
        read("uVelocity", flow.read, 0); read("uSource", color.read, 1); glUniform1f(using.at("dissipation"), 0.55f)
        draw(color.write); color.swap()
    }

    /** Light that spills over the edges of bright colour, and faint rays from the middle. */
    private fun glow() {
        use("bright"); read("uTexture", color.read, 0); draw(bloom[0])
        for (i in 1 until bloom.size) { use("soften", bloom[i - 1]); read("uTexture", bloom[i - 1], 0); draw(bloom[i]) }
        glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE)
        for (i in bloom.size - 1 downTo 1) { use("soften", bloom[i]); read("uTexture", bloom[i], 0); draw(bloom[i - 1]) }
        glDisable(GL_BLEND)

        use("rays"); read("uTexture", color.read, 0); draw(rays.write); rays.swap()
        use("soften", rays.read); read("uTexture", rays.read, 0); draw(rays.write); rays.swap()
    }

    private fun show() {
        use("show")
        glUniform2f(using.at("texelSize"), 1f / width, 1f / height)
        read("uTexture", color.read, 0); read("uBloom", bloom[0], 1); read("uRays", rays.read, 2)
        draw(null)
    }

    private fun use(name: String, neighbours: Target? = null) {
        using = programs.getValue(name)
        glUseProgram(using.id)
        glUniform2f(using.at("texelSize"), 1f / (neighbours?.w ?: 1), 1f / (neighbours?.h ?: 1))
    }

    private fun read(name: String, t: Target, unit: Int) {
        glActiveTexture(GL_TEXTURE0 + unit); glBindTexture(GL_TEXTURE_2D, t.texture); glUniform1i(using.at(name), unit)
    }

    private fun draw(to: Target?) {
        glBindFramebuffer(GL_FRAMEBUFFER, to?.frame ?: 0)
        glViewport(0, 0, to?.w ?: width, to?.h ?: height)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun pair(size: Int, inside: Int, format: Int) = Pair(target(size, inside, format), target(size, inside, format))

    /** [size] is the short side; the long one follows the screen. */
    private fun target(size: Int, inside: Int, format: Int): Target {
        val long = (size * max(width, height) / min(width, height).toFloat()).roundToInt()
        val w = if (width > height) long else size
        val h = if (width > height) size else long
        val id = IntArray(1)
        glGenTextures(1, id, 0); val texture = id[0]
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, texture)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glTexImage2D(GL_TEXTURE_2D, 0, inside, w, h, 0, format, GL_HALF_FLOAT, null)
        glGenFramebuffers(1, id, 0)
        val made = Target(w, h, texture, id[0]); targets = targets + made
        glBindFramebuffer(GL_FRAMEBUFFER, made.frame)
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0)
        check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "no float targets" }
        glClearColor(0f, 0f, 0f, 1f); glClear(GL_COLOR_BUFFER_BIT)
        return made
    }

    private fun build(fragment: String): Program {
        val id = glCreateProgram()
        for ((kind, source) in listOf(GL_VERTEX_SHADER to VERTEX, GL_FRAGMENT_SHADER to HEAD + fragment)) {
            val s = glCreateShader(kind)
            glShaderSource(s, source); glCompileShader(s)
            val ok = IntArray(1); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { glGetShaderInfoLog(s) }
            glAttachShader(id, s)
        }
        glBindAttribLocation(id, 0, "aPosition")
        glLinkProgram(id)
        val ok = IntArray(1); glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { glGetProgramInfoLog(id) }
        return Program(id)
    }

    private fun fail() { working = false; onFailed() }
}

private const val VERTEX = """
precision highp float;
attribute vec2 aPosition;
varying vec2 vUv, vL, vR, vT, vB;
uniform vec2 texelSize;
void main () {
    vUv = aPosition * 0.5 + 0.5;
    vL = vUv - vec2(texelSize.x, 0.0);
    vR = vUv + vec2(texelSize.x, 0.0);
    vT = vUv + vec2(0.0, texelSize.y);
    vB = vUv - vec2(0.0, texelSize.y);
    gl_Position = vec4(aPosition, 0.0, 1.0);
}"""

private const val HEAD = """
precision highp float;
precision highp sampler2D;
varying vec2 vUv, vL, vR, vT, vB;
uniform vec2 texelSize;
"""

private val FRAGMENTS = mapOf(
    "clear" to """
uniform sampler2D uTexture; uniform float value;
void main () { gl_FragColor = value * texture2D(uTexture, vUv); }""",
    "splat" to """
uniform sampler2D uTarget; uniform float aspectRatio; uniform vec3 color; uniform vec2 point; uniform float radius;
void main () {
    vec2 p = vUv - point;
    p.x *= aspectRatio;
    gl_FragColor = vec4(texture2D(uTarget, vUv).xyz + exp(-dot(p, p) / radius) * color, 1.0);
}""",
    "advection" to """
uniform sampler2D uVelocity, uSource; uniform float dt, dissipation;
void main () {
    vec2 coord = vUv - dt * texture2D(uVelocity, vUv).xy * texelSize;
    gl_FragColor = texture2D(uSource, coord) / (1.0 + dissipation * dt);
}""",
    "divergence" to """
uniform sampler2D uVelocity;
void main () {
    float L = texture2D(uVelocity, vL).x, R = texture2D(uVelocity, vR).x;
    float T = texture2D(uVelocity, vT).y, B = texture2D(uVelocity, vB).y;
    vec2 C = texture2D(uVelocity, vUv).xy;
    if (vL.x < 0.0) L = -C.x;
    if (vR.x > 1.0) R = -C.x;
    if (vT.y > 1.0) T = -C.y;
    if (vB.y < 0.0) B = -C.y;
    gl_FragColor = vec4(0.5 * (R - L + T - B), 0.0, 0.0, 1.0);
}""",
    "curl" to """
uniform sampler2D uVelocity;
void main () {
    float v = texture2D(uVelocity, vR).y - texture2D(uVelocity, vL).y - texture2D(uVelocity, vT).x + texture2D(uVelocity, vB).x;
    gl_FragColor = vec4(0.5 * v, 0.0, 0.0, 1.0);
}""",
    "vorticity" to """
uniform sampler2D uVelocity, uCurl; uniform float curl, dt;
void main () {
    float L = texture2D(uCurl, vL).x, R = texture2D(uCurl, vR).x, T = texture2D(uCurl, vT).x, B = texture2D(uCurl, vB).x;
    vec2 force = 0.5 * vec2(abs(T) - abs(B), abs(R) - abs(L));
    force /= length(force) + 0.0001;
    force *= curl * texture2D(uCurl, vUv).x;
    force.y *= -1.0;
    vec2 velocity = texture2D(uVelocity, vUv).xy + force * dt;
    gl_FragColor = vec4(clamp(velocity, -1000.0, 1000.0), 0.0, 1.0);
}""",
    "pressure" to """
uniform sampler2D uPressure, uDivergence;
void main () {
    float around = texture2D(uPressure, vL).x + texture2D(uPressure, vR).x + texture2D(uPressure, vB).x + texture2D(uPressure, vT).x;
    gl_FragColor = vec4((around - texture2D(uDivergence, vUv).x) * 0.25, 0.0, 0.0, 1.0);
}""",
    "gradient" to """
uniform sampler2D uPressure, uVelocity;
void main () {
    vec2 slope = vec2(texture2D(uPressure, vR).x - texture2D(uPressure, vL).x, texture2D(uPressure, vT).x - texture2D(uPressure, vB).x);
    gl_FragColor = vec4(texture2D(uVelocity, vUv).xy - slope, 0.0, 1.0);
}""",
    "soften" to """
uniform sampler2D uTexture;
void main () { gl_FragColor = 0.25 * (texture2D(uTexture, vL) + texture2D(uTexture, vR) + texture2D(uTexture, vT) + texture2D(uTexture, vB)); }""",
    "bright" to """
uniform sampler2D uTexture;
void main () {
    vec3 c = texture2D(uTexture, vUv).rgb;
    float br = max(c.r, max(c.g, c.b));
    float rq = clamp(br - 0.18, 0.0, 0.84);
    rq = 0.5952 * rq * rq;
    gl_FragColor = vec4(c * max(rq, br - 0.6) / max(br, 0.0001), 1.0);
}""",
    "rays" to """
uniform sampler2D uTexture;
float dark (vec2 at) { vec3 c = texture2D(uTexture, at).rgb; return 1.0 - min(max(c.r, max(c.g, c.b)) * 20.0, 0.8); }
void main () {
    vec2 coord = vUv;
    vec2 dir = (vUv - 0.5) * 0.3 / 16.0;
    float decay = 1.0;
    float sum = dark(vUv);
    for (int i = 0; i < 16; i++) { coord -= dir; sum += dark(coord) * decay; decay *= 0.95; }
    gl_FragColor = vec4(sum * 0.7, 0.0, 0.0, 1.0);
}""",
    "show" to """
uniform sampler2D uTexture, uBloom, uRays;
vec3 gamma (vec3 c) { return max(1.055 * pow(max(c, vec3(0.0)), vec3(0.416666667)) - 0.055, vec3(0.0)); }
void main () {
    vec3 c = texture2D(uTexture, vUv).rgb;
    float dx = length(texture2D(uTexture, vR).rgb) - length(texture2D(uTexture, vL).rgb);
    float dy = length(texture2D(uTexture, vT).rgb) - length(texture2D(uTexture, vB).rgb);
    c *= clamp(normalize(vec3(dx, dy, length(texelSize))).z + 0.7, 0.7, 1.0);
    float light = texture2D(uRays, vUv).r;
    vec3 bloom = texture2D(uBloom, vUv).rgb * 0.55 * light;
    // Noise finer than one step of the screen, or slow gradients show bands.
    bloom += (fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) * 2.0 - 1.0) / 255.0;
    gl_FragColor = vec4(c * light + gamma(bloom), 1.0);
}""",
)
