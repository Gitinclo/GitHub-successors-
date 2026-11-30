package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChangeHistory
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.core.AstChangeType
import com.example.core.AstDiffAnalysis
import com.example.core.AstFileDiff
import com.example.core.AstNodeDiff
import com.example.core.AstNodeKind
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.LocalKestrelColors

/**
 * Interactive visual Abstract Syntax Tree (AST) diff renderer.
 * Displays semantic hierarchy (File -> Type/Service/FGA Type -> Function/Relation/Condition),
 * draws tree branch connectors, and expands inline token-level Before vs. After version comparison.
 */
@Composable
fun AstDiffVisualTree(
    analysis: AstDiffAnalysis,
    modifier: Modifier = Modifier
) {
    val kestrel = LocalKestrelColors.current
    var activeFilter by remember { mutableStateOf<AstChangeType?>(null) }

    val totalAdded = remember(analysis) { analysis.fileTrees.sumOf { it.addedNodes } }
    val totalModified = remember(analysis) { analysis.fileTrees.sumOf { it.modifiedNodes } }
    val totalRemoved = remember(analysis) { analysis.fileTrees.sumOf { it.removedNodes } }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ast_visual_diff_tree"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // AST Signal vs Noise + Change Filter Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(kestrel.surfaceDeep)
                .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(10.dp))
                .padding(12.dp),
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
                        imageVector = Icons.Rounded.AccountTree,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = "AST Semantic Delta",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                TelemetryPill(
                    text = "${analysis.signalRatioPercent}% AST signal",
                    accentColor = kestrel.emerald,
                    containerColor = kestrel.emeraldContainer
                )
            }

            // Visual signal-to-noise bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(kestrel.amberContainer)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = (analysis.signalRatioPercent / 100f).coerceIn(0.05f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = activeFilter == null,
                    onClick = { activeFilter = null },
                    label = { Text("All (${totalAdded + totalModified + totalRemoved})") },
                    modifier = Modifier.testTag("ast_filter_all")
                )
                FilterChip(
                    selected = activeFilter == AstChangeType.ADDED,
                    onClick = { activeFilter = if (activeFilter == AstChangeType.ADDED) null else AstChangeType.ADDED },
                    label = { Text("+$totalAdded Added") },
                    modifier = Modifier.testTag("ast_filter_added")
                )
                FilterChip(
                    selected = activeFilter == AstChangeType.MODIFIED,
                    onClick = { activeFilter = if (activeFilter == AstChangeType.MODIFIED) null else AstChangeType.MODIFIED },
                    label = { Text("~$totalModified Modified") },
                    modifier = Modifier.testTag("ast_filter_modified")
                )
                FilterChip(
                    selected = activeFilter == AstChangeType.REMOVED,
                    onClick = { activeFilter = if (activeFilter == AstChangeType.REMOVED) null else AstChangeType.REMOVED },
                    label = { Text("-$totalRemoved Removed") },
                    modifier = Modifier.testTag("ast_filter_removed")
                )
            }
        }

        if (analysis.fileTrees.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(kestrel.surfaceDeep)
                    .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(10.dp))
                    .padding(16.dp)
            ) {
                Text(
                    text = "No structural AST differences detected — only whitespace or comments changed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = kestrel.textMuted
                )
            }
        } else {
            analysis.fileTrees.forEach { fileDiff ->
                AstFileTreeSection(
                    fileDiff = fileDiff,
                    activeFilter = activeFilter
                )
            }
        }
    }
}

@Composable
private fun AstFileTreeSection(
    fileDiff: AstFileDiff,
    activeFilter: AstChangeType?
) {
    val kestrel = LocalKestrelColors.current
    var fileExpanded by remember(fileDiff.filePath) { mutableStateOf(true) }
    val expandedNodes = remember(fileDiff.filePath) {
        mutableStateMapOf<String, Boolean>().apply {
            // Auto-expand top-level AST nodes so differences are immediately visible
            fileDiff.nodes.take(6).forEach { put(it.id, true) }
        }
    }

    val filteredNodes = remember(fileDiff.nodes, activeFilter) {
        if (activeFilter == null) fileDiff.nodes
        else filterAstNodes(fileDiff.nodes, activeFilter)
    }

    if (filteredNodes.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(kestrel.surfaceDeep)
            .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // File Root Node Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                .clickable { fileExpanded = !fileExpanded }
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .testTag("ast_file_node_${fileDiff.filePath}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (fileExpanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = if (fileExpanded) "Collapse file AST" else "Expand file AST",
                tint = kestrel.textMuted,
                modifier = Modifier.size(18.dp)
            )
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                tint = kestrel.cyan,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = fileDiff.filePath,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (fileDiff.addedNodes > 0) {
                TelemetryPill(
                    text = "+${fileDiff.addedNodes}",
                    accentColor = kestrel.emerald,
                    containerColor = kestrel.emeraldContainer
                )
            }
            if (fileDiff.modifiedNodes > 0) {
                TelemetryPill(
                    text = "~${fileDiff.modifiedNodes}",
                    accentColor = kestrel.amber,
                    containerColor = kestrel.amberContainer
                )
            }
            if (fileDiff.removedNodes > 0) {
                TelemetryPill(
                    text = "-${fileDiff.removedNodes}",
                    accentColor = kestrel.crimson,
                    containerColor = kestrel.crimsonContainer
                )
            }
        }

        AnimatedVisibility(visible = fileExpanded) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filteredNodes.forEachIndexed { idx, node ->
                    AstVisualNodeCard(
                        node = node,
                        depth = 0,
                        isLastSibling = idx == filteredNodes.lastIndex,
                        expandedNodes = expandedNodes
                    )
                }
            }
        }
    }
}

