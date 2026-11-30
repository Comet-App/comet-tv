package tv.aniwaves.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.aniwaves.app.ui.navigation.AppNavHost
import tv.aniwaves.app.ui.theme.CometTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as AniwaveApp).container
        setContent {
            val dark by container.settings.dark.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalAppContainer provides container) {
                CometTheme(dark) { AppNavHost() }
            }
        }
    }
}
