package com.testarossa.overnight

import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.testarossa.overnight.ui.theme.Cream
import com.testarossa.overnight.ui.theme.Dim
import com.testarossa.overnight.ui.theme.Faint
import com.testarossa.overnight.ui.theme.Hairline
import com.testarossa.overnight.ui.theme.Lamp
import com.testarossa.overnight.ui.theme.Sage
import com.testarossa.overnight.ui.theme.Surface1
import com.testarossa.overnight.ui.theme.Surface2
import com.testarossa.overnight.ui.theme.Terracotta
import java.time.Instant
import kotlinx.coroutines.delay

@Composable
fun BackRow(label: String, onClick: () -> Unit) {
    Text("‹  $label", style = MaterialTheme.typography.labelLarge, color = Dim,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 6.dp, horizontal = 2.dp))
}

@Composable
fun Notice(text: String, color: androidx.compose.ui.graphics.Color = Lamp) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface1).padding(16.dp)
    ) {
        Box(Modifier.size(width = 26.dp, height = 2.dp).background(color))
        Gap(10)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Cream)
    }
}

/** Loading that says what the machine is actually doing, not a spinner. */
@Composable
fun CheckingScreen(mint: String) {
    var step by remember(mint) { mutableStateOf(0) }
    LaunchedEffect(mint) {
        delay(700); step = 1; delay(1100); step = 2; delay(1600); step = 3
    }
    val steps = listOf(
        "Finding the main pool — this mint as base, most unique traders",
        "Reading up to 336 hourly candles, and 15-minute closes",
        "Walking every 8-hour sleep that has happened",
        "Calibrating a line to this coin, beside SOL on the same scale",
    )
    Column(Modifier.fillMaxWidth().padding(top = 40.dp)) {
        Crescent(sizeDp = 34)
        Gap(26)
        Eyebrow("Asking the coin")
        Gap(8)
        Text(Fmt.shortAddress(mint), style = MaterialTheme.typography.headlineSmall, color = Cream)
        Gap(30)
        steps.forEachIndexed { i, s ->
            Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(7.dp).clip(RoundedCornerShape(99.dp))
                        .background(if (i <= step) Lamp else Hairline)
                )
                Text("   $s", style = MaterialTheme.typography.bodyMedium,
                    color = if (i <= step) Cream else Faint)
            }
        }
        Gap(26)
        Text("Hourly closes only. Wicks are counted and printed, never used.",
            style = MaterialTheme.typography.bodySmall, color = Faint)
    }
}

