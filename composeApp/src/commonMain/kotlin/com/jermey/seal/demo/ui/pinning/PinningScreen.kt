package com.jermey.seal.demo.ui.pinning

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.jermey.quo.vadis.annotations.Screen
import com.jermey.quo.vadis.core.navigation.navigator.Navigator
import com.jermey.seal.demo.navigation.MainDestination
import com.jermey.seal.demo.pinning.PINNED_HOST
import com.jermey.seal.demo.pinning.PinningOutcome
import com.jermey.seal.demo.pinning.PinningScenario
import com.jermey.seal.demo.pinning.isPinningSupported
import com.jermey.seal.demo.pinning.runPinningScenario
import kotlinx.coroutines.launch

@Screen(MainDestination.Pinning::class)
@Composable
fun PinningScreen(navigator: Navigator) {
    PinningContent(onBack = { navigator.navigateBack() })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PinningContent(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val outcomes = remember { mutableStateMapOf<PinningScenario, PinningOutcome>() }
    var running by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Certificate pinning") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = if (isPinningSupported) {
                        "Connects to $PINNED_HOST with three different pin files."
                    } else {
                        "Not available in the browser, because browsers don't show certificates to web code. " +
                            "Try the Android, iOS or desktop app."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (isPinningSupported) {
                item {
                    Button(
                        onClick = {
                            running = true
                            outcomes.clear()
                            scope.launch {
                                PinningScenario.entries.forEach { outcomes[it] = runPinningScenario(it) }
                                running = false
                            }
                        },
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(if (running) "Connecting…" else "Connect")
                    }
                }
                items(PinningScenario.entries) { ScenarioCard(it, outcomes[it]) }
            }
        }
    }
}

@Composable
private fun ScenarioCard(scenario: PinningScenario, outcome: PinningOutcome?) {
    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(scenario.title, style = MaterialTheme.typography.titleSmall)
            Text(
                scenario.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (outcome != null) {
                val color = if (outcome.allowed) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (outcome.allowed) Icons.Default.CheckCircle else Icons.Default.Cancel,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = (if (outcome.allowed) "Allowed. " else "Refused. ") + outcome.details,
                        style = MaterialTheme.typography.bodySmall,
                        color = color,
                    )
                }
            }
        }
    }
}
