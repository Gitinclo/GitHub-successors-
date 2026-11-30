package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.cloud.FederatedRemoteDoc
import com.example.data.local.PendingSyncOpEntity
import com.example.data.local.WorkspacePrefsState
import com.example.ui.components.ObsidianCard
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.LocalKestrelColors
import com.example.viewmodel.CloudDataState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FederationSyncSheet(
    userDisplayName: String,
    userEmail: String,
    prefs: WorkspacePrefsState,
    totalCachedFiles: Int,
    pendingOps: List<PendingSyncOpEntity>,
    remotesState: CloudDataState<List<FederatedRemoteDoc>>,
    onDismiss: () -> Unit,
    onToggleOfflineMode: (Boolean) -> Unit,
    onFlushSyncQueue: () -> Unit,
    onUpdateModules: (showPreview: Boolean?, showVault: Boolean?, showFederation: Boolean?) -> Unit,
    onAddRemote: (label: String, url: String, protocol: String) -> Unit,
    onProbeRemote: (FederatedRemoteDoc) -> Unit,
    onDeleteRemote: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val kestrel = LocalKestrelColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var remoteLabel by remember { mutableStateOf("") }
    var remoteUrl by remember { mutableStateOf("https://codeberg.org") }
    var protocol by remember { mutableStateOf("FORGEJO_API") }

    val remotes = (remotesState as? CloudDataState.Success)?.data.orEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Federation & Local-First Sync Hub",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Local-First Room Cache & Offline Queue Card
            ObsidianCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = if (prefs.offlineDraftMode) kestrel.amber else kestrel.emerald.copy(alpha = 0.5f)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (prefs.offlineDraftMode) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
                                contentDescription = null,
                                tint = if (prefs.offlineDraftMode) kestrel.amber else kestrel.emerald
                            )
                            Column {
                                Text("Offline Draft Mode", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "$totalCachedFiles files cached in Room • ${pendingOps.size} queued",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kestrel.textMuted
                                )
                            }
                        }
                        Switch(
                            checked = prefs.offlineDraftMode,
                            onCheckedChange = onToggleOfflineMode,
                            modifier = Modifier.testTag("offline_mode_switch")
                        )
                    }

                    if (pendingOps.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            pendingOps.take(5).forEach { op ->
                                Text(
                                    text = "• [${op.opType}] ${op.title} (${op.payloadSummary})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kestrel.amber
                                )
                            }
                        }
                        Button(
                            onClick = onFlushSyncQueue,
                            modifier = Modifier.fillMaxWidth().testTag("flush_sync_queue_button")
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Flush ${pendingOps.size} Draft(s) to Firestore")
                        }
                    }
                }
            }

            // Progressive Zero-Clutter Workspace Toggles
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Zero-Clutter Progressive UI Modules",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    ModuleToggleRow(
                        title = "Instant Full-Stack PR Previews",
                        checked = prefs.showPreviewModule,
                        onCheckedChange = { onUpdateModules(it, null, null) }
                    )
                    ModuleToggleRow(
                        title = "Binary & 3D Asset Vault Tab",
                        checked = prefs.showVaultModule,
                        onCheckedChange = { onUpdateModules(null, it, null) }
                    )
                    ModuleToggleRow(
                        title = "Federation Status Telemetry",
                        checked = prefs.showFederationBadges,
                        onCheckedChange = { onUpdateModules(null, null, it) }
                    )
                }
            }

            // Federated Forge Remotes
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Federated Remotes (Forgejo / GitHub / Kestrel Mesh)",
                        style = MaterialTheme.typography.titleSmall,
                        color = kestrel.cyan
                    )
                    OutlinedTextField(
                        value = remoteLabel,
                        onValueChange = { remoteLabel = it },
                        label = { Text("Instance Label (e.g. Codeberg Forgejo)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = remoteUrl,
                        onValueChange = { remoteUrl = it },
                        label = { Text("Endpoint URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("FORGEJO_API", "GITHUB_REST", "KESTREL_MESH").forEach { proto ->
                            FilterChip(
                                selected = protocol == proto,
                                onClick = { protocol = proto },
                                label = { Text(proto.replace("_", " ")) }
                            )
                        }
                    }
                    Button(
                        onClick = {
                            onAddRemote(remoteLabel, remoteUrl, protocol)
                            remoteLabel = ""
                        },
                        enabled = remoteLabel.isNotBlank() && remoteUrl.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Probe & Add Federated Peer")
                    }

                    if (remotes.isNotEmpty()) {
                        HorizontalDivider(color = kestrel.borderSubtle)
                        remotes.forEach { remote ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(remote.label, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${remote.instanceUrl} • ${remote.latencyMs}ms",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kestrel.textMuted
                                    )
                                }
                                TelemetryPill(
                                    text = remote.status,
                                    accentColor = if (remote.status == "CONNECTED") kestrel.emerald else kestrel.amber,
                                    containerColor = if (remote.status == "CONNECTED") kestrel.emeraldContainer else kestrel.amberContainer
                                )
                                IconButton(onClick = { onProbeRemote(remote) }) {
                                    Icon(Icons.Rounded.NetworkPing, contentDescription = "Ping remote", tint = kestrel.cyan)
                                }
                                IconButton(onClick = { onDeleteRemote(remote.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete remote", tint = kestrel.crimson)
                                }
                            }
                        }
                    }
                }
            }

            // Account & Sign Out
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(userDisplayName.ifBlank { "Signed-In Developer" }, style = MaterialTheme.typography.titleSmall)
                        Text(userEmail, style = MaterialTheme.typography.labelSmall, color = kestrel.textMuted)
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = kestrel.crimson),
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ModuleToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
