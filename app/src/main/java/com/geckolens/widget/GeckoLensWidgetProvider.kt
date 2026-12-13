package com.geckolens.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import com.geckolens.MainActivity
import com.geckolens.R
import com.geckolens.data.Audit
import com.geckolens.data.GeckoLensApi
import com.geckolens.data.RiskLevel
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GeckoLensWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids)
        val mint = preferences(context).getString("mint", null) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val audit = runCatching { GeckoLensApi(connectTimeoutMs = 2_000, readTimeoutMs = 5_000).audit(mint) }.getOrNull()
                if (audit != null && !audit.stale && preferences(context).getString("mint", null) == mint) {
                    save(context, audit)
                    render(context, manager, ids)
                } else if (preferences(context).getString("mint", null) == mint) {
                    render(context, manager, ids, stale = true)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private fun preferences(context: Context) = context.getSharedPreferences("geckolens_widget", Context.MODE_PRIVATE)
        fun pinnedMint(context: Context): String? = preferences(context).getString("mint", null)

        fun pin(context: Context, audit: Audit): Boolean {
            save(context, audit)
            val manager = AppWidgetManager.getInstance(context)
            val provider = android.content.ComponentName(context, GeckoLensWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(provider)
            render(context, manager, ids)
            return ids.isNotEmpty() || (manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(provider, null, null))
        }

        private fun save(context: Context, audit: Audit) {
            preferences(context).edit().putString("mint", audit.mint).putString("symbol", audit.symbol)
                .putString("price", audit.price?.let { String.format(Locale.US, "$%.8f", it).trimEnd('0').trimEnd('.') } ?: "—")
                .putString("change", audit.change?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—")
                .putString("score", "${audit.score}/100")
                .putString("risk", audit.risk.name).apply()
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray, stale: Boolean = false) {
            val prefs = preferences(context)
            val mint = prefs.getString("mint", null)
            val views = RemoteViews(context.packageName, R.layout.widget_geckolens)
            views.setTextViewText(R.id.widget_symbol, prefs.getString("symbol", "Pin a token"))
            views.setTextViewText(R.id.widget_price, prefs.getString("price", "—"))
            val change = prefs.getString("change", "—").orEmpty()
            views.setTextViewText(R.id.widget_change, "24h $change")
            views.setTextColor(R.id.widget_change, Color.parseColor(when {
                change.startsWith("+") -> "#61EDB0"
                change.startsWith("-") -> "#FF8393"
                else -> "#ABAAC3"
            }))
            views.setTextViewText(R.id.widget_score, "Safety ${prefs.getString("score", "—")}")
            views.setTextColor(R.id.widget_score, Color.parseColor(when (prefs.getString("risk", null)) {
                RiskLevel.SAFE.name -> "#61EDB0"
                RiskLevel.CAUTION.name -> "#FFCF68"
                RiskLevel.HIGH_RISK.name -> "#FF8393"
                else -> "#ABAAC3"
            }))
            views.setTextViewText(R.id.widget_attribution, "Powered by CoinGecko" + if (stale) " · Last known" else "")
            val intent = Intent(context, MainActivity::class.java).putExtra("audit_mint", mint)
            views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            manager.updateAppWidget(ids, views)
        }
    }
}