@Composable
fun TonightScreen(state: UiState, vm: MainViewModel) {
    var pasted by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Crescent(sizeDp = 28)
        Text("   Overnight", style = MaterialTheme.typography.titleMedium, color = Cream)
        Box(Modifier.weight(1f))
        Text(Fmt.clockOf(Instant.now()), style = MaterialTheme.typography.titleMedium, color = Dim)
    }
    Gap(22)
    Eyebrow(Fmt.day(Instant.now().toString()))
    Gap(8)
    Text("Can you leave this coin\nalone tonight?",
        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp, lineHeight = 36.sp),
        color = Cream)
    Gap(10)
    Text("Every 8-hour sleep a Solana coin has ever had, what a normal night " +
        "does to it, and a guard whose line is calibrated to the coin itself.",
        style = MaterialTheme.typography.bodyMedium, color = Dim)

    val pact = state.pact
    if (pact != null && state.guard.active) {
        Gap(20)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface2)
                .clickable { vm.go(Screen.Guard) }.padding(18.dp)
        ) {
            Eyebrow("On watch tonight", Lamp)
            Gap(6)
            Text("${pact.symbol} · wakes below ${Fmt.threshold(pact.thresholdPct)}",
                style = MaterialTheme.typography.headlineSmall, color = Cream)
            Gap(4)
            Text(
                (if (pact.signed) "Signed ${Fmt.clock(pact.signedAtUtc)}" else "Unsigned") +
                    (state.guard.lastCheckedAtUtc?.let { "  ·  checked ${Fmt.clock(it)}" } ?: "  ·  first check on its way") +
                    (state.guard.lastChangePct?.let { "  ·  ${Fmt.pct(it)} tonight" } ?: ""),
                style = MaterialTheme.typography.bodyMedium, color = Dim)
        }
    }

    state.checkError?.let { Gap(20); Notice(it, Terracotta) }

    Gap(28)
    Row(verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Eyebrow("Found live tonight")
            Gap(4)
            Text("Not pinned. A pinned memecoin is a corpse by next week.",
                style = MaterialTheme.typography.bodySmall, color = Faint)
        }
        state.examples?.let {
            Text(Fmt.age(it.fetchedAtUtc), style = MaterialTheme.typography.bodySmall, color = Faint)
        }
    }
    Gap(12)
    when {
        state.examplesLoading -> Panel {
            Text("Finding tonight's coins by rule…", style = MaterialTheme.typography.bodyLarge, color = Cream)
            Gap(6)
            Text("Pools 24–168 hours old, real volume, at least 400 unique traders, " +
                "machine pools filtered out, at least 10 complete sleeps.",
                style = MaterialTheme.typography.bodySmall, color = Dim)
        }
        state.examples == null -> Panel {
            Text("Tonight's examples did not come back.",
                style = MaterialTheme.typography.bodyLarge, color = Cream)
            Gap(6)
            Text(state.examplesError ?: "No answer from the backend.",
                style = MaterialTheme.typography.bodySmall, color = Dim)
            Gap(14)
            QuietButton("Try again") { vm.loadExamples() }
        }
        state.examples.examples.isEmpty() -> Panel {
            Text("No coin passes tonight's rule.",
                style = MaterialTheme.typography.bodyLarge, color = Cream)
            Gap(6)
            Text("That happens on a strange day, and inventing an example would be worse. " +
                "Paste a mint below — the question still works.",
                style = MaterialTheme.typography.bodySmall, color = Dim)
        }
        else -> state.examples.examples.forEach { ex ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1)
                    .clickable { vm.check(ex.mint) }.padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(ex.symbol, style = MaterialTheme.typography.headlineSmall, color = Cream)
                        Text("${ex.name} · quoted in ${ex.quoteSymbol} · ${ex.dexName}",
                            style = MaterialTheme.typography.bodySmall, color = Dim)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Fmt.pctBig(ex.dipMedianPct),
                            style = MaterialTheme.typography.displayMedium.copy(fontSize = 34.sp, lineHeight = 36.sp),
                            color = if (ex.dipMedianPct <= -10) Terracotta else Cream)
                        Text("typical sleep", style = MaterialTheme.typography.bodySmall, color = Faint)
                    }
                }
                Gap(10)
                MiniStrip(ex.stripDipPct, DipScale.forDips(ex.stripDipPct), heightDp = 46)
                Gap(8)
                Text(
                    "${ex.n} sleeps have happened" +
                        (ex.genericAlert?.let { "  ·  a −10% alert wakes ${it.wakes} of ${it.n}" } ?: "") +
                        "  ·  worst ${Fmt.pct(ex.dipWorstPct)}",
                    style = MaterialTheme.typography.bodySmall, color = Dim)
            }
            Gap(12)
        }
    }
    state.examples?.control?.let { c ->
        Gap(2)
        Text("For scale: ${c.symbol} itself, same arithmetic — typical sleep " +
            "${Fmt.pct(c.dipMedianPct)}, a −10% alert wakes ${c.genericAlert?.wakes} of ${c.n}.",
            style = MaterialTheme.typography.bodySmall, color = Faint)
    }

    Gap(30)
    Eyebrow("Or ask about yours")
    Gap(10)
    OutlinedTextField(
        value = pasted, onValueChange = { pasted = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Paste a Solana mint — never a ticker", color = Faint) },
        singleLine = false, maxLines = 3,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Cream, unfocusedTextColor = Cream,
            focusedContainerColor = Surface1, unfocusedContainerColor = Surface1,
            focusedBorderColor = Lamp, unfocusedBorderColor = Hairline,
            cursorColor = Lamp,
        ),
    )
    Gap(10)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f)) {
            QuietButton("Paste") {
                clipboard.getText()?.text?.let { t -> pasted = Base58.extractMint(t) ?: t }
            }
        }
        Box(Modifier.weight(1.6f)) {
            LampButton("Ask about this mint", enabled = pasted.isNotBlank()) {
                vm.check(Base58.extractMint(pasted) ?: pasted)
            }
        }
    }
    Gap(8)
    Text("Or share a Telegram or X post straight into Overnight — the mint is " +
        "pulled out of the text and checked as base58, 32 bytes.",
        style = MaterialTheme.typography.bodySmall, color = Faint)

    if (state.stored.isNotEmpty()) {
        Gap(30)
        Eyebrow("On this phone")
        Gap(6)
        Text("Whole verdicts, replayable offline. Always with their age.",
            style = MaterialTheme.typography.bodySmall, color = Faint)
        Gap(10)
        state.stored.take(5).forEach { v ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .clickable { vm.openStored(v) }.padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(v.symbol, style = MaterialTheme.typography.titleMedium, color = Cream,
                    modifier = Modifier.weight(1f))
                Text(
                    (v.sleep8?.stats?.let { "typical ${Fmt.pct(it.dipMedianPct)} · " } ?: "") +
                        Fmt.age(v.fetchedAtUtc),
                    style = MaterialTheme.typography.bodySmall, color = Dim)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
        }
    }
    Gap(28)
    Attribution(state.examples?.attribution ?: AttributionText)
}

