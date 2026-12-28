package com.noop.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.noop.R
import com.noop.ble.writeHealthPrefKey
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Quiet this long is no longer a slow sync: a worn strap stores something every second. */
private const val QUIET_SEC = 12 * 3600L

/**
 * Whether a connected strap has stopped handing over what it stored. [noHistory] is the Bluetooth side's verdict
 * after several empty tries in a row, [live] says the pulse still arrives, so the strap is worn and the link is
 * good. [lastStored] is the last time stored rows landed, or when the strap was added if none ever did.
 */
internal fun historyMissing(noHistory: Boolean, live: Boolean, lastStored: Long, now: Long): Boolean =
    noHistory && live && lastStored > 0 && now - lastStored >= QUIET_SEC

/** The last time stored rows landed when that is too long ago, null while there is nothing to say. */
@Composable
internal fun rememberMissingHistory(vm: AppViewModel, noHistory: Boolean, live: Boolean): Long? {
    val context = LocalContext.current
    return produceState<Long?>(null, noHistory, live) {
        value = null
        if (!noHistory || !live) return@produceState
        val stored = writeHealthPrefKey(vm.ble.lastDeviceAddress, "lastWriteOkAt")?.let { NoopPrefs.of(context).getLong(it, 0L) } ?: 0L
        val last = if (stored > 0) stored else runCatching { vm.pairedDevices().firstOrNull { it.id == vm.activeStrapId }?.addedAt }.getOrNull() ?: 0L
        value = last.takeIf { historyMissing(noHistory, live, it, System.currentTimeMillis() / 1000) }
    }.value
}

/** Says why a night is empty although the strap is connected. */
@Composable
internal fun MissingHistoryCard(last: Long, onRetry: () -> Unit) = AuraCard(Aura.Slate) {
    val day = Instant.ofEpochSecond(last).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    CardHead(uiString(R.string.no_history_title), Aura.Slate)
    Text(uiString(R.string.no_history_body, day), style = NoopType.subhead, color = inkOn(Aura.Slate).copy(alpha = 0.85f), modifier = Modifier.padding(top = Metrics.space8))
    AuraCta(uiString(R.string.no_history_retry), Modifier.fillMaxWidth().padding(top = Metrics.space16), Icons.Filled.Refresh, onClick = onRetry)
}
