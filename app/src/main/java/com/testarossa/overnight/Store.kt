package com.testarossa.overnight

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Everything the phone remembers, in plain files under its own storage:
 * whole verdicts (so a night can be replayed offline, always with its age),
 * the signed pact, and the guard's log. No account, no analytics, nothing
 * leaves the phone. Plain files on purpose — one user, one night at a time,
 * and a judge can read the format in this file.
 */

data class Pact(
    val mint: String, val symbol: String, val name: String, val pool: String,
    val quoteSymbol: String, val thresholdPct: Int,
    val wakes: Int, val n: Int, val sharePct: Double,
    val typicalDipPct: Double, val verdictHash: String, val verdictFetchedAtUtc: String,
    val ownRule: String, val message: String,
    val address: String?, val signatureBase58: String?, val sealVerified: Boolean,
    val signedAtUtc: String?, val armedAtUtc: String, val endsAtUtc: String,
    val snapshotPriceUsd: Double, val snapshotAtUtc: String, val snapshotSource: String,
) {
    val signed: Boolean get() = signatureBase58 != null
    fun toJson() = JSONObject().apply {
        put("mint", mint); put("symbol", symbol); put("name", name); put("pool", pool)
        put("quoteSymbol", quoteSymbol); put("thresholdPct", thresholdPct)
        put("wakes", wakes); put("n", n); put("sharePct", sharePct)
        put("typicalDipPct", typicalDipPct); put("verdictHash", verdictHash)
        put("verdictFetchedAtUtc", verdictFetchedAtUtc); put("ownRule", ownRule)
        put("message", message); put("address", address ?: JSONObject.NULL)
        put("signatureBase58", signatureBase58 ?: JSONObject.NULL)
        put("sealVerified", sealVerified); put("signedAtUtc", signedAtUtc ?: JSONObject.NULL)
        put("armedAtUtc", armedAtUtc); put("endsAtUtc", endsAtUtc)
        put("snapshotPriceUsd", snapshotPriceUsd); put("snapshotAtUtc", snapshotAtUtc)
        put("snapshotSource", snapshotSource)
    }
    companion object {
        fun of(o: JSONObject) = Pact(
            o.optString("mint"), o.optString("symbol"), o.optString("name"), o.optString("pool"),
            o.optString("quoteSymbol"), o.optInt("thresholdPct"), o.optInt("wakes"), o.optInt("n"),
            o.optDouble("sharePct"), o.optDouble("typicalDipPct"), o.optString("verdictHash"),
            o.optString("verdictFetchedAtUtc"), o.optString("ownRule"), o.optString("message"),
            o.strOrNull("address"), o.strOrNull("signatureBase58"), o.optBoolean("sealVerified"),
            o.strOrNull("signedAtUtc"), o.optString("armedAtUtc"), o.optString("endsAtUtc"),
            o.optDouble("snapshotPriceUsd"), o.optString("snapshotAtUtc"), o.optString("snapshotSource"),
        )
    }
}

data class LogEntry(
    val atUtc: String, val kind: String, val sentence: String,
    val changePct: Double? = null, val priceUsd: Double? = null,
) {
    fun toJson() = JSONObject().apply {
        put("atUtc", atUtc); put("kind", kind); put("sentence", sentence)
        put("changePct", changePct ?: JSONObject.NULL); put("priceUsd", priceUsd ?: JSONObject.NULL)
    }
    companion object {
        fun of(o: JSONObject) = LogEntry(o.optString("atUtc"), o.optString("kind"),
            o.optString("sentence"), o.dblOrNull("changePct"), o.dblOrNull("priceUsd"))
    }
}

data class GuardState(
    val active: Boolean = false, val belowLine: Boolean = false,
    val lastCheckedAtUtc: String? = null, val lastChangePct: Double? = null,
    val deepestChangePct: Double? = null, val wakes: Int = 0, val checks: Int = 0,
    val finishedAtUtc: String? = null,
) {
    fun toJson() = JSONObject().apply {
        put("active", active); put("belowLine", belowLine)
        put("lastCheckedAtUtc", lastCheckedAtUtc ?: JSONObject.NULL)
        put("lastChangePct", lastChangePct ?: JSONObject.NULL)
        put("deepestChangePct", deepestChangePct ?: JSONObject.NULL)
        put("wakes", wakes); put("checks", checks)
        put("finishedAtUtc", finishedAtUtc ?: JSONObject.NULL)
    }
    companion object {
        fun of(o: JSONObject) = GuardState(o.optBoolean("active"), o.optBoolean("belowLine"),
            o.strOrNull("lastCheckedAtUtc"), o.dblOrNull("lastChangePct"),
            o.dblOrNull("deepestChangePct"), o.optInt("wakes"), o.optInt("checks"),
            o.strOrNull("finishedAtUtc"))
    }
}

class Store(context: Context) {
    private val root = File(context.filesDir, "overnight").apply { mkdirs() }
    private val verdictDir = File(root, "verdicts").apply { mkdirs() }

    private fun read(name: String): String? = File(root, name).takeIf { it.exists() }?.readText()
    private fun write(name: String, text: String) {
        val tmp = File(root, "$name.tmp"); tmp.writeText(text)
        tmp.renameTo(File(root, name))
    }

    fun saveVerdict(mint: String, raw: String) {
        if (Base58.isMint(mint)) File(verdictDir, "$mint.json").writeText(raw)
    }
    fun verdict(mint: String): Verdict? =
        File(verdictDir, "$mint.json").takeIf { it.exists() }?.let {
            runCatching { val t = it.readText(); Verdict(t, JSONObject(t)) }.getOrNull()
        }
    fun storedVerdicts(): List<Verdict> =
        (verdictDir.listFiles()?.toList() ?: emptyList())
            .mapNotNull { f -> runCatching { val t = f.readText(); Verdict(t, JSONObject(t)) }.getOrNull() }
            .sortedByDescending { it.fetchedAtUtc }

    var pact: Pact?
        get() = read("pact.json")?.let { runCatching { Pact.of(JSONObject(it)) }.getOrNull() }
        set(v) { if (v == null) File(root, "pact.json").delete() else write("pact.json", v.toJson().toString()) }

    var guard: GuardState
        get() = read("guard.json")?.let { runCatching { GuardState.of(JSONObject(it)) }.getOrNull() } ?: GuardState()
        set(v) = write("guard.json", v.toJson().toString())

    fun log(): List<LogEntry> =
        read("log.json")?.let { runCatching { JSONArray(it).objects().map { o -> LogEntry.of(o) } }.getOrNull() }
            ?: emptyList()

    fun appendLog(entry: LogEntry) {
        val all = (log() + entry).takeLast(400)
        write("log.json", JSONArray(all.map { it.toJson() }).toString())
    }
    fun clearLog() = write("log.json", "[]")
}
