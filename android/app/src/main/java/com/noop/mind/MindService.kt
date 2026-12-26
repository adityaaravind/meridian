package com.noop.mind

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.noop.R
import com.noop.ui.appLaunchIntent
import com.noop.ui.uiString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps [MindPlayer] going with the screen off, with pause and stop on the lock screen. */
class MindService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watch: Job? = null
    private lateinit var session: MediaSession
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = MindPlayer.setRunning(false)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        MindPlayer.load(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, uiString(R.string.nav_meditate), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
        session = MediaSession(this, "noop-mind").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = MindPlayer.setRunning(true)
                override fun onPause() = MindPlayer.setRunning(false)
                override fun onStop() = MindPlayer.stop()
                override fun onFastForward() = MindPlayer.skip(15_000)
                override fun onRewind() = MindPlayer.skip(-15_000)
                override fun onSeekTo(pos: Long) { MindPlayer.now.value?.let { MindPlayer.skip(pos - it.posMs) } }
            })
            isActive = true
        }
        ContextCompat.registerReceiver(this, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> MindPlayer.toggle()
            ACTION_STOP -> MindPlayer.stop()
        }
        val now = MindPlayer.now.value
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        runCatching { ServiceCompat.startForeground(this, NOTE_ID, note(now), type) }
        if (now == null || now.finished) { stopSelf(); return START_NOT_STICKY }
        if (watch == null) watch = scope.launch {
            // The clock on the lock screen runs by itself; only a pause, a skip or a new session needs a new card.
            MindPlayer.now.map { p -> p?.let { Triple(it.title, it.running, it.skips) } }.distinctUntilChanged().collect {
                val p = MindPlayer.now.value?.takeIf { !it.finished } ?: return@collect
                session.setMetadata(
                    MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, p.title)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, uiString(R.string.nav_meditate))
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, p.totalMs ?: -1).build(),
                )
                session.setPlaybackState(
                    PlaybackState.Builder()
                        .setActions(
                            PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
                                if (p.totalMs != null) PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND else 0,
                        )
                        .setState(if (p.running) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, p.posMs, if (p.running) 1f else 0f).build(),
                )
                getSystemService(NotificationManager::class.java).notify(NOTE_ID, note(p))
            }
        }
        return START_NOT_STICKY
    }

    private fun note(p: Playing?): Notification {
        fun act(action: String, icon: Int, label: String) = Notification.Action.Builder(
            Icon.createWithResource(this, icon), label,
            PendingIntent.getService(this, action.hashCode(), Intent(this, MindService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE),
        ).build()
        val running = p?.running == true
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_meridian)
            .setContentTitle(p?.title ?: uiString(R.string.nav_meditate)).setContentText(uiString(R.string.nav_meditate))
            .setContentIntent(PendingIntent.getActivity(this, 0, appLaunchIntent(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(running).setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(act(ACTION_TOGGLE, if (running) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, uiString(if (running) R.string.mind_pause else R.string.mind_play)))
            .addAction(act(ACTION_STOP, android.R.drawable.ic_menu_close_clear_cancel, uiString(R.string.mind_end)))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1)).build()
    }

    override fun onDestroy() {
        unregisterReceiver(unplugged)
        session.release()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "noop_meditation"
        private const val NOTE_ID = 4380
        private const val ACTION_TOGGLE = "com.noop.mind.TOGGLE"
        private const val ACTION_STOP = "com.noop.mind.STOP"

        /** A session always starts from the app's own screen, so the plain call is allowed, and a quick stop cannot crash it. */
        fun start(context: Context) { runCatching { context.startService(Intent(context, MindService::class.java)) } }
        fun stop(context: Context) { runCatching { context.stopService(Intent(context, MindService::class.java)) } }
    }
}
