package com.testarossa.overnight

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import com.testarossa.overnight.ui.theme.Cream
import com.testarossa.overnight.ui.theme.Faint
import com.testarossa.overnight.ui.theme.Hairline
import com.testarossa.overnight.ui.theme.Ink
import com.testarossa.overnight.ui.theme.Lamp
import com.testarossa.overnight.ui.theme.OvernightTheme

class MainActivity : ComponentActivity() {

    private var vmRef: MainViewModel? = null
    private var pendingIntent: Intent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Dark bars, always: a white navigation strip under a 3 a.m. screen is a
        // flashlight. (Seen in the first CI screenshots.)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.rgb(18, 16, 14)),
        )
        pendingIntent = intent
        setContent {
            OvernightTheme {
                val vm: MainViewModel = viewModel()
                vmRef = vm
                LaunchedEffect(Unit) {
                    pendingIntent?.let { handle(it, vm) }
                    pendingIntent = null
                }
                val state by vm.ui.collectAsStateWithLifecycle()
                OvernightApp(state, vm)
                SeekerConnectDialogs(vm.dialogs)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vmRef?.let { handle(intent, it) } ?: run { pendingIntent = intent }
    }

    override fun onResume() {
        super.onResume()
        // The guard works while the app is closed. Coming back should show
        // what it wrote, not what the app remembered.
        vmRef?.refreshLocal()
    }

    private fun handle(intent: Intent, vm: MainViewModel) {
        when {
            intent.action == Intent.ACTION_SEND && intent.type == "text/plain" ->
                intent.getStringExtra(Intent.EXTRA_TEXT)?.let { vm.handleSharedText(it) }
            intent.getStringExtra(Guard.EXTRA_SCREEN) == "night" -> vm.go(Screen.Night)
            intent.getStringExtra(Guard.EXTRA_SCREEN) == "guard" -> vm.go(Screen.Guard)
            intent.getStringExtra(Guard.EXTRA_SCREEN) == "tonight" -> vm.go(Screen.Tonight)
        }
    }
}

@Composable
fun OvernightApp(state: UiState, vm: MainViewModel) {
    Column(Modifier.fillMaxSize().background(Ink)) {
        val scroll = rememberScrollState()
        LaunchedEffect(state.screen, state.verdict?.mint, state.replaySleepStart, state.replayKind) {
            scroll.scrollTo(0)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().statusBarsPadding()
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            val checking = state.checkingMint
            if (checking != null) {
                CheckingScreen(checking)
            } else when (state.screen) {
                Screen.Tonight -> TonightScreen(state, vm)
                Screen.Verdict -> VerdictScreen(state, vm)
                Screen.Replay -> ReplayScreen(state, vm)
                Screen.Pact -> PactScreen(state, vm)
                Screen.Guard -> GuardScreen(state, vm)
                Screen.Log -> LogScreen(state, vm)
                Screen.Method -> MethodScreen(state, vm)
                Screen.Night -> NightScreen(state, vm)
            }
            Gap(30)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
        Row(
            Modifier.fillMaxWidth().background(Ink).navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            listOf(
                Screen.Tonight to "Tonight",
                Screen.Guard to "Guard",
                Screen.Log to "Morning",
            ).forEach { (screen, label) ->
                val selected = state.screen == screen ||
                    (screen == Screen.Tonight && state.screen in
                        listOf(Screen.Verdict, Screen.Replay, Screen.Pact, Screen.Method)) ||
                    (screen == Screen.Guard && state.screen == Screen.Night)
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                        .clickable { vm.go(screen) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(5.dp).clip(RoundedCornerShape(99.dp))
                            .background(if (selected) Lamp else Hairline)
                    )
                    Text(label, style = MaterialTheme.typography.labelLarge,
                        color = if (selected) Cream else Faint,
                        modifier = Modifier.padding(top = 5.dp))
                }
            }
        }
    }
}
