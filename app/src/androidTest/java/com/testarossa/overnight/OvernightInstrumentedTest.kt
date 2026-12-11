package com.testarossa.overnight

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class OvernightInstrumentedTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun packageAndWidgetAreReal() {
        assertEquals("com.testarossa.overnight", context.packageName)
        val providers = AppWidgetManager.getInstance(context).installedProviders
        assertTrue(
            "the guard widget must be registered with the system, not just drawn in a README",
            providers.any { it.provider == ComponentName(context, OvernightWidget::class.java) },
        )
    }

    @Test fun verdictParsesWithMeasuredAbsenceIntact() {
        // Shape from server/API.md: null control and null recovery are
        // measured-and-absent, and a refused calibration is a screen.
        val j = JSONObject(
            """{"mint":"BbYjj2mdcWfs7iy5xYhVwhifYAVKk5tg6rD8spTofWdH",
            "token":{"name":"Shrincs Book","symbol":"SB"},
            "pool":{"address":"6RdnmjLxfeVWFMA1LoJjKwSjyoFPck17AUFtPTTg3DsW","name":"SB / SOL",
              "dexName":"PumpSwap","quote":{"symbol":"SOL"},"selection":{}},
            "fetchedAtUtc":"2026-12-11T14:58:00.000Z","period":{"label":"the coin's whole life"},
            "confidence":{"level":"too-few","label":"Only 4 sleeps."},
            "headline":{"line":"4 8-hour sleeps have ever happened in SB."},
            "horizons":{"8":{"hours":8,"candleMinutes":60,"note":null,
              "stats":{"n":4,"dipMedianPct":-20.46,"dipP10Pct":-49.81,"dipP90Pct":-7.23,
                "dipWorstPct":-49.81,"peakMedianPct":58.35,"endMedianPct":-7.01,
                "recovered":null,"genericAlert":{"thresholdPct":-10,"wakes":3,"n":4,"sharePct":75},
                "windowsWithDeadHours":0},
              "strip":[{"startUtc":"2026-12-11T02:00:00.000Z","dipPct":-20.46,"endPct":-7.01}]}},
            "sleeps8":[],"wakeCurve8":[{"thresholdPct":-10,"wakes":3,"n":4,"sharePct":75}],
            "suggestedThreshold":{"thresholdPct":null,"refused":true,"reason":"Too few."},
            "genericAlert":{"thresholdPct":-10,"wakes":3,"n":4,"sharePct":75},
            "replays":null,"control":null,"verdictHash":{"sha256":"abc"},
            "method":{"path":"closes","windows":"overlap","limits":["descriptive"],"endpoints":[]},
            "attribution":"Data by CoinGecko."}"""
        )
        val v = Verdict(j.toString(), j)
        assertEquals("SB", v.symbol)
        assertEquals(4, v.sleep8?.stats?.n)
        assertNull(v.sleep8?.stats?.recovered)
        assertNull(v.control)
        assertTrue(v.suggested.refused)
        assertNull(v.suggested.thresholdPct)
        assertEquals(3, v.wakeAt(-10)?.wakes)
    }

    @Test fun storeKeepsPactGuardAndLog() {
        val store = Store(context)
        val pact = samplePact()
        store.pact = pact
        store.guard = GuardState(active = true, checks = 2, deepestChangePct = -12.5)
        store.clearLog()
        store.appendLog(LogEntry(Instant.now().toString(), "check", "quiet", changePct = -3.0))
        assertEquals(pact.mint, store.pact?.mint)
        assertEquals(-54, store.pact?.thresholdPct)
        assertEquals(2, store.guard.checks)
        assertEquals(1, store.log().size)
        assertEquals(-3.0, store.log().first().changePct!!, 0.001)
    }

    /**
     * The worker itself, run through WorkManager's test builder. In this build
     * the backend does not answer, which is exactly the case that must not be
     * hidden: the check is counted, the miss is written to the log, nobody is
     * woken, and there is no retry loop. A night of real Doze is not claimed
     * here or anywhere else — the emulator flow proves a live check against
     * dated fixtures, and the UI prints when it last looked.
     */
    @Test fun guardWorkerLogsAMissedCheckInsteadOfHidingIt() {
        val store = Store(context)
        store.pact = samplePact()
        store.guard = GuardState(active = true)
        store.clearLog()
        val worker = TestListenableWorkerBuilder<GuardWorker>(context).build()
        val result = worker.startWork().get()
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, store.guard.checks)
        assertEquals(0, store.guard.wakes)
        assertNotNull(store.guard.lastCheckedAtUtc)
        assertTrue(store.log().isNotEmpty())
        assertTrue(store.log().last().kind in listOf("missed", "check", "refused"))
    }

    @Test fun guardStandsDownAfterItsNight() {
        val store = Store(context)
        store.pact = samplePact(endsAt = Instant.now().minusSeconds(60))
        store.guard = GuardState(active = true, checks = 31, wakes = 1, deepestChangePct = -61.0)
        store.clearLog()
        val worker = TestListenableWorkerBuilder<GuardWorker>(context).build()
        assertEquals(ListenableWorker.Result.success(), worker.startWork().get())
        assertEquals(false, store.guard.active)
        assertEquals("morning", store.log().last().kind)
    }

    private fun samplePact(endsAt: Instant = Instant.now().plusSeconds(8 * 3600)) = Pact(
        mint = "A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL", symbol = "QEPE",
        name = "Quantum Pepe", pool = "ctAdHpqLb6XFdKMjhKHRnv28uP6pe3f66ABUDv7CKhG",
        quoteSymbol = "WBTC", thresholdPct = -54, wakes = 2, n = 33, sharePct = 6.1,
        typicalDipPct = -37.8, verdictHash = "ff5f654a", verdictFetchedAtUtc = "2026-12-11T14:57:35.000Z",
        ownRule = "Check the pool before anything.", message = "Overnight — tonight's rules",
        address = null, signatureBase58 = null, sealVerified = false, signedAtUtc = null,
        armedAtUtc = Instant.now().toString(), endsAtUtc = endsAt.toString(),
        snapshotPriceUsd = 0.00023105245805140663, snapshotAtUtc = "2026-12-11T14:57:44.893Z",
        snapshotSource = "a fresh price for the exact pool",
    )
}
