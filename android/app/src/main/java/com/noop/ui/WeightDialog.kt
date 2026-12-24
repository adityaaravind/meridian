package com.noop.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.noop.R
import java.util.Locale

/** The source of weights typed into the app, one a day. */
internal const val WEIGHT_LOG = "weight-log"

/** What was typed in kilograms, or null when it is not a body weight. Takes a decimal comma too. */
internal fun parseWeightKg(text: String, system: UnitSystem): Double? {
    val n = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
    return (if (system == UnitSystem.IMPERIAL) n / UnitFormatter.POUNDS_PER_KILOGRAM else n).takeIf { it in ProfileStore.WEIGHT_MIN..ProfileStore.WEIGHT_MAX }
}

/** Write down today's weight (#2806). The scores that need a weight use it from then on. */
@Composable
internal fun WeightDialog(nowKg: Double, system: UnitSystem, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    val shown = if (system == UnitSystem.IMPERIAL) UnitFormatter.kgToPounds(nowKg) else nowKg
    var text by remember { mutableStateOf(String.format(Locale.US, "%.1f", shown)) }
    val kg = parseWeightKg(text, system)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.surfaceOverlay,
        title = { Text(uiString(R.string.weight_today), style = NoopType.title2, color = Palette.textPrimary) },
        text = {
            OutlinedTextField(
                text, { new -> text = new.filter { it.isDigit() || it == '.' || it == ',' }.take(5) }, Modifier.fillMaxWidth(),
                suffix = { Text(if (system == UnitSystem.IMPERIAL) "lb" else "kg") }, isError = kg == null, singleLine = true,
                textStyle = AuraType.dot(40f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = { TextButton({ kg?.let(onSave) }, enabled = kg != null) { Text(uiString(R.string.l10n_journal_log_save_efc007a3)) } },
        dismissButton = { TextButton(onDismiss) { Text(uiString(R.string.l10n_hydration_screen_cancel_77dfd213), color = Palette.textSecondary) } },
    )
}
