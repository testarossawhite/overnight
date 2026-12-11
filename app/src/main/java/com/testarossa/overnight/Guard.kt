package com.testarossa.overnight

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * The night guard, stated honestly.
 *
 * Android WorkManager periodic work runs at most every 15 minutes and Doze
 * may stretch that. This is not a real-time alarm and the UI never calls it
 * one — it prints when it last looked. What it does do, reliably: ask the
 * backend for the price of the exact pool the verdict measured, prove the
 * pool still belongs to the pact's mint before waking anyone, compare with
 * the snapshot taken when the pact was armed, notify once per episode below
 * the line (not once per check), and write every check into a log that stays
 * on the phone.
 */
object Guard {
    const val PERIODIC = "overnight-guard"
    const val NOW = "overnight-guard-now"
    const val CHANNEL = "night-guard"
    const val EXTRA_SCREEN = "overnight.screen"

    fun arm(context: Context) {
        val wm = WorkManager.getInstance(context)
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        wm.enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<GuardWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints).build(),
        )
        // One honest check right now, so "guarding" is never a claim about a
        // worker that has not run yet.
        wm.enqueueUniqueWork(
            NOW, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<GuardWorker>().setConstraints(constraints).build(),
        )
    }

    fun checkNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            NOW, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<GuardWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    fun disarm(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(PERIODIC); wm.cancelUniqueWork(NOW)
    }

    fun notifyWake(context: Context, pact: Pact, changePct: Double) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Night guard", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Only when a coin crosses the line you set for tonight."
            }
        )
        val open = PendingIntent.getActivity(
            context, 7,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_SCREEN, "night")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val body = "${Fmt.pct(changePct)} since ${Fmt.clock(pact.armedAtUtc)}. " +
            "Your ${if (pact.signed) "signed " else ""}line was ${Fmt.threshold(pact.thresholdPct)} — " +
            "a line that would have woken you on ${pact.wakes} of ${pact.n} sleeps this coin has had. " +
            "Your rule: ${pact.ownRule}"
        nm.notify(
            3003,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_moon_line)
                .setContentTitle("${pact.symbol} is below your line")
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .build(),
        )
    }
}

class GuardWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val store = Store(applicationContext)
        val pact = store.pact ?: return@withContext Result.success()
        var state = store.guard
        if (!state.active) return@withContext Result.success()
        val now = Instant.now()

        val ends = Fmt.instant(pact.endsAtUtc)
        if (ends != null && now.isAfter(ends)) {
            store.guard = state.copy(active = false, finishedAtUtc = now.toString())
            store.appendLog(LogEntry(now.toString(), "morning",
                "The guard stood down at ${Fmt.clock(pact.endsAtUtc)}. ${state.checks} checks, " +
                    "${state.wakes} wake${if (state.wakes == 1) "" else "s"}, deepest seen " +
                    "${Fmt.pct(state.deepestChangePct)}."))
            Guard.disarm(applicationContext)
            OvernightWidget.refresh(applicationContext)
            return@withContext Result.success()
        }

        when (val r = Api.price(pact.pool)) {
            is ApiResult.Failed -> {
                // Logged, not hidden, and never a retry loop against a 429.
                store.appendLog(LogEntry(now.toString(), "missed",
                    "Checked ${Fmt.clockOf(now)} — no price came back (${r.code ?: r.http ?: "offline"}). " +
                        "The guard will look again on its normal schedule."))
                store.guard = state.copy(lastCheckedAtUtc = now.toString(), checks = state.checks + 1)
            }
            is ApiResult.Ok -> {
                val price = Price.of(r.json)
                if (price.baseMint != pact.mint) {
                    // The pool no longer proves it is this coin. Do not wake
                    // anyone on somebody else's price.
                    store.appendLog(LogEntry(now.toString(), "refused",
                        "Checked ${Fmt.clockOf(now)} — the pool answered for a different mint " +
                            "(${Fmt.shortAddress(price.baseMint)}), so nothing was trusted and nobody was woken."))
                    store.guard = state.copy(lastCheckedAtUtc = now.toString(), checks = state.checks + 1)
                    OvernightWidget.refresh(applicationContext)
                    return@withContext Result.success()
                }
                val change = (price.priceUsd / pact.snapshotPriceUsd - 1.0) * 100.0
                val below = change <= pact.thresholdPct
                val newEpisode = below && !state.belowLine
                state = state.copy(
                    belowLine = below,
                    lastCheckedAtUtc = now.toString(),
                    lastChangePct = change,
                    deepestChangePct = minOf(state.deepestChangePct ?: change, change),
                    wakes = state.wakes + if (newEpisode) 1 else 0,
                    checks = state.checks + 1,
                )
                store.guard = state
                store.appendLog(LogEntry(now.toString(),
                    if (newEpisode) "wake" else "check",
                    when {
                        newEpisode -> "${Fmt.clockOf(now)} — ${pact.symbol} ${Fmt.pct(change)} since " +
                            "${Fmt.clock(pact.armedAtUtc)}, below your ${Fmt.threshold(pact.thresholdPct)} line. You were woken."
                        below -> "${Fmt.clockOf(now)} — still below the line at ${Fmt.pct(change)}. No second alarm for the same episode."
                        else -> "${Fmt.clockOf(now)} — ${pact.symbol} ${Fmt.pct(change)} since " +
                            "${Fmt.clock(pact.armedAtUtc)}. Above your ${Fmt.threshold(pact.thresholdPct)} line. Quiet."
                    },
                    changePct = change, priceUsd = price.priceUsd))
                if (newEpisode) Guard.notifyWake(applicationContext, pact, change)
            }
        }
        OvernightWidget.refresh(applicationContext)
        Result.success()
    }
}
