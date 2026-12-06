package io.github.tonyispht.devicealert.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.tonyispht.devicealert.R
import io.github.tonyispht.devicealert.core.GameEngine
import io.github.tonyispht.devicealert.core.PlayerProfile
import io.github.tonyispht.devicealert.ui.common.NeonPanel
import io.github.tonyispht.devicealert.ui.common.NeonTopBar
import io.github.tonyispht.devicealert.ui.common.SectionLabel
import io.github.tonyispht.devicealert.ui.theme.Neon
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private fun number(value: Long): String = NumberFormat.getIntegerInstance().format(value)

/** A thin progress bar. Drawn by hand so it does not depend on which Material progress API the project has. */
@Composable
private fun XpBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(3.dp)
    Box(modifier.fillMaxWidth().height(6.dp).background(Neon.Line.copy(alpha = 0.4f), shape)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).background(color, shape))
    }
}

/** The compact level card at the top of Home. Only shown while the game is visible. */
@Composable
fun PlayerCard(profile: PlayerProfile, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = GameEngine.progress(profile.state.xp)
    NeonPanel(modifier = modifier.fillMaxWidth().clickable(onClick = onClick), accent = Neon.Magenta) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "LV ${p.level}",
                    style = MaterialTheme.typography.titleSmall,
                    color = Neon.Magenta,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "  " + GameEngine.title(p.level),
                    style = MaterialTheme.typography.labelMedium,
                    color = Neon.Text,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (p.maxed) "MAX" else "${number(p.xpIntoLevel)} / ${number(p.xpForNext)} XP",
                    style = MaterialTheme.typography.labelSmall,
                    color = Neon.TextDim,
                )
            }
            XpBar(p.fraction, Neon.Magenta)
        }
    }
}

/** The "Game" block in Settings: show or hide the game, and a way into the profile. */
@Composable
fun GameSettingsSection(
    profile: PlayerProfile,
    onVisibleChange: (Boolean) -> Unit,
    onOpenProfile: () -> Unit,
) {
    val level = GameEngine.levelForXp(profile.state.xp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Game", style = MaterialTheme.typography.titleMedium)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.toggleable(value = profile.visible, role = Role.Switch, onValueChange = onVisibleChange),
        ) {
            Text("Show game features", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = profile.visible, onCheckedChange = null)
        }
        Text(
            "Level $level, ${number(profile.state.xp)} XP. Turning this off hides the level card, the profile and " +
                "level-up messages. Your progress keeps counting while it is hidden.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (profile.visible) {
            OutlinedButton(onClick = onOpenProfile) { Text("Open player profile") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    profile: PlayerProfile,
    onBack: () -> Unit,
    onRename: (String) -> Unit,
    onHide: () -> Unit,
    onReset: () -> Unit,
) {
    val s = profile.state
    val p = GameEngine.progress(s.xp)
    var renaming by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            NeonTopBar(
                title = { Text("PLAYER PROFILE") },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NeonPanel(modifier = Modifier.fillMaxWidth(), accent = Neon.Magenta) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            s.name.ifBlank { "Player" }.uppercase(),
                            style = MaterialTheme.typography.labelLarge,
                            color = Neon.Cyan,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                        )
                        TextButton(onClick = { renaming = true }) { Text("Rename") }
                    }
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            "LEVEL ${p.level}",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Neon.Magenta,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "   " + GameEngine.title(p.level),
                            style = MaterialTheme.typography.titleSmall,
                            color = Neon.Text,
                            modifier = Modifier.padding(bottom = 3.dp),
                        )
                    }
                    XpBar(p.fraction, Neon.Magenta)
                    Text(
                        if (p.maxed) "Maximum level reached." else
                            "${number(p.xpIntoLevel)} / ${number(p.xpForNext)} XP to level ${p.level + 1}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Neon.TextDim,
                    )
                    Text("Total ${number(s.xp)} XP", style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
                }
            }

            SectionLabel("Stats")
            NeonPanel(modifier = Modifier.fillMaxWidth(), accent = Neon.Cyan) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatRow("Devices found", number(s.discoveries))
                    StatRow("Alerts", number(s.alerts))
                    StatRow("Time monitoring", GameEngine.duration(s.monitoringMinutes))
                    StatRow("Days active", number(s.daysActive.toLong()))
                    StatRow("Current streak", "${s.streak} day" + if (s.streak == 1) "" else "s")
                    StatRow("Best streak", "${s.bestStreak} day" + if (s.bestStreak == 1) "" else "s")
                    if (s.startedDay > 0L) {
                        StatRow(
                            "Playing since",
                            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(LocalDate.ofEpochDay(s.startedDay)),
                        )
                    }
                }
            }

            val unlocked = GameEngine.achievements.count { it.unlocked(s) }
            SectionLabel("Achievements", "$unlocked / ${GameEngine.achievements.size}")
            NeonPanel(modifier = Modifier.fillMaxWidth(), accent = Neon.Green) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GameEngine.achievements.forEach { a ->
                        val done = a.unlocked(s)
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                if (done) "[x] " else "[ ] ",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (done) Neon.Green else Neon.TextDim,
                            )
                            Column {
                                Text(
                                    a.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (done) Neon.Text else Neon.TextDim,
                                )
                                Text(a.description, style = MaterialTheme.typography.bodySmall, color = Neon.TextDim)
                            }
                        }
                    }
                }
            }

            SectionLabel("How XP works")
            Text(
                "+${GameEngine.XP_PER_DISCOVERY} XP for each new device found (first ${GameEngine.DISCOVERY_REWARDS_PER_DAY} a day).\n" +
                    "+${GameEngine.XP_PER_ALERT} XP for each alert (first ${GameEngine.ALERT_REWARDS_PER_DAY} a day).\n" +
                    "+${GameEngine.XP_PER_MONITOR_BLOCK} XP for every ${GameEngine.MINUTES_PER_XP_BLOCK} minutes of monitoring " +
                    "(up to ${GameEngine.MONITOR_XP_PER_DAY} a day).\n" +
                    "+${GameEngine.DAILY_BONUS_XP} XP for the first visit of each day, plus a streak bonus.\n" +
                    "The daily limits stop devices that change address from filling the bar. Progress counts in the " +
                    "background, and it keeps counting while the game is hidden. It is stored on this phone only.",
                style = MaterialTheme.typography.bodySmall,
                color = Neon.TextDim,
            )

            OutlinedButton(onClick = onHide, modifier = Modifier.fillMaxWidth()) { Text("Hide game features") }
            OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth()) { Text("Reset progress") }
        }
    }

    if (renaming) {
        var text by remember { mutableStateOf(s.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Name") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(GameEngine.MAX_NAME) },
                    singleLine = true,
                    placeholder = { Text("Player") },
                )
            },
            confirmButton = { TextButton(onClick = { onRename(text); renaming = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset progress") },
            text = { Text("Level, XP, stats and streaks start again from zero. Your device collection and history are not touched.") },
            confirmButton = { TextButton(onClick = { onReset(); confirmReset = false }) { Text("Reset") } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Neon.TextDim, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = Neon.Text)
    }
}
