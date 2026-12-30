package com.dimensity.view

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.dimensity.view.model.AppPrefs
import com.dimensity.view.model.ConnectionRequest
import com.dimensity.view.ui.HomeScreen
import com.dimensity.view.ui.StreamScreen
import com.dimensity.view.ui.theme.DimensityTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val prefs = AppPrefs(this)

        setContent {
            DimensityTheme {
                var activeRequest by remember { mutableStateOf<ConnectionRequest?>(null) }
                var lastError by remember { mutableStateOf<String?>(null) }

                setImmersiveMode(activeRequest != null)

                val req = activeRequest
                if (req == null) {
                    HomeScreen(
                        prefs = prefs,
                        errorMessage = lastError,
                        onConnect = {
                            lastError = null
                            activeRequest = it
                        }
                    )
                } else {
                    StreamScreen(
                        request = req,
                        prefs = prefs,
                        onExit = { err ->
                            lastError = err
                            activeRequest = null
                        }
                    )
                }
            }
        }
    }

    private fun setImmersiveMode(enabled: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
