package com.testarossa.overnight

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant

enum class Screen { Tonight, Verdict, Replay, Pact, Guard, Log, Method, Night }

data class Seal(
    val address: String, val signatureBase58: String, val verified: Boolean,
    val signedAtUtc: String, val message: String,
)

data class UiState(
    val screen: Screen = Screen.Tonight,
    val examples: Examples? = null,
    val examplesLoading: Boolean = true,
    val examplesError: String? = null,
    val checkingMint: String? = null,
    val checkError: String? = null,
    val checkErrorCode: String? = null,
    val notice: String? = null,
    val verdict: Verdict? = null,
    val verdictFromPhone: Boolean = false,
    val horizon: Int = 8,
    val replayKind: String = "typical",
    val replaySleepStart: String? = null,
    val stored: List<Verdict> = emptyList(),
    val pact: Pact? = null,
    val guard: GuardState = GuardState(),
    val log: List<LogEntry> = emptyList(),
    val morningVerdict: Verdict? = null,
    val morningLoading: Boolean = false,
    // wallet
    val address: String? = null,
    val walletLoading: Boolean = false,
    val walletMessage: String? = null,
    // tonight's draft
    val draftThreshold: Int? = null,
    val ownRule: String = "Check the pool before anything. Never sell into a wick.",
    val seal: Seal? = null,
    val arming: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val dialogs = SeekerConnectDialogState()
    val store = Store(application)

    // Identity shown by the wallet at approval time. One constant in Config:
    // the production backend domain serves the identity page, favicon and
    // asset links. Chain is mainnet on purpose — signing a message moves no
    // funds and needs no balance, and a real wallet on a Seeker lives on
    // mainnet; devnet risks "cluster not supported" in a production wallet.
    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("Overnight", Config.IDENTITY_URL, "favicon.ico"),
            chain = "solana:mainnet",
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        dialogs,
    )

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    init {
        seekerConnect.authorization
            .onEach { a -> _ui.update { it.copy(address = a?.accounts?.firstOrNull()?.address) } }
            .launchIn(viewModelScope)
        viewModelScope.launch { runCatching { seekerConnect.restore() } }
        refreshLocal()
        loadExamples()
    }

    fun refreshLocal() = _ui.update {
        it.copy(pact = store.pact, guard = store.guard, log = store.log(), stored = store.storedVerdicts())
    }

    fun go(screen: Screen) { refreshLocal(); _ui.update { it.copy(screen = screen, notice = null) } }
    fun setHorizon(h: Int) = _ui.update { it.copy(horizon = h) }
    fun setOwnRule(s: String) = _ui.update { it.copy(ownRule = s, seal = null) }
    fun setDraftThreshold(t: Int) = _ui.update { it.copy(draftThreshold = t, seal = null) }

    fun loadExamples() {
        _ui.update { it.copy(examplesLoading = true, examplesError = null) }
        viewModelScope.launch {
            when (val r = withContext(Dispatchers.IO) { Api.examples() }) {
                is ApiResult.Ok -> _ui.update {
                    it.copy(examples = Examples(r.json), examplesLoading = false)
                }
                is ApiResult.Failed -> _ui.update {
                    it.copy(examplesLoading = false, examplesError = r.sentence)
                }
            }
        }
    }

    /** A mint from anywhere: example, paste, share sheet, stored verdict. */
    fun check(mintRaw: String, fromShare: Boolean = false) {
        val mint = mintRaw.trim()
        if (!Base58.isMint(mint)) {
            _ui.update {
                it.copy(screen = Screen.Tonight, checkErrorCode = "INVALID_MINT",
                    checkError = "That is not a Solana mint address. Overnight takes a mint, never a " +
                        "ticker — a ticker can mean a hundred different tokens, and tonight's " +
                        "answer has to be about exactly one of them.")
            }
            return
        }
        _ui.update { it.copy(checkingMint = mint, checkError = null, checkErrorCode = null, notice = null) }
        viewModelScope.launch {
            when (val r = withContext(Dispatchers.IO) { Api.check(mint) }) {
                is ApiResult.Ok -> {
                    store.saveVerdict(mint, r.body)
                    val v = Verdict(r.body, r.json)
                    _ui.update {
                        it.copy(checkingMint = null, verdict = v, verdictFromPhone = false,
                            screen = Screen.Verdict, horizon = 8, seal = null,
                            draftThreshold = v.suggested.thresholdPct,
                            replayKind = "typical", replaySleepStart = null,
                            stored = store.storedVerdicts())
                    }
                }
                is ApiResult.Failed -> {
                    val stored = store.verdict(mint)
                    if (stored != null && r.code in listOf("OFFLINE", "RATE_LIMITED", "CLIENT_RATE_LIMITED", "UPSTREAM", "NO_API_KEY")) {
                        // Stale never dresses as fresh: the stored verdict opens
                        // with its age on it, and the reason above it.
                        _ui.update {
                            it.copy(checkingMint = null, verdict = stored, verdictFromPhone = true,
                                screen = Screen.Verdict, horizon = 8, seal = null,
                                draftThreshold = stored.suggested.thresholdPct,
                                notice = r.sentence, replayKind = "typical", replaySleepStart = null)
                        }
                    } else {
                        _ui.update {
                            it.copy(checkingMint = null, screen = Screen.Tonight,
                                checkError = r.sentence, checkErrorCode = r.code)
                        }
                    }
                }
            }
        }
    }

    fun openStored(v: Verdict) = _ui.update {
        it.copy(verdict = v, verdictFromPhone = true, screen = Screen.Verdict, horizon = 8,
            seal = null, draftThreshold = v.suggested.thresholdPct, notice = null,
            replayKind = "typical", replaySleepStart = null)
    }

    fun handleSharedText(text: String) {
        val mint = Base58.extractMint(text)
        if (mint == null) {
            _ui.update {
                it.copy(screen = Screen.Tonight, checkErrorCode = "INVALID_MINT",
                    checkError = "No Solana mint address in that shared text. A ticker is not enough — " +
                        "share the post with the contract address in it, or paste the mint here.")
            }
        } else check(mint, fromShare = true)
    }

    fun openReplay(kind: String) = _ui.update {
        it.copy(screen = Screen.Replay, replayKind = kind, replaySleepStart = null)
    }
    fun openSleepReplay(startUtc: String) = _ui.update {
        it.copy(screen = Screen.Replay, replaySleepStart = startUtc)
    }

    // ---- wallet -----------------------------------------------------------

    fun connect(host: ComponentActivity) = host.lifecycleScope.launch {
        wallet { seekerConnect.connect(host); null }
    }

    fun disconnect() = viewModelScope.launch {
        wallet { seekerConnect.disconnect(); "Wallet disconnected. The guard and the log stay on this phone." }
        _ui.update { it.copy(seal = null) }
    }

    private suspend fun wallet(action: suspend () -> String?) {
        _ui.update { it.copy(walletLoading = true, walletMessage = null) }
        try {
            val m = action()
            _ui.update { it.copy(walletMessage = m) }
        } catch (e: SeekerConnectException) {
            _ui.update {
                it.copy(walletMessage = "The wallet did not complete that (${e.code}). " +
                    "Nothing is locked: the guard can still run unsigned.")
            }
        } catch (e: Exception) {
            _ui.update {
                it.copy(walletMessage = "The wallet did not complete that. " +
                    "Nothing is locked: the guard can still run unsigned.")
            }
        } finally {
            _ui.update { it.copy(walletLoading = false) }
        }
    }

    /**
     * The pact, in words a person can read on the wallet's approval screen.
     * It carries the coin, the line, the wake rate accepted, the verdict hash
     * and one rule in the user's own words — so at 3 a.m. there is no argument
     * about what was decided at 11 p.m.
     */
    fun pactMessage(v: Verdict, threshold: Int, ownRule: String, atUtc: String): String {
        val wake = v.wakeAt(threshold)
        val typical = v.sleep8?.stats?.dipMedianPct
        return buildString {
            appendLine("Overnight — tonight's rules")
            appendLine(Config.IDENTITY_URL)
            appendLine()
            appendLine("Coin: ${v.symbol} (${v.name})")
            appendLine("Mint: ${v.mint}")
            appendLine("Pool watched: ${v.poolName} on ${v.dexName} (${v.poolAddress})")
            appendLine("A typical 8-hour sleep in this coin dipped ${Fmt.pct(typical)} " +
                "(${v.sleep8?.stats?.n ?: 0} sleeps, ${v.periodLabel}).")
            appendLine("Wake me only below ${Fmt.threshold(threshold)} from tonight's snapshot.")
            if (wake != null) appendLine(
                "I accept what that line means: it would have woken me on ${wake.wakes} of " +
                    "the ${wake.n} sleeps this coin has had (${Fmt.pct(wake.sharePct, 1).removePrefix("+")}).")
            appendLine("My rule, written while I was calm: $ownRule")
            appendLine("Verdict I decided on: sha256 ${v.verdictHash}")
            appendLine("Data fetched ${v.fetchedAtUtc} · signed $atUtc")
            appendLine()
            append("No funds move. This signature only seals my own decision.")
        }
    }

    fun signPact(host: ComponentActivity) {
        val s = _ui.value
        val v = s.verdict ?: return
        val threshold = s.draftThreshold ?: return
        val address = s.address ?: return
        val atUtc = Instant.now().toString()
        val message = pactMessage(v, threshold, s.ownRule.trim(), atUtc)
        host.lifecycleScope.launch {
            wallet {
                val payload = seekerConnect.signMessages(
                    host, listOf(address), listOf(message.encodeToByteArray())
                ).single()
                // Proven in CI against the official Fake Wallet: signMessages
                // returns the original message with the 64-byte ed25519
                // signature on the tail, not the signature alone. Cut the tail,
                // and check the rest is exactly the message we sent — free, and
                // it means a wallet cannot seal different words than these.
                val messageBytes = message.encodeToByteArray()
                val signature: ByteArray
                val wordsMatch: Boolean
                when {
                    payload.size == messageBytes.size + 64 -> {
                        wordsMatch = payload.copyOfRange(0, messageBytes.size).contentEquals(messageBytes)
                        signature = payload.copyOfRange(messageBytes.size, payload.size)
                    }
                    payload.size == 64 -> { wordsMatch = true; signature = payload }
                    else -> return@wallet "The wallet returned ${payload.size} bytes, which is neither " +
                        "a signature nor this message plus one. Nothing was sealed; the guard can run unsigned."
                }
                if (!wordsMatch) return@wallet "The words that came back signed are not the words " +
                    "that were sent, so the seal was refused. The guard can still run unsigned."
                val publicKey = Base58.decode(address)
                val verified = publicKey != null && withContext(Dispatchers.Default) {
                    Ed25519.verify(publicKey, messageBytes, signature)
                }
                _ui.update {
                    it.copy(seal = Seal(address, Base58.encode(signature), verified, atUtc, message))
                }
                if (verified) "Sealed, and the signature checks out on this phone."
                else "Signed, but this phone could not verify the signature — it is kept, and labelled unverified."
            }
        }
    }

    // ---- guard ------------------------------------------------------------

    fun armGuard() {
        val s = _ui.value
        val v = s.verdict ?: return
        val threshold = s.draftThreshold ?: return
        val wake = v.wakeAt(threshold) ?: return
        _ui.update { it.copy(arming = true) }
        viewModelScope.launch {
            val now = Instant.now()
            var snapshot = v.priceUsd ?: 0.0
            var snapshotAt = v.fetchedAtUtc
            var source = "the verdict's pool price"
            when (val r = withContext(Dispatchers.IO) { Api.price(v.poolAddress) }) {
                is ApiResult.Ok -> {
                    val p = Price.of(r.json)
                    if (p.baseMint == v.mint && p.priceUsd > 0) {
                        snapshot = p.priceUsd; snapshotAt = p.fetchedAtUtc
                        source = "a fresh price for the exact pool"
                    }
                }
                is ApiResult.Failed -> Unit // verdict price, and the pact says so
            }
            val seal = s.seal
            val pact = Pact(
                mint = v.mint, symbol = v.symbol, name = v.name, pool = v.poolAddress,
                quoteSymbol = v.quoteSymbol, thresholdPct = threshold,
                wakes = wake.wakes, n = wake.n, sharePct = wake.sharePct,
                typicalDipPct = v.sleep8?.stats?.dipMedianPct ?: 0.0,
                verdictHash = v.verdictHash, verdictFetchedAtUtc = v.fetchedAtUtc,
                ownRule = s.ownRule.trim(),
                message = seal?.message ?: pactMessage(v, threshold, s.ownRule.trim(), now.toString()),
                address = seal?.address ?: s.address,
                signatureBase58 = seal?.signatureBase58,
                sealVerified = seal?.verified ?: false,
                signedAtUtc = seal?.signedAtUtc,
                armedAtUtc = now.toString(),
                endsAtUtc = now.plusSeconds(8 * 3600).toString(),
                snapshotPriceUsd = snapshot, snapshotAtUtc = snapshotAt, snapshotSource = source,
            )
            store.pact = pact
            store.guard = GuardState(active = true)
            store.appendLog(LogEntry(now.toString(), "armed",
                "${Fmt.clockOf(now)} — guard on for ${v.symbol}. Snapshot ${Fmt.usd(snapshot)} " +
                    "($source), line ${Fmt.threshold(threshold)}, " +
                    (if (pact.signed) "signed by ${Fmt.shortAddress(pact.address)}" else "unsigned") +
                    ". Checks about every 15 minutes until ${Fmt.clock(pact.endsAtUtc)}; " +
                    "Android decides the exact minutes, and every check is written here."))
            Guard.arm(getApplication())
            OvernightWidget.refresh(getApplication())
            refreshLocal()
            _ui.update { it.copy(arming = false, screen = Screen.Guard) }
        }
    }

    fun stopGuard() {
        val now = Instant.now()
        val g = store.guard
        store.guard = g.copy(active = false, finishedAtUtc = now.toString())
        store.pact?.let {
            store.appendLog(LogEntry(now.toString(), "morning",
                "${Fmt.clockOf(now)} — you stood the guard down. ${g.checks} checks, " +
                    "${g.wakes} wake${if (g.wakes == 1) "" else "s"}, deepest seen ${Fmt.pct(g.deepestChangePct)}."))
        }
        Guard.disarm(getApplication())
        OvernightWidget.refresh(getApplication())
        refreshLocal()
    }

    fun checkGuardNow() { Guard.checkNow(getApplication()) }

    fun morningFetch() {
        val pact = store.pact ?: return
        _ui.update { it.copy(morningLoading = true) }
        viewModelScope.launch {
            when (val r = withContext(Dispatchers.IO) { Api.check(pact.mint) }) {
                is ApiResult.Ok -> {
                    store.saveVerdict(pact.mint, r.body)
                    _ui.update { it.copy(morningVerdict = Verdict(r.body, r.json), morningLoading = false) }
                }
                is ApiResult.Failed -> _ui.update {
                    it.copy(morningLoading = false, notice = r.sentence)
                }
            }
            refreshLocal()
        }
    }
}