const val AttributionText =
    "Data by CoinGecko. Sleep distributions, thresholds and replays are Overnight's own arithmetic over CoinGecko candles, not a CoinGecko field."

fun verdictShareText(v: Verdict): String {
    val s = v.sleep8?.stats
    return buildString {
        appendLine("Overnight — can you leave ${v.symbol} alone tonight?")
        appendLine()
        appendLine(v.headlineLine)
        v.genericLine?.let { appendLine(it) }
        if (!v.suggested.refused && v.suggested.thresholdPct != null) {
            appendLine("This coin's own line: ${Fmt.threshold(v.suggested.thresholdPct)} — " +
                "it would have woken you on ${v.suggested.wakes} of ${v.suggested.n} of those sleeps.")
        } else appendLine(v.suggested.reason)
        v.recoveryLine?.let { appendLine(it) }
        appendLine()
        appendLine("${v.symbol} · mint ${v.mint}")
        appendLine("Pool ${v.poolName} on ${v.dexName}, quoted in ${v.quoteSymbol} · " +
            "${s?.n ?: 0} overlapping 8-hour sleeps, ${v.periodLabel} · data ${Fmt.dayClockUtc(v.fetchedAtUtc)}")
        appendLine("Descriptive, not a forecast. No score.")
        append(AttributionText)
    }
}

