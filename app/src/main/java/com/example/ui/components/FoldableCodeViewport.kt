package com.example.ui.components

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.CodeFoldingEngine
import com.example.core.FoldKind
import com.example.core.FoldableRegion
import com.example.core.VisibleEditorLine
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.LocalKestrelColors

/**
 * Compact control bar above the Code Editor viewport for folding classes, functions,
 * blocks, and Markdown sections.
 */
@Composable
fun CodeFoldingControlBar(
    regions: List<FoldableRegion>,
    collapsedStartLines: Set<Int>,
    isFoldViewportActive: Boolean,
    onToggleFoldViewport: () -> Unit,
    onFoldAll: () -> Unit,
    onExpandAll: () -> Unit,
    onFoldByKind: (FoldKind) -> Unit,
    modifier: Modifier = Modifier
) {
    if (regions.isEmpty()) return
    val kestrel = LocalKestrelColors.current
    val classCount = remember(regions) { regions.count { it.kind == FoldKind.CLASS } }
    val fnCount = remember(regions) { regions.count { it.kind == FoldKind.FUNCTION } }
    val sectionCount = remember(regions) { regions.count { it.kind == FoldKind.SECTION } }
    val foldedLinesTotal = remember(regions, collapsedStartLines) {
        regions.filter { it.startLine in collapsedStartLines }.sumOf { it.hiddenLineCount }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilterChip(
            selected = isFoldViewportActive,
            onClick = onToggleFoldViewport,
            label = {
                Text(
                    if (isFoldViewportActive) {
                        if (foldedLinesTotal > 0) "Fold Mode ($foldedLinesTotal hidden)" else "Fold Mode"
                    } else {
                        "Fold View (${regions.size})"
                    }
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = if (isFoldViewportActive) Icons.Rounded.UnfoldLess else Icons.Rounded.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
            },
            modifier = Modifier.testTag("editor_toggle_fold_mode_chip")
        )

        FilterChip(
            selected = collapsedStartLines.size == regions.size && regions.isNotEmpty(),
            onClick = onFoldAll,
            label = { Text("Fold All") },
            leadingIcon = {
                Icon(Icons.Rounded.UnfoldLess, contentDescription = null, modifier = Modifier.size(14.dp))
            },
            modifier = Modifier.testTag("editor_fold_all_chip")
        )

        if (collapsedStartLines.isNotEmpty()) {
            FilterChip(
                selected = false,
                onClick = onExpandAll,
                label = { Text("Expand All") },
                leadingIcon = {
                    Icon(Icons.Rounded.UnfoldMore, contentDescription = null, modifier = Modifier.size(14.dp))
                },
                modifier = Modifier.testTag("editor_expand_all_chip")
            )
        }

        if (classCount > 0) {
            FilterChip(
                selected = false,
                onClick = { onFoldByKind(FoldKind.CLASS) },
                label = { Text("Classes ($classCount)") },
                modifier = Modifier.testTag("editor_fold_classes_chip")
            )
        }
        if (fnCount > 0) {
            FilterChip(
                selected = false,
                onClick = { onFoldByKind(FoldKind.FUNCTION) },
                label = { Text("Funcs ($fnCount)") },
                modifier = Modifier.testTag("editor_fold_functions_chip")
            )
        }
        if (sectionCount > 0) {
            FilterChip(
                selected = false,
                onClick = { onFoldByKind(FoldKind.SECTION) },
                label = { Text("Sections ($sectionCount)") },
                modifier = Modifier.testTag("editor_fold_sections_chip")
            )
        }
    }
}

/**
 * Interactive Code Editor viewport supporting line-level gutter chevrons to fold/unfold
 * classes, functions, brace/indent blocks, and Markdown sections while still allowing
 * single-line inline editing or one-tap switching to full Raw Multi-Line editing.
 */
@Composable
fun FoldableCodeViewport(
    bufferText: String,
    regions: List<FoldableRegion>,
    collapsedStartLines: Set<Int>,
    isFoldViewportActive: Boolean,
    onBufferChange: (String) -> Unit,
    onToggleRegion: (Int) -> Unit,
    onSwitchToRawEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kestrel = LocalKestrelColors.current
    val lines = remember(bufferText) { bufferText.lines() }
    val regionByStart = remember(regions) { regions.associateBy { it.startLine } }

    if (!isFoldViewportActive && collapsedStartLines.isEmpty()) {
        // Full multi-line BasicTextField with interactive fold chevron gutter!
        val editorVerticalScroll = rememberScrollState()
        val editorHorizontalScroll = rememberScrollState()

        Row(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(editorVerticalScroll)
                .padding(vertical = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
                    .padding(horizontal = 6.dp),
                horizontalAlignment = Alignment.End
            ) {
                for (idx in lines.indices) {
                    val region = regionByStart[idx]
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = if (region != null) {
                            Modifier
                                .clickable { onToggleRegion(idx) }
                                .testTag("gutter_fold_line_${idx + 1}")
                        } else {
                            Modifier
                        }
                    ) {
                        Text(
                            text = (idx + 1).toString(),
                            style = CodeTextStyle,
                            color = if (region != null) MaterialTheme.colorScheme.primary else kestrel.textDim
                        )
                        if (region != null) {
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = "Fold ${region.kind.shortLabel} ${region.label}",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Spacer(Modifier.width(14.dp))
                        }
                    }
                }
            }

            BasicTextField(
                value = bufferText,
                onValueChange = onBufferChange,
                textStyle = CodeTextStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(editorHorizontalScroll)
                    .padding(horizontal = 10.dp)
                    .testTag("code_editor_text_field")
            )
        }
    } else {
        // Structured Foldable Line Viewport — scales smoothly to large files via LazyColumn
        val visibleLines = remember(lines, regions, collapsedStartLines) {
            CodeFoldingEngine.computeVisibleLines(lines, regions, collapsedStartLines)
        }
        var editingLineIndex by remember(bufferText.length) { mutableStateOf<Int?>(null) }
        var editingDraft by remember { mutableStateOf("") }

        Column(modifier = modifier.fillMaxSize()) {
            // Subtle hint strip when folded
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Showing ${visibleLines.size}/${lines.size} lines • Tap chevron to fold or line to edit",
                    style = MaterialTheme.typography.labelSmall,
                    color = kestrel.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = onSwitchToRawEdit,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("fold_view_switch_raw_button")
                ) {
                    Text("Raw Edit", style = MaterialTheme.typography.labelSmall)
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("foldable_code_lazy_list"),
                contentPadding = PaddingValues(vertical = 6.dp)
            ) {
                items(visibleLines, key = { it.lineIndex }) { row ->
                    FoldableLineRow(
                        row = row,
                        isEditing = editingLineIndex == row.lineIndex,
                        editingDraft = editingDraft,
                        onDraftChange = { editingDraft = it },
                        onStartEdit = {
                            editingLineIndex = row.lineIndex
                            editingDraft = row.text
                        },
                        onCommitEdit = {
                            onBufferChange(
                                CodeFoldingEngine.applySingleLineEdit(bufferText, row.lineIndex, editingDraft)
                            )
                            editingLineIndex = null
                        },
                        onToggleFold = { onToggleRegion(row.lineIndex) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FoldableLineRow(
    row: VisibleEditorLine,
    isEditing: Boolean,
    editingDraft: String,
    onDraftChange: (String) -> Unit,
    onStartEdit: () -> Unit,
    onCommitEdit: () -> Unit,
    onToggleFold: () -> Unit
) {
    val kestrel = LocalKestrelColors.current
    val kindColor = when (row.foldRegion?.kind) {
        FoldKind.CLASS -> kestrel.amber
        FoldKind.FUNCTION -> MaterialTheme.colorScheme.primary
        FoldKind.SECTION -> kestrel.cyan
        FoldKind.BLOCK -> kestrel.textMuted
        null -> kestrel.textDim
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (row.isCollapsed) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                    else androidx.compose.ui.graphics.Color.Transparent
                )
                .clickable {
                    if (row.isCollapsed) onToggleFold() else onStartEdit()
                }
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Line number column
            Text(
                text = row.lineNumber.toString().padStart(3, ' '),
                style = CodeTextStyle,
                color = if (row.foldRegion != null) kindColor else kestrel.textDim,
                modifier = Modifier.width(34.dp)
            )

            // Interactive fold chevron
            if (row.foldRegion != null) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onToggleFold)
                        .testTag("fold_chevron_${row.lineNumber}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (row.isCollapsed) Icons.Rounded.ChevronRight else Icons.Rounded.ExpandMore,
                        contentDescription = if (row.isCollapsed) {
                            "Expand ${row.foldRegion.kind.shortLabel} ${row.foldRegion.label}"
                        } else {
                            "Collapse ${row.foldRegion.kind.shortLabel} ${row.foldRegion.label}"
                        },
                        tint = kindColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Spacer(Modifier.width(24.dp))
            }

            if (isEditing) {
                BasicTextField(
                    value = editingDraft,
                    onValueChange = onDraftChange,
                    textStyle = CodeTextStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("inline_line_editor_${row.lineNumber}")
                )
                IconButton(
                    onClick = onCommitEdit,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "Save line edit",
                        tint = kestrel.emerald,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = row.text.ifEmpty { " " },
                        style = CodeTextStyle,
                        fontWeight = if (row.foldRegion != null) FontWeight.Medium else FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (row.isCollapsed && row.foldRegion != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(kestrel.amberContainer)
                                .border(1.dp, kestrel.amber.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                                .clickable(onClick = onToggleFold)
                                .padding(horizontal = 7.dp, vertical = 1.dp)
                                .testTag("folded_pill_${row.lineNumber}")
                        ) {
                            Text(
                                text = "… ${row.hiddenLinesBelow} lines (${row.foldRegion.kind.shortLabel} ${row.foldRegion.label})",
                                style = MaterialTheme.typography.labelSmall,
                                color = kestrel.amber,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
