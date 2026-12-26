package com.noop.notif

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import com.noop.R
import com.noop.ui.NoopPrefs
import com.noop.ui.StoryLink
import com.noop.ui.appLaunchIntent
import com.noop.ui.uiString
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** What a notification is about: its plain title, and the built-in lines it can say instead. [key] names it in the daily file. */
enum class Moment(val key: String, @StringRes val plain: Int, @ArrayRes val lines: Int) {
    GoodNight("good_night", R.string.say_last_night, R.array.wit_good_night),
    OkayNight("okay_night", R.string.say_last_night, R.array.wit_okay_night),
    RoughNight("rough_night", R.string.say_last_night, R.array.wit_rough_night),
    Walk("walk", R.string.say_walk, R.array.wit_walk),
    Water("water", R.string.say_water, R.array.wit_water),
    Calm("calm", R.string.say_calm, R.array.wit_calm),
    Journal("journal", R.string.say_journal, R.array.wit_journal),
    Bed("bed", R.string.say_bed, R.array.wit_bed),
    Away("away", R.string.say_away, R.array.wit_away),
    Week("week", R.string.say_week, R.array.wit_week);

    companion object {
        /** The bands the Night page uses for the same score. */
        fun ofNight(rest: Int): Moment = when { rest < 50 -> RoughNight; rest < 70 -> OkayNight; else -> GoodNight }
    }
}

/**
 * The jokes. The joke is only ever the title: every fact stands in the text below it, so nothing true depends on a
 * line someone wrote for fun. English gets one fresh line per moment a day from Meridian's page on GitHub, read
 * together with the update check; every other language, and a phone that is offline, uses the lines in the app.
 */
object Wit {
    private const val ENDPOINT = "https://raw.githubusercontent.com/adityaaravind/meridian/daily/today.json"
    private const val FUNNY = "say.funny"
    private const val TODAY = "say.today"
    private const val MAX_BYTES = 8_192
    private const val MAX_AGE_DAYS = 3

    fun funny(context: Context): Boolean = NoopPrefs.of(context).getBoolean(FUNNY, true)
    fun setFunny(context: Context, on: Boolean) = NoopPrefs.of(context).edit().putBoolean(FUNNY, on).apply()

    /** Whether the daily file is read at all: it is written in English. */
    fun readsDaily(context: Context): Boolean = context.resources.configuration.locales[0].language == "en"

    fun title(context: Context, m: Moment, plain: Boolean = false, today: LocalDate = LocalDate.now()): String {
        if (plain || !funny(context)) return uiString(m.plain)
        val fresh = if (readsDaily(context)) parse(NoopPrefs.of(context).getString(TODAY, null), today) else emptyMap()
        return fresh[m.key] ?: pick(context.resources.getStringArray(m.lines).toList(), today)
    }

    /** One line a day, in turn, so a line comes back only after all the others. */
    internal fun pick(lines: List<String>, today: LocalDate): String = lines[Math.floorMod(today.toEpochDay(), lines.size.toLong()).toInt()]

    /** The usable lines of the daily file, or none when it is old or not what it should be. */
    internal fun parse(raw: String?, today: LocalDate): Map<String, String> = runCatching {
        val file = JSONObject(raw ?: return emptyMap())
        val age = today.toEpochDay() - LocalDate.parse(file.getString("day")).toEpochDay()
        if (age !in -1..MAX_AGE_DAYS) return emptyMap()
        // "lines" is what versions up to 1.0.1 read, and it tells them about the update.
        val lines = file.optJSONObject("fresh") ?: file.getJSONObject("lines")
        Moment.entries.mapNotNull { m -> lines.optString(m.key).takeIf(::fits)?.let { m.key to it } }.toMap()
    }.getOrDefault(emptyMap())

    /** A line from outside is shown only when it is a short sentence (it has to fit on a closed notification) without numbers, names to call or links. */
    internal fun fits(line: String): Boolean =
        line.length in 8..42 && line.none { it.isDigit() || it.isISOControl() || it in "@/<>" } && !line.contains("www.", ignoreCase = true)

    /** Reads the daily file and keeps it. A failure keeps the last one, which goes stale by itself. */
    suspend fun refresh(context: Context) {
        if (!funny(context) || !readsDaily(context)) return
        withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply { connectTimeout = 12_000; readTimeout = 12_000 }
                try {
                    if (conn.responseCode != 200) return@runCatching
                    val bytes = ByteArray(MAX_BYTES)
                    var n = 0
                    conn.inputStream.use { while (n < MAX_BYTES) { val r = it.read(bytes, n, MAX_BYTES - n); if (r < 0) break; n += r } }
                    val raw = String(bytes, 0, n)
                    if (parse(raw, LocalDate.now()).isNotEmpty()) NoopPrefs.of(context).edit().putString(TODAY, raw).apply()
                } finally { conn.disconnect() }
            }
        }
    }
}

/** Posts what Meridian says. What comes with a sync is silent, since that can be at any hour; the afternoon note is not. */
internal object Say {
    private const val SILENT = "noop_scheduled_reports"
    private const val HEARD = "noop_nudge"

    /**
     * False when notifications are off, so the caller can try again later instead of counting it as said.
     * With [story], the Monday of a week, a tap opens the story of that week.
     */
    fun post(context: Context, id: Int, title: String, body: String, heard: Boolean = false, story: String? = null): Boolean {
        val notes = context.getSystemService(NotificationManager::class.java)
        if (!notes.areNotificationsEnabled()) return false
        return runCatching {
            val channel = if (heard) NotificationChannel(HEARD, uiString(R.string.say_nudge), NotificationManager.IMPORTANCE_DEFAULT)
                else NotificationChannel(SILENT, uiString(R.string.say_title), NotificationManager.IMPORTANCE_LOW)
            notes.createNotificationChannel(channel)
            // Its own number for the story: two intents that differ only in their extras would share one.
            val open = PendingIntent.getActivity(context, if (story == null) 3 else 8, appLaunchIntent(context).putExtra(StoryLink.EXTRA, story), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            notes.notify(
                id,
                NotificationCompat.Builder(context, channel.id).setSmallIcon(R.drawable.ic_stat_meridian).setContentTitle(title).setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().setBigContentTitle(title).bigText(body)).setContentIntent(open).setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS).build(),
            )
        }.isSuccess
    }
}