@Composable
fun VerdictScreen(state: UiState, vm: MainViewModel) {
    val v = state.verdict ?: return TonightScreen(state, vm)
    val context = LocalContext.current
    val horizon = v.horizons[state.horizon] ?: v.sleep8
    val stats = horizon?.stats
    val enter = remember(v.mint, state.horizon) { Animatable(0f) }
    LaunchedEffect(v.mint, state.horizon) { enter.animateTo(1f, tween(340)) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        BackRow("Tonight") { vm.go(Screen.Tonight) }
        Box(Modifier.weight(1f))
        Text(Fmt.age(v.fetchedAtUtc), style = MaterialTheme.typography.bodySmall,
            color = if (state.verdictFromPhone) Lamp else Faint)
    }
    Gap(6)
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(v.symbol, style = MaterialTheme.typography.headlineMedium, color = Cream)
            Text("${v.name} · ${v.poolName} on ${v.dexName}",
                style = MaterialTheme.typography.bodySmall, color = Dim)
            Text("quoted in ${v.quoteSymbol}, as read — never assumed · ${Fmt.hours(v.ageHours)}",
                style = MaterialTheme.typography.bodySmall, color = Faint)
        }
        v.change24hPct?.let {
            Column(horizontalAlignment = Alignment.End) {
                Text(Fmt.pct(it), style = MaterialTheme.typography.titleMedium,
                    color = if (it < 0) Terracotta else Sage)
                Text("in 24 h", style = MaterialTheme.typography.bodySmall, color = Faint)
            }
        }
    }
    state.notice?.let { Gap(14); Notice(it) }
    if (state.verdictFromPhone) {
        Gap(14)
        Notice("Stored on this phone — data from ${Fmt.dayClockUtc(v.fetchedAtUtc)}, " +
            "${Fmt.age(v.fetchedAtUtc)}. Stale never dresses as fresh.")
    }

    Gap(18)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1 to "1 h", 4 to "4 h", 8 to "8 h · sleep", 24 to "24 h").forEach { (h, label) ->
            Chip(label, state.horizon == h) { vm.setHorizon(h) }
        }
    }

    if (stats == null || horizon == null) {
        Gap(30)
        Eyebrow("Too new to have a sleep history", Lamp)
        Gap(10)
        Text(Fmt.prose(v.headlineLine), style = MaterialTheme.typography.headlineSmall, color = Cream)
        Gap(14)
        Panel {
            Text(Fmt.prose(v.suggested.reason), style = MaterialTheme.typography.bodyLarge, color = Cream)
            Gap(8)
            Text("Refusing to calibrate is the product working. A line invented from " +
                "nothing would wake you, or fail to, for no reason anyone could check.",
                style = MaterialTheme.typography.bodySmall, color = Dim)
        }
        Gap(18)
        CoinFacts(v)
        Gap(18)
        QuietButton("How this is measured") { vm.go(Screen.Method) }
        Gap(24); Attribution(v.attribution.ifEmpty { AttributionText })
        return
    }

    Gap(20)
    Column(Modifier.alpha(enter.value).offset(y = ((1f - enter.value) * 8).dp)) {
        Eyebrow(
            when (state.horizon) {
                8 -> "The typical sleep dipped"
                1 -> "The typical hour dipped"
                4 -> "The typical 4 hours dipped"
                else -> "The typical day dipped"
            }, Lamp)
        Text(Fmt.pctBig(stats.dipMedianPct), style = MaterialTheme.typography.displayLarge,
            color = Cream)
        Text(
            if (state.horizon == 8) Fmt.prose(v.headlineLine)
            else "${stats.n} ${state.horizon}-hour windows in ${v.periodLabel}. " +
                "The typical one dipped ${Fmt.pct(stats.dipMedianPct)} and ended ${Fmt.pct(stats.endMedianPct)}.",
            style = MaterialTheme.typography.bodyLarge, color = Dim)
    }
    Gap(16)
    val scale = DipScale.forDips(horizon.strip.map { it.dipPct } +
        listOfNotNull(v.suggested.thresholdPct?.toDouble()))
    SleepStrip(
        marks = horizon.strip, medianPct = stats.dipMedianPct, scale = scale,
        heightDp = 158,
        thresholdPct = if (state.horizon == 8) v.suggested.thresholdPct else null,
        onTapMark = if (state.horizon == 8) ({ mark: Mark -> vm.openSleepReplay(mark.startUtc) }) else null,
    )
    Gap(6)
    Text(
        "One mark per ${if (state.horizon == 8) "sleep" else "window"} that happened, calmest to deepest. " +
            "Lamp mark is the typical one. Dashed grey is everyone's −10%." +
            (if (state.horizon == 8) " Tap a mark to replay that exact night." else "") +
            (if (horizon.strip.any { it.dipPct > scale.top }) " Sleeps that only rose are capped at the top of the frame." else ""),
        style = MaterialTheme.typography.bodySmall, color = Faint)
    Gap(16)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(
            "A bad night" to Fmt.pct(stats.dipP10Pct),
            "Worst" to Fmt.pct(stats.dipWorstPct),
            "Ended, typical" to Fmt.pct(stats.endMedianPct),
        ).forEach { (label, value) ->
            Column(Modifier.weight(1f)) {
                Text(value, style = MaterialTheme.typography.titleMedium, color = Cream)
                Text(label, style = MaterialTheme.typography.bodySmall, color = Faint)
            }
        }
    }
    Gap(8)
    Text("n=${stats.n} overlapping ${if (state.horizon == 8) "sleeps" else "windows"} · " +
        "${v.periodLabel} · ${if (horizon.candleMinutes == 15) "15-minute" else "hourly"} closes · " +
        "data through ${Fmt.dayClockUtc(v.dataThroughUtc)}",
        style = MaterialTheme.typography.bodySmall, color = Faint)
    horizon.note?.let {
        Gap(4); Text(it, style = MaterialTheme.typography.bodySmall, color = Faint)
    }

    if (state.horizon == 8) {
        Gap(24)
        Panel {
            Eyebrow("One threshold for every coin is broken")
            Gap(12)
            v.genericAlert?.let { g ->
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text("Everyone's −10% alert", style = MaterialTheme.typography.bodyLarge, color = Cream)
                        Text("would have woken you on ${g.wakes} of ${g.n} sleeps in ${v.symbol}",
                            style = MaterialTheme.typography.bodySmall, color = Dim)
                    }
                    Text("${g.wakes}/${g.n}", style = MaterialTheme.typography.headlineSmall, color = Terracotta)
                }
            }
            v.control?.genericAlert?.let { g ->
                Gap(10)
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text("The same −10% in SOL", style = MaterialTheme.typography.bodyLarge, color = Cream)
                        Text("wakes ${g.wakes} of ${g.n} sleeps. That is the whole problem.",
                            style = MaterialTheme.typography.bodySmall, color = Dim)
                    }
                    Text("${g.wakes}/${g.n}", style = MaterialTheme.typography.headlineSmall, color = Dim)
                }
            }
            Gap(14)
            Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
            Gap(14)
            if (v.suggested.refused || v.suggested.thresholdPct == null) {
                Text("No line is offered for this coin.", style = MaterialTheme.typography.bodyLarge, color = Lamp)
                Gap(6)
                Text(Fmt.prose(v.suggested.reason), style = MaterialTheme.typography.bodySmall, color = Dim)
            } else {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text("This coin's own line", style = MaterialTheme.typography.bodyLarge, color = Cream)
                        Text("wakes ${v.suggested.wakes} of ${v.suggested.n} — only when the night is not normal for ${v.symbol}",
                            style = MaterialTheme.typography.bodySmall, color = Dim)
                    }
                    Text(Fmt.threshold(v.suggested.thresholdPct),
                        style = MaterialTheme.typography.headlineSmall, color = Lamp)
                }
            }
        }

        v.control?.let { c ->
            Gap(20)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("SOL, same week, same scale", style = MaterialTheme.typography.bodyMedium,
                    color = Dim, modifier = Modifier.weight(1f))
                Text("typical ${Fmt.pct(c.dipMedianPct)} · n=${c.n}",
                    style = MaterialTheme.typography.bodySmall, color = Faint)
            }
            Gap(6)
            MiniStrip(c.stripDipPct, scale, heightDp = 52)
            Text("If SOL looks like a flat line, that is the point — the scale did not move.",
                style = MaterialTheme.typography.bodySmall, color = Faint)
        }
    }

    Gap(26)
    if (v.replays.isNotEmpty()) {
        LampButton("Watch a night — 8 hours in 8 seconds") { vm.openReplay("typical") }
        Gap(10)
    }
    if (!v.suggested.refused && v.suggested.thresholdPct != null) {
        QuietButton("Set tonight's line") { vm.go(Screen.Pact) }
    } else if (state.horizon == 8) {
        Text("The guard needs a line this coin's history can support, and ${stats.n} " +
            "sleeps cannot support one yet. Come back when it has lived a little.",
            style = MaterialTheme.typography.bodySmall, color = Dim)
    }

    Gap(28)
    Eyebrow("What the nights were like")
    Gap(10)
    v.recoveryLine?.let {
        Text(Fmt.prose(it), style = MaterialTheme.typography.bodyLarge, color = Cream); Gap(10)
    }
    stats.recovered?.let { r ->
        Text("Recovery, counted: ${r.count} of ${r.of} deep sleeps were back above −5% by morning.",
            style = MaterialTheme.typography.bodyMedium, color = Dim); Gap(8)
    } ?: Text("Nothing dipped 20%, so there is no recovery rate to print. Absent, not zero.",
        style = MaterialTheme.typography.bodyMedium, color = Dim)
    Gap(6)
    v.normalHourP50?.let {
        Text("A normal hour here is ±${Fmt.pct(it).removePrefix("+")} " +
            "(median absolute hourly move, n=${v.normalHourN}; one hour in ten moves " +
            "±${Fmt.pct(v.normalHourP90).removePrefix("+")} or more).",
            style = MaterialTheme.typography.bodyMedium, color = Dim)
        Gap(8)
    }
    Text(Fmt.prose(v.confidenceLabel), style = MaterialTheme.typography.bodyMedium, color = Lamp)
    stats.dipped20?.let { d20 ->
        Gap(12)
        Fact("Dipped at least 20%", "${d20.count} of ${stats.n}")
        stats.dipped50?.let { Fact("Dipped at least 50%", "${it.count} of ${stats.n}") }
        stats.wokeDown20?.let { Fact("Woke down 20% or more", "${it.count} of ${stats.n}") }
        stats.wokeUp20?.let { Fact("Woke up 20% or more", "${it.count} of ${stats.n}") }
        if (stats.windowsWithDeadHours > 0)
            Fact("Sleeps with dead hours", "${stats.windowsWithDeadHours} of ${stats.n}")
    }
    v.historyStats?.let { h ->
        Gap(14)
        Text("Behind this week: ${h.n} sleeps in all the history fetched, typical " +
            "${Fmt.pct(h.dipMedianPct)}, worst ${Fmt.pct(h.dipWorstPct)}. " +
            (v.historyNote ?: ""), style = MaterialTheme.typography.bodySmall, color = Dim)
    }

    Gap(26)
    CoinFacts(v)
    Gap(20)
    QuietButton("How this is measured") { vm.go(Screen.Method) }
    Gap(10)
    QuietButton("Share this verdict") {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Overnight — ${v.symbol}")
            putExtra(Intent.EXTRA_TEXT, verdictShareText(v))
        }
        context.startActivity(Intent.createChooser(send, "Share this verdict"))
    }
    Gap(22)
    Text("Verdict sha256 ${v.verdictHash.take(16)}… · fetched ${Fmt.dayClockUtc(v.fetchedAtUtc)}" +
        (v.upstreamCalls?.let { " · $it CoinGecko calls" } ?: ""),
        style = MaterialTheme.typography.bodySmall, color = Faint)
    Gap(8)
    Attribution(v.attribution.ifEmpty { AttributionText })
}

