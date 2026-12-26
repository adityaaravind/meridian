package com.noop.testcentre

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.view.PixelCopy
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Captures the current screen as PNG bytes for the Display & Performance test mode's export bundle
 * (Kotlin twin of the Swift DisplayScreenshot).
 *
 * The PNG is BINARY image bytes, not a text line, so it is NOT run through the strap-log PII scrub (that
 * is correct: redaction scrubs text identifiers, not pixels). The screenshot IS covered by the mandatory
 * review-before-share gate: the report never ships until the user taps Share, and the gate names the
 * attachment. A capture only ever happens for the DISPLAY profile, gated by the screen behind
 * testCentre.active(DISPLAY), so a non-display report never grabs a shot.
 */
object DisplayScreenshot {

    /** The in-zip name of the captured screenshot, matching the Swift bundle name. */
    const val BUNDLE_NAME = "screenshot.png"

    /**
     * Capture the current Activity's decor view as PNG bytes, or null if there is no Activity / the draw
     * failed. Called on the main thread (the Report button tap path), so it can draw the view directly.
     * The pixels come from the window itself, so they are exactly what is on screen (including the
     * possibly-broken frame the user is reporting).
     */
    fun capturePNG(context: Context): ByteArray? = runCatching {
        val bitmap = screen(context) ?: return null
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        out.toByteArray()
    }.getOrNull()

    /**
     * What is on screen, or the part of it inside [area] (in window pixels). Null when it can't be read.
     * Not `View.draw` into a software bitmap: that throws on the shader the cards are drawn with.
     */
    fun screen(context: Context, area: Rect? = null): Bitmap? = runCatching {
        val window = context.findActivity()?.window ?: return null
        val from = Rect(0, 0, window.decorView.width, window.decorView.height)
        if (area != null && !from.intersect(area)) return null
        val bitmap = Bitmap.createBitmap(from.width(), from.height(), Bitmap.Config.ARGB_8888)
        val thread = HandlerThread("screen copy").apply { start() }
        try {
            val done = CountDownLatch(1)
            var result = PixelCopy.ERROR_TIMEOUT
            PixelCopy.request(window, from, bitmap, { result = it; done.countDown() }, Handler(thread.looper))
            bitmap.takeIf { done.await(2, TimeUnit.SECONDS) && result == PixelCopy.SUCCESS }
        } finally { thread.quitSafely() }
    }.getOrNull()

    /** Walk the ContextWrapper chain to the hosting Activity, or null (e.g. an application context). */
}

internal fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
