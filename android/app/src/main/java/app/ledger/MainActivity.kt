package app.ledger

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ledger.auth.AuthState
import app.ledger.ui.LedgerRoot
import app.ledger.ui.theme.LedgerColors
import app.ledger.ui.theme.LedgerTheme
import androidx.compose.ui.graphics.toArgb
import java.lang.ref.WeakReference

class MainActivity : ComponentActivity() {
    /** Set by shortcuts and the SMS notification: which screen to open. */
    private var launchTarget by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        val app = application as LedgerApp
        splash.setKeepOnScreenCondition { app.auth.state.value == AuthState.Checking }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(LedgerColors.Bg.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(LedgerColors.Bg.toArgb()),
        )
        launchTarget = intent?.getStringExtra(EXTRA_OPEN)
        setContent {
            LedgerTheme {
                val authState by app.auth.state.collectAsStateWithLifecycle()
                LedgerRoot(authState, launchTarget, onTargetHandled = { launchTarget = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_OPEN)?.let { launchTarget = it }
    }

    override fun onResume() {
        super.onResume()
        (application as LedgerApp).auth.activity = WeakReference(this)
    }

    override fun onPause() {
        val auth = (application as LedgerApp).auth
        if (auth.activity.get() === this) auth.activity = WeakReference(null)
        super.onPause()
    }

    companion object {
        const val EXTRA_OPEN = "open"
    }
}
