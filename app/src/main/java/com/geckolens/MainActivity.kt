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
        model.monitorAlerts(true)
    }

    override fun onStop() {
        model.monitorAlerts(false)
        super.onStop()
    }

    private fun openWidget(intent: Intent) {
        intent.getStringExtra("audit_mint")?.let {
            model.openAudit(it)
            intent.removeExtra("audit_mint")
        }
    }
}
