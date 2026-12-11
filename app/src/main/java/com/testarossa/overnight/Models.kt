package com.testarossa.overnight

import org.json.JSONArray
import org.json.JSONObject

/**
 * The backend contract (server/API.md), parsed once.
 *
 * No statistic is recomputed on the phone: the slider is a lookup into
 * [Verdict.wakeCurve], replays are the server's real staircases, every share
 * arrives with its count and n. `null` in the JSON means measured-and-absent
 * (no recovery because nothing dipped 20%), never "failed to load" — the
 * nullable types below keep that distinction.
 */

fun JSONObject.strOrNull(k: String): String? = if (isNull(k)) null else optString(k).ifEmpty { null }
fun JSONObject.dblOrNull(k: String): Double? = if (isNull(k) || !has(k)) null else optDouble(k)
fun JSONObject.intOrNull(k: String): Int? = if (isNull(k) || !has(k)) null else optInt(k)
fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
fun JSONArray?.doubles(): List<Double> =
    if (this == null) emptyList() else (0 until length()).map { optDouble(it) }
fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { optString(it) }

data class Count(val count: Int, val sharePct: Double) {
    companion object { fun of(o: JSONObject?) = o?.let { Count(it.optInt("count"), it.optDouble("sharePct")) } }
}
data class Recovery(val count: Int, val of: Int, val sharePct: Double)
data class WakeLine(val thresholdPct: Int, val wakes: Int, val n: Int, val sharePct: Double) {
    companion object {
        fun of(o: JSONObject?) = o?.let {
            WakeLine(it.optInt("thresholdPct"), it.optInt("wakes"), it.optInt("n"), it.optDouble("sharePct"))
        }
    }
}

data class Stats(
    val n: Int, val dipMedianPct: Double, val dipP10Pct: Double, val dipP90Pct: Double,
    val dipWorstPct: Double, val peakMedianPct: Double, val endMedianPct: Double,
    val dipped20: Count?, val dipped30: Count?, val dipped50: Count?,
    val wokeDown20: Count?, val wokeUp20: Count?, val recovered: Recovery?,
    val genericAlert: WakeLine?, val windowsWithDeadHours: Int,
) {
    companion object {
        fun of(o: JSONObject?): Stats? = o?.let {
            Stats(
                it.optInt("n"), it.optDouble("dipMedianPct"), it.optDouble("dipP10Pct"),
                it.optDouble("dipP90Pct"), it.optDouble("dipWorstPct"), it.optDouble("peakMedianPct"),
                it.optDouble("endMedianPct"), Count.of(it.optJSONObject("dipped20")),
                Count.of(it.optJSONObject("dipped30")), Count.of(it.optJSONObject("dipped50")),
                Count.of(it.optJSONObject("wokeDown20")), Count.of(it.optJSONObject("wokeUp20")),
                it.optJSONObject("recovered")?.let { r -> Recovery(r.optInt("count"), r.optInt("of"), r.optDouble("sharePct")) },
                WakeLine.of(it.optJSONObject("genericAlert")), it.optInt("windowsWithDeadHours"),
            )
        }
    }
}

data class Mark(val startUtc: String, val dipPct: Double, val endPct: Double)
data class Horizon(val hours: Int, val candleMinutes: Int, val note: String?, val stats: Stats?, val strip: List<Mark>)
data class PathPoint(val offsetHours: Double, val atUtc: String, val changePct: Double)

data class Sleep(
    val startUtc: String, val dipPct: Double, val peakPct: Double, val endPct: Double,
    val candles: Int, val expectedCandles: Int, val path: List<PathPoint>,
) {
    companion object {
        fun of(o: JSONObject) = Sleep(
            o.optString("startUtc"), o.optDouble("dipPct"), o.optDouble("peakPct"), o.optDouble("endPct"),
            o.optInt("candles"), o.optInt("expectedCandles"),
            o.optJSONArray("path").objects().map {
                PathPoint(it.optDouble("offsetHours"), it.optString("atUtc"), it.optDouble("changePct"))
            },
        )
    }
}

data class Crossing(val thresholdPct: Int, val episodes: Int, val firstOffsetHours: Double?, val firstAtUtc: String?, val endedBelow: Boolean) {
    companion object {
        fun of(o: JSONObject?) = o?.let {
            Crossing(it.optInt("thresholdPct"), it.optInt("episodes"), it.dblOrNull("firstOffsetHours"),
                it.strOrNull("firstAtUtc"), it.optBoolean("endedBelow"))
        }
    }
}

