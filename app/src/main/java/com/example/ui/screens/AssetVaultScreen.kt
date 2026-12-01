package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.cloud.AssetEntryDoc
import com.example.data.cloud.RepositoryDoc
import com.example.data.local.CdcAssetVersionEntity
import com.example.data.local.CdcLocalStoreStats
import com.example.ui.components.EmptyWorkspaceCard
import com.example.ui.components.Mesh3DViewer
import com.example.ui.components.ObsidianCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryPill
import com.example.ui.components.formatByteSize
import com.example.ui.theme.LocalKestrelColors
import com.example.viewmodel.AssetVaultUiState
import com.example.viewmodel.CloudDataState

@Composable
fun AssetVaultScreen(
    assetsState: CloudDataState<List<AssetEntryDoc>>,
    activeRepo: RepositoryDoc?,
    vaultState: AssetVaultUiState,
    cdcLocalStats: CdcLocalStoreStats,
    cdcAssetVersions: List<CdcAssetVersionEntity>,
    onIngestUri: (Uri) -> Unit,
    onGenerate3DMesh: (String) -> Unit,
    onCreateIncrementalMeshVersion: (String) -> Unit,
    onVerifyLocalCdcVersion: (CdcAssetVersionEntity) -> Unit,
    onPreviewMesh: (AssetEntryDoc) -> Unit,
    onToggleLock: (AssetEntryDoc) -> Unit,
    onRunAiInspection: (AssetEntryDoc) -> Unit,
    onNavigateToRepos: () -> Unit
) {
    val kestrel = LocalKestrelColors.current

    // Zero-permission Android Photo Picker & SAF Document Picker (Google Play compliant).
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onIngestUri(uri)
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onIngestUri(uri)
    }

    val allAssets = (assetsState as? CloudDataState.Success)?.data.orEmpty()
    val filteredAssets = if (activeRepo == null) allAssets else allAssets.filter { it.repoId == activeRepo.id }
    val totalDedupSaved = filteredAssets.sumOf { it.dedupSavedBytes }
    val totalBytes = filteredAssets.sumOf { it.totalBytes }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "Binary & 3D Asset Vault",
                subtitle = "On-device CDC SHA-256 block deduplication + file locks"
            )
        }

        // Ingest Controls
        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = activeRepo != null && !vaultState.isChunking,
                            modifier = Modifier.weight(1f).testTag("pick_image_asset_button")
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Photo / Media")
                        }
                        OutlinedButton(
                            onClick = { documentPickerLauncher.launch(arrayOf("*/*")) },
                            enabled = activeRepo != null && !vaultState.isChunking,
                            modifier = Modifier.weight(1f).testTag("pick_binary_file_button")
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(".OBJ / Binary")
                        }
                    }

                    Text(
                        text = "Chunk & version parametric 3D .OBJ mesh:",
                        style = MaterialTheme.typography.labelSmall,
                        color = kestrel.textMuted
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Kestrel Wing", "Orbital Capsule", "Turbine Torus").forEach { preset ->
                            FilterChip(
                                selected = false,
                                enabled = activeRepo != null && !vaultState.isChunking,
                                onClick = { onGenerate3DMesh(preset) },
                                label = { Text(preset) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.ViewInAr, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                            )
                        }
                    }

                    if (vaultState.isChunking) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (!vaultState.lastChunkFeedback.isNullOrBlank()) {
                        Text(
                            text = vaultState.lastChunkFeedback,
                            style = MaterialTheme.typography.labelSmall,
                            color = kestrel.emerald
                        )
                    }
                }
            }
        }

        // Local Room CDC Block Store Telemetry Card
        item {
            ObsidianCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("local_cdc_block_store_card"),
                borderColor = kestrel.cyan.copy(alpha = 0.45f)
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
                                Icons.Rounded.Storage,
                                contentDescription = null,
                                tint = kestrel.cyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "LOCAL ROOM CDC BLOCK STORE",
                                style = MaterialTheme.typography.labelMedium,
                                color = kestrel.cyan
                            )
                        }
                        TelemetryPill(
                            text = "${cdcLocalStats.compressionRatioPercent}% dedup",
                            accentColor = kestrel.emerald,
                            containerColor = kestrel.emeraldContainer
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("UNIQUE BLOCKS", style = MaterialTheme.typography.labelSmall, color = kestrel.textMuted)
                            Text(
                                "${cdcLocalStats.totalUniqueBlocks}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("PHYSICAL DISK", style = MaterialTheme.typography.labelSmall, color = kestrel.textMuted)
                            Text(
                                formatByteSize(cdcLocalStats.physicalStoredBytes),
                                style = MaterialTheme.typography.titleMedium,
                                color = kestrel.emerald
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("LOGICAL VERSIONS", style = MaterialTheme.typography.labelSmall, color = kestrel.textMuted)
                            Text(
                                "${cdcLocalStats.totalVersionCount} • ${formatByteSize(cdcLocalStats.logicalTotalBytes)}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (!vaultState.lastVerificationFeedback.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(kestrel.emeraldContainer.copy(alpha = 0.45f))
                                .border(1.dp, kestrel.emerald.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .padding(10.dp)
                        ) {
                            Text(
                                text = vaultState.lastVerificationFeedback,
                                style = MaterialTheme.typography.labelSmall,
                                color = kestrel.emerald
                            )
                        }
                    }
                }
            }
        }

        // Local CDC Version Manifests (Verify SHA-256 Reassembly & Create Incremental 3D Deltas)
        if (cdcAssetVersions.isNotEmpty()) {
            item {
                Text(
                    text = "Local CDC Version Manifests (${cdcAssetVersions.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(cdcAssetVersions.take(6), key = { it.versionKey }) { version ->
                ObsidianCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${version.fileName} • v${version.versionNumber}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatByteSize(version.totalBytes)} • sha256:${version.rootSha256.take(12)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kestrel.textMuted
                                )
                            }
                            TelemetryPill(
                                text = "${version.reusePercentVsPrior}% reuse",
                                accentColor = kestrel.emerald,
                                containerColor = kestrel.emeraldContainer
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TelemetryPill(
                                text = "${version.chunkCount} blocks",
                                accentColor = kestrel.cyan,
                                containerColor = kestrel.cyanContainer
                            )
                            TelemetryPill(
                                text = "${version.uniqueNewChunks} newly written",
                                accentColor = kestrel.amber,
                                containerColor = kestrel.amberContainer
                            )
                            TelemetryPill(
                                text = "saved ${formatByteSize(version.dedupSavedBytes)}",
                                accentColor = kestrel.emerald,
                                containerColor = kestrel.emeraldContainer
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onVerifyLocalCdcVersion(version) },
                                modifier = Modifier.testTag("verify_cdc_version_${version.versionKey}")
                            ) {
                                Icon(
                                    Icons.Rounded.Verified,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = kestrel.emerald
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Verify SHA-256", color = kestrel.emerald)
                            }
                            if (version.assetKind == "MESH_3D") {
                                Button(
                                    onClick = { onCreateIncrementalMeshVersion(version.fileName) },
                                    enabled = !vaultState.isChunking,
                                    modifier = Modifier.testTag("delta_mesh_${version.versionKey}")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Delta v${version.versionNumber + 1}")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Cloud Deduplication Telemetry Strip
        if (filteredAssets.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ObsidianCard(modifier = Modifier.weight(1f)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("CLOUD ASSETS", style = MaterialTheme.typography.labelSmall, color = kestrel.textMuted)
                            Text(
                                "${filteredAssets.size} • ${formatByteSize(totalBytes)}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    ObsidianCard(modifier = Modifier.weight(1f)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("CLOUD DEDUP SAVED", style = MaterialTheme.typography.labelSmall, color = kestrel.textMuted)
                            Text(
                                formatByteSize(totalDedupSaved),
                                style = MaterialTheme.typography.titleMedium,
                                color = kestrel.emerald
                            )
                        }
                    }
                }
            }
        }

        // Interactive 3D Wireframe Viewport
        if (vaultState.activeMesh != null) {
            item {
                Mesh3DViewer(mesh = vaultState.activeMesh)
            }
        }

        when (assetsState) {
            is CloudDataState.Loading -> {
                item {
                    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            is CloudDataState.Error -> {
                item {
                    ObsidianCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = kestrel.crimson,
                        containerColor = kestrel.crimsonContainer
                    ) {
                        Text(
                            text = assetsState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = kestrel.crimson,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
            is CloudDataState.Success -> {
                if (activeRepo == null) {
                    item {
                        EmptyWorkspaceCard(
                            icon = Icons.Rounded.ViewInAr,
                            title = "Select a Repository First",
                            description = "Create or import a repository to version binary, media, and 3D .OBJ assets with automatic CDC chunk deduplication.",
                            actionLabel = "Go to Repositories",
                            onAction = onNavigateToRepos
                        )
                    }
                } else if (filteredAssets.isEmpty()) {
                    item {
                        EmptyWorkspaceCard(
                            icon = Icons.Rounded.ViewInAr,
                            title = "Zero-Config CDC Asset Vault",
                            description = "Pick any photo, .OBJ 3D mesh, or binary file above — Kestrel slices it into SHA-256 content-defined blocks with no .gitattributes setup.",
                            actionLabel = "Chunk Kestrel Wing 3D Mesh",
                            onAction = { onGenerate3DMesh("Kestrel Wing") }
                        )
                    }
                } else {
                    items(filteredAssets, key = { it.id }) { asset ->
                        AssetEntryCard(
                            asset = asset,
                            isInspecting = vaultState.isInspectingAssetId == asset.id,
                            onPreviewMesh = { onPreviewMesh(asset) },
                            onToggleLock = { onToggleLock(asset) },
                            onRunAiInspection = { onRunAiInspection(asset) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AssetEntryCard(
    asset: AssetEntryDoc,
    isInspecting: Boolean,
    onPreviewMesh: () -> Unit,
    onToggleLock: () -> Unit,
    onRunAiInspection: () -> Unit
) {
    val kestrel = LocalKestrelColors.current
    ObsidianCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = if (asset.locked) kestrel.amber.copy(alpha = 0.65f) else kestrel.borderSubtle
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = asset.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "v${asset.versionNumber} • ${formatByteSize(asset.totalBytes)} • sha256:${asset.rootSha256.take(12)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = kestrel.textMuted
                    )
                }
                TelemetryPill(
                    text = if (asset.locked) "LOCKED" else asset.assetKind,
                    accentColor = if (asset.locked) kestrel.amber else MaterialTheme.colorScheme.primary,
                    containerColor = if (asset.locked) kestrel.amberContainer else MaterialTheme.colorScheme.primaryContainer,
                    icon = if (asset.locked) Icons.Rounded.Lock else null
                )
            }

            if (asset.assetKind == "IMAGE" && !asset.localUri.isNullOrBlank()) {
                AsyncImage(
                    model = Uri.parse(asset.localUri),
                    contentDescription = asset.fileName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(8.dp))
                )
            }

            // CDC Chunk Strip Telemetry
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TelemetryPill(
                    text = "${asset.chunkCount} CDC chunks",
                    accentColor = kestrel.cyan,
                    containerColor = kestrel.cyanContainer
                )
                TelemetryPill(
                    text = "${asset.uniqueChunkCount} unique",
                    accentColor = MaterialTheme.colorScheme.primary,
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
                TelemetryPill(
                    text = "saved ${formatByteSize(asset.dedupSavedBytes)}",
                    accentColor = kestrel.emerald,
                    containerColor = kestrel.emeraldContainer
                )
            }

            if (asset.locked && !asset.lockedByName.isNullOrBlank()) {
                Text(
                    text = "Exclusive write lock held by ${asset.lockedByName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = kestrel.amber
                )
            }

            if (!asset.aiInspection.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(kestrel.surfaceDeep)
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = asset.aiInspection,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onToggleLock,
                    modifier = Modifier.testTag("toggle_lock_${asset.id}")
                ) {
                    Icon(
                        imageVector = if (asset.locked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = kestrel.amber
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (asset.locked) "Unlock" else "Lock File", color = kestrel.amber)
                }

                if (asset.assetKind == "MESH_3D") {
                    OutlinedButton(onClick = onPreviewMesh) {
                        Icon(Icons.Rounded.ViewInAr, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Inspect 3D")
                    }
                }

                Button(
                    onClick = onRunAiInspection,
                    enabled = !isInspecting,
                    modifier = Modifier.testTag("inspect_ai_${asset.id}")
                ) {
                    if (isInspecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text("Gemini Inspect")
                }
            }
        }
    }
}
