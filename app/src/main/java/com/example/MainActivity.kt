package com.example

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.ui.EchoGameScreen
import com.example.ui.theme.EchoTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      window.attributes =
        window.attributes.apply {
          layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

    setContent {
      EchoTheme {
        EchoGameScreen()
      }
    }

    window.decorView.post {
      configureImmersiveSystemBars(onlyIfVisible = false)
    }
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) {
      configureImmersiveSystemBars(onlyIfVisible = true)
    }
  }

  private fun configureImmersiveSystemBars(onlyIfVisible: Boolean) {
    val decorView = window.decorView
    if (onlyIfVisible) {
      val insets = ViewCompat.getRootWindowInsets(decorView) ?: return
      val barsVisible =
        insets.isVisible(WindowInsetsCompat.Type.statusBars()) ||
          insets.isVisible(WindowInsetsCompat.Type.navigationBars())
      if (!barsVisible) return
    }
    val controller = WindowCompat.getInsetsController(window, decorView)
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    controller.hide(WindowInsetsCompat.Type.systemBars())
  }
}
