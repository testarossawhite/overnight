package com.testarossa.overnight

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Numbers as a person reads them at 3 a.m. Minus sign is a real minus. */
object Fmt {
    fun pct(v: Double?, digits: Int = 1): String {
        if (v == null || v.isNaN()) return "—"
        val s = String.format(Locale.US, "%.${digits}f", abs(v))
        return (if (v < 0) "−" else if (v > 0) "+" else "") + s + "%"
    }
    /** The verdict number: no plus sign theatre, whole percent when it is deep. */
    fun pctBig(v: Double): String =
        if (abs(v) >= 10) (if (v < 0) "−" else "") + abs(v).roundToInt() + "%" else pct(v, 1).removePrefix("+")
    fun threshold(v: Int): String = "−" + abs(v) + "%"
    fun usd(v: Double?): String = when {
        v == null -> "—"
        v >= 1_000_000 -> String.format(Locale.US, "$%.1fM", v / 1_000_000)
        v >= 1_000 -> String.format(Locale.US, "$%.0fk", v / 1_000)
        v >= 1 -> String.format(Locale.US, "$%.2f", v)
        v >= 0.01 -> String.format(Locale.US, "$%.4f", v)
        else -> String.format(Locale.US, "$%.8f", v).trimEnd('0')
    }
    fun count(v: Int?): String = v?.let { String.format(Locale.US, "%,d", it) } ?: "—"
    fun shortAddress(a: String?): String =
        if (a == null || a.length < 10) a.orEmpty() else a.take(4) + "…" + a.takeLast(4)

    fun instant(iso: String?): Instant? = iso?.let { runCatching { Instant.parse(it) }.getOrNull() }
    private fun fmt(iso: String?, pattern: String, zone: ZoneId = ZoneId.systemDefault()): String =
        instant(iso)?.let { DateTimeFormatter.ofPattern(pattern, Locale.US).withZone(zone).format(it) } ?: "—"
    fun clock(iso: String?): String = fmt(iso, "HH:mm")
    fun clockUtc(iso: String?): String = fmt(iso, "HH:mm", ZoneId.of("UTC"))
    fun dayClock(iso: String?): String = fmt(iso, "d MMM HH:mm")
    fun dayClockUtc(iso: String?): String = fmt(iso, "d MMM HH:mm", ZoneId.of("UTC")) + " UTC"
    fun day(iso: String?): String = fmt(iso, "EEEE d MMMM")
    fun clockOf(instant: Instant): String =
        DateTimeFormatter.ofPattern("HH:mm", Locale.US).withZone(ZoneId.systemDefault()).format(instant)

    fun age(iso: String?, now: Instant = Instant.now()): String {
        val t = instant(iso) ?: return "age unknown"
        val s = (now.epochSecond - t.epochSecond).coerceAtLeast(0)
        return when {
            s < 90 -> "just now"
            s < 3600 -> "${s / 60} min old"
            s < 86_400 -> String.format(Locale.US, "%.1f h old", s / 3600.0)
            else -> "${s / 86_400} d old"
        }
    }
    /** Server sentences carry ASCII hyphens; the screen sets a real minus. */
    fun prose(s: String?): String =
        s.orEmpty().replace(Regex("(?<=^|[\\s(])-(?=\\d)"), "−")
    fun hours(v: Double?): String = when {
        v == null -> "—"
        v < 48 -> String.format(Locale.US, "%.0f hours old", v)
        else -> String.format(Locale.US, "%.0f days old", v / 24)
    }
}
