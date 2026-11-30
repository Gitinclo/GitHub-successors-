package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AstDiffEngine
import com.example.data.cloud.RepositoryDoc
import com.example.data.cloud.StackedDiffDoc
import com.example.ui.components.AstDiffVisualTree
import com.example.ui.components.DiffLineRow
import com.example.ui.components.EmptyWorkspaceCard
import com.example.ui.components.ObsidianCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.LocalKestrelColors
import com.example.viewmodel.CloudDataState

@Composable
fun StacksScreen(
    diffsState: CloudDataState<List<StackedDiffDoc>>,
    activeRepo: RepositoryDoc?,
    showPreviewModule: Boolean,
    busyDiffId: String?,
    isExpandedWidth: Boolean,
    onCreateDiff: (stackId: String, parentDiffId: String?, title: String, summary: String, layerTag: String, branch: String, patch: String) -> Unit,
    onCascadeRebase: (String) -> Unit,
    onBottomUpMerge: (StackedDiffDoc) -> Unit,
    onRunAiReview: (StackedDiffDoc) -> Unit,
    onLaunchPreview: (StackedDiffDoc) -> Unit,
    onOpenDiffViewer: (String) -> Unit,
    onOpenPreviewConsole: (String) -> Unit,
    onNavigateToRepos: () -> Unit
) {
    val kestrel = LocalKestrelColors.current
    var selectedDiffId by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var presetParentDiff by remember { mutableStateOf<StackedDiffDoc?>(null) }

    val allDiffs = (diffsState as? CloudDataState.Success)?.data.orEmpty()
    val filteredDiffs = remember(allDiffs, activeRepo) {
        if (activeRepo == null) allDiffs
        else allDiffs.filter { it.repoId == activeRepo.id }
    }
    val selectedDiff = remember(filteredDiffs, selectedDiffId) {
        filteredDiffs.firstOrNull { it.id == selectedDiffId }
    }

    if (isExpandedWidth) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(0.48f)) {
                StacksListPane(
                    diffsState = diffsState,
                    diffs = filteredDiffs,
                    activeRepo = activeRepo,
                    selectedDiffId = selectedDiff?.id,
                    onSelectDiff = { selectedDiffId = it.id },
                    onCascadeRebase = onCascadeRebase,
                    onOpenCreate = {
                        presetParentDiff = null
                        showCreateDialog = true
                    },
                    onNavigateToRepos = onNavigateToRepos
                )
            }
            Box(
                modifier = Modifier
                    .weight(0.52f)
                    .padding(end = 16.dp, top = 12.dp, bottom = 12.dp)
            ) {
                val paneDiff = selectedDiff ?: filteredDiffs.firstOrNull()
                if (paneDiff != null) {
                    DiffReviewDetailPane(
                        diff = paneDiff,
                        showPreviewModule = showPreviewModule && (activeRepo?.previewEnabled != false),
                        isBusy = busyDiffId == paneDiff.id,
                        showBackButton = false,
                        onBack = {},
                        onBottomUpMerge = { onBottomUpMerge(paneDiff) },
                        onRunAiReview = { onRunAiReview(paneDiff) },
                        onLaunchPreview = { onLaunchPreview(paneDiff) },
                        onOpenFullDiffViewer = { onOpenDiffViewer(paneDiff.id) },
                        onOpenPreviewConsole = { onOpenPreviewConsole(paneDiff.id) },
                        onChainChild = {
                            presetParentDiff = paneDiff
                            showCreateDialog = true
                        }
                    )
                } else {
                    ObsidianCard(modifier = Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "Select a stacked diff to inspect AST changes and live preview",
                                style = MaterialTheme.typography.bodyMedium,
                                color = kestrel.textMuted
                            )
                        }
                    }
                }
            }
        }
    } else {
        StacksListPane(
            diffsState = diffsState,
            diffs = filteredDiffs,
            activeRepo = activeRepo,
            selectedDiffId = selectedDiffId,
            onSelectDiff = { diff -> onOpenDiffViewer(diff.id) },
            onCascadeRebase = onCascadeRebase,
            onOpenCreate = {
                presetParentDiff = null
                showCreateDialog = true
            },
            onNavigateToRepos = onNavigateToRepos
        )
    }

    if (showCreateDialog) {
        CreateStackedDiffDialog(
            parentDiff = presetParentDiff,
            onDismiss = { showCreateDialog = false },
            onSubmit = { stackId, parentId, title, summary, layer, branch, patch ->
                onCreateDiff(stackId, parentId, title, summary, layer, branch, patch)
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun StacksListPane(
    diffsState: CloudDataState<List<StackedDiffDoc>>,
    diffs: List<StackedDiffDoc>,
    activeRepo: RepositoryDoc?,
    selectedDiffId: String?,
    onSelectDiff: (StackedDiffDoc) -> Unit,
    onCascadeRebase: (String) -> Unit,
    onOpenCreate: () -> Unit,
    onNavigateToRepos: () -> Unit
) {
    val kestrel = LocalKestrelColors.current
    val groupedStacks = remember(diffs) {
        diffs.groupBy { it.stackId }.entries.toList()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "Stacked Diffs & AST Review",
                subtitle = activeRepo?.fullName ?: "Select or import a repository to stack diffs",
                trailing = {
                    Button(
                        onClick = if (activeRepo == null) onNavigateToRepos else onOpenCreate,
                        modifier = Modifier.testTag("new_stacked_diff_button"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (activeRepo == null) "Add Repo" else "New Diff")
                    }
                }
            )
        }

        when (diffsState) {
            is CloudDataState.Loading -> {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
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
                            text = diffsState.message,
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
                            icon = Icons.Rounded.Layers,
                            title = "Connect Your First Repository",
                            description = "Import any real public GitHub repository or create a Kestrel workspace to chain Stacked Diffs, run AST diffing, and launch AI code reviews.",
                            actionLabel = "Go to Repositories",
                            onAction = onNavigateToRepos
                        )
                    }
                } else if (groupedStacks.isEmpty()) {
                    item {
                        EmptyWorkspaceCard(
                            icon = Icons.Rounded.Layers,
                            title = "No Stacked Diffs in ${activeRepo.fullName}",
                            description = "Break big changes into crisp dependent layers (Data Model → API → UI) or import an open GitHub Pull Request from the Repos tab.",
                            actionLabel = "Create First Stacked Diff",
                            onAction = onOpenCreate
                        )
                    }
                } else {
                    items(groupedStacks, key = { it.key }) { (stackId, itemsInStack) ->
                        val sorted = itemsInStack.sortedBy { it.stackOrder }
                        val activeCount = sorted.count { it.status != "MERGED" }
                        ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "STACK • $stackId",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "${sorted.size} diff(s) • $activeCount active",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kestrel.textMuted
                                        )
                                    }
                                    if (activeCount > 0) {
                                        OutlinedButton(
                                            onClick = { onCascadeRebase(stackId) },
                                            modifier = Modifier.testTag("cascade_rebase_$stackId"),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = kestrel.amber
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text("Cascade Rebase", color = kestrel.amber)
                                        }
                                    }
                                }

                                sorted.forEachIndexed { idx, diff ->
                                    StackedDiffChainItem(
                                        diff = diff,
                                        isSelected = diff.id == selectedDiffId,
                                        isLastInChain = idx == sorted.lastIndex,
                                        onClick = { onSelectDiff(diff) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StackedDiffChainItem(
    diff: StackedDiffDoc,
    isSelected: Boolean,
    isLastInChain: Boolean,
    onClick: () -> Unit
) {
    val kestrel = LocalKestrelColors.current
    val statusColor = when (diff.status) {
        "MERGED" -> kestrel.emerald
        "READY" -> MaterialTheme.colorScheme.primary
        "REBASING" -> kestrel.amber
        else -> kestrel.cyan
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            )
            .border(
                width = 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else kestrel.borderSubtle,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(12.dp)
            .testTag("diff_card_${diff.id}"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(statusColor)
            )
            if (!isLastInChain) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(34.dp)
                        .background(kestrel.amber.copy(alpha = 0.55f))
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = diff.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                TelemetryPill(
                    text = diff.layerTag.replace("_", " "),
                    accentColor = kestrel.amber,
                    containerColor = kestrel.amberContainer
                )
                TelemetryPill(
                    text = diff.status,
                    accentColor = statusColor,
                    containerColor = statusColor.copy(alpha = 0.14f)
                )
                TelemetryPill(
                    text = "+${diff.additions} / -${diff.deletions}",
                    accentColor = kestrel.emerald,
                    containerColor = kestrel.emeraldContainer
                )
                if (diff.previewStatus == "LIVE") {
                    TelemetryPill(
                        text = "PREVIEW ${diff.previewBootMs}ms",
                        accentColor = kestrel.cyan,
                        containerColor = kestrel.cyanContainer,
                        icon = Icons.Rounded.RocketLaunch
                    )
                }
            }
        }
    }
}

@Composable
private fun DiffReviewDetailPane(
    diff: StackedDiffDoc,
    showPreviewModule: Boolean,
    isBusy: Boolean,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onBottomUpMerge: () -> Unit,
    onRunAiReview: () -> Unit,
    onLaunchPreview: () -> Unit,
    onOpenFullDiffViewer: () -> Unit,
    onOpenPreviewConsole: () -> Unit,
    onChainChild: () -> Unit
) {
    val context = LocalContext.current
    val kestrel = LocalKestrelColors.current
    var diffViewMode by remember(diff.id) { mutableIntStateOf(0) } // 0=AST Tree, 1=AST Lines, 2=Raw
    val analysis = remember(diff.rawPatch) { AstDiffEngine.analyzePatch(diff.rawPatch) }
    val visibleLines = if (diffViewMode == 1) analysis.structuralLines else analysis.rawLines

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showBackButton) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("diff_back_button")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Stacks",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = diff.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${diff.branchName} • Stack ${diff.stackId} (#${diff.stackOrder + 1})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = diff.summary.ifBlank { "No summary provided." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRunAiReview,
                            enabled = !isBusy && diff.status != "MERGED",
                            modifier = Modifier.testTag("run_ai_ast_review_button")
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

                        if (diff.status != "MERGED") {
                            OutlinedButton(
                                onClick = onBottomUpMerge,
                                enabled = !isBusy,
                                modifier = Modifier.testTag("bottom_up_merge_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.MergeType,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = kestrel.emerald
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Merge Bottom-Up", color = kestrel.emerald)
                            }
                        }

                        OutlinedButton(
                            onClick = onChainChild,
                            modifier = Modifier.testTag("chain_child_diff_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Chain Child Diff")
                        }
                    }
                }
            }
        }

        // Ephemeral PR Preview Card
        if (showPreviewModule) {
            item {
                ObsidianCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = kestrel.cyan.copy(alpha = 0.45f)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.RocketLaunch,
                                    contentDescription = null,
                                    tint = kestrel.cyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "Instant Full-Stack Preview",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            TelemetryPill(
                                text = if (diff.previewStatus == "LIVE") "LIVE • ${diff.previewBootMs}ms" else diff.previewStatus,
                                accentColor = if (diff.previewStatus == "LIVE") kestrel.emerald else kestrel.amber,
                                containerColor = if (diff.previewStatus == "LIVE") kestrel.emeraldContainer else kestrel.amberContainer
                            )
                        }
                        Text(
                            text = diff.previewUrl ?: "No preview provisioned yet — run Firecracker microVM verification check.",
                            style = MaterialTheme.typography.labelSmall,
                            color = kestrel.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onLaunchPreview,
                                enabled = !isBusy && diff.status != "MERGED",
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = kestrel.cyanContainer,
                                    contentColor = kestrel.cyan
                                ),
                                modifier = Modifier.testTag("launch_preview_button")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Verify & Boot Preview")
                            }
                            OutlinedButton(
                                onClick = onOpenPreviewConsole,
                                modifier = Modifier.testTag("open_preview_console_from_pane_button")
                            ) {
                                Text("Console")
                            }
                            OutlinedButton(
                                onClick = onOpenFullDiffViewer,
                                modifier = Modifier.testTag("open_full_diff_viewer_button")
                            ) {
                                Text("Full Viewer")
                            }
                            if (!diff.previewUrl.isNullOrBlank() && diff.previewUrl.startsWith("http")) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(diff.previewUrl)))
                                        }
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Open URL")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Gemini AI Review Summary Card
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
                                "Gemini AST & Preview Verification",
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

        // AST Visual Tree vs Structural Lines vs Raw Unified Diff
        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                            modifier = Modifier.testTag("ast_tree_mode_chip")
                        )
                        FilterChip(
                            selected = diffViewMode == 1,
                            onClick = { diffViewMode = 1 },
                            label = { Text("AST Lines") },
                            leadingIcon = {
                                Icon(Icons.Rounded.FilterAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("ast_mode_chip")
                        )
                        FilterChip(
                            selected = diffViewMode == 2,
                            onClick = { diffViewMode = 2 },
                            label = { Text("Raw Unified") },
                            leadingIcon = {
                                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("raw_mode_chip")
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
                                    text = "No structural lines remaining after AST whitespace filter.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kestrel.textMuted,
                                    modifier = Modifier.padding(12.dp)
                                )
                            } else {
                                visibleLines.take(140).forEach { line ->
                                    DiffLineRow(line = line)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateStackedDiffDialog(
    parentDiff: StackedDiffDoc?,
    onDismiss: () -> Unit,
    onSubmit: (stackId: String, parentDiffId: String?, title: String, summary: String, layerTag: String, branch: String, patch: String) -> Unit
) {
    val defaultStack = parentDiff?.stackId ?: "stack_${System.currentTimeMillis() % 1000}"
    var stackId by remember { mutableStateOf(defaultStack) }
    var title by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var layerTag by remember {
        mutableStateOf(
            when (parentDiff?.layerTag) {
                "DATA_MODEL" -> "API_LAYER"
                "API_LAYER" -> "UI_LAYER"
                else -> "DATA_MODEL"
            }
        )
    }
    var branch by remember { mutableStateOf("kestrel/${layerTag.lowercase()}") }
    var patch by remember {
        mutableStateOf(
            """diff --git a/src/Engine.kt b/src/Engine.kt
@@ -12,4 +12,9 @@
+// Formatting comment ignored in AST mode
+class StackSyncCoordinator {
+    suspend fun rebaseStack(stackId: String): Boolean {
+        return true
+    }
+}"""
        )
    }

    val layers = listOf("DATA_MODEL", "API_LAYER", "UI_LAYER", "INFRA", "SECURITY")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                if (parentDiff != null) "Chain Child Diff onto ${parentDiff.title.take(24)}"
                else "Create Stacked Diff"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Diff Title (e.g. D102: Transport RPC)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("diff_title_input")
                )
                OutlinedTextField(
                    value = stackId,
                    onValueChange = { stackId = it },
                    label = { Text("Stack Chain ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    layers.forEach { layer ->
                        FilterChip(
                            selected = layerTag == layer,
                            onClick = {
                                layerTag = layer
                                branch = "kestrel/${layer.lowercase()}"
                            },
                            label = { Text(layer.replace("_", " ")) }
                        )
                    }
                }
                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text("Engineering Summary") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = patch,
                    onValueChange = { patch = it },
                    label = { Text("Unified Patch / Code Diff") },
                    minLines = 4,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onSubmit(stackId, parentDiff?.id, title, summary, layerTag, branch, patch)
                    }
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("submit_stacked_diff_button")
            ) {
                Text("Add to Stack")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
