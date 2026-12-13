package com.geckolens.widget

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import com.geckolens.MainActivity
import com.geckolens.R
import com.geckolens.data.Audit
import com.geckolens.data.GeckoLensApi
import java.util.Locale
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class WidgetKind(val provider: Class<out AppWidgetProvider>, val layout: Int, val title: String) {
    PIP(GeckoLensWidgetProvider::class.java, R.layout.widget_geckolens, "Pip · 3 × 2"),
    TIDE(TideWidget::class.java, R.layout.widget_tide, "Tide · 2 × 2"),
    WATCH(WatchWidget::class.java, R.layout.widget_watch, "Watchlist · 4 × 2"),
}

internal data class Pin(val mint: String, val symbol: String, val price: String, val change: String,
                        val score: String, val risk: String, val source: String = "") {
    constructor(a: Audit) : this(a.mint, a.symbol,
        a.price?.let { if (it > 0 && it < .00000001) "<$0.00000001" else String.format(Locale.US, "$%.8f", it).trimEnd('0').trimEnd('.') } ?: "—",
        a.change?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—", "${a.score}/100", a.risk.name, a.source)
    constructor(o: JSONObject) : this(o.getString("mint"), o.getString("symbol"), o.getString("price"),
        o.getString("change"), o.getString("score"), o.getString("risk"), o.optString("source", ""))
    fun json() = JSONObject().put("mint", mint).put("symbol", symbol).put("price", price)
        .put("change", change).put("score", score).put("risk", risk).put("source", source)
    val marketNote get() = when (source) {
        "CoinGecko" -> ""
        "CoinGecko + DEX Screener" -> "24h: DEX Screener"
        "DEX Screener" -> "Markets: DEX Screener"
        else -> "Source unknown"
    }
    val tag get() = mint.take(4) + "…" + mint.takeLast(4)
    val color get() = Color.parseColor(when (change.firstOrNull()) {
        '+' -> "#61EDB0"
        '-' -> "#FF8393"
        else -> "#ABAAC3"
    })
}

internal fun List<Pin>.adding(pin: Pin) = (listOf(pin) + filterNot { it.mint == pin.mint }).take(3)

internal fun List<Pin>.marketNotes(): String = withIndex().filter { it.value.marketNote.isNotEmpty() }
    .groupBy({ it.value.marketNote }, { it.index + 1 })
    .entries.joinToString(" · ") { (note, rows) ->
        if (rows.size == size) note else "${rows.joinToString(",")}. $note"
    }

class TideWidget : GeckoLensWidgetProvider(WidgetKind.TIDE)
class WatchWidget : GeckoLensWidgetProvider(WidgetKind.WATCH)

// A cold audit can outlast the launcher's broadcast deadline.
class WidgetRefreshJob : JobService() {
    private val running = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val kind = WidgetKind.entries.getOrNull(params.jobId - FIRST_JOB_ID) ?: return false
        running[params.jobId] = CoroutineScope(Dispatchers.Main).launch {
            GeckoLensWidgetProvider.refresh(applicationContext, kind)
            running.remove(params.jobId)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return false
    }

    companion object {
        const val FIRST_JOB_ID = 8750
    }
}

open class GeckoLensWidgetProvider(private val kind: WidgetKind = WidgetKind.PIP) : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != REFRESH) return super.onReceive(context, intent)
        val manager = AppWidgetManager.getInstance(context)
        onUpdate(context, manager, manager.getAppWidgetIds(ComponentName(context, kind.provider)))
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty() || kind in active) return
        render(context, kind)
        val job = JobInfo.Builder(WidgetRefreshJob.FIRST_JOB_ID + kind.ordinal,
            ComponentName(context, WidgetRefreshJob::class.java)).setOverrideDeadline(0).build()
        context.getSystemService(JobScheduler::class.java).schedule(job)
    }

    companion object {
        private const val REFRESH = "com.geckolens.REFRESH"
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        private val active = mutableSetOf<WidgetKind>()
        private val changes = MutableStateFlow(0)
        internal val revision = changes.asStateFlow()
        private fun prefs(context: Context) = context.getSharedPreferences("geckolens_widget", Context.MODE_PRIVATE)
        internal fun stale(context: Context, kind: WidgetKind) = prefs(context).getBoolean("${kind.name}_stale", false)

        internal fun pins(context: Context, kind: WidgetKind): List<Pin> {
            val p = prefs(context)
            val saved = p.getString(kind.name, null)
            if (saved == null && kind == WidgetKind.PIP && p.contains("mint")) return listOf(Pin(JSONObject(p.all)))
            val items = JSONArray(saved ?: "[]")
            return List(items.length()) { Pin(items.getJSONObject(it)) }
        }

        private fun save(context: Context, kind: WidgetKind, pins: List<Pin>, stale: Boolean = false) {
            prefs(context).edit().putString(kind.name, JSONArray(pins.map { it.json() }).toString())
                .putBoolean("${kind.name}_stale", stale).apply()
            changes.value++
            render(context, kind)
        }

        internal fun pin(context: Context, kind: WidgetKind, audit: Audit, requestWidget: Boolean = true): Boolean {
            val pin = Pin(audit)
            val watch = kind == WidgetKind.WATCH
            save(context, kind, if (watch) pins(context, kind).adding(pin) else listOf(pin),
                audit.stale || (watch && stale(context, kind)))
            if (!requestWidget) return true
            val manager = AppWidgetManager.getInstance(context)
            val provider = ComponentName(context, kind.provider)
            return manager.getAppWidgetIds(provider).isNotEmpty() ||
                (manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(provider, null, null))
        }

        internal fun remove(context: Context, mint: String) {
            val remaining = pins(context, WidgetKind.WATCH).filterNot { it.mint == mint }
            save(context, WidgetKind.WATCH, remaining, remaining.isNotEmpty() && stale(context, WidgetKind.WATCH))
        }

        internal suspend fun refresh(context: Context, kind: WidgetKind) {
            if (!active.add(kind)) return
            try {
                render(context, kind, loading = true)
                val original = pins(context, kind)
                val api = GeckoLensApi()
                val updates = coroutineScope {
                    original.map { pin -> async {
                        runCatching { api.audit(pin.mint) }.getOrNull()?.takeUnless { it.stale }?.let { Pin(it) }
                    } }.awaitAll()
                }
                if (original == pins(context, kind)) {
                    save(context, kind, original.mapIndexed { i, pin -> updates[i] ?: pin }, updates.any { it == null })
                }
            } finally {
                active.remove(kind)
                render(context, kind)
            }
        }

        private fun render(context: Context, kind: WidgetKind, loading: Boolean = false) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, kind.provider))
            if (ids.isEmpty()) return
            val pins = pins(context, kind)
            val views = RemoteViews(context.packageName, kind.layout)
            val base = kind.ordinal * 10 + 10
            fun launch(index: Int, mint: String? = null, action: String = "audit"): PendingIntent {
                val intent = Intent(context, MainActivity::class.java)
                    .putExtra("audit_mint", mint).putExtra("widget_action", action)
                return PendingIntent.getActivity(context, base + index, intent, FLAGS)
            }
            val refresh = Intent(context, kind.provider).setAction(REFRESH)
            views.setOnClickPendingIntent(R.id.refresh, PendingIntent.getBroadcast(context, base, refresh, FLAGS))
            views.setViewVisibility(R.id.spinner, if (loading) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.refresh, if (loading) View.INVISIBLE else View.VISIBLE)
            val stale = stale(context, kind)
            val note = pins.marketNotes()
            views.setTextViewText(R.id.widget_source, note)
            views.setViewVisibility(R.id.widget_source, if (note.isEmpty()) View.GONE else View.VISIBLE)
            if (kind != WidgetKind.TIDE) {
                views.setTextViewText(R.id.widget_title, when {
                    stale -> "Last known"
                    kind == WidgetKind.WATCH -> context.getString(R.string.watchlist)
                    else -> context.getString(R.string.app_name)
                })
            }
            if (kind == WidgetKind.WATCH) {
                views.setOnClickPendingIntent(R.id.scan, launch(1, action = "scan"))
                views.removeAllViews(R.id.watch_rows)
                repeat(3) { index ->
                    val pin = pins.getOrNull(index)
                    val row = RemoteViews(context.packageName, R.layout.widget_watch_row)
                    row.setTextViewText(R.id.widget_symbol, pin?.symbol ?: "+ Add token")
                    row.setTextViewText(R.id.mint_tag, pin?.tag ?: "")
                    row.setTextViewText(R.id.widget_price, pin?.price ?: "")
                    row.setTextViewText(R.id.widget_change, pin?.change ?: "")
                    if (pin != null) row.setTextColor(R.id.widget_change, pin.color)
                    row.setOnClickPendingIntent(R.id.watch_row, launch(index + 2, pin?.mint, if (pin == null) "scan" else "audit"))
                    views.addView(R.id.watch_rows, row)
                }
            } else {
                val pin = pins.firstOrNull()
                views.setTextViewText(R.id.widget_symbol, pin?.symbol ?: "Pin a token")
                views.setTextViewText(R.id.widget_price, pin?.price ?: "Open Lens")
                val label = if (stale && kind == WidgetKind.TIDE) "Last known · 24h" else "24h"
                views.setTextViewText(R.id.widget_change, "$label ${pin?.change ?: "—"}")
                if (pin != null) views.setTextColor(R.id.widget_change, pin.color)
                if (kind == WidgetKind.PIP) {
                    views.setTextViewText(R.id.widget_score, "Safety ${pin?.score ?: "—"}")
                    views.setTextColor(R.id.widget_score, Color.parseColor(when (pin?.risk) {
                        "SAFE" -> "#61EDB0"
                        "CAUTION" -> "#FFCF68"
                        "HIGH_RISK" -> "#FF8393"
                        else -> "#ABAAC3"
                    }))
                    views.setOnClickPendingIntent(R.id.alert, launch(1, pin?.mint, if (pin == null) "scan" else "alert"))
                }
                views.setOnClickPendingIntent(R.id.widget_root, launch(2, pin?.mint, if (pin == null) "scan" else "audit"))
            }
            manager.updateAppWidget(ids, views)
        }
    }
}
