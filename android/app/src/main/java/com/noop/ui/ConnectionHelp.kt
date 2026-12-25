package com.noop.ui

import com.noop.R
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * In-app connection walkthrough. The number-one reason a strap won't connect is the official
 * WHOOP app holding it (a strap only pairs with ONE app at a time), followed by Bluetooth being
 * off or the runtime permission not granted. This card detects each blocker and gives a one-tap
 * fix, including deep-linking straight to the WHOOP app's info screen so the user can Force stop it.
 *
 * Shown on the Live screen whenever the strap isn't bonded yet; it disappears once connected.
 */
@Composable
fun ConnectionHelp(viewModel: AppViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // Read so the checks below re-evaluate after the user fixes something.
    viewModel.live.collectAsStateWithLifecycle().value

    val perms = remember { blePermissions() }
    val btOn = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)
        ?.adapter?.isEnabled == true
    val permGranted = perms.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
    val whoopInstalled = remember { packageInstalled(context, WHOOP_PACKAGE) }

    val scan = rememberRequestScan { viewModel.connect() }
    val enableBtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { /* user toggled Bluetooth; recomposition re-reads btOn */ }

    FoldCard(uiString(R.string.l10n_connection_help_won_t_connect_run_through_these_cfef82f3)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            HelpStep(
                done = !whoopInstalled,
                title = uiString(R.string.l10n_connection_help_close_the_official_whoop_app_768d7d17),
                body = "Your strap only pairs with ONE app at a time. If the WHOOP app is connected, " +
                    "Meridian can't reach the strap. Force stop it (swiping it out of recents isn't enough).",
                actionLabel = if (whoopInstalled) "Open WHOOP app, then Force stop" else "WHOOP app isn't installed",
                enabled = whoopInstalled,
                onAction = { openAppInfo(context, WHOOP_PACKAGE) },
            )
            HelpStep(
                done = btOn,
                title = uiString(R.string.l10n_connection_help_turn_bluetooth_on_75868e97),
                body = if (btOn) "Bluetooth is on." else "Bluetooth is currently off.",
                actionLabel = if (!btOn) "Turn on Bluetooth" else null,
                enabled = !btOn,
                onAction = {
                    runCatching { enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                },
            )
            HelpStep(
                done = permGranted,
                title = uiString(R.string.l10n_connection_help_allow_nearby_devices_f7c74880),
                body = if (permGranted) "Permission granted."
                else "On Android 12+, \"Nearby devices\" is the Bluetooth permission. Meridian needs it to find your strap.",
                actionLabel = if (!permGranted) "Grant permission" else null,
                enabled = !permGranted,
                onAction = scan,
            )
            HelpStep(
                done = false,
                title = uiString(R.string.l10n_connection_help_charge_it_and_put_it_on_31b04814),
                body = "A flat or off-wrist strap won't advertise, so nothing shows up. A real phone is " +
                    "required too: an emulator has no Bluetooth.",
                actionLabel = null,
                enabled = false,
                onAction = {},
            )

            OutlinedButton(
                onClick = scan,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(uiString(R.string.l10n_connection_help_try_connecting_now_41769900), style = NoopType.body) }
        }
    }
}

@Composable
private fun HelpStep(
    done: Boolean,
    title: String,
    body: String,
    actionLabel: String?,
    enabled: Boolean,
    onAction: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            (if (done) "✓  " else "•  ") + title,
            style = NoopType.subhead,
            color = if (done) Palette.accent else Palette.textPrimary,
        )
        Text(body, style = NoopType.footnote, color = Palette.textSecondary)
        if (actionLabel != null) {
            OutlinedButton(onClick = onAction, enabled = enabled) {
                Text(actionLabel, style = NoopType.footnote)
            }
        }
    }
}

private const val WHOOP_PACKAGE = "com.whoop.android"

/** True if [pkg] is installed (used to detect the official WHOOP app). */
private fun packageInstalled(ctx: Context, pkg: String): Boolean =
    try { ctx.packageManager.getPackageInfo(pkg, 0); true } catch (e: Exception) { false }

/** Open an installed app's info screen (where the user can tap Force stop). */
internal fun openAppInfo(ctx: Context, pkg: String) {
    runCatching {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
