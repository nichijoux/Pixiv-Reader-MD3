package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pixiv.reader.core.network.session.NetworkSettings
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.R
import kotlinx.coroutines.CancellationException

@Composable
internal fun MeNetworkSection(initial: NetworkSettings, save: (NetworkSettings) -> Unit) {
    var draft by remember { mutableStateOf(initial) }
    var status by remember(draft) { mutableStateOf<Int?>(null) }
    var testing by remember(draft) { mutableStateOf(false) }
    var codes by remember(draft) { mutableStateOf<List<Int?>?>(null) }
    val proxied = draft.proxyMode == "http" || draft.proxyMode == "socks"

    if (testing) {
        LaunchedEffect(draft) {
            try {
                codes = draft.probe()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status = R.string.network_invalid
            } finally {
                testing = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Text(stringResource(R.string.network_scope), style = MaterialTheme.typography.bodySmall)
        SectionTitle(stringResource(R.string.network_proxy))
        MeGroupCard {
            Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                PillSegmentedRow(
                    listOf("system" to R.string.network_system, "direct" to R.string.network_direct,
                        "http" to R.string.network_http, "socks" to R.string.network_socks),
                    draft.proxyMode,
                    { draft = draft.copy(proxyMode = it) },
                )
                if (proxied) {
                    NetworkField(R.string.network_host, draft.proxyHost) { draft = draft.copy(proxyHost = it) }
                    NetworkField(R.string.network_port, draft.proxyPort) { draft = draft.copy(proxyPort = it) }
                    Text(stringResource(R.string.network_proxy_dns), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        SectionTitle(stringResource(R.string.network_resolution))
        MeGroupCard {
            Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (!proxied) {
                    PillSegmentedRow(
                        listOf(
                            "system" to R.string.network_system,
                            "preset" to R.string.network_preset,
                            "doh" to R.string.network_doh,
                            "static" to R.string.network_static,
                        ),
                        draft.dnsMode,
                        { draft = draft.copy(dnsMode = it) },
                    )
                    when (draft.dnsMode) {
                        "preset" -> {
                            Text(NetworkSettings.PRESET_HOSTS, style = MaterialTheme.typography.bodySmall)
                            Text(stringResource(R.string.network_preset_hint), style = MaterialTheme.typography.bodySmall)
                        }
                        "doh" -> NetworkField(R.string.network_endpoint, draft.dohUrl) { draft = draft.copy(dohUrl = it) }
                        "static" -> NetworkField(R.string.network_entries, draft.staticHosts, multiline = true) {
                            draft = draft.copy(staticHosts = it)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.network_sni), Modifier.weight(1f))
                    Switch(draft.omitSni, { draft = draft.copy(omitSni = it) })
                }
                Text(stringResource(R.string.network_sni_hint), style = MaterialTheme.typography.bodySmall)
            }
        }
        SectionTitle(stringResource(R.string.network_image))
        MeGroupCard {
            Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                NetworkField(R.string.network_image_host, draft.imageHost) { draft = draft.copy(imageHost = it) }
                Text(stringResource(R.string.network_mirror_hint), style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            OutlinedButton(
                onClick = { codes = null; status = null; testing = true },
                enabled = !testing,
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(if (testing) R.string.network_testing else R.string.network_test)) }
            Button(
                onClick = {
                    status = runCatching { save(draft) }.fold({ R.string.network_saved }, { R.string.network_invalid })
                },
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.network_save)) }
        }
        status?.let { Text(stringResource(it), color = if (it == R.string.network_invalid)
            MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
        codes?.let { responses ->
            val labels = listOf(R.string.network_api, R.string.network_oauth, R.string.network_image)
            responses.forEachIndexed { index, code ->
                Row(Modifier.fillMaxWidth()) {
                    Text(stringResource(labels[index]), Modifier.weight(1f))
                    if (code == null) Text(stringResource(R.string.network_failed), color = MaterialTheme.colorScheme.error)
                    else Text(stringResource(R.string.network_response, code))
                }
            }
            Text(stringResource(R.string.network_probe_hint), style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { draft = NetworkSettings() }) { Text(stringResource(R.string.network_reset)) }
    }
}

@Composable
private fun NetworkField(label: Int, value: String, multiline: Boolean = false, update: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = update,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        singleLine = !multiline,
        minLines = if (multiline) 3 else 1,
    )
}
