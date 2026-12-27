package com.noop.notif

/**
 * Whether a mirrored notification may buzz the strap. Android reports every update of a notification like a new one,
 * so an app that counts seconds or percent in its notification would buzz the wrist without end.
 */
internal class MirrorPolicy {
    private val lastByApp = HashMap<String, Long>()
    private val shown = HashSet<String>()

    /** [onlyOnce]: the app asked Android to alert once and to stay silent for updates of the same notification. */
    @Synchronized
    fun mayBuzz(app: String, key: String, onlyOnce: Boolean, now: Long): Boolean {
        val update = !shown.add(key)
        if (update && onlyOnce) return false
        lastByApp[app]?.let { if (now - it < GAP_MS) return false }
        lastByApp[app] = now
        return true
    }

    @Synchronized
    fun removed(key: String) { shown.remove(key) }

    companion object { const val GAP_MS = 15_000L }
}
