package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bot.model.BotEngineState
import com.example.bot.model.BotEngineTelemetry
import com.example.ui.components.MetricTile
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioPanelCard
import com.example.ui.theme.LocalStudioPalette

@Composable
fun DashboardScreen(
    telemetry: BotEngineTelemetry,
    onStartBot: () -> Unit,
    onStopBot: () -> Unit,
    onPauseBot: () -> Unit,
    onResumeBot: () -> Unit,
    onTestBot: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenBacktesting: () -> Unit,
    onNavigateSection: (String) -> Unit
) {
    val palette = LocalStudioPalette.current
    val isRunning = telemetry.engineState == BotEngineState.RUNNING ||
        telemetry.engineState == BotEngineState.VERIFYING_BOARD ||
        telemetry.engineState == BotEngineState.RECOVERING
    val isPaused = telemetry.engineState == BotEngineState.PAUSED

    val stateColor = when (telemetry.engineState) {
        BotEngineState.RUNNING, BotEngineState.VERIFYING_BOARD -> palette.emerald
        BotEngineState.PAUSED, BotEngineState.RECOVERING -> palette.amber
        BotEngineState.ERROR -> palette.crimson
        BotEngineState.IDLE, BotEngineState.STOPPED -> palette.blue
        else -> palette.gold
    }

    val stateBg = when (telemetry.engineState) {
        BotEngineState.RUNNING, BotEngineState.VERIFYING_BOARD -> palette.emeraldContainer
        BotEngineState.PAUSED, BotEngineState.RECOVERING -> palette.amberContainer
        BotEngineState.ERROR -> palette.crimsonContainer
        else -> palette.blueContainer
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .clip(MaterialTheme.shapes.large)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_studio_banner),
                    contentDescription = "Naol Game Bot Studio Banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    palette.obsidian.copy(alpha = 0.94f),
                                    palette.obsidian.copy(alpha = 0.72f),
                                    palette.obsidian.copy(alpha = 0.40f)
                                )
                            )
                        )
                        .padding(16.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "NAOL GAME BOT STUDIO",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.gold,
                                fontWeight = FontWeight.Bold
                            )
                            StatusPill(
                                text = telemetry.engineState.label,
                                accentColor = stateColor,
                                containerColor = stateBg
                            )
                        }

                        Column {
                            Text(
                                text = telemetry.activeBotName,
                                style = MaterialTheme.typography.headlineMedium,
                                color = palette.textPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${telemetry.targetGame.displayName} • ${telemetry.executionMode.label}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textSecondary
                            )
                        }
                    }
                }
            }
        }

        // Primary Control Deck
        item {
            StudioPanelCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "AUTOMATION ENGINE CONTROLS",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.gold
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onStartBot,
                        enabled = !isRunning && !isPaused,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("start_bot_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.gold,
                            contentColor = Color(0xFF1A1300)
                        )
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("START BOT", maxLines = 1)
                    }

                    Button(
                        onClick = onStopBot,
                        enabled = isRunning || isPaused,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("stop_bot_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.crimson,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("STOP BOT", maxLines = 1)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onPauseBot,
                        enabled = isRunning,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pause_bot_button")
                    ) {
                        Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("PAUSE BOT", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = onResumeBot,
                        enabled = isPaused,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("resume_bot_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("RESUME BOT", maxLines = 1)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onTestBot,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("test_bot_button")
                    ) {
                        Icon(Icons.Filled.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("TEST BOT", maxLines = 1)
                    }

                    FilledTonalButton(
                        onClick = onOpenEditor,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_code_editor_button")
                    ) {
                        Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("CODE EDITOR", maxLines = 1)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                FilledTonalButton(
                    onClick = onOpenBacktesting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_backtesting_button")
                ) {
                    Icon(Icons.Filled.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("OPEN BACKTESTING STUDIO")
                }

                if (!telemetry.lastErrorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Engine Diagnostic: ${telemetry.lastErrorMessage}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.crimson
                    )
                }
            }
        }

        // Live Telemetry Grid
        item {
            StudioPanelCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "LIVE BOT & ENGINE TELEMETRY",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.blueSoft
                )
                Spacer(modifier = Modifier.height(10.dp))

                val connectionStatus = when {
                    telemetry.isAccessibilityConnected && telemetry.isMediaProjectionActive -> "Connected (Full)"
                    telemetry.isAccessibilityConnected -> "Accessibility Only"
                    telemetry.isMediaProjectionActive -> "Vision Capture Only"
                    else -> "Disconnected"
                }

                val metrics = listOf(
                    Triple("Bot Connection", connectionStatus, if (telemetry.isAccessibilityConnected) palette.emerald else palette.amber),
                    Triple("Current Bot", telemetry.activeBotName, palette.gold),
                    Triple("Game Status", telemetry.gameStatus, palette.textPrimary),
                    Triple("Automation State", telemetry.engineState.label, stateColor),
                    Triple("Current Score", telemetry.currentScore.toString(), palette.goldBright),
                    Triple("Execution Mode", telemetry.executionMode.label, palette.blueSoft),
                    Triple("Games Tested", telemetry.totalGamesTested.toString(), palette.textPrimary),
                    Triple("Successful Sessions", telemetry.successfulSessions.toString(), palette.emerald),
                    Triple("Failed Sessions", telemetry.failedSessions.toString(), if (telemetry.failedSessions > 0) palette.crimson else palette.textSecondary),
                    Triple("Automated Moves", telemetry.totalAutomatedMoves.toString(), palette.textPrimary),
                    Triple("Avg Exec Time", "${telemetry.averageExecutionTimeMs} ms", palette.blueSoft),
                    Triple("Backtest Success", "${"%.1f".format(telemetry.backtestingSuccessRate)}%", palette.emerald)
                )

                metrics.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { (label, value, color) ->
                            MetricTile(
                                label = label,
                                value = value,
                                accentColor = color,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Quick Module Shortcuts
        item {
            StudioPanelCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "STUDIO WORKSPACE MODULES",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onNavigateSection("library") },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Library", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onNavigateSection("vision") },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Outlined.RemoveRedEye, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("AI Vision", maxLines = 1)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onNavigateSection("permissions") },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Outlined.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Permissions", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onNavigateSection("logs") },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Outlined.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Logs", maxLines = 1)
                    }
                }
            }
        }
    }
}
