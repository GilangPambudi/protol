package dev.pambudi.protol

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pambudi.protol.data.AppStore
import dev.pambudi.protol.ui.AppRoot
import dev.pambudi.protol.ui.theme.ProtolTheme
import dev.pambudi.protol.util.Locales

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Locales.wrap(newBase, AppStore.languageOf(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppStore.init(this)
        enableEdgeToEdge()
        setContent {
            val settings by AppStore.settings.collectAsStateWithLifecycle()
            val first = remember { settings.language }
            LaunchedEffect(settings.language) {
                val needsRecreate = Locales.apply(this@MainActivity, settings.language)
                if (needsRecreate && settings.language != first) recreate()
            }
            ProtolTheme(settings.theme, settings.palette) {
                AppRoot()
            }
        }
    }
}
