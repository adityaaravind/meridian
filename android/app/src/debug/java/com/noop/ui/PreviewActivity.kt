package com.noop.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.noop.BuildConfig
import com.noop.NoopApplication
import com.noop.data.DemoSeeder
import com.noop.data.WhoopRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Debug builds only. Opens any screen on demo data for screenshots:
 * `adb shell am start -n <package>/com.noop.ui.PreviewActivity --es route sleep`
 *
 * `--ei bpm 148` shows a pretend heart rate, since the emulator has no Bluetooth.
 * `--ez nohistory true` pretends a strap that shows a pulse and hands over no history.
 * `--es route workout` starts a workout, which normally needs a connected strap.
 * `--es check all` opens every page and looks for text that does not fit, see [LayoutCheck].
 *
 * It does not accept the terms or finish onboarding: a normal launch still shows both.
 */
class PreviewActivity : ComponentActivity() {
    private val route = mutableStateOf("today")
    private val bpm = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (BuildConfig.ENABLE_DEMO) lifecycleScope.launch(Dispatchers.IO) {
            DemoSeeder.seedIfEmpty(WhoopRepository.from(applicationContext))
            DemoSeeder.seedDemoDeviceIfNeeded((application as NoopApplication).deviceRegistry)
        }
        CardAppearance.init(this)
        AppearancePrefs.load(this)
        ProfileAvatarStore.load(this)
        BackgroundImageStore.load(this)
        BottomBarStyleStore.load(this)
        route.value = intent.getStringExtra("route") ?: "today"
        bpm.intValue = intent.getIntExtra("bpm", 0)
        setContent {
            NoopTheme {
                val vm: AppViewModel = viewModel()
                LaunchedEffect(Unit) {
                    val check = intent.getStringExtra("check") ?: return@LaunchedEffect
                    LayoutCheck.run(this@PreviewActivity, if (check == "all") LayoutCheck.routes else check.split(",")) { route.value = it }
                }
                LaunchedEffect(Unit) { if (intent.getBooleanExtra("nohistory", false)) fakeQuietStrap(vm) }
                LaunchedEffect(bpm.intValue) { if (bpm.intValue > 0) fakeHeartRate(vm, bpm.intValue) }
                key(route.value) {
                    if (route.value == "onboarding") OnboardingScreen(viewModel = vm, onFinished = {})
                    else if (route.value == "workout") {
                        remember { vm.startWorkout() }
                        LiveWorkoutScreen(vm, onClose = { route.value = "workouts" })
                    }
                    else AppRoot(viewModel = vm, startRoute = route.value)
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        route.value = intent.getStringExtra("route") ?: "today"
        bpm.intValue = intent.getIntExtra("bpm", 0)
    }

    private fun fakeQuietStrap(vm: AppViewModel) {
        val field = vm.ble.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") val flow = field.get(vm.ble) as MutableStateFlow<com.noop.ble.LiveState>
        flow.value = flow.value.copy(connected = true, bonded = true, worn = true, heartRate = 64, historySyncExperimental = true)
    }

    private suspend fun fakeHeartRate(vm: AppViewModel, around: Int) {
        val field = AppViewModel::class.java.getDeclaredField("_bpm").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") val flow = field.get(vm) as MutableStateFlow<Int?>
        val capture = AppViewModel::class.java.getDeclaredMethod("captureWorkoutSample", Int::class.java).apply { isAccessible = true }
        while (true) {
            val hr = around + (-2..2).random()
            flow.value = hr
            capture.invoke(vm, hr)
            delay(1000)
        }
    }
}
