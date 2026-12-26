package com.noop.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.noop.BuildConfig
import com.noop.R
import com.noop.update.UpdateCheck

/** Says over the page that a newer version is out. The button opens its page on GitHub; the app installs nothing. */
@Composable
internal fun UpdateDialog(new: UpdateCheck.Result.Available, onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Palette.surfaceOverlay,
        title = { Text(uiString(R.string.l10n_updates_noop_1s_is_available_05d8ef55, new.version), style = NoopType.title2, color = Palette.textPrimary) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Text(uiString(R.string.update_have, BuildConfig.VERSION_NAME), style = NoopType.subhead, color = Palette.textPrimary)
                if (new.notes.isNotEmpty()) Text(new.notes, style = NoopType.subhead, color = Palette.textSecondary)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onClose()
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(new.url))) }
            }) { Text(uiString(R.string.update_now), style = NoopType.headline, color = Palette.accent) }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(uiString(R.string.l10n_breathe_screen_not_now_e4571490), style = NoopType.headline, color = Palette.textSecondary) }
        },
    )
}
