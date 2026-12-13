package com.opentune.app.ui.theme

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import java.util.function.Consumer

/** The phone's current [DeviceEffects], kept up to date while this is on screen. */
@Composable
fun rememberDeviceEffects(): DeviceEffects {
    val context = LocalContext.current
    var effects by remember(context) { mutableStateOf(context.readDeviceEffects()) }
    DisposableEffect(context) {
        val stopListening = context.onDeviceEffectsChanged { effects = context.readDeviceEffects() }
        effects = context.readDeviceEffects()
        onDispose { stopListening() }
    }
    return effects
}

private fun Context.readDeviceEffects() = DeviceEffects(
    blurOff = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !windowManager.isCrossWindowBlurEnabled,
    batterySaver = getSystemService(PowerManager::class.java).isPowerSaveMode,
    lowMemory = getSystemService(ActivityManager::class.java).isLowRamDevice,
    animationsOff = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f,
)

/** Calls [onChange] on the main thread until the returned function is called. */
private fun Context.onDeviceEffectsChanged(onChange: () -> Unit): () -> Unit {
    val batterySaver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onChange()
    }
    ContextCompat.registerReceiver(
        this,
        batterySaver,
        IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
        ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    val animations = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = onChange()
    }
    contentResolver.registerContentObserver(
        Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
        false,
        animations,
    )
    val stopBlur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) onBlurChanged(onChange) else null
    return {
        unregisterReceiver(batterySaver)
        contentResolver.unregisterContentObserver(animations)
        stopBlur?.invoke()
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun Context.onBlurChanged(onChange: () -> Unit): () -> Unit {
    val listener = Consumer<Boolean> { onChange() }
    val manager = windowManager
    manager.addCrossWindowBlurEnabledListener(mainExecutor, listener)
    return { manager.removeCrossWindowBlurEnabledListener(listener) }
}

private val Context.windowManager: WindowManager get() = getSystemService(WindowManager::class.java)