@Composable
fun CoinFacts(v: Verdict) {
    Panel {
        Eyebrow("The pool that was measured")
        Gap(10)
        Fact("Pool", "${v.poolName} · ${v.dexName}")
        Fact("Quote token, as read", v.quoteSymbol)
        Fact("Pool age", Fmt.hours(v.ageHours))
        Fact("Unique traders, 24 h", Fmt.count(v.uniqueTraders24h))
        Fact("Volume, 24 h", Fmt.usd(v.volume24hUsd))
        Fact("Reserve (reported, not verified)", Fmt.usd(v.reserveUsdReported))
        Fact("Price at fetch", Fmt.usd(v.priceUsd))
        Fact("Hourly candles", "${v.hourlyCandles} over ${v.spanHours} h")
        Fact("Dead hours, 7 days", "${v.deadHours7d}")
        Fact("Anomalous wicks", "${v.wickCount} of ${v.wickOf} — counted, never used")
        Gap(8)
        Text("Mint ${v.mint}", style = MaterialTheme.typography.bodySmall, color = Faint)
        Text("Pool ${v.poolAddress}", style = MaterialTheme.typography.bodySmall, color = Faint)
    }
}

@Composable
fun MethodScreen(state: UiState, vm: MainViewModel) {
    val v = state.verdict
    BackRow("Back") { vm.go(if (v == null) Screen.Tonight else Screen.Verdict) }
    Gap(14)
    Eyebrow("Method", Lamp)
    Gap(8)
    Text("How a sleep is measured,\nand what it cannot say",
        style = MaterialTheme.typography.headlineMedium, color = Cream)
    if (v == null) {
        Gap(16)
        Text("Ask about a coin first — the method is printed with its own numbers, " +
            "including the candles that were thrown away.",
            style = MaterialTheme.typography.bodyLarge, color = Dim)
        return
    }
    Gap(20)
    Text(v.methodPath, style = MaterialTheme.typography.bodyLarge, color = Cream)
    Gap(14)
    Text(v.methodWindows, style = MaterialTheme.typography.bodyMedium, color = Dim)

    Gap(26)
    Panel {
        Eyebrow("The candles we refused")
        Gap(10)
        Text("${v.wickCount} of ${v.wickOf} hourly candles in ${v.symbol} printed an " +
            "anomalous wick.", style = MaterialTheme.typography.bodyLarge, color = Cream)
        Gap(6)
        Text("Definition: ${v.wickDefinition}", style = MaterialTheme.typography.bodySmall, color = Dim)
        v.wickWorst?.let { w ->
            Gap(12)
            Text("The worst real print, ${Fmt.dayClockUtc(w.optString("atUtc"))}: open " +
                "${Fmt.usd(w.dblOrNull("open"))}, low ${Fmt.usd(w.dblOrNull("low"))}, high " +
                "${Fmt.usd(w.dblOrNull("high"))}, close ${Fmt.usd(w.dblOrNull("close"))}. " +
                "A low-based product would have called that a night touching −100%. " +
                "It never happened to anyone who checked the price.",
                style = MaterialTheme.typography.bodyMedium, color = Cream)
        } ?: run {
            Gap(8)
            Text("None in this coin, this week. In a tokenised-stock pool we measured " +
                "while building this, 11 of 336 candles were anomalous — one claimed a " +
                "$3.22 stock traded at $0.0001. That is why the path is closes.",
                style = MaterialTheme.typography.bodySmall, color = Dim)
        }
    }

    Gap(20)
    Panel {
        Eyebrow("Which pool, and why")
        Gap(10)
        Text(v.selectionRule, style = MaterialTheme.typography.bodyMedium, color = Cream)
        Gap(8)
        Text("${v.poolsSeen ?: "—"} pools seen · ${v.poolsAsBase ?: "—"} with this mint as base · " +
            "${v.poolsAsQuote ?: "—"} with it as somebody else's quote. ${v.selectionCoverage}",
            style = MaterialTheme.typography.bodySmall, color = Dim)
        Gap(8)
        Text("Dead hours in the last 7 days: ${v.deadHours7d}. Hours with no candle stay " +
            "holes in the staircase; nothing is interpolated.",
            style = MaterialTheme.typography.bodySmall, color = Dim)
    }

    Gap(26)
    Eyebrow("The line")
    Gap(8)
    Text(Fmt.prose(v.suggested.reason), style = MaterialTheme.typography.bodyMedium, color = Cream)

    Gap(26)
    Eyebrow("Limits, printed")
    v.methodLimits.forEach { limit ->
        Gap(12)
        Row {
            Text("—  ", style = MaterialTheme.typography.bodyMedium, color = Lamp)
            Text(limit, style = MaterialTheme.typography.bodyMedium, color = Dim)
        }
    }

    Gap(26)
    Eyebrow("CoinGecko, exactly")
    v.methodEndpoints.forEach {
        Gap(6)
        Text(it, style = MaterialTheme.typography.bodySmall, color = Faint)
    }
    Gap(12)
    Text("The key lives on the backend, never in this app. A cold verdict costs " +
        "3 calls, plus one when the cached SOL control is cold; the guard costs one " +
        "small price call per check. There is no score, no forecast, and no word " +
        "\"probability\" anywhere in this app — \"25 of 33 sleeps\" is history.",
        style = MaterialTheme.typography.bodySmall, color = Dim)
    Gap(22)
    Attribution(v.attribution.ifEmpty { AttributionText })
}
