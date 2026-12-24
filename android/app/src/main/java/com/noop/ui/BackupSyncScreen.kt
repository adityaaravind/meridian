package com.noop.ui

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.Canvas
import com.noop.R
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.noop.data.DataBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Restore the backup at [uri] and, if it landed, restart the process. The only way UI code may restore.
 *
 * #57: a restore closes and swaps the database file. The long-lived WhoopRepository + BLE client still
 * hold a DAO on the OLD (now-closed) connection, so every later write fails, and empty/metadata history
 * ENDs would still ack and trim the strap PAST records we can't store. Relaunching re-opens Room against
 * the restored file; asking the user to do it in a toast is how #57 happened.
 *
 * NonCancellable from the first byte: the caller's scope dies when the user leaves the screen, and a
 * restore that lands without its restart is exactly the bug above.
 */
internal suspend fun restoreAndRestart(
    context: Context,
    uri: Uri,
    allowOversize: Boolean = false,
): DataBackup.ImportResult = withContext(NonCancellable) {
    val result = withContext(Dispatchers.IO) { DataBackup.importFrom(context, uri, allowOversize) }
    if (result is DataBackup.ImportResult.NeedsRestart) {
        Toast.makeText(context, "Backup restored — restarting Meridian…", Toast.LENGTH_LONG).show()
        delay(800)   // let the toast render before the process dies
        val ctx = context.applicationContext
        ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            ?.let { ctx.startActivity(it) }
        Runtime.getRuntime().exit(0)
    }
    result
}

/**
 * Backup & Sync (Phase 1 - folder). Apple mirror of `BackupSyncView`: pick a folder, turn on the
 * opt-in daily auto-backup, back up now, or restore. Snapshots are the existing `.noopbak` whole-DB
 * format ([DataBackup]). Point the folder at a Google Drive / Dropbox sync app for off-device backup
 * with no in-app cloud account.
 *
 * Must-fixes baked in here:
 *  1. Restore lists the snapshots in the CHOSEN folder (newest-first) and lets the user pick one,
 *     rather than re-prompting with an unrelated document picker. A tightened file fallback exists
 *     only for folders we can't enumerate / legacy files.
 *  2. An explicit in-app confirm dialog fires before any destructive restore call.
 *  3. The file-fallback picker is tightened off the all-files wildcard to the backup MIME types, and
 *     the live [DataBackup.importFrom] now also rejects a foreign-but-valid SQLite (Mac/GRDB or other-app DB).
 */
