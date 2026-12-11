package com.testarossa.overnight

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.testarossa.overnight.ui.theme.Cream
import com.testarossa.overnight.ui.theme.Dim
import com.testarossa.overnight.ui.theme.Faint
import com.testarossa.overnight.ui.theme.GenericGrey
import com.testarossa.overnight.ui.theme.Hairline
import com.testarossa.overnight.ui.theme.InkDeep
import com.testarossa.overnight.ui.theme.Lamp
import com.testarossa.overnight.ui.theme.Sage
import com.testarossa.overnight.ui.theme.Surface1
import com.testarossa.overnight.ui.theme.Terracotta
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
private fun nightSliderColors() = SliderDefaults.colors(
    thumbColor = Lamp, activeTrackColor = Lamp, inactiveTrackColor = Hairline,
    activeTickColor = Lamp, inactiveTickColor = Hairline,
)

/**
 * Night Replay: one sleep that really happened, 8 hours in 8 seconds.
 * This is the scene the whole product exists for — the grey line lighting the
 * phone again and again while this coin's own line stays quiet, or speaks
 * once, when the night is genuinely not normal.
 */
@Composable
fun ReplayScreen(state: UiState, vm: MainViewModel) {
    val v = state.verdict ?: return TonightScreen(state, vm)
    val tapped = state.replaySleepStart?.let { v.sleepStartingAt(it) }
    val replay = if (tapped == null) v.replays.firstOrNull { it.kind == state.replayKind }
        ?: v.replays.firstOrNull() else null
    val sleep = tapped ?: replay?.sleep
    BackRow(v.symbol) { vm.go(Screen.Verdict) }
    if (sleep == null) {
        Gap(20)
        Text("No complete sleep to replay yet.", style = MaterialTheme.typography.bodyLarge, color = Cream)
        return
    }
    val line = state.draftThreshold ?: v.suggested.thresholdPct
    val total = (sleep.path.maxOfOrNull { it.offsetHours } ?: 8.0).toFloat().coerceAtLeast(1f)
    var progress by remember(sleep.startUtc) { mutableFloatStateOf(0f) }
    var playing by remember(sleep.startUtc) { mutableStateOf(true) }
    LaunchedEffect(playing, sleep.startUtc) {
        while (playing && progress < total) {
            delay(33)
            progress = (progress + total / 8f * 0.033f).coerceAtMost(total)
        }
        if (progress >= total) playing = false
    }
    val start = Fmt.instant(sleep.startUtc)
    val nowInstant = start?.plusSeconds((progress * 3600).toLong())
    val shown = sleep.path.filter { it.offsetHours <= progress }
    val current = shown.lastOrNull()?.changePct ?: 0.0
    val genericSoFar = episodeStarts(sleep.path, -10.0).count { it.offsetHours <= progress }
    val ownSoFar = line?.let { l -> episodeStarts(sleep.path, l.toDouble()).count { it.offsetHours <= progress } }

    Gap(10)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("typical" to "Typical night", "worst" to "Worst", "latest" to "Latest").forEach { (k, label) ->
            if (v.replays.any { it.kind == k })
                Chip(label, tapped == null && state.replayKind == k) { vm.openReplay(k) }
        }
        if (tapped != null) Chip("The night you tapped", true) {}
    }
    Gap(18)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(InkDeep).padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Eyebrow(if (tapped != null) "A real night in ${v.symbol}"
                    else "The ${state.replayKind} night in ${v.symbol}", Lamp)
                Text(nowInstant?.let { Fmt.clockOf(it) } ?: "—",
                    style = MaterialTheme.typography.displayMedium.copy(fontSize = 58.sp, lineHeight = 60.sp),
                    color = Cream)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Fmt.pct(current), style = MaterialTheme.typography.headlineMedium,
                    color = when {
                        line != null && current <= line -> Lamp
                        current <= -10 -> Terracotta
                        current > 0 -> Sage
                        else -> Cream
                    })
                Text("since you slept", style = MaterialTheme.typography.bodySmall, color = Faint)
            }
        }
        Gap(14)
        ReplayCanvas(sleep, progress, line, heightDp = 292)
        Gap(8)
        Row {
            Text(Fmt.clock(sleep.startUtc), style = MaterialTheme.typography.bodySmall, color = Faint)
            Box(Modifier.weight(1f))
            Text(start?.plusSeconds((total * 3600).toLong())?.let { Fmt.clockOf(it) } ?: "",
                style = MaterialTheme.typography.bodySmall, color = Faint)
        }
        Gap(6)
        Text("Hourly closes — the price you would have seen, checking every hour.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp), color = Faint)
        Gap(14)
        Row {
            Column(Modifier.weight(1f)) {
                Text("−10% alert", style = MaterialTheme.typography.bodySmall, color = GenericGrey)
                Text(
                    when (genericSoFar) {
                        0 -> "quiet so far"
                        1 -> "lit the phone once"
                        else -> "lit the phone $genericSoFar times"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (genericSoFar > 0) Terracotta else Dim)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(if (line == null) "this coin's line" else "your ${Fmt.threshold(line)} line",
                    style = MaterialTheme.typography.bodySmall, color = Lamp)
                Text(
                    when {
                        line == null -> "none offered — too few sleeps"
                        ownSoFar == 0 -> "quiet"
                        ownSoFar == 1 -> "woke you once"
                        else -> "woke you $ownSoFar times"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if ((ownSoFar ?: 0) > 0) Lamp else Sage)
            }
        }
    }
    Gap(14)
    Slider(
        value = progress, onValueChange = { progress = it; playing = false },
        valueRange = 0f..total, colors = nightSliderColors(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f)) {
            LampButton(if (playing) "Pause the night" else if (progress >= total) "Play it again" else "Play the night") {
                if (playing) playing = false
                else { if (progress >= total) progress = 0f; playing = true }
            }
        }
    }
    Gap(22)
    Text(
        "That night dipped ${Fmt.pct(sleep.dipPct)} and ended ${Fmt.pct(sleep.endPct)}. " +
            (replay?.generic?.let { g ->
                "A −10% alert would have woken you ${g.episodes} " +
                    "${if (g.episodes == 1) "time" else "times"}" +
                    (g.firstAtUtc?.let { ", first at ${Fmt.clock(it)}" } ?: "") + ". "
            } ?: "A −10% alert lit the phone ${episodeStarts(sleep.path, -10.0).size} times. ") +
            (replay?.calibrated?.let { c ->
                if (c.episodes == 0) "This coin's own ${Fmt.threshold(c.thresholdPct)} line said nothing, " +
                    "because for ${v.symbol} this was a normal night."
                else "This coin's own ${Fmt.threshold(c.thresholdPct)} line spoke ${c.episodes} " +
                    "${if (c.episodes == 1) "time" else "times"} — this night was not normal, even here."
            } ?: ""),
        style = MaterialTheme.typography.bodyLarge, color = Cream)
    Gap(10)
    Text(
        (replay?.let { "${it.rule} ${it.deeperThan} of ${it.n} sleeps went deeper than this one. " } ?: "") +
            "Window ${Fmt.dayClockUtc(sleep.startUtc)} → " +
            "${start?.plusSeconds((total * 3600).toLong())?.let { Fmt.dayClockUtc(it.toString()) } ?: ""} · " +
            "${sleep.candles} of ${sleep.expectedCandles} hourly candles" +
            (if (sleep.candles < sleep.expectedCandles) " — the missing hours stay holes" else "") +
            (if ((sleep.path.maxOfOrNull { it.changePct } ?: 0.0) > 60)
                " · the frame is clipped above +60%; the peak was ${Fmt.pct(sleep.peakPct)}" else "") +
            ". Nothing is smoothed.",
        style = MaterialTheme.typography.bodySmall, color = Faint)
    if (!v.suggested.refused && v.suggested.thresholdPct != null) {
        Gap(22)
        QuietButton("Set tonight's line") { vm.go(Screen.Pact) }
    }
    Gap(22)
    Attribution(v.attribution.ifEmpty { AttributionText })
}

