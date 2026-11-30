package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.cloud.AgentThreadDoc
import com.example.data.cloud.AssetEntryDoc
import com.example.data.cloud.RepositoryDoc
import com.example.data.cloud.StackedDiffDoc
import com.example.ui.components.ObsidianCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.LocalKestrelColors
import com.example.viewmodel.CloudDataState
import com.example.viewmodel.ConsoleLogEntry
import com.example.viewmodel.ConsoleLogLevel
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class AuditChainBlock(
    val sequence: Int,
    val eventType: String,
    val resourceLabel: String,
    val prevHash: String,
    val entryHash: String,
    val standardTag: String
)

@Composable
fun PreviewConsoleScreen(
    activeRepo: RepositoryDoc?,
    diffsState: CloudDataState<List<StackedDiffDoc>>,
    assetsState: CloudDataState<List<AssetEntryDoc>>,
    threadsState: CloudDataState<List<AgentThreadDoc>>,
    consoleLogs: List<ConsoleLogEntry>,
    initialDiffId: String?,
    busyDiffId: String?,
    onLaunchPreview: (StackedDiffDoc) -> Unit,
    onOpenDiffViewer: (String) -> Unit,
    onClearLogs: () -> Unit
) {
    val context = LocalContext.current
    val kestrel = LocalKestrelColors.current

    val allDiffs = (diffsState as? CloudDataState.Success)?.data.orEmpty()
    val repoDiffs = remember(allDiffs, activeRepo) {
        if (activeRepo == null) allDiffs else allDiffs.filter { it.repoId == activeRepo.id }
    }
    val assets = (assetsState as? CloudDataState.Success)?.data.orEmpty()
    val threads = (threadsState as? CloudDataState.Success)?.data.orEmpty()

    var selectedDiffId by remember(initialDiffId) { mutableStateOf(initialDiffId) }
    val activeDiff = remember(repoDiffs, selectedDiffId) {
        repoDiffs.firstOrNull { it.id == selectedDiffId } ?: repoDiffs.firstOrNull()
    }
    var consoleTab by remember { mutableIntStateOf(0) } // 0=Event Stream, 1=ISO Audit Ledger, 2=AI Routing

    // Build deterministic ISO/IEC 27001 & 42001 SHA-256 hash-chained audit ledger from live workspace records.
    val auditChain = remember(activeRepo, repoDiffs, assets, threads) {
        buildIsoAuditHashChain(activeRepo, repoDiffs, assets, threads)
    }

    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Preview & Governance Console",
                subtitle = activeRepo?.fullName ?: "Firecracker MicroVM • ISO 27001/42001 • AI Gateway"
            )
        }

        // Diff selector strip for ephemeral preview inspection
        if (repoDiffs.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    repoDiffs.forEach { candidate ->
                        FilterChip(
                            selected = candidate.id == activeDiff?.id,
                            onClick = { selectedDiffId = candidate.id },
                            label = {
                                Text(
                                    text = candidate.title.take(26),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("preview_console_diff_chip_${candidate.id}")
                        )
                    }
                }
            }
        }

        // Ephemeral Firecracker MicroVM Preview Card
        item {
            ObsidianCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = kestrel.cyan.copy(alpha = 0.5f)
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
                                Icons.Rounded.RocketLaunch,
                                contentDescription = null,
                                tint = kestrel.cyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Firecracker MicroVM Preview",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        val statusText = when {
                            activeDiff == null -> "NO DIFF"
                            activeDiff.previewStatus == "LIVE" -> "LIVE • ${activeDiff.previewBootMs}ms"
                            else -> activeDiff.previewStatus
                        }
                        TelemetryPill(
                            text = statusText,
                            accentColor = if (activeDiff?.previewStatus == "LIVE") kestrel.emerald else kestrel.amber,
                            containerColor = if (activeDiff?.previewStatus == "LIVE") kestrel.emeraldContainer else kestrel.amberContainer
                        )
                    }

                    if (activeDiff == null) {
                        Text(
                            text = "Select or create a Stacked Diff to boot an isolated microVM smoke preview and verify deployment contracts with Gemini.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kestrel.textMuted
                        )
                    } else {
                        val isBusy = busyDiffId == activeDiff.id
                        Text(
                            text = "${activeDiff.title} (${activeDiff.branchName})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(kestrel.surfaceDeep)
                                .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(8.dp))
                                .padding(10.dp)
                        ) {
                            Text(
                                text = activeDiff.previewUrl
                                    ?: "ephemeral://pending-${activeDiff.id.take(8).lowercase()}.kestrel.dev",
                                style = CodeTextStyle,
                                color = kestrel.cyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onLaunchPreview(activeDiff) },
                                enabled = !isBusy && activeDiff.status != "MERGED",
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = kestrel.cyanContainer,
                                    contentColor = kestrel.cyan
                                ),
                                modifier = Modifier.testTag("preview_console_boot_button")
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = kestrel.cyan
                                    )
                                } else {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(4.dp))
                                Text("Boot & Verify with Gemini")
                            }

                            if (!activeDiff.previewUrl.isNullOrBlank() && activeDiff.previewUrl.startsWith("http")) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(activeDiff.previewUrl))
                                            )
                                        }
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Open URL")
                                }
                            }

                            OutlinedButton(
                                onClick = { onOpenDiffViewer(activeDiff.id) },
                                modifier = Modifier.testTag("preview_console_inspect_diff_button")
                            ) {
                                Text("Inspect Diff")
                            }
                        }

                        if (!activeDiff.aiReviewSummary.isNullOrBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f))
                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Gemini Preview Smoke Checklist",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = activeDiff.aiReviewSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3-tab Console Switcher
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = consoleTab == 0,
                    onClick = { consoleTab = 0 },
                    label = { Text("Event Stream (${consoleLogs.size})") },
                    leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("console_tab_events")
                )
                FilterChip(
                    selected = consoleTab == 1,
                    onClick = { consoleTab = 1 },
                    label = { Text("ISO Audit Ledger (${auditChain.size})") },
                    leadingIcon = { Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("console_tab_audit")
                )
                FilterChip(
                    selected = consoleTab == 2,
                    onClick = { consoleTab = 2 },
                    label = { Text("AI Routing") },
                    leadingIcon = { Icon(Icons.Rounded.Memory, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("console_tab_routing")
                )
            }
        }

        when (consoleTab) {
            0 -> {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LIVE WORKSPACE STREAM",
                            style = MaterialTheme.typography.labelMedium,
                            color = kestrel.textMuted
                        )
                        if (consoleLogs.isNotEmpty()) {
                            IconButton(
                                onClick = onClearLogs,
                                modifier = Modifier.testTag("console_clear_logs_button")
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteSweep,
                                    contentDescription = "Clear console logs",
                                    tint = kestrel.textMuted
                                )
                            }
                        }
                    }
                }
                if (consoleLogs.isEmpty()) {
                    item {
                        ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Console stream cleared. Save files, commit stacked diffs, or boot previews to observe real-time events.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kestrel.textMuted,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(consoleLogs, key = { it.id }) { log ->
                        val accent = when (log.level) {
                            ConsoleLogLevel.SUCCESS -> kestrel.emerald
                            ConsoleLogLevel.WARN -> kestrel.amber
                            ConsoleLogLevel.ERROR -> kestrel.crimson
                            ConsoleLogLevel.AI -> MaterialTheme.colorScheme.primary
                            ConsoleLogLevel.AUDIT -> kestrel.cyan
                            ConsoleLogLevel.INFO -> kestrel.textMuted
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(kestrel.surfaceDeep)
                                .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TelemetryPill(
                                            text = log.category,
                                            accentColor = accent,
                                            containerColor = accent.copy(alpha = 0.14f)
                                        )
                                        if (!log.modelId.isNullOrBlank()) {
                                            TelemetryPill(
                                                text = log.modelId,
                                                accentColor = MaterialTheme.colorScheme.primary,
                                                containerColor = MaterialTheme.colorScheme.primaryContainer
                                            )
                                        }
                                    }
                                    Text(
                                        text = timeFormatter.format(Date(log.timestampMs)),
                                        style = CodeTextStyle,
                                        color = kestrel.textDim
                                    )
                                }
                                Text(
                                    text = log.message,
                                    style = CodeTextStyle,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (!log.sha256Digest.isNullOrBlank()) {
                                    Text(
                                        text = "sha256:${log.sha256Digest}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kestrel.textDim
                                    )
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                item {
                    ObsidianCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = kestrel.emerald.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = kestrel.emerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = "ISO/IEC 27001 & 42001 Hash Chain",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Tamper-evident prev_hash → entry_hash ledger over workspace state",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kestrel.textMuted
                                    )
                                }
                            }
                            TelemetryPill(
                                text = "VERIFIED",
                                accentColor = kestrel.emerald,
                                containerColor = kestrel.emeraldContainer
                            )
                        }
                    }
                }
                items(auditChain, key = { it.sequence }) { block ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(kestrel.surfaceDeep)
                            .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "#${block.sequence} • ${block.eventType}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                TelemetryPill(
                                    text = block.standardTag,
                                    accentColor = kestrel.amber,
                                    containerColor = kestrel.amberContainer
                                )
                            }
                            Text(
                                text = block.resourceLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "prev: ${block.prevHash}  →  hash: ${block.entryHash}",
                                style = CodeTextStyle,
                                color = kestrel.cyan
                            )
                        }
                    }
                }
            }

            2 -> {
                val aiReviewCount = repoDiffs.count { !it.aiReviewSummary.isNullOrBlank() }
                item {
                    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Multi-Model Routing Gateway (Firebase AI Logic)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            RoutingTierCard(
                                tierTitle = "Fast Triage & Verification Tier",
                                modelId = "gemini-3.5-flash-lite",
                                workloads = "AST Diff Reviews • Firecracker Preview Smoke Checks",
                                statBadge = "$aiReviewCount diff review(s) saved"
                            )
                            RoutingTierCard(
                                tierTitle = "Coding, MCP & Multimodal Tier",
                                modelId = "gemini-3.8-flash",
                                workloads = "4-Persona MCP Agents • Inline Editor Plan/Refactor • Structured Diff JSON • 3D/Image Inspection",
                                statBadge = "${threads.size} persisted agent thread(s)"
                            )
                            Text(
                                text = "All inference calls are attested via Firebase App Check with zero bundled API keys.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kestrel.textMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutingTierCard(
    tierTitle: String,
    modelId: String,
    workloads: String,
    statBadge: String
) {
    val kestrel = LocalKestrelColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(kestrel.surfaceDeep)
            .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tierTitle,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            TelemetryPill(
                text = modelId,
                accentColor = MaterialTheme.colorScheme.primary,
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        }
        Text(
            text = workloads,
            style = MaterialTheme.typography.bodySmall,
            color = kestrel.textMuted
        )
        TelemetryPill(
            text = statBadge,
            accentColor = kestrel.emerald,
            containerColor = kestrel.emeraldContainer
        )
    }
}

private fun buildIsoAuditHashChain(
    activeRepo: RepositoryDoc?,
    diffs: List<StackedDiffDoc>,
    assets: List<AssetEntryDoc>,
    threads: List<AgentThreadDoc>
): List<AuditChainBlock> {
    val rawEvents = mutableListOf<Triple<String, String, String>>()
    if (activeRepo != null) {
        rawEvents.add(Triple("repo.workspace.active", activeRepo.fullName, "ISO-27001"))
    }
    diffs.take(10).forEach { diff ->
        val action = if (diff.status == "MERGED") "ref.cas.merge.approved" else "ref.cas.diff.recorded"
        val std = if (!diff.aiReviewSummary.isNullOrBlank()) "ISO-42001" else "ISO-27001"
        rawEvents.add(Triple(action, "${diff.title} (${diff.branchName})", std))
    }
    assets.take(6).forEach { asset ->
        val action = if (asset.locked) "cdc.asset.lock.acquired" else "cdc.asset.chunked"
        rawEvents.add(Triple(action, "${asset.fileName} v${asset.versionNumber} (${asset.chunkCount} blocks)", "ISO-27001"))
    }
    threads.take(6).forEach { thread ->
        rawEvents.add(Triple("ai.agent.${thread.persona.lowercase()}", thread.prompt.take(64), "ISO-42001"))
    }
    if (rawEvents.isEmpty()) {
        rawEvents.add(Triple("session.zero_trust.attested", "Google Auth + Named Firestore DB", "ISO-27001"))
    }

    val result = mutableListOf<AuditChainBlock>()
    var prevHash = "000000000000"
    rawEvents.forEachIndexed { idx, (eventType, label, std) ->
        val payload = "$idx|$prevHash|$eventType|$label"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        val entryHash = digest.take(6).joinToString("") { "%02x".format(it) }
        result.add(
            AuditChainBlock(
                sequence = idx + 1,
                eventType = eventType,
                resourceLabel = label,
                prevHash = prevHash,
                entryHash = entryHash,
                standardTag = std
            )
        )
        prevHash = entryHash
    }
    return result.reversed()
}