@Composable
fun BackupSyncScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var treeUri by remember { mutableStateOf(BackupSyncPrefs.treeUri(context)) }
    var auto by remember { mutableStateOf(BackupSyncPrefs.autoEnabled(context)) }
    var lastMs by remember { mutableStateOf(BackupSyncPrefs.lastBackupMs(context)) }
    var busy by remember { mutableStateOf(false) }
    // #1014 family: these failures carry a next step in their LAST clause, which is exactly what a
    // Toast drops. Held here and shown in a dialog, the same way Settings does.
    var backupFailure by remember { mutableStateOf<String?>(null) }
    // How many dated snapshots to keep; pruning deletes the oldest beyond this (BackupSync.snapshotsToPrune).
    var keep by remember { mutableStateOf(BackupSyncPrefs.keepCount(context)) }
    // Backups that are in the folder now, for the dots on the first card.
    var saved by remember { mutableStateOf(0) }
    LaunchedEffect(treeUri, lastMs) {
        saved = treeUri?.let { tree -> withContext(Dispatchers.IO) { runCatching { BackupSync.listSnapshotDocs(context, tree).size }.getOrDefault(0) } } ?: 0
    }
    // Time-of-day the daily backup runs (minutes since midnight); default 01:00, user-adjustable.
    var backupMinute by remember { mutableStateOf(BackupSyncPrefs.backupMinute(context)) }

    // Restore-from-folder sheet state: the listed snapshots, and the one pending confirmation.
    var snapshots by remember { mutableStateOf<List<BackupSync.SnapshotDoc>>(emptyList()) }
    var showSnapshotPicker by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<Pair<String, Uri>?>(null) }

    // Runs the actual destructive restore for a chosen backup Uri, off the main thread.
    fun runRestore(uri: Uri) {
        busy = true
        scope.launch {
            // Clear in a `finally` so it clears on ANY exit — the twin of the Apple `defer` in
            // `BackupSyncView.runRestore`. All five controls in the screen body are gated on `!busy`
            // — folder picker, auto toggle, keep-count, Back up now, Restore — so a flag left set is a
            // dead end rather than one stuck button. (The restore sheet and confirm dialog are not
            // gated, but they are transient overlays, not the way back to a working screen.)
            //
            // The NeedsRestart branch never reaches the `finally`: it exits the process first. That is
            // the wanted behaviour — the screen stays disabled through the restart rather than briefly
            // accepting taps against a database that has already been swapped underneath it.
            try {
                when (val r = restoreAndRestart(context, uri)) {
                    is DataBackup.ImportResult.NeedsRestart -> Unit // the process has already exited
                    is DataBackup.ImportResult.Failed -> backupFailure = r.message
                    // #1807: recoverable, but not from here — this screen restores a folder snapshot
                    // directly and has no confirm step to hang the override on. Settings → Backup & restore
                    // → Import does, and shows the same sentence with a way through. Which is the reason
                    // it has to be READABLE here: the dialog is where the reader learns where to go.
                    is DataBackup.ImportResult.TooLarge -> backupFailure = r.message
                }
            } finally {
                busy = false
            }
        }
    }

    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        BackupSyncPrefs.setTreeUri(context, uri)
        treeUri = uri
        runCatching { BackupSync.reschedule(context) }
    }

    // Must-fix #1 + #3: the FILE fallback is tightened to the backup MIME types (was `*/*`). Used only
    // when the chosen folder holds no snapshots, or to restore a one-off file from elsewhere. The chosen
    // file still passes through importFrom's full validation (magic + Room/GRDB-origin) and the same
    // confirm dialog before it overwrites anything.
    val pickRestoreFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        pendingRestore = "the selected file" to uri
    }

    LazyScreenScaffold(
        title = uiString(R.string.l10n_backup_sync_screen_backup_sync_81758ffa),
    ) {
        // 1 · When the last backup ran, how many are kept, and the one button that matters now.
        item {
            val tree = treeUri
            Column(Modifier.fillMaxWidth().heroSurface(Aura.Forest).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(uiString(R.string.backup_last), style = AuraType.cardTitle, color = Palette.textPrimary)
                Text(
                    when {
                        lastMs > 0L -> DateUtils.getRelativeTimeSpanString(lastMs).toString()
                        else -> uiString(R.string.backup_none)
                    },
                    style = AuraType.dot(34f), color = Palette.textPrimary, maxLines = 2,
                )
                if (tree != null) {
                    // One dot per place in the folder; a filled one holds a backup.
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val ink = Palette.textPrimary
                        Canvas(Modifier.weight(1f).height(16.dp)) {
                            for (i in 0 until keep) drawCircle(
                                if (i < saved) Aura.Lime else ink, (if (i < saved) 5.5f else 2f) * density,
                                Offset((6 + i * 17) * density, center.y), alpha = if (i < saved) 1f else 0.5f,
                            )
                        }
                        Text(uiString(R.string.backup_count, saved, keep), style = NoopType.subhead, color = Palette.textPrimary)
                    }
                    Text(folderLabel(tree), style = NoopType.footnote, color = heroText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // Auto is ON but the last SUCCESSFUL backup is stale — the daily catch-up isn't landing
        // (a lost folder grant, or the app hasn't been opened in a while). backupNow only stamps
        // lastMs on success, so this surfaces a silently-failing auto-backup instead of it being
        // discovered only at restore.
        if (auto && treeUri != null && lastMs > 0L && BackupSync.isBackupStale(lastMs, System.currentTimeMillis())) item {
            BackupWarning(uiString(R.string.l10n_backup_sync_screen_auto_backup_hasn_t_run_in_e3cd484e))
        }
        item {
            if (treeUri == null) {
                AuraCta("Choose folder", Modifier.fillMaxWidth(), icon = Icons.Filled.FolderOpen, enabled = !busy) { pickFolder.launch(null) }
            } else {
                AuraCta(if (busy) "Working…" else "Back up now", Modifier.fillMaxWidth(), icon = Icons.Filled.CloudUpload, enabled = !busy) {
                    busy = true
                    scope.launch {
                        // Clear in a `finally` so it clears on ANY exit — the twin of the Apple `defer` in
                        // `BackupSyncView.backupNow`. The flag now clears after the toast rather than before it,
                        // which is the point: the screen stays disabled until the work is genuinely finished.
                        try {
                            val ok = withContext(Dispatchers.IO) { BackupSync.backupNow(context) }
                            lastMs = BackupSyncPrefs.lastBackupMs(context)
                            Toast.makeText(
                                context,
                                if (ok) {
                                    "Backed up to your folder."
                                } else {
                                    "Backup failed - re-pick the folder and try again."
                                },
                                Toast.LENGTH_LONG,
                            ).show()
                        } finally {
                            busy = false
                        }
                    }
                }
            }
        }

        // 2 · The daily backup. Nothing here can work before a folder is chosen.
        if (treeUri != null) item {
            NoopCard(padding = 20.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ControlRow(uiString(R.string.l10n_backup_sync_screen_daily_auto_backup_e5627357)) {
                        BeadSwitch(auto, uiString(R.string.l10n_backup_sync_screen_daily_auto_backup_e5627357), {
                            auto = it
                            BackupSyncPrefs.setAutoEnabled(context, it)
                            runCatching { BackupSync.reschedule(context) }
                        }, enabled = !busy)
                    }
                    // Backup time-of-day. Picking a new time re-anchors the schedule immediately
                    // (BackupSync.applyTimeChange); WorkManager isn't exact so it's best-effort.
                    ControlRow(uiString(R.string.l10n_backup_sync_screen_backup_time_81557aaa)) {
                        TimeChip(
                            minutes = backupMinute,
                            accessibilityLabel = "Daily backup time",
                            onPicked = { m ->
                                backupMinute = m
                                BackupSyncPrefs.setBackupMinute(context, m)
                                runCatching { BackupSync.applyTimeChange(context) }
                            },
                        )
                    }
                    // Retention: how many dated snapshots to keep. The next backup (auto or "Back up now")
                    // prunes the oldest beyond this count.
                    Text(uiString(R.string.l10n_backup_sync_screen_keep_last_snapshots_cd5c9ea9), style = NoopType.headline, color = Palette.textPrimary)
                    SegmentedPillControl(
                        items = KEEP_OPTIONS, selection = keep, label = { "$it" },
                        onSelect = { if (!busy) { keep = it; BackupSyncPrefs.setKeepCount(context, it) } },
                        modifier = Modifier.fillMaxWidth(), adaptsToAvailableWidth = true,
                    )
                }
            }
        }

        // 3 · Restore (must-fix #1: from the chosen folder, newest-first), and another folder.
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
                ActionTile(uiString(R.string.l10n_backup_sync_screen_restore_from_a_backup_c28917c6), Icons.Filled.Restore, Aura.Moss, Modifier.weight(1f), enabled = !busy) {
                    val tree = treeUri
                    if (tree == null) {
                        // No folder set: fall back to the tightened file picker.
                        pickRestoreFile.launch(RESTORE_MIME_TYPES)
                    } else {
                        scope.launch {
                            val found = withContext(Dispatchers.IO) {
                                runCatching { BackupSync.listSnapshotDocs(context, tree) }
                                    .getOrDefault(emptyList())
                            }
                            if (found.isEmpty()) {
                                // Folder has no snapshots we wrote - point at a file instead.
                                pickRestoreFile.launch(RESTORE_MIME_TYPES)
                            } else {
                                snapshots = found
                                showSnapshotPicker = true
                            }
                        }
                    }
                }
                if (treeUri != null) ActionTile("Change folder", Icons.Filled.FolderOpen, Aura.Dusk, Modifier.weight(1f), enabled = !busy) { pickFolder.launch(null) }
            }
        }

        // #644: these .noopbak snapshots are a plain, unencrypted ZIP — pointing this folder at a cloud sync
        // app also uploads that readable file there. Said plainly on the page, with the details in the fold.
        item { BackupWarning(uiString(R.string.backup_unencrypted)) }
        item {
            FoldCard(uiString(R.string.backup_about)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(
                        uiString(R.string.l10n_backup_sync_screen_these_backups_are_unencrypted_too_if_53e70fe8),
                        uiString(R.string.l10n_backup_sync_screen_tip_a_desktop_drive_dropbox_app_2eaff1e3),
                        uiString(R.string.l10n_backup_sync_screen_writes_a_fresh_dated_backup_to_bd964fc5, keep),
                        uiString(R.string.l10n_backup_sync_screen_older_backups_beyond_this_many_are_00b7daa6),
                        uiString(R.string.l10n_backup_sync_screen_roughly_when_the_daily_backup_runs_71de04e1),
                        uiString(R.string.l10n_backup_sync_screen_replace_this_device_s_data_with_b8679c51),
                    ).forEach { Text(it, style = NoopType.footnote, color = Palette.textSecondary) }
                }
            }
        }
    }

    // Must-fix #1: the snapshot picker - the folder's backups, newest-first.
    if (showSnapshotPicker) {
        AlertDialog(
            onDismissRequest = { showSnapshotPicker = false },
            containerColor = Palette.surfaceOverlay,
            title = {
                Text(uiString(R.string.l10n_backup_sync_screen_choose_a_backup_2fbfb0d6), style = NoopType.title2, color = Palette.textPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        uiString(R.string.l10n_backup_sync_screen_newest_first_restoring_replaces_this_device_97dbcd8b),
                        style = NoopType.footnote, color = Palette.textSecondary,
                    )
                    snapshots.forEach { snap ->
                        // Label + confirmation come from the resolved timeMs carried through from
                        // listSnapshotDocs, so a hand-named / date-only backup still shows a friendly date
                        // (its file-modification date) instead of the raw filename - parity with Swift. Only
                        // when the date is genuinely unknown (timeMs == 0) do we fall back to the name.
                        val whenLabel = if (snap.timeMs > 0L) {
                            DateUtils.getRelativeTimeSpanString(snap.timeMs).toString()
                        } else {
                            snap.name
                        }
                        Text(
                            text = whenLabel,
                            style = NoopType.body,
                            color = Palette.textPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showSnapshotPicker = false
                                    pendingRestore = if (snap.timeMs > 0L) {
                                        "the backup from $whenLabel"
                                    } else {
                                        snap.name
                                    } to snap.uri
                                }
                                .padding(vertical = 10.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSnapshotPicker = false }) {
                    Text(uiString(R.string.l10n_backup_sync_screen_cancel_77dfd213), style = NoopType.body, color = Palette.textSecondary)
                }
            },
        )
    }

    // Must-fix #2: explicit in-app confirm BEFORE any destructive restore call, on every restore path.
    pendingRestore?.let { (label, uri) ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            containerColor = Palette.surfaceOverlay,
            title = {
                Text(uiString(R.string.l10n_backup_sync_screen_replace_all_current_data_e9244799), style = NoopType.title2, color = Palette.textPrimary)
            },
            text = {
                Text(
                    uiString(R.string.l10n_backup_sync_screen_replace_all_current_data_with_label_b7799a16, label),
                    style = NoopType.subhead, color = Palette.textSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    runRestore(uri)
                }) {
                    Text(uiString(R.string.l10n_backup_sync_screen_replace_a7cf7b25), style = NoopType.body, color = Palette.statusCritical)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text(uiString(R.string.l10n_backup_sync_screen_cancel_77dfd213), style = NoopType.body, color = Palette.textSecondary)
                }
            },
        )
    }

    backupFailure?.let { failure ->
        BackupFailureDialog(message = failure, onDismiss = { backupFailure = null })
    }
}

