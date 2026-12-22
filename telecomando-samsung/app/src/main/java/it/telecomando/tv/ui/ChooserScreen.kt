package it.telecomando.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.telecomando.tv.R
import it.telecomando.tv.UiState
import it.telecomando.tv.net.TvInfo

@Composable
fun ChooserScreen(
    state: UiState,
    onScan: () -> Unit,
    onSelect: (TvInfo) -> Unit,
    onAddress: (String) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.tv != null) {
                IconButton(onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back_to_remote))
                }
            }
            Text(stringResource(R.string.choose_title), style = MaterialTheme.typography.headlineSmall)
        }

        for (tv in state.found) TvRow(tv) { onSelect(tv) }

        if (state.scanning) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.choose_scanning))
            }
        } else {
            if (state.scanned && state.found.isEmpty()) Text(stringResource(R.string.choose_none))
            OutlinedButton(onScan) { Text(stringResource(R.string.choose_again)) }
        }

        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.choose_manual), color = MaterialTheme.colorScheme.onSurfaceVariant)
        var address by rememberSaveable { mutableStateOf("") }
        val submit = { if (address.isNotBlank()) onAddress(address) }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = address,
                // Italian numeric keyboards offer a comma where the address needs a dot.
                onValueChange = { address = it.replace(',', '.') },
                modifier = Modifier.weight(1f),
                label = { Text(stringResource(R.string.choose_ip)) },
                placeholder = { Text("192.168.1.50") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() }),
            )
            Button(submit, enabled = address.isNotBlank()) { Text(stringResource(R.string.choose_connect)) }
        }
    }
}

@Composable
private fun TvRow(tv: TvInfo, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Tv, null, tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(tv.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOf(tv.model, tv.host).filter { it.isNotEmpty() }.joinToString("  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
