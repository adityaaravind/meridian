package com.noop.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.widget.Toast
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAndroidRect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.roundToIntRect
import androidx.core.content.FileProvider
import com.noop.R
import com.noop.testcentre.DisplayScreenshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** Shares a card of the weekly story as a PNG. */
object RecapShare {
    private const val ADDRESS = "github.com/adityaaravind/meridian"

    /** The card inside [bounds] (in window pixels) on an upright 9:16 picture, the size a story post has. Null when the screen can't be read. */
    fun picture(context: Context, bounds: Rect, title: String, dates: String): Bitmap? {
        val card = DisplayScreenshot.screen(context, bounds.roundToIntRect().toAndroidRect()) ?: return null
        val out = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Palette.surfaceBase.toArgb())
        fun write(text: String, size: Float, y: Float, color: Color) = canvas.drawText(text, 104f, y, AuraFonts.paint(context, size, color))
        write(title, 68f, 158f, Palette.textPrimary)
        write(dates, 40f, 216f, Palette.textSecondary)
        val scale = minOf(936f / card.width, 1530f / card.height)
        val left = (1080 - card.width * scale) / 2
        canvas.drawBitmap(card, null, RectF(left, 264f, left + card.width * scale, 264f + card.height * scale), Paint(Paint.FILTER_BITMAP_FLAG))
        write("Meridian", 48f, 1862f, Palette.textPrimary)
        val address = AuraFonts.paint(context, 26f, Palette.textSecondary)
        canvas.drawText(ADDRESS, 976f - address.measureText(ADDRESS), 1860f, address)
        return out
    }

    suspend fun share(context: Context, bitmap: Bitmap?, week: String) {
        runCatching {
            val filename = "meridian-week-$week.png"
            // Encode + write off the main thread — never block the UI on bitmap compression or file IO.
            val file = withContext(Dispatchers.IO) {
                val bytes = ByteArrayOutputStream().use { s ->
                    bitmap!!.compress(Bitmap.CompressFormat.PNG, 100, s)
                    s.toByteArray()
                }
                File(File(context.cacheDir, "recaps").apply { mkdirs() }, filename)
                    .apply { writeBytes(bytes) }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, uiString(R.string.story_title))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, uiString(R.string.story_share)))
        }.onFailure {
            Toast.makeText(context, uiString(R.string.story_share_failed), Toast.LENGTH_LONG).show()
        }
    }
}