/**
 * Tonight's line and the pact. The slider is a lookup, not arithmetic: the
 * sentence under the thumb is the server's counted wake rate for that exact
 * whole percent. Then the wallet seals the decision while the person making
 * it is still calm.
 */
@Composable
fun PactScreen(state: UiState, vm: MainViewModel) {
    val v = state.verdict ?: return TonightScreen(state, vm)
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val haptics = LocalHapticFeedback.current
    val threshold = state.draftThreshold ?: v.suggested.thresholdPct ?: -10
    val wake = v.wakeAt(threshold)
    val depthRange = (v.wakeCurve.minOfOrNull { abs(it.thresholdPct) } ?: 1)..
        (v.wakeCurve.maxOfOrNull { abs(it.thresholdPct) } ?: 95)

    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { vm.armGuard() }
    fun arm() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.armGuard()
    }

    BackRow(v.symbol) { vm.go(Screen.Verdict) }
    Gap(14)
    Eyebrow("Tonight", Lamp)
    Gap(8)
    Text("Where is the line\nfor ${v.symbol}?",
        style = MaterialTheme.typography.headlineMedium, color = Cream)
    Gap(10)
    Text("Drag it. The sentence underneath is counted history, not a setting " +
        "somebody guessed for every coin on earth.",
        style = MaterialTheme.typography.bodyMedium, color = Dim)

    Gap(26)
    Row(verticalAlignment = Alignment.Bottom) {
        Text(Fmt.threshold(threshold), style = MaterialTheme.typography.displayLarge.copy(
            fontSize = 68.sp, lineHeight = 70.sp), color = Lamp)
        Box(Modifier.weight(1f))
        if (threshold == v.suggested.thresholdPct)
            Text("this coin's own line", style = MaterialTheme.typography.bodySmall, color = Lamp)
    }
    Slider(
        value = abs(threshold).toFloat(),
        onValueChange = { f ->
            val t = -f.roundToInt().coerceIn(depthRange.first, depthRange.last)
            if (t != threshold) {
                vm.setDraftThreshold(t)
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        },
        valueRange = depthRange.first.toFloat()..depthRange.last.toFloat(),
        colors = nightSliderColors(),
    )
    Row {
        Text("−${depthRange.first}% · wake me for anything",
            style = MaterialTheme.typography.bodySmall, color = Faint)
        Box(Modifier.weight(1f))
        Text("−${depthRange.last}%", style = MaterialTheme.typography.bodySmall, color = Faint)
    }
    Gap(16)
    if (wake != null) {
        Text("This would have woken you on ${wake.wakes} of the ${wake.n} sleeps " +
            "${v.symbol} has had.",
            style = MaterialTheme.typography.headlineSmall, color = Cream)
        Gap(8)
        Text(
            when {
                wake.wakes == 0 -> "Never, in the history that exists. A line nothing has crossed " +
                    "is also a line that may speak too late."
                wake.sharePct >= 50 -> "That is most nights. You are not setting an alarm, " +
                    "you are scheduling insomnia."
                wake.sharePct >= 25 -> "About one night in ${maxOf(2, (100 / wake.sharePct).roundToInt())}, " +
                    "in the sleeps that happened."
                else -> "Only when the night is not normal for this coin."
            } + (v.genericAlert?.let { " Everyone's −10% would have woken you on ${it.wakes} of ${it.n}." } ?: ""),
            style = MaterialTheme.typography.bodyMedium, color = Dim)
    }
    if (threshold != v.suggested.thresholdPct && v.suggested.thresholdPct != null) {
        Gap(14)
        Text("Back to this coin's own line, ${Fmt.threshold(v.suggested.thresholdPct)}",
            style = MaterialTheme.typography.labelLarge, color = Lamp,
            modifier = Modifier.clickable { vm.setDraftThreshold(v.suggested.thresholdPct) }
                .padding(vertical = 6.dp))
    }
    Gap(10)
    Text(Fmt.prose(v.suggested.reason), style = MaterialTheme.typography.bodySmall, color = Faint)

    Gap(30)
    Eyebrow("One rule, in your own words")
    Gap(6)
    Text("This is what the phone shows you at 3 a.m. instead of a panic button.",
        style = MaterialTheme.typography.bodySmall, color = Dim)
    Gap(12)
    OutlinedTextField(
        value = state.ownRule, onValueChange = { vm.setOwnRule(it.take(180)) },
        modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 3,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Cream, unfocusedTextColor = Cream,
            focusedContainerColor = Surface1, unfocusedContainerColor = Surface1,
            focusedBorderColor = Lamp, unfocusedBorderColor = Hairline, cursorColor = Lamp,
        ),
    )
    Gap(10)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            "Check the pool before anything. Never sell into a wick.",
            "If I am woken, look once, decide once, then put the phone down.",
            "A normal night is not news. Only act if it is not normal.",
        ).forEach { preset ->
            // Quiet suggestions, not three more buttons shouting in lamp yellow.
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(Surface1).clickable { vm.setOwnRule(preset) }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.clip(RoundedCornerShape(99.dp))
                    .background(if (state.ownRule == preset) Lamp else Hairline)
                    .height(7.dp).fillMaxWidth(0.02f))
                Text(preset, style = MaterialTheme.typography.bodyMedium,
                    color = if (state.ownRule == preset) Cream else Dim,
                    modifier = Modifier.padding(start = 12.dp))
            }
        }
    }

    Gap(32)
    Panel {
        Eyebrow("Sign tonight's rules", Lamp)
        Gap(10)
        Text("While you are still calm.",
            style = MaterialTheme.typography.headlineSmall, color = Cream)
        Gap(8)
        Text("Your wallet signs the coin, the line, the wake rate you accepted, " +
            "the hash of the verdict you decided on, and your rule. No funds move, " +
            "no gas, no account with us — the signature is the only thing on this " +
            "phone that proves the 11 p.m. decision was yours.",
            style = MaterialTheme.typography.bodyMedium, color = Dim)
        Gap(16)
        val seal = state.seal
        when {
            seal != null -> {
                Text("Sealed ${Fmt.clock(seal.signedAtUtc)} · ${Fmt.shortAddress(seal.address)}",
                    style = MaterialTheme.typography.bodyLarge, color = Sage)
                Gap(6)
                Text(
                    (if (seal.verified) "Ed25519 signature verified on this phone, and the words " +
                        "that came back are exactly the words that were sent. "
                    else "Kept, labelled unverified — this phone could not check the signature. ") +
                        "Signature ${seal.signatureBase58.take(12)}…${seal.signatureBase58.takeLast(6)}",
                    style = MaterialTheme.typography.bodySmall, color = Dim)
            }
            state.address == null -> {
                LampButton(if (state.walletLoading) "Opening your wallet…" else "Connect with Seeker",
                    enabled = !state.walletLoading && activity != null) {
                    activity?.let { vm.connect(it) }
                }
                Gap(8)
                Text("Everything above already worked without a wallet. Connect is " +
                    "only for the seal.", style = MaterialTheme.typography.bodySmall, color = Faint)
            }
            else -> {
                Text("Connected: ${Fmt.shortAddress(state.address)}",
                    style = MaterialTheme.typography.bodyLarge, color = Cream)
                Gap(12)
                LampButton(if (state.walletLoading) "Waiting for your wallet…" else "Sign tonight's rules",
                    enabled = !state.walletLoading && activity != null) {
                    activity?.let { vm.signPact(it) }
                }
                Gap(8)
                Text("Disconnect", style = MaterialTheme.typography.labelLarge, color = Dim,
                    modifier = Modifier.clickable { vm.disconnect() }.padding(vertical = 6.dp))
            }
        }
        state.walletMessage?.let {
            Gap(12)
            Text(it, style = MaterialTheme.typography.bodySmall, color = Lamp)
        }
    }

    Gap(22)
    if (state.seal != null) {
        LampButton(if (state.arming) "Taking tonight's snapshot…" else "Start the night guard",
            enabled = !state.arming) { arm() }
    } else {
        QuietButton(if (state.arming) "Taking tonight's snapshot…" else "Start the guard unsigned",
            enabled = !state.arming) { arm() }
    }
    Gap(12)
    Text("The guard checks the exact pool about every 15 minutes — Android " +
        "WorkManager decides the minutes, Doze may stretch them, and the app " +
        "prints when it last looked. It is a guard, not a stop-loss, and it " +
        "never promises real time. One notification per episode below your " +
        "line, then silence. It stands down after 8 hours.",
        style = MaterialTheme.typography.bodySmall, color = Faint)
    Gap(22)
    Attribution(v.attribution.ifEmpty { AttributionText })
}