/**
 * Must-fix #3: the restore file fallback is tightened off the all-files wildcard to the backup
 * container MIME types: the .noopbak ZIP (octet-stream / zip) and a legacy plain SQLite. Anything that
 * slips through still meets importFrom's magic-byte + Room/GRDB-origin validation before it can touch
 * the live DB.
 */
@Composable
private fun BackupWarning(text: String) {
    NoopCard(tint = Palette.statusWarning) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = Palette.statusWarning, modifier = Modifier.size(22.dp))
            Text(text, style = NoopType.subhead, color = Palette.textPrimary, modifier = Modifier.weight(1f))
        }
    }
}

/** Retention choices for the "Keep last snapshots" menu. Each snapshot is a dated .noopbak; the daily
 *  job keeps this many and prunes the oldest. Kept modest — a few days of rollback without hoarding. */
private val KEEP_OPTIONS = listOf(1, 3, 5, 7, 10, 14)

private val RESTORE_MIME_TYPES = arrayOf(
    "application/octet-stream",
    "application/zip",
    "application/x-sqlite3",
)

/** A short, human label for a SAF tree Uri (the part after the volume colon). */
private fun folderLabel(treeUri: Uri): String {
    val seg = treeUri.lastPathSegment ?: return "selected folder"
    return seg.substringAfterLast(':').ifBlank { seg }
}
