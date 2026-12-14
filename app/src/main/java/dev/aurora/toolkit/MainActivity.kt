package dev.aurora.toolkit

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import dev.aurora.toolkit.ui.ToolkitRoot

class MainActivity : ComponentActivity() {
    companion object {
        const val OPEN_DEVICE = "dev.aurora.toolkit.OPEN_DEVICE"
        const val OPEN_BATTERY = "dev.aurora.toolkit.OPEN_BATTERY"
    }

    private val deviceRequests = mutableIntStateOf(0)
    private val batteryRequests = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        openFromWidget(intent)
        setContent { ToolkitRoot(batteryRequests = batteryRequests.intValue, deviceRequests = deviceRequests.intValue) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openFromWidget(intent)
    }

    private fun openFromWidget(intent: Intent) {
        if (intent.getBooleanExtra(OPEN_DEVICE, false)) {
            intent.removeExtra(OPEN_DEVICE)
            deviceRequests.intValue++
        }
        if (intent.getBooleanExtra(OPEN_BATTERY, false)) {
            intent.removeExtra(OPEN_BATTERY)
            batteryRequests.intValue++
        }
    }
}
