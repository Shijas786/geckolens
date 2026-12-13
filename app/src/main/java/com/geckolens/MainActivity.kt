package com.geckolens

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.geckolens.ui.GeckoLensScreen
import com.geckolens.ui.theme.GeckolensTheme
import com.geckolens.util.AlertNotifier
import com.geckolens.util.FeedbackEngine
import com.geckolens.util.sharedMint
import android.widget.Toast

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        AlertNotifier.register(this)
        openWidget(intent)
        setContent { GeckolensTheme { GeckoLensScreen(this, model) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openWidget(intent)
    }

    override fun onStart() {
        super.onStart()
        FeedbackEngine.start(this)
        model.monitorAlerts(true)
    }

    override fun onStop() {
        FeedbackEngine.stop()
        model.monitorAlerts(false)
        super.onStop()
    }

    private fun openWidget(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val mint = sharedMint(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty())
            intent.action = Intent.ACTION_MAIN
            if (mint != null) model.openAudit(mint)
            else Toast.makeText(this, "Share a single Solana token mint to audit it.", Toast.LENGTH_LONG).show()
            return
        }
        val action = intent.getStringExtra("widget_action")
        intent.removeExtra("widget_action")
        if (action == "scan") {
            model.closeAudit()
            model.scanRequested.value = true
        } else intent.getStringExtra("audit_mint")?.let {
            model.openAudit(it, openAlert = action == "alert")
            intent.removeExtra("audit_mint")
        }
    }
}
