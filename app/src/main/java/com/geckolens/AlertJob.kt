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
                AlertMetric.valueOf(getString("metric")), getBoolean("triggered"))
        }
    }.getOrDefault(emptyList())

    fun save(alerts: List<PriceAlert>) {
        prefs.edit().putString("items", JSONArray(alerts.map {
            JSONObject().put("mint", it.mint).put("symbol", it.symbol).put("target", it.target)
                .put("metric", it.metric.name).put("triggered", it.triggered)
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
            // Re-read after network I/O: an alert may have been removed or fired in the meantime.
            val current = read()
            val updated = current.map { alert ->
                if (alert.triggered || alert.mint != mint || !matchesAlert(alert, audit)) return@map alert
                val observed = if (alert.metric == AlertMetric.PRICE_ABOVE) audit.price else audit.liquidity
                val sent = AlertNotifier.post(context, alert.hashCode(), "${alert.symbol} · ${alert.metric.label} $${alert.target}",
                    "Now $${observed} · Tap to audit · Powered by CoinGecko API", mint)
                alert.copy(triggered = sent)
            }
            if (updated != current) save(updated)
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