@Composable
private fun AstVisualNodeCard(
    node: AstNodeDiff,
    depth: Int,
    isLastSibling: Boolean,
    expandedNodes: MutableMap<String, Boolean>
) {
    val kestrel = LocalKestrelColors.current
    val isExpanded = expandedNodes[node.id] ?: (depth == 0)

    val changeAccent = when (node.changeType) {
        AstChangeType.ADDED -> kestrel.emerald
        AstChangeType.MODIFIED -> kestrel.amber
        AstChangeType.REMOVED -> kestrel.crimson
        AstChangeType.UNCHANGED -> kestrel.textMuted
    }
    val changeBg = when (node.changeType) {
        AstChangeType.ADDED -> kestrel.emeraldContainer
        AstChangeType.MODIFIED -> kestrel.amberContainer
        AstChangeType.REMOVED -> kestrel.crimsonContainer
        AstChangeType.UNCHANGED -> MaterialTheme.colorScheme.surfaceVariant
    }
    val changeIcon = when (node.changeType) {
        AstChangeType.ADDED -> Icons.Rounded.Add
        AstChangeType.MODIFIED -> Icons.Rounded.ChangeHistory
        AstChangeType.REMOVED -> Icons.Rounded.Remove
        AstChangeType.UNCHANGED -> Icons.Rounded.Code
    }

    val connectorColor = kestrel.borderSubtle

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 14).dp)
    ) {
        // Visual tree branch elbow connector drawn with Canvas
        Canvas(
            modifier = Modifier
                .width(18.dp)
                .height(44.dp)
        ) {
            val midX = size.width * 0.35f
            val midY = size.height * 0.5f
            drawLine(
                color = connectorColor,
                start = Offset(midX, 0f),
                end = Offset(midX, if (isLastSibling) midY else size.height),
                strokeWidth = 2.5f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = changeAccent.copy(alpha = 0.75f),
                start = Offset(midX, midY),
                end = Offset(size.width, midY),
                strokeWidth = 2.5f,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = changeAccent,
                radius = 4.5f,
                center = Offset(size.width - 2f, midY)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, changeAccent.copy(alpha = 0.42f), RoundedCornerShape(10.dp))
        ) {
            // Node header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 46.dp)
                    .clickable { expandedNodes[node.id] = !isExpanded }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("ast_node_${node.name}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = if (isExpanded) "Collapse ${node.name}" else "Expand ${node.name}",
                    tint = kestrel.textMuted,
                    modifier = Modifier.size(18.dp)
                )
                Icon(
                    imageVector = iconForAstKind(node.kind),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = node.kind.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = kestrel.cyan,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(kestrel.cyanContainer)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                        Text(
                            text = node.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "Line ${node.lineStart} • +${node.addedCount} / -${node.removedCount} lines",
                        style = MaterialTheme.typography.labelSmall,
                        color = kestrel.textDim
                    )
                }

                TelemetryPill(
                    text = node.changeType.label,
                    accentColor = changeAccent,
                    containerColor = changeBg,
                    icon = changeIcon
                )
            }

            // Expanded node body: Before vs After version inspector + nested AST children
            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val hasDirectDelta = node.beforeLines != node.afterLines &&
                        (node.beforeLines.isNotEmpty() || node.afterLines.isNotEmpty())

                    if (hasDirectDelta) {
                        AstVersionComparisonBox(
                            changeType = node.changeType,
                            beforeLines = node.beforeLines,
                            afterLines = node.afterLines
                        )
                    }

                    if (node.children.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            node.children.forEachIndexed { childIdx, child ->
                                AstVisualNodeCard(
                                    node = child,
                                    depth = depth + 1,
                                    isLastSibling = childIdx == node.children.lastIndex,
                                    expandedNodes = expandedNodes
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AstVersionComparisonBox(
    changeType: AstChangeType,
    beforeLines: List<String>,
    afterLines: List<String>
) {
    val kestrel = LocalKestrelColors.current

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val sideBySide = maxWidth >= 520.dp && changeType == AstChangeType.MODIFIED

        if (sideBySide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AstVersionPane(
                    label = "BEFORE (Base)",
                    lines = beforeLines,
                    otherLines = afterLines,
                    isAddedSide = false,
                    accentColor = kestrel.crimson,
                    bgColor = kestrel.diffRemovedBg,
                    modifier = Modifier.weight(1f)
                )
                AstVersionPane(
                    label = "AFTER (Head)",
                    lines = afterLines,
                    otherLines = beforeLines,
                    isAddedSide = true,
                    accentColor = kestrel.emerald,
                    bgColor = kestrel.diffAddedBg,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (beforeLines.isNotEmpty() && changeType != AstChangeType.ADDED) {
                    AstVersionPane(
                        label = "BEFORE (Base)",
                        lines = beforeLines,
                        otherLines = afterLines,
                        isAddedSide = false,
                        accentColor = kestrel.crimson,
                        bgColor = kestrel.diffRemovedBg,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (afterLines.isNotEmpty() && changeType != AstChangeType.REMOVED) {
                    AstVersionPane(
                        label = "AFTER (Head)",
                        lines = afterLines,
                        otherLines = beforeLines,
                        isAddedSide = true,
                        accentColor = kestrel.emerald,
                        bgColor = kestrel.diffAddedBg,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun AstVersionPane(
    label: String,
    lines: List<String>,
    otherLines: List<String>,
    isAddedSide: Boolean,
    accentColor: Color,
    bgColor: Color,
    modifier: Modifier = Modifier
) {
    val kestrel = LocalKestrelColors.current
    val highlightBg = accentColor.copy(alpha = 0.28f)
    val prefix = if (isAddedSide) "+" else "-"

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(kestrel.surfaceDeep)
            .border(1.dp, accentColor.copy(alpha = 0.32f), RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = accentColor
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            lines.take(18).forEachIndexed { idx, lineText ->
                val counterpart = otherLines.getOrNull(idx)
                val annotated = remember(lineText, counterpart, accentColor) {
                    buildTokenDiffAnnotatedString(
                        prefix = prefix,
                        line = lineText,
                        counterpart = counterpart,
                        baseColor = accentColor,
                        highlightBg = highlightBg
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(bgColor)
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = annotated,
                        style = CodeTextStyle
                    )
                }
            }
            if (lines.size > 18) {
                Text(
                    text = "… +${lines.size - 18} more AST lines",
                    style = MaterialTheme.typography.labelSmall,
                    color = kestrel.textDim
                )
            }
        }
    }
}

private fun buildTokenDiffAnnotatedString(
    prefix: String,
    line: String,
    counterpart: String?,
    baseColor: Color,
    highlightBg: Color
): AnnotatedString {
    if (counterpart == null || counterpart == line) {
        return buildAnnotatedString {
            withStyle(SpanStyle(color = baseColor)) {
                append("$prefix $line")
            }
        }
    }

    val otherTokens = counterpart.split(Regex("""(?<=\W)|(?=\W)""")).filter { it.isNotBlank() }.toSet()
    val tokens = line.split(Regex("""(?<=\W)|(?=\W)"""))

    return buildAnnotatedString {
        withStyle(SpanStyle(color = baseColor, fontWeight = FontWeight.Bold)) {
            append("$prefix ")
        }
        tokens.forEach { tok ->
            val changed = tok.isNotBlank() && tok !in otherTokens
            if (changed) {
                withStyle(
                    SpanStyle(
                        color = baseColor,
                        background = highlightBg,
                        fontWeight = FontWeight.Bold
                    )
                ) {
                    append(tok)
                }
            } else {
                withStyle(SpanStyle(color = baseColor.copy(alpha = 0.88f))) {
                    append(tok)
                }
            }
        }
    }
}

private fun filterAstNodes(nodes: List<AstNodeDiff>, filter: AstChangeType): List<AstNodeDiff> {
    return nodes.mapNotNull { node ->
        val matchingChildren = filterAstNodes(node.children, filter)
        if (node.changeType == filter || matchingChildren.isNotEmpty()) {
            node.copy(children = matchingChildren)
        } else {
            null
        }
    }
}

private fun iconForAstKind(kind: AstNodeKind): ImageVector = when (kind) {
    AstNodeKind.FILE -> Icons.Rounded.Description
    AstNodeKind.TYPE_DECL -> Icons.Rounded.DataObject
    AstNodeKind.FUNCTION -> Icons.Rounded.Functions
    AstNodeKind.PROPERTY -> Icons.Rounded.Code
    AstNodeKind.FGA_TYPE, AstNodeKind.FGA_RELATION, AstNodeKind.FGA_CONDITION -> Icons.Rounded.Security
    AstNodeKind.CONFIG_BLOCK -> Icons.Rounded.Settings
    AstNodeKind.STATEMENT -> Icons.Rounded.Code
}