@Composable
fun GuardScreen(state: UiState, vm: MainViewModel) {
    val pact = state.pact
    Eyebrow("The night guard", Lamp)
    Gap(8)
    if (pact == null) {
        Text("Nobody is on watch.", style = MaterialTheme.typography.headlineMedium, color = Cream)
        Gap(12)
        Text("Ask about a coin, set a line its own history can support, sign it " +
            "while you are calm — then this screen becomes the thing standing " +
            "between you and the ceiling at 3 a.m.",
            style = MaterialTheme.typography.bodyLarge, color = Dim)
        Gap(22)
        LampButton("Tonight's coins") { vm.go(Screen.Tonight) }
        return
    }
    val g = state.guard
    // The log moves while the app is closed; when it is open, keep up.
    LaunchedEffect(g.active) {
        while (g.active) { delay(4000); vm.refreshLocal() }
    }
    Text(if (g.active) "${pact.symbol} is being watched." else "${pact.symbol}, guard off.",
        style = MaterialTheme.typography.headlineMedium, color = Cream)
    Gap(20)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(InkDeep).padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Eyebrow("Wakes you below")
                Text(Fmt.threshold(pact.thresholdPct),
                    style = MaterialTheme.typography.displayMedium, color = Lamp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(g.lastChangePct?.let { Fmt.pct(it) } ?: "—",
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (g.belowLine) Terracotta else Sage)
                Text("since ${Fmt.clock(pact.armedAtUtc)}",
                    style = MaterialTheme.typography.bodySmall, color = Faint)
            }
        }
        Gap(14)
        Text(
            when {
                g.belowLine -> "Below your line. You were woken once for this episode; " +
                    "the guard will not shout again unless it recovers and falls again."
                g.active -> "Quiet. A normal night in ${pact.symbol} dips " +
                    "${Fmt.pct(pact.typicalDipPct)} — most of tonight is expected to look alarming " +
                    "and mean nothing."
                else -> "The guard has stood down. The log kept everything."
            },
            style = MaterialTheme.typography.bodyMedium, color = Dim)
    }
    Gap(18)
    Fact("Last checked", g.lastCheckedAtUtc?.let { "${Fmt.clock(it)} · ${Fmt.age(it)}" } ?: "first check on its way")
    Fact("Checks written to the log", "${g.checks}")
    Fact("Times you were woken", "${g.wakes}")
    Fact("Deepest seen tonight", Fmt.pct(g.deepestChangePct))
    Fact("Snapshot", "${Fmt.usd(pact.snapshotPriceUsd)} · ${Fmt.clock(pact.snapshotAtUtc)}")
    Fact("Stands down", Fmt.clock(pact.endsAtUtc))
    Fact("Line, in history", "wakes ${pact.wakes} of ${pact.n} sleeps")
    Gap(6)
    Text("Snapshot from ${pact.snapshotSource}. Checks run about every 15 minutes " +
        "under Android WorkManager; Doze may stretch that, which is why the time " +
        "above is printed instead of promised.",
        style = MaterialTheme.typography.bodySmall, color = Faint)

    Gap(26)
    Panel {
        Eyebrow(if (pact.signed) "The rules you signed" else "Tonight's rules, unsigned", Lamp)
        Gap(10)
        Text("“${pact.ownRule}”", style = MaterialTheme.typography.headlineSmall, color = Cream)
        Gap(10)
        Text(
            if (pact.signed)
                "Signed ${Fmt.dayClock(pact.signedAtUtc)} by ${Fmt.shortAddress(pact.address)}" +
                    (if (pact.sealVerified) ", verified on this phone" else ", kept unverified") +
                    ". Verdict sha256 ${pact.verdictHash.take(16)}… No funds moved."
            else "No signature on this one — the guard runs exactly the same, and says so.",
            style = MaterialTheme.typography.bodySmall, color = Dim)
    }
    Gap(22)
    if (g.active) {
        QuietButton("Check now") { vm.checkGuardNow() }
        Gap(10)
        QuietButton("Stand the guard down") { vm.stopGuard() }
    } else {
        LampButton("See the morning report") { vm.go(Screen.Log) }
    }
    Gap(10)
    QuietButton("The log") { vm.go(Screen.Log) }
    Gap(22)
    Attribution()
}