data class Replay(
    val kind: String, val rule: String, val sleep: Sleep, val endUtc: String,
    val deeperThan: Int, val n: Int, val generic: Crossing?, val calibrated: Crossing?,
)

data class Control(
    val symbol: String, val quoteSymbol: String, val n: Int, val dipMedianPct: Double,
    val dipWorstPct: Double, val genericAlert: WakeLine?, val stripDipPct: List<Double>, val note: String,
) {
    companion object {
        fun of(o: JSONObject?) = o?.let {
            Control(it.optString("symbol"), it.optString("quoteSymbol"), it.optInt("n"),
                it.optDouble("dipMedianPct"), it.optDouble("dipWorstPct"),
                WakeLine.of(it.optJSONObject("genericAlert")),
                it.optJSONArray("stripDipPct").doubles(), it.optString("note"))
        }
    }
}

data class Suggested(
    val thresholdPct: Int?, val refused: Boolean, val reason: String,
    val wakes: Int?, val n: Int?, val sharePct: Double?,
)

class Verdict(val raw: String, val j: JSONObject) {
    val mint: String = j.optString("mint")
    val name: String = j.optJSONObject("token")?.optString("name").orEmpty()
    val symbol: String = j.optJSONObject("token")?.optString("symbol").orEmpty().ifEmpty { "?" }
    private val pool = j.optJSONObject("pool") ?: JSONObject()
    val poolAddress: String = pool.optString("address")
    val poolName: String = pool.optString("name")
    val dexName: String = pool.optString("dexName")
    val quoteSymbol: String = pool.optJSONObject("quote")?.optString("symbol").orEmpty()
    val ageHours: Double? = pool.dblOrNull("ageHours")
    val reserveUsdReported: Double? = pool.dblOrNull("reserveUsdReported")
    val volume24hUsd: Double? = pool.dblOrNull("volume24hUsd")
    val uniqueTraders24h: Int? = pool.intOrNull("uniqueTraders24h")
    val priceUsd: Double? = pool.dblOrNull("priceUsd")
    val change1hPct: Double? = pool.dblOrNull("change1hPct")
    val change24hPct: Double? = pool.dblOrNull("change24hPct")
    val selectionRule: String = pool.optJSONObject("selection")?.optString("rule").orEmpty()
    val selectionCoverage: String = pool.optJSONObject("selection")?.optString("coverage").orEmpty()
    val poolsSeen: Int? = pool.optJSONObject("selection")?.intOrNull("poolsSeen")
    val poolsAsBase: Int? = pool.optJSONObject("selection")?.intOrNull("poolsWithMintAsBase")
    val poolsAsQuote: Int? = pool.optJSONObject("selection")?.intOrNull("poolsWithMintAsQuote")

    val fetchedAtUtc: String = j.optString("fetchedAtUtc")
    val dataThroughUtc: String = j.optString("dataThroughUtc")
    val periodLabel: String = j.optJSONObject("period")?.optString("label").orEmpty()
    val confidenceLevel: String = j.optJSONObject("confidence")?.optString("level").orEmpty()
    val confidenceLabel: String = j.optJSONObject("confidence")?.optString("label").orEmpty()
    val normalHourP50: Double? = j.optJSONObject("normalHour")?.dblOrNull("p50Pct")
    val normalHourP90: Double? = j.optJSONObject("normalHour")?.dblOrNull("p90Pct")
    val normalHourN: Int = j.optJSONObject("normalHour")?.optInt("n") ?: 0
    val headlineLine: String = j.optJSONObject("headline")?.optString("line").orEmpty()
    val genericLine: String? = j.optJSONObject("headline")?.strOrNull("genericLine")
    val recoveryLine: String? = j.optJSONObject("headline")?.strOrNull("recoveryLine")
    val attribution: String = j.optString("attribution")
    val verdictHash: String = j.optJSONObject("verdictHash")?.optString("sha256").orEmpty()

    private val candles = j.optJSONObject("candles") ?: JSONObject()
    val hourlyCandles: Int = candles.optInt("hourly")
    val spanHours: Int = candles.optInt("spanHours")
    val missingHours: Int = candles.optInt("missingHours")
    val deadHours7d: Int = candles.optInt("deadHours7d")
    val wickCount: Int = candles.optJSONObject("anomalousWicks")?.optInt("count") ?: 0
    val wickOf: Int = candles.optJSONObject("anomalousWicks")?.optInt("of") ?: 0
    val wickDefinition: String = candles.optJSONObject("anomalousWicks")?.optString("definition").orEmpty()
    val wickWorst: JSONObject? = candles.optJSONObject("anomalousWicks")?.optJSONObject("worst")

