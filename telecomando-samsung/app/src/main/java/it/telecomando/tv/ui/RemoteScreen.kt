package it.telecomando.tv.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Input
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.telecomando.tv.R
import it.telecomando.tv.Status
import it.telecomando.tv.StreamingApp
import it.telecomando.tv.UiState
import kotlinx.coroutines.delay

private class Keys(val enabled: Boolean, val send: (String) -> Unit)

private val LocalKeys = staticCompositionLocalOf { Keys(false) {} }

@Composable
fun RemoteScreen(
    state: UiState,
    onKey: (String) -> Unit,
    onPower: () -> Unit,
    onApp: (StreamingApp) -> Unit,
    onRetry: () -> Unit,
    onChangeTv: () -> Unit,
) {
    val connected = state.status == Status.CONNECTED
    var keypad by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Header(state, onRetry, onChangeTv)
        CompositionLocalProvider(LocalKeys provides Keys(connected, onKey)) {
            Column(
                Modifier.weight(1f).widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Pad(
                        label = stringResource(R.string.key_power),
                        onClick = onPower,
                        modifier = Modifier.size(56.dp),
                        enabled = state.status != Status.WAKING,
                        color = Color(0xFFB3362F),
                    ) { Icon(Icons.Rounded.PowerSettingsNew, null, tint = Color.White) }
                    Key("KEY_SOURCE", R.string.key_source, Icons.AutoMirrored.Rounded.Input, Modifier.height(56.dp).widthIn(min = 120.dp), withText = true)
                }
                if (keypad) Keypad() else MainKeys(connected, onApp)
            }
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().widthIn(max = 420.dp)) {
            listOf(R.string.tab_remote, R.string.tab_keypad).forEachIndexed { index, label ->
                SegmentedButton(
                    selected = keypad == (index == 1),
                    onClick = { keypad = index == 1 },
                    shape = SegmentedButtonDefaults.itemShape(index, 2),
                    icon = {},
                ) { Text(stringResource(label)) }
            }
        }
    }
}

