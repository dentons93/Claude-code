package it.telecomando.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import it.telecomando.tv.RemoteViewModel
import it.telecomando.tv.UiState

private val Colors = darkColorScheme(
    primary = Color(0xFF7DB4FF),
    onPrimary = Color(0xFF07203F),
    secondaryContainer = Color(0xFF2B4A73),
    onSecondaryContainer = Color(0xFFE8EAED),
    background = Color(0xFF14171C),
    onBackground = Color(0xFFE8EAED),
    surface = Color(0xFF14171C),
    onSurface = Color(0xFFE8EAED),
    onSurfaceVariant = Color(0xFFA9B0BA),
    surfaceContainer = Color(0xFF242932),
    surfaceContainerHigh = Color(0xFF303641),
    error = Color(0xFFFF8A80),
)

@Composable
fun App(state: UiState, model: RemoteViewModel) {
    MaterialTheme(colorScheme = Colors) {
        Surface(Modifier.fillMaxSize()) {
            val snackbar = remember { SnackbarHostState() }
            state.message?.let { id ->
                val text = stringResource(id)
                LaunchedEffect(id) {
                    snackbar.showSnackbar(text, withDismissAction = true)
                    model.messageShown()
                }
            }
            Box(Modifier.safeDrawingPadding()) {
                if (state.choosing) {
                    BackHandler(enabled = state.tv != null, onBack = model::closeChooser)
                    ChooserScreen(state, model::scan, model::select, model::addByAddress, model::closeChooser)
                } else {
                    RemoteScreen(
                        state = state,
                        onKey = model::key,
                        onPower = model::power,
                        onApp = model::launchApp,
                        onRetry = model::connect,
                        onChangeTv = model::openChooser,
                    )
                }
                // Kept clear of the tabs at the bottom of the remote.
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp))
            }
        }
    }
}