    val horizons: Map<Int, Horizon> = listOf(1, 4, 8, 24).mapNotNull { h ->
        j.optJSONObject("horizons")?.optJSONObject(h.toString())?.let { o ->
            h to Horizon(h, o.optInt("candleMinutes", 60), o.strOrNull("note"),
                Stats.of(o.optJSONObject("stats")),
                o.optJSONArray("strip").objects().map {
                    Mark(it.optString("startUtc"), it.optDouble("dipPct"), it.optDouble("endPct"))
                })
        }
    }.toMap()
    val sleep8: Horizon? get() = horizons[8]
    val sleeps: List<Sleep> = j.optJSONArray("sleeps8").objects().map { Sleep.of(it) }
    val wakeCurve: List<WakeLine> = j.optJSONArray("wakeCurve8").objects().mapNotNull { WakeLine.of(it) }
    val genericAlert: WakeLine? = WakeLine.of(j.optJSONObject("genericAlert"))
    val suggested: Suggested = (j.optJSONObject("suggestedThreshold") ?: JSONObject()).let {
        Suggested(it.intOrNull("thresholdPct"), it.optBoolean("refused", true), it.optString("reason"),
            it.intOrNull("wakes"), it.intOrNull("n"), it.dblOrNull("sharePct"))
    }
    val replays: List<Replay> = listOf("typical", "worst", "latest").mapNotNull { kind ->
        j.optJSONObject("replays")?.optJSONObject(kind)?.let { o ->
            Replay(kind, o.optString("rule"), Sleep.of(o), o.optString("endUtc"),
                o.optInt("deeperThan"), o.optInt("n"),
                Crossing.of(o.optJSONObject("genericAlert")), Crossing.of(o.optJSONObject("calibratedAlert")))
        }
    }
    val control: Control? = Control.of(j.optJSONObject("control"))
    val historyStats: Stats? = Stats.of(j.optJSONObject("history8")?.optJSONObject("stats"))
    val historyNote: String? = j.optJSONObject("history8")?.strOrNull("note")
    val methodPath: String = j.optJSONObject("method")?.optString("path").orEmpty()
    val methodWindows: String = j.optJSONObject("method")?.optString("windows").orEmpty()
    val methodLimits: List<String> = j.optJSONObject("method")?.optJSONArray("limits").strings()
    val methodEndpoints: List<String> = j.optJSONObject("method")?.optJSONArray("endpoints").strings()
    val upstreamCalls: Int? = j.optJSONObject("cost")?.intOrNull("upstreamCalls")

    fun wakeAt(thresholdPct: Int): WakeLine? = wakeCurve.firstOrNull { it.thresholdPct == thresholdPct }
    fun sleepStartingAt(startUtc: String): Sleep? = sleeps.firstOrNull { it.startUtc == startUtc }
}

data class Example(
    val mint: String, val symbol: String, val name: String, val quoteSymbol: String,
    val dexName: String, val uniqueTraders24h: Int?, val change24hPct: Double?,
    val n: Int, val dipMedianPct: Double, val dipWorstPct: Double,
    val genericAlert: WakeLine?, val stripDipPct: List<Double>, val confidenceLabel: String,
)

class Examples(val j: JSONObject) {
    val fetchedAtUtc: String = j.optString("fetchedAtUtc")
    val rule: String = j.optString("rule")
    val attribution: String = j.optString("attribution")
    val control: Control? = Control.of(j.optJSONObject("control"))
    val examples: List<Example> = j.optJSONArray("examples").objects().map { o ->
        Example(o.optString("mint"), o.optString("symbol"), o.optString("name"),
            o.optString("quoteSymbol"), o.optString("dexName"), o.intOrNull("uniqueTraders24h"),
            o.dblOrNull("change24hPct"), o.optInt("n"), o.optDouble("dipMedianPct"),
            o.optDouble("dipWorstPct"), WakeLine.of(o.optJSONObject("genericAlert")),
            o.optJSONArray("stripDipPct").doubles(),
            o.optJSONObject("confidence")?.optString("label").orEmpty())
    }
}

data class Price(
    val pool: String, val baseMint: String, val symbol: String, val priceUsd: Double,
    val fetchedAtUtc: String,
) {
    companion object {
        fun of(j: JSONObject) = Price(j.optString("pool"), j.optString("baseMint"),
            j.optString("symbol"), j.optDouble("priceUsd"), j.optString("fetchedAtUtc"))
    }
}