@Composable
private fun Header(state: UiState, onRetry: () -> Unit, onChangeTv: () -> Unit) {
    val (text, color) = when (state.status) {
        Status.CONNECTING -> R.string.status_connecting to MaterialTheme.colorScheme.onSurfaceVariant
        Status.WAITING_APPROVAL -> R.string.status_waiting to MaterialTheme.colorScheme.primary
        Status.CONNECTED -> R.string.status_connected to Color(0xFF7FD99A)
        Status.STANDBY -> R.string.status_standby to MaterialTheme.colorScheme.onSurfaceVariant
        Status.OFF -> R.string.status_off to MaterialTheme.colorScheme.error
        Status.WAKING -> R.string.status_waking to MaterialTheme.colorScheme.primary
        Status.DENIED -> R.string.status_denied to MaterialTheme.colorScheme.error
        Status.NOT_ANSWERED -> R.string.status_not_answered to MaterialTheme.colorScheme.error
        Status.UNSUPPORTED -> R.string.status_unsupported to MaterialTheme.colorScheme.error
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                state.tv?.name.orEmpty(),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(stringResource(text), color = color, style = MaterialTheme.typography.bodyMedium)
        }
        if (state.status in setOf(Status.OFF, Status.STANDBY, Status.DENIED, Status.NOT_ANSWERED)) {
            TextButton(onRetry) { Text(stringResource(R.string.retry)) }
        }
        IconButton(onChangeTv) { Icon(Icons.Rounded.Tv, stringResource(R.string.change_tv)) }
    }
    if (state.status == Status.DENIED || state.status == Status.NOT_ANSWERED) {
        Text(
            stringResource(R.string.hint_denied),
            Modifier.padding(top = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun MainKeys(connected: Boolean, onApp: (StreamingApp) -> Unit) {
    DirectionPad()
    KeyRow {
        Key("KEY_RETURN", R.string.key_back, Icons.AutoMirrored.Rounded.ArrowBack, Modifier.weight(1f), withText = true)
        Key("KEY_HOME", R.string.key_home, Icons.Rounded.Home, Modifier.weight(1f), withText = true)
        Key("KEY_MENU", R.string.key_menu, Icons.Rounded.Menu, Modifier.weight(1f), withText = true)
    }
    Row(Modifier.fillMaxWidth().height(140.dp), Arrangement.spacedBy(12.dp)) {
        Rocker(R.string.key_vol) {
            RockerKey("KEY_VOLUP", R.string.key_vol_up, Icons.Rounded.Add)
            RockerKey("KEY_VOLDOWN", R.string.key_vol_down, Icons.Rounded.Remove)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
            Key("KEY_MUTE", R.string.key_mute, Icons.AutoMirrored.Rounded.VolumeOff, Modifier.weight(1f).fillMaxWidth(), withText = true)
            Key("KEY_GUIDE", R.string.key_guide, Icons.AutoMirrored.Rounded.ViewList, Modifier.weight(1f).fillMaxWidth(), withText = true)
        }
        Rocker(R.string.key_ch) {
            RockerKey("KEY_CHUP", R.string.key_ch_up, Icons.Rounded.ExpandLess)
            RockerKey("KEY_CHDOWN", R.string.key_ch_down, Icons.Rounded.ExpandMore)
        }
    }
    KeyRow {
        for (app in StreamingApp.entries) {
            Pad(app.label, { onApp(app) }, Modifier.weight(1f).height(48.dp), connected) {
                Text(app.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@Composable
private fun DirectionPad() {
    Box(Modifier.size(232.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer)) {
        val key = Modifier.size(76.dp)
        Arrow("KEY_UP", R.string.key_up, Icons.Rounded.KeyboardArrowUp, key.align(Alignment.TopCenter))
        Arrow("KEY_LEFT", R.string.key_left, Icons.AutoMirrored.Rounded.KeyboardArrowLeft, key.align(Alignment.CenterStart))
        Arrow("KEY_RIGHT", R.string.key_right, Icons.AutoMirrored.Rounded.KeyboardArrowRight, key.align(Alignment.CenterEnd))
        Arrow("KEY_DOWN", R.string.key_down, Icons.Rounded.KeyboardArrowDown, key.align(Alignment.BottomCenter))
        val keys = LocalKeys.current
        Pad(
            stringResource(R.string.key_ok),
            { keys.send("KEY_ENTER") },
            Modifier.size(80.dp).align(Alignment.Center),
            keys.enabled,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) { Text(stringResource(R.string.key_ok), fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun Arrow(key: String, label: Int, icon: ImageVector, modifier: Modifier) {
    val keys = LocalKeys.current
    Pad(stringResource(label), { keys.send(key) }, modifier, keys.enabled, color = Color.Transparent, repeats = true) {
        Icon(icon, null, Modifier.size(36.dp))
    }
}

@Composable
private fun Keypad() {
    for (row in listOf(1..3, 4..6, 7..9)) {
        KeyRow { for (n in row) Digit(n) }
    }
    KeyRow {
        Key("KEY_CH_LIST", R.string.key_list, Icons.AutoMirrored.Rounded.List, Modifier.weight(1f), withText = true)
        Digit(0)
        Key("KEY_INFO", R.string.key_info, Icons.Rounded.Info, Modifier.weight(1f), withText = true)
    }
    KeyRow {
        ColorKey("KEY_RED", R.string.key_red, Color(0xFFD64545))
        ColorKey("KEY_GREEN", R.string.key_green, Color(0xFF3E9E5B))
        ColorKey("KEY_YELLOW", R.string.key_yellow, Color(0xFFE0B83A))
        ColorKey(BLUE_KEY, R.string.key_blue, Color(0xFF3F74D1))
    }
    KeyRow {
        val key = Modifier.weight(1f)
        Key("KEY_REWIND", R.string.key_rewind, Icons.Rounded.FastRewind, key)
        Key("KEY_PLAY", R.string.key_play, Icons.Rounded.PlayArrow, key)
        Key("KEY_PAUSE", R.string.key_pause, Icons.Rounded.Pause, key)
        Key("KEY_STOP", R.string.key_stop, Icons.Rounded.Stop, key)
        Key("KEY_FF", R.string.key_forward, Icons.Rounded.FastForward, key)
    }
}

@Composable
private fun KeyRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), content = content)

@Composable
private fun RowScope.Digit(n: Int) {
    val keys = LocalKeys.current
    Pad("$n", { keys.send("KEY_$n") }, Modifier.weight(1f).height(KEY_HEIGHT), keys.enabled) {
        Text("$n", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun RowScope.ColorKey(key: String, label: Int, color: Color) {
    val keys = LocalKeys.current
    Pad(stringResource(label), { keys.send(key) }, Modifier.weight(1f).height(36.dp), keys.enabled, color = color) {}
}

@Composable
private fun Key(key: String, label: Int, icon: ImageVector, modifier: Modifier, withText: Boolean = false) {
    val keys = LocalKeys.current
    Pad(stringResource(label), { keys.send(key) }, modifier.height(KEY_HEIGHT), keys.enabled) {
        if (withText) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, null, Modifier.size(22.dp))
                Text(stringResource(label), style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        } else {
            Icon(icon, null)
        }
    }
}

@Composable
private fun RowScope.Rocker(label: Int, keys: @Composable ColumnScope.() -> Unit) {
    Box(
        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        Column(content = keys)
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ColumnScope.RockerKey(key: String, label: Int, icon: ImageVector) {
    val keys = LocalKeys.current
    Pad(
        stringResource(label), { keys.send(key) }, Modifier.weight(1f).fillMaxWidth(), keys.enabled,
        shape = RoundedCornerShape(28.dp), color = Color.Transparent, repeats = true,
    ) { Icon(icon, null) }
}

/** A remote button. With [repeats] it keeps firing while held, like the arrows on a real remote. */
@Composable
private fun Pad(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    shape: Shape = RoundedCornerShape(18.dp),
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    repeats: Boolean = false,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val interactions = remember { MutableInteractionSource() }
    val currentClick by rememberUpdatedState(onClick)
    val fire = {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        currentClick()
    }
    var held by remember { mutableStateOf(false) }
    if (repeats) {
        val pressed by interactions.collectIsPressedAsState()
        LaunchedEffect(pressed, enabled) {
            if (!pressed || !enabled) return@LaunchedEffect
            held = false
            delay(REPEAT_DELAY_MS)
            held = true
            while (true) {
                fire()
                delay(REPEAT_INTERVAL_MS)
            }
        }
    }
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(color)
            .clickable(interactions, ripple(), enabled, role = Role.Button) {
                // The release that ends a long press is not another press.
                if (held) held = false else fire()
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

private val KEY_HEIGHT: Dp = 58.dp
private const val REPEAT_DELAY_MS = 450L
private const val REPEAT_INTERVAL_MS = 150L
private const val BLUE_KEY = "KEY_BLUE"
