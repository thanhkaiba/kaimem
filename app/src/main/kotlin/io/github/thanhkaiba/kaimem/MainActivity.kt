package io.github.thanhkaiba.kaimem

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import io.github.thanhkaiba.kaimem.ui.KaiMemRoot
import io.github.thanhkaiba.kaimem.ui.theme.KaiMemTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Reopened from the recents list, the activity gets its first intent again; the camera
        // or the note sheet it once asked for must not open a second time.
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromRecents) viewModel.requestOpen(target(intent))
        setContent {
            KaiMemTheme {
                KaiMemRoot(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        viewModel.requestOpen(target(intent))
    }

    override fun onResume() {
        super.onResume()
        viewModel.onForeground()
    }

    /** Where the intent asks to go: set by notifications and the widget, or implied by a launcher shortcut. */
    private fun target(intent: Intent?): String? = intent?.getStringExtra(EXTRA_OPEN) ?: when (intent?.action) {
        ACTION_SCAN -> OPEN_SCAN
        ACTION_QUICK -> OPEN_QUICK
        else -> null
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val OPEN_NOW = "now"
        const val OPEN_SCAN = "scan"
        const val OPEN_QUICK = "quick"
        const val OPEN_MORNING = "morning"
        const val OPEN_EVENING = "evening"
        const val OPEN_FOCUS = "focus"

        private const val ACTION_SCAN = "io.github.thanhkaiba.kaimem.OPEN_SCAN"
        private const val ACTION_QUICK = "io.github.thanhkaiba.kaimem.OPEN_QUICK"
    }
}
