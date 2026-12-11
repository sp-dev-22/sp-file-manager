package com.somdatt.spfilemanager.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.somdatt.spfilemanager.data.PlayerStore
import java.util.Locale

/** "1x", "1.25x", "0.5x" — no trailing zeros. */
fun formatSpeed(speed: Float): String {
    val text = String.format(Locale.US, "%.2f", speed)
        .trimEnd('0').trimEnd('.')
    return "${text}x"
}

/** Dialog title with a leading icon (v1.0.4 icon-first UI). */
@Composable
private fun DialogTitle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.size(10.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

/** Fine playback-speed picker, 0.25x–3x, shared by both players. */
@Composable
fun SpeedDialog(
    title: String,
    current: Float,
    onPick: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(current) { mutableFloatStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Filled.Speed, title) },
        text = {
            Column {
                Text(
                    formatSpeed(value),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Slider(
                    value = value,
                    onValueChange = { value = it },
                    onValueChangeFinished = { onPick(value) },
                    valueRange = 0.25f..3f,
                    steps = 54, // 0.05x steps
                )
                Row(Modifier.fillMaxWidth()) {
                    listOf(0.5f, 1f, 1.5f, 2f).forEach { preset ->
                        TextButton(
                            onClick = {
                                value = preset
                                onPick(preset)
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                formatSpeed(preset),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}

/**
 * The one volume UI for both players (v1.0.3 merge — no competing
 * dialogs):
 *  - Player volume 0–100%: extra-low volume below Android's lowest
 *    system step (inverse of boost), persisted, 100% = unchanged.
 *  - Volume boost 0 to +12 dB (audio/background only; pass
 *    [currentBoostDb] = null to hide that section, e.g. in the video
 *    player where boost applies once background play starts).
 * No equalizer / bass boost by design.
 */
@Composable
fun VolumeDialog(
    currentPercent: Int,
    onPickPercent: (Int) -> Unit,
    currentBoostDb: Int?,
    onPickBoostDb: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var percent by remember(currentPercent) {
        mutableFloatStateOf(currentPercent.toFloat())
    }
    var boost by remember(currentBoostDb) {
        mutableFloatStateOf((currentBoostDb ?: 0).toFloat())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Filled.VolumeUp, "Volume") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Player volume: ${percent.toInt()}%",
                    style = MaterialTheme.typography.titleSmall,
                )
                Slider(
                    value = percent,
                    onValueChange = {
                        percent = it
                        // Live-apply so the user hears the level while
                        // sliding; persistence happens in the callback.
                        onPickPercent(it.toInt())
                    },
                    valueRange = 0f..100f,
                    steps = 99, // 1% steps, fine near the bottom
                )
                Row(Modifier.fillMaxWidth()) {
                    listOf(10, 25, 50, 100).forEach { preset ->
                        TextButton(
                            onClick = {
                                percent = preset.toFloat()
                                onPickPercent(preset)
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                "$preset%",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                Text(
                    "Below 100% makes the player quieter than Android's " +
                        "lowest volume step. 100% is normal volume.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (currentBoostDb != null) {
                    Spacer(Modifier.size(16.dp))
                    Text(
                        "Volume boost: " +
                            if (boost.toInt() == 0) {
                                "Off"
                            } else {
                                "+${boost.toInt()} dB"
                            },
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Slider(
                        value = boost,
                        onValueChange = { boost = it },
                        onValueChangeFinished = { onPickBoostDb(boost.toInt()) },
                        valueRange = 0f..12f,
                        steps = 11,
                    )
                    Text(
                        "Makes quiet audio louder. High boost can distort " +
                            "the sound or damage hearing at full volume.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}

/**
 * Player settings: double-tap seek step and orientation lock.
 * Brightness and speed are remembered automatically by the players.
 */
@Composable
fun PlayerSettingsDialog(
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var seekSeconds by remember {
        mutableIntStateOf(PlayerStore.seekSeconds(context))
    }
    var orientationLock by remember {
        mutableStateOf(PlayerStore.orientationLock(context))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Filled.Settings, "Player settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Double-tap / skip button seek",
                    style = MaterialTheme.typography.titleSmall,
                )
                listOf(5, 10, 15, 30).forEach { seconds ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = seekSeconds == seconds,
                            onClick = {
                                seekSeconds = seconds
                                PlayerStore.setSeekSeconds(context, seconds)
                                onChanged()
                            },
                        )
                        Text(
                            "$seconds seconds",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
                Spacer(Modifier.size(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Orientation lock",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            "Keep the video player locked in landscape",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = orientationLock,
                        onCheckedChange = {
                            orientationLock = it
                            PlayerStore.setOrientationLock(context, it)
                            onChanged()
                        },
                    )
                }
                Spacer(Modifier.size(12.dp))
                Text(
                    "Brightness and playback speed are remembered " +
                        "automatically for next time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}

/** Pick a custom playlist to add [path] to, or create a new one. */
@Composable
fun PlaylistPickerDialog(
    path: String,
    onDone: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var playlists by remember { mutableStateOf(PlayerStore.playlists(context)) }
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(Icons.Filled.PlaylistAdd, "Add to playlist") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (playlists.isEmpty()) {
                    Text(
                        "No playlists yet — create your first one below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(8.dp))
                }
                playlists.forEach { playlist ->
                    TextButton(
                        onClick = {
                            val added = PlayerStore.addToPlaylist(
                                context, playlist.id, path
                            )
                            onDone(
                                if (added) {
                                    "Added to \"${playlist.name}\""
                                } else {
                                    "Already in \"${playlist.name}\""
                                }
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            Icons.Filled.PlaylistAdd,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "${playlist.name} (${playlist.paths.size})",
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Spacer(Modifier.size(12.dp))
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text("New playlist name") },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = {
                        val created = PlayerStore.createPlaylist(context, newName)
                        PlayerStore.addToPlaylist(context, created.id, path)
                        playlists = PlayerStore.playlists(context)
                        onDone("Added to \"${created.name}\"")
                    },
                    enabled = newName.isNotBlank(),
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("Create and add", style = MaterialTheme.typography.labelLarge)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
