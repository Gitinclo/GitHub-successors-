package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AstDiffEngine
import com.example.data.cloud.RepositoryDoc
import com.example.data.cloud.StackedDiffDoc
import com.example.ui.components.AstDiffVisualTree
import com.example.ui.components.DiffLineRow
import com.example.ui.components.EmptyWorkspaceCard
import com.example.ui.components.ObsidianCard
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.LocalKestrelColors
import com.example.viewmodel.CloudDataState
import java.security.MessageDigest

@Composable
fun DiffViewerScreen(
    diffsState: CloudDataState<List<StackedDiffDoc>>,
    activeRepo: RepositoryDoc?,
    initialDiffId: String?,
    busyDiffId: String?,
    onRunAiReview: (StackedDiffDoc) -> Unit,
    onCascadeRebase: (String) -> Unit,
    onBottomUpMerge: (StackedDiffDoc) -> Unit,
    onChainChildDiff: (
        stackId: String,
        parentDiffId: String?,
        title: String,
        summary: String,
        layerTag: String,
        branch: String,
        patch: String
    ) -> Unit,
    onOpenPreviewConsole: (String) -> Unit,
    onOpenCodeEditor: () -> Unit,
    onNavigateToStacks: () -> Unit
) {
    val kestrel = LocalKestrelColors.current
    val allDiffs = (diffsState as? CloudDataState.Success)?.data.orEmpty()
    val repoDiffs = remember(allDiffs, activeRepo) {
        if (activeRepo == null) allDiffs
        else allDiffs.filter { it.repoId == activeRepo.id }
    }

    var selectedDiffId by remember(initialDiffId) { mutableStateOf(initialDiffId) }
    val activeDiff = remember(repoDiffs, selectedDiffId) {
        repoDiffs.firstOrNull { it.id == selectedDiffId } ?: repoDiffs.firstOrNull()
    }

    var diffViewMode by remember(activeDiff?.id) { mutableIntStateOf(0) } // 0=AST Tree, 1=AST Lines, 2=Raw Unified
    var showChainDialog by remember { mutableStateOf(false) }

    when (diffsState) {
        is CloudDataState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            return
        }
        is CloudDataState.Error -> {
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                ObsidianCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = kestrel.crimson,
                    containerColor = kestrel.crimsonContainer
                ) {
                    Text(
                        text = diffsState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = kestrel.crimson,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
            return
        }
        is CloudDataState.Success -> {
            if (activeDiff == null) {
                Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                    EmptyWorkspaceCard(
                        icon = Icons.Rounded.Layers,
                        title = "No Stacked Diffs to Inspect",
                        description = "Create a stacked diff from the Stacks hub, import a GitHub Pull Request, or commit edits directly from the Code Editor.",
                        actionLabel = "Open Code Editor",
                        onAction = onOpenCodeEditor
                    )
                }
                return
            }
        }
    }

    val diff = activeDiff ?: return
    val isBusy = busyDiffId == diff.id
    val analysis = remember(diff.rawPatch) { AstDiffEngine.analyzePatch(diff.rawPatch) }
    val visibleLines = if (diffViewMode == 1) analysis.structuralLines else analysis.rawLines
    val patchSha256 = remember(diff.id, diff.rawPatch) {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${diff.id}:${diff.rawPatch}".toByteArray(Charsets.UTF_8))
        digest.take(8).joinToString("") { "%02x".format(it) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Diff switcher across active repository diffs
        if (repoDiffs.size > 1) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    repoDiffs.forEach { candidate ->
                        FilterChip(
                            selected = candidate.id == diff.id,
                            onClick = { selectedDiffId = candidate.id },
                            label = {
                                Text(
                                    text = candidate.title.take(26),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("diff_viewer_chip_${candidate.id}")
                        )
                    }
                }
            }
        }

        // Header & Cryptographic Provenance / ISO 42001 Human Approval Gate
        item {
            ObsidianCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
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
                                text = diff.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${diff.branchName} • Stack ${diff.stackId} (#${diff.stackOrder + 1})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        TelemetryPill(
                            text = diff.status,
                            accentColor = if (diff.status == "MERGED") kestrel.emerald else kestrel.amber,
                            containerColor = if (diff.status == "MERGED") kestrel.emeraldContainer else kestrel.amberContainer
                        )
                    }

                    Text(
                        text = diff.summary.ifBlank { "No engineering summary provided." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = kestrel.textMuted
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TelemetryPill(
                            text = "SHA-256:$patchSha256",
                            accentColor = kestrel.cyan,
                            containerColor = kestrel.cyanContainer,
                            icon = Icons.Rounded.VerifiedUser
                        )
                        TelemetryPill(
                            text = if (diff.status == "MERGED") "ISO 42001 APPROVED" else "HUMAN GATE PENDING",
                            accentColor = if (diff.status == "MERGED") kestrel.emerald else kestrel.amber,
                            containerColor = if (diff.status == "MERGED") kestrel.emeraldContainer else kestrel.amberContainer
                        )
                        TelemetryPill(
                            text = diff.layerTag.replace("_", " "),
                            accentColor = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                        TelemetryPill(
                            text = "+${diff.additions} / -${diff.deletions}",
                            accentColor = kestrel.emerald,
                            containerColor = kestrel.emeraldContainer
                        )
                    }

                    // Primary diff review & pipeline actions
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onRunAiReview(diff) },
                            enabled = !isBusy && diff.status != "MERGED",
                            modifier = Modifier.testTag("diff_viewer_ai_review_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Gemini AST Review")
                        }

                        Button(
                            onClick = { onOpenPreviewConsole(diff.id) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = kestrel.cyanContainer,
                                contentColor = kestrel.cyan
                            ),
                            modifier = Modifier.testTag("diff_viewer_open_preview_console_button")
                        ) {
                            Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Preview Console")
                        }

                        if (diff.status != "MERGED") {
                            OutlinedButton(
                                onClick = { onBottomUpMerge(diff) },
                                enabled = !isBusy,
                                modifier = Modifier.testTag("diff_viewer_merge_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.MergeType,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = kestrel.emerald
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Approve & Merge", color = kestrel.emerald)
                            }
                        }

                        OutlinedButton(
                            onClick = { onCascadeRebase(diff.stackId) },
                            modifier = Modifier.testTag("diff_viewer_rebase_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = kestrel.amber)
                            Spacer(Modifier.width(4.dp))
                            Text("Cascade Rebase", color = kestrel.amber)
                        }

                        OutlinedButton(
                            onClick = { showChainDialog = true },
                            modifier = Modifier.testTag("diff_viewer_chain_child_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Chain Child")
                        }
                    }
                }
            }
        }

        // Preview status quick jump banner
        item {
            ObsidianCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = kestrel.cyan.copy(alpha = 0.35f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.RocketLaunch,
                            contentDescription = null,
                            tint = kestrel.cyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = if (diff.previewStatus == "LIVE") {
                                    "MicroVM Preview LIVE • ${diff.previewBootMs}ms"
                                } else {
                                    "Ephemeral Preview • ${diff.previewStatus}"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = diff.previewUrl ?: "Open Preview Console to boot microVM & inspect audit ledger",
                                style = MaterialTheme.typography.labelSmall,
                                color = kestrel.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TextButton(onClick = { onOpenPreviewConsole(diff.id) }) {
                        Text("Inspect")
                    }
                }
            }
        }

        // Gemini AI AST Review output card
        if (!diff.aiReviewSummary.isNullOrBlank()) {
            item {
                ObsidianCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Gemini AST Review & Verification",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = diff.aiReviewSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Visual AST Tree / AST Lines / Raw Unified Diff viewer
        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = diffViewMode == 0,
                            onClick = { diffViewMode = 0 },
                            label = { Text("AST Tree") },
                            leadingIcon = {
                                Icon(Icons.Rounded.AccountTree, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("diff_viewer_ast_tree_chip")
                        )
                        FilterChip(
                            selected = diffViewMode == 1,
                            onClick = { diffViewMode = 1 },
                            label = { Text("AST Lines") },
                            leadingIcon = {
                                Icon(Icons.Rounded.FilterAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("diff_viewer_ast_chip")
                        )
                        FilterChip(
                            selected = diffViewMode == 2,
                            onClick = { diffViewMode = 2 },
                            label = { Text("Raw Unified") },
                            leadingIcon = {
                                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("diff_viewer_raw_chip")
                        )
                        TelemetryPill(
                            text = "${analysis.noiseFilteredCount} noise stripped",
                            accentColor = kestrel.amber,
                            containerColor = kestrel.amberContainer
                        )
                    }

                    AnimatedVisibility(visible = analysis.touchedSymbols.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            analysis.touchedSymbols.forEach { sym ->
                                TelemetryPill(
                                    text = sym,
                                    accentColor = MaterialTheme.colorScheme.primary,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer
                                )
                            }
                        }
                    }

                    if (diffViewMode == 0) {
                        AstDiffVisualTree(analysis = analysis)
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(kestrel.surfaceDeep)
                                .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(8.dp))
                                .padding(vertical = 6.dp)
                        ) {
                            if (visibleLines.isEmpty()) {
                                Text(
                                    text = "No structural lines remaining after AST formatting filter.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kestrel.textMuted,
                                    modifier = Modifier.padding(12.dp)
                                )
                            } else {
                                visibleLines.take(180).forEach { line ->
                                    DiffLineRow(line = line)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showChainDialog) {
        ChainChildDiffDialog(
            parentDiff = diff,
            onDismiss = { showChainDialog = false },
            onSubmit = { title, summary, layer, patch ->
                onChainChildDiff(
                    diff.stackId,
                    diff.id,
                    title,
                    summary,
                    layer,
                    "kestrel/${layer.lowercase()}",
                    patch
                )
                showChainDialog = false
                onNavigateToStacks()
            }
        )
    }
}

@Composable
private fun ChainChildDiffDialog(
    parentDiff: StackedDiffDoc,
    onDismiss: () -> Unit,
    onSubmit: (title: String, summary: String, layer: String, patch: String) -> Unit
) {
    val nextLayer = when (parentDiff.layerTag) {
        "DATA_MODEL" -> "API_LAYER"
        "API_LAYER" -> "UI_LAYER"
        else -> "SECURITY"
    }
    var title by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("Stacked child diff chained onto ${parentDiff.title}") }
    var layer by remember { mutableStateOf(nextLayer) }
    var patch by remember {
        mutableStateOf(
            """diff --git a/src/Handler.kt b/src/Handler.kt
@@ -1,4 +1,7 @@
+fun handleStackedRevision(diffId: String): Result<Unit> {
+    return Result.success(Unit)
+}"""
        )
    }
    val layers = listOf("DATA_MODEL", "API_LAYER", "UI_LAYER", "INFRA", "SECURITY")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Chain Child Diff onto ${parentDiff.title.take(22)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Child Diff Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    layers.forEach { candidate ->
                        FilterChip(
                            selected = layer == candidate,
                            onClick = { layer = candidate },
                            label = { Text(candidate.replace("_", " ")) }
                        )
                    }
                }
                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text("Summary") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = patch,
                    onValueChange = { patch = it },
                    label = { Text("Unified Patch") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (title.isNotBlank()) onSubmit(title, summary, layer, patch) },
                enabled = title.isNotBlank()
            ) {
                Text("Chain Diff")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
