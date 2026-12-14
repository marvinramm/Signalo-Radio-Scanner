package app.signalo

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.signalo.settings.Settings
import app.signalo.ui.SignaloRoot
import app.signalo.ui.theme.SignaloTheme
import app.signalo.ui.theme.isAppDark

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SignaloApp).container
        setContent {
            val settings by Settings.state.collectAsStateWithLifecycle()
            val dark = isAppDark(settings)
            // Status and navigation bar icons follow the app theme, not only the system one.
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            SignaloTheme(settings) {
                SignaloRoot(container)
            }
        }
    }
}