/**
 * 3 a.m. Not a panic button: the decision you made while you were calm, the
 * one number that changed, and how normal this is for this coin.
 */
@Composable
fun NightScreen(state: UiState, vm: MainViewModel) {
    val pact = state.pact ?: return GuardScreen(state, vm)
    val g = state.guard
    Gap(24)
    Crescent(sizeDp = 36, color = Lamp)
    Gap(22)
    Eyebrow("${pact.symbol} is below your line", Lamp)
    Gap(10)
    Text(g.lastChangePct?.let { Fmt.pctBig(it) } ?: Fmt.threshold(pact.thresholdPct),
        style = MaterialTheme.typography.displayLarge, color = Cream)
    Text("since ${Fmt.clock(pact.armedAtUtc)}. Your line was ${Fmt.threshold(pact.thresholdPct)} — " +
        "a line that would have woken you on ${pact.wakes} of the ${pact.n} sleeps " +
        "${pact.symbol} has had. A typical night here dips ${Fmt.pct(pact.typicalDipPct)}, " +
        "so this one is not typical. That is the only claim being made.",
        style = MaterialTheme.typography.bodyLarge, color = Dim)
    Gap(30)
    Eyebrow(if (pact.signed) "You signed this at ${Fmt.clock(pact.signedAtUtc)}, while you were calm"
        else "You wrote this before bed", Lamp)
    Gap(12)
    Text("“${pact.ownRule}”",
        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp, lineHeight = 34.sp),
        color = Cream)
    Gap(30)
    Fact("Last checked", g.lastCheckedAtUtc?.let { Fmt.clock(it) } ?: "—")
    Fact("Deepest seen tonight", Fmt.pct(g.deepestChangePct))
    Fact("Guard stands down", Fmt.clock(pact.endsAtUtc))
    Gap(26)
    LampButton("See the night so far") { vm.go(Screen.Log) }
    Gap(10)
    QuietButton("Back to the guard") { vm.go(Screen.Guard) }
    Gap(16)
    Text("Overnight does not sell anything, and it will not wake you again for " +
        "this same episode. Whatever you decide, decide it once.",
        style = MaterialTheme.typography.bodySmall, color = Faint)
}

