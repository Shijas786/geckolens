package com.geckolens

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.geckolens.data.*
import com.geckolens.util.AlertNotifier
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

private const val JOB_ID = 8741

internal class AlertStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("geckolens_alerts", Context.MODE_PRIVATE)

    fun read(): List<PriceAlert> = runCatching {
        JSONArray(prefs.getString("items", "[]")).objects {
            PriceAlert(getString("mint"), getString("symbol"), getDouble("target"),
                AlertMetric.valueOf(getString("metric")), getBoolean("triggered"),
                text("permissions"), text("pool"), text("source"))
        }
    }.getOrDefault(emptyList())

    fun save(alerts: List<PriceAlert>) {
        prefs.edit().putString("items", JSONArray(alerts.map {
            JSONObject().put("mint", it.mint).put("symbol", it.symbol).put("target", it.target)
                .put("metric", it.metric.name).put("triggered", it.triggered)
                .put("permissions", it.permissions).put("pool", it.pool).put("source", it.source)
        }).toString()).apply()
    }

    fun schedule() {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (read().none { !it.triggered }) {
            scheduler.cancel(JOB_ID)
        } else if (scheduler.getPendingJob(JOB_ID) == null) {
            scheduler.schedule(JobInfo.Builder(JOB_ID, ComponentName(context, AlertJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60_000L).setPersisted(true).build())
        }
    }

    suspend fun check(api: GeckoLensApi) {
        for (mint in read().filterNot { it.triggered }.map { it.mint }.distinct()) {
            val audit = try {
                api.audit(mint)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
            val changed = read().any { !it.triggered && it.changes(audit).isNotEmpty() }
            val exit = if (changed) checkExit(api, audit) else null
            // Re-read after network I/O: an alert may have been removed or fired in the meantime.
            val current = read()
            val updated = current.map { alert ->
                if (alert.triggered || alert.mint != mint || !matchesAlert(alert, audit)) return@map alert
                val observed = if (alert.metric == AlertMetric.PRICE_ABOVE) audit.price else audit.liquidity
                val watching = alert.metric == AlertMetric.WATCH
                val title = "${alert.symbol} · ${alert.metric.label}" + if (watching) "" else " $${alert.target}"
                val detail = if (watching) (alert.changes(audit) + listOfNotNull(exit)).joinToString(" · ") else "Now $${observed}"
                val source = if (audit.source.contains("DEX Screener") &&
                    (audit.source == "DEX Screener" || alert.metric != AlertMetric.PRICE_ABOVE)) {
                    "Source: DEX Screener"
                } else ATTRIBUTION
                val sent = AlertNotifier.post(context, alert.hashCode(), title, "$detail · Tap to audit · $source", mint)
                alert.copy(triggered = sent)
            }
            if (updated != current) save(updated)
        }
    }

    private suspend fun checkExit(api: GeckoLensApi, audit: Audit): String {
        val unavailable = "Jupiter quote unavailable"
        val price = audit.price?.takeIf { it > 0 } ?: return unavailable
        val decimals = audit.decimals?.takeIf { it in 0..19 } ?: return unavailable
        if (audit.mint == USDC_MINT) return unavailable
        return try {
            val raw = java.math.BigDecimal.TEN.movePointRight(decimals).divideToIntegralValue(price.toBigDecimal()).toBigInteger()
            if (raw.signum() <= 0 || raw.bitLength() > 64) return unavailable
            val quote = api.quote(audit.mint, USDC_MINT, raw.toString())
            if (quote.isEstimate) unavailable else {
                val size = raw.toBigDecimal().movePointLeft(decimals).stripTrailingZeros().toPlainString()
                "Jupiter: $size ${audit.symbol} → ${quote.outAmount.toBigDecimal().movePointLeft(6)} USDC"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            unavailable
        }
    }
}

class AlertJob : JobService() {
    private var check: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        check = CoroutineScope(Dispatchers.Main).launch {
            val store = AlertStore(applicationContext)
            store.check(GeckoLensApi())
            jobFinished(params, false)
            store.schedule()
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        check?.cancel()
        return false
    }
}