@Composable
fun LogScreen(state: UiState, vm: MainViewModel) {
    val pact = state.pact
    val g = state.guard
    LaunchedEffect(g.active) {
        while (g.active) { delay(4000); vm.refreshLocal() }
    }
    Eyebrow("Morning", Lamp)
    Gap(8)
    Text("The pact, against\nthe night.", style = MaterialTheme.typography.headlineMedium, color = Cream)
    if (pact == null) {
        Gap(16)
        Text("No night has been guarded on this phone yet. When one has, this is " +
            "where the rules you signed meet what actually happened — every check, " +
            "including the ones that came back empty.",
            style = MaterialTheme.typography.bodyLarge, color = Dim)
        Gap(22)
        LampButton("Tonight's coins") { vm.go(Screen.Tonight) }
        return
    }
    Gap(20)
    Panel {
        Eyebrow("${pact.symbol} · armed ${Fmt.dayClock(pact.armedAtUtc)}")
        Gap(12)
        Text(
            when {
                g.wakes == 0 && g.active -> "So far, you have not been woken. " +
                    "${pact.symbol} has been seen at ${Fmt.pct(g.deepestChangePct)} at its deepest, " +
                    "above your ${Fmt.threshold(pact.thresholdPct)} line."
                g.wakes == 0 -> "You were not woken. The deepest the guard saw was " +
                    "${Fmt.pct(g.deepestChangePct)}; your line was ${Fmt.threshold(pact.thresholdPct)}."
                else -> "You were woken ${g.wakes} ${if (g.wakes == 1) "time" else "times"}. " +
                    "Deepest seen ${Fmt.pct(g.deepestChangePct)}, against a line of " +
                    "${Fmt.threshold(pact.thresholdPct)} that history said would speak on " +
                    "${pact.wakes} of ${pact.n} sleeps."
            },
            style = MaterialTheme.typography.bodyLarge, color = Cream)
        Gap(12)
        Fact("Your line", "${Fmt.threshold(pact.thresholdPct)} · wakes ${pact.wakes} of ${pact.n} in history")
        Fact("A typical night here", Fmt.pct(pact.typicalDipPct))
        Fact("Checks", "${g.checks} · last ${g.lastCheckedAtUtc?.let { Fmt.clock(it) } ?: "—"}")
        Fact("Seal", if (pact.signed) "signed ${Fmt.clock(pact.signedAtUtc)} · ${Fmt.shortAddress(pact.address)}" +
            if (pact.sealVerified) " · verified" else "" else "unsigned")
        Gap(10)
        Text("“${pact.ownRule}”", style = MaterialTheme.typography.bodyMedium, color = Dim)
        Text("The guard looks about every 15 minutes, so \"deepest seen\" is the " +
            "deepest check, not the deepest minute. It says seen because that is what it is.",
            style = MaterialTheme.typography.bodySmall, color = Faint)
    }

    Gap(18)
    val morning = state.morningVerdict
    if (morning == null) {
        QuietButton(if (state.morningLoading) "Asking the coin again…" else "Fetch this morning's verdict",
            enabled = !state.morningLoading) { vm.morningFetch() }
        state.notice?.let { Gap(12); Notice(it) }
    } else {
        val latest = morning.replays.firstOrNull { it.kind == "latest" }
        Panel {
            Eyebrow("The most recent complete sleep, from the candles", Lamp)
            Gap(10)
            if (latest != null) {
                Text("It dipped ${Fmt.pct(latest.sleep.dipPct)} and ended ${Fmt.pct(latest.sleep.endPct)}. " +
                    "${latest.deeperThan} of ${latest.n} sleeps in ${morning.symbol} went deeper " +
                    "than that one.",
                    style = MaterialTheme.typography.bodyLarge, color = Cream)
                Gap(8)
                Text("Window ${Fmt.dayClockUtc(latest.sleep.startUtc)} → ${Fmt.dayClockUtc(latest.endUtc)}. " +
                    "Fetched ${Fmt.dayClockUtc(morning.fetchedAtUtc)}. The candles and the guard " +
                    "are two different witnesses; both are printed, neither is edited to agree.",
                    style = MaterialTheme.typography.bodySmall, color = Dim)
            } else {
                Text(Fmt.prose(morning.headlineLine), style = MaterialTheme.typography.bodyLarge, color = Cream)
            }
        }
    }

    Gap(30)
    Eyebrow("Every check, kept on this phone")
    Gap(6)
    if (state.log.isEmpty()) {
        Text("Nothing yet. The first check writes itself here.",
            style = MaterialTheme.typography.bodyMedium, color = Dim)
    }
    state.log.reversed().forEach { entry ->
        Row(Modifier.fillMaxWidth().padding(vertical = 11.dp)) {
            Box(
                Modifier.padding(top = 6.dp).clip(RoundedCornerShape(99.dp))
                    .background(when (entry.kind) {
                        "wake" -> Terracotta; "armed" -> Lamp; "morning" -> Sage
                        "missed", "refused" -> Terracotta; else -> Hairline
                    }).height(7.dp).fillMaxWidth(0.02f)
            )
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(entry.sentence, style = MaterialTheme.typography.bodyMedium,
                    color = if (entry.kind == "check") Dim else Cream)
                Text(Fmt.dayClockUtc(entry.atUtc), style = MaterialTheme.typography.bodySmall,
                    color = Faint)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
    }
    Gap(24)
    Attribution()
}
