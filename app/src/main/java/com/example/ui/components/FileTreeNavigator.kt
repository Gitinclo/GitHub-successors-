package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CachedFileEntity
import com.example.ui.theme.LocalKestrelColors

sealed interface FileTreeNode {
    val name: String
    val fullPath: String
    val depth: Int

    data class Directory(
        override val name: String,
        override val fullPath: String,
        override val depth: Int,
        val children: List<FileTreeNode>,
        val totalFileCount: Int
    ) : FileTreeNode

    data class FileLeaf(
        override val name: String,
        override val fullPath: String,
        override val depth: Int,
        val file: CachedFileEntity
    ) : FileTreeNode
}

object FileTreeBuilder {
    private class MutableDir(
        val name: String,
        val fullPath: String,
        val subDirs: LinkedHashMap<String, MutableDir> = linkedMapOf(),
        val files: MutableList<CachedFileEntity> = mutableListOf()
    )

    fun buildTree(files: List<CachedFileEntity>, filterQuery: String = ""): List<FileTreeNode> {
        val trimmed = filterQuery.trim()
        val matchingFiles = if (trimmed.isBlank()) {
            files
        } else {
            files.filter { it.path.contains(trimmed, ignoreCase = true) }
        }

        val root = MutableDir("", "")
        matchingFiles.sortedBy { it.path.lowercase() }.forEach { entity ->
            val segments = entity.path.split('/').filter { it.isNotBlank() }
            if (segments.isEmpty()) return@forEach
            var cursor = root
            val pathSoFar = StringBuilder()
            for (i in 0 until segments.lastIndex) {
                val seg = segments[i]
                if (pathSoFar.isNotEmpty()) pathSoFar.append('/')
                pathSoFar.append(seg)
                val dirPath = pathSoFar.toString()
                cursor = cursor.subDirs.getOrPut(seg) { MutableDir(seg, dirPath) }
            }
            cursor.files.add(entity)
        }

        return freezeDirChildren(root, depth = 0)
    }

    private fun freezeDirChildren(dir: MutableDir, depth: Int): List<FileTreeNode> {
        val sortedDirs = dir.subDirs.values
            .sortedBy { it.name.lowercase() }
            .map { sub ->
                val kids = freezeDirChildren(sub, depth + 1)
                val totalCount = kids.sumOf {
                    when (it) {
                        is FileTreeNode.Directory -> it.totalFileCount
                        is FileTreeNode.FileLeaf -> 1
                    }
                }
                FileTreeNode.Directory(
                    name = sub.name,
                    fullPath = sub.fullPath,
                    depth = depth,
                    children = kids,
                    totalFileCount = totalCount
                )
            }

        val sortedFiles = dir.files
            .sortedBy { it.path.substringAfterLast('/').lowercase() }
            .map { entity ->
                FileTreeNode.FileLeaf(
                    name = entity.path.substringAfterLast('/'),
                    fullPath = entity.path,
                    depth = depth,
                    file = entity
                )
            }

        return sortedDirs + sortedFiles
    }

    fun collectDirectoryPaths(nodes: List<FileTreeNode>): List<String> {
        val paths = mutableListOf<String>()
        nodes.forEach { node ->
            if (node is FileTreeNode.Directory) {
                paths.add(node.fullPath)
                paths.addAll(collectDirectoryPaths(node.children))
            }
        }
        return paths
    }
}

/**
 * Interactive hierarchical file system navigator supporting nested folders,
 * expand/collapse state, real-time filtering, active path breadcrumbs, and direct file selection.
 */
@Composable
fun FileTreeNavigator(
    files: List<CachedFileEntity>,
    selectedFileKey: String?,
    onSelectFile: (CachedFileEntity) -> Unit,
    modifier: Modifier = Modifier,
    showSearchBar: Boolean = true,
    headerTitle: String = "Explorer",
    gitModifiedPaths: Set<String> = emptySet(),
    gitUntrackedPaths: Set<String> = emptySet()
) {
    val kestrel = LocalKestrelColors.current
    var searchQuery by remember { mutableStateOf("") }

    val rootNodes = remember(files, searchQuery) {
        FileTreeBuilder.buildTree(files, searchQuery)
    }
    val allDirPaths = remember(rootNodes) {
        FileTreeBuilder.collectDirectoryPaths(rootNodes)
    }

    // Track expanded folders; default top-level and ancestor folders of selected file to expanded
    val expandedState = remember(files.size) {
        mutableStateMapOf<String, Boolean>().apply {
            allDirPaths.forEach { path ->
                val depth = path.count { it == '/' }
                put(path, depth <= 1)
            }
        }
    }

    val selectedFile = remember(files, selectedFileKey) {
        files.firstOrNull { it.fileKey == selectedFileKey }
    }

    ObsidianCard(
        modifier = modifier.fillMaxWidth(),
        borderColor = kestrel.borderSubtle
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header with folder count + expand/collapse all controls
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
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = headerTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TelemetryPill(
                        text = "${files.size} files • ${allDirPaths.size} dirs",
                        accentColor = kestrel.cyan,
                        containerColor = kestrel.cyanContainer
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = { allDirPaths.forEach { expandedState[it] = true } },
                        modifier = Modifier.testTag("file_tree_expand_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UnfoldMore,
                            contentDescription = "Expand all directories",
                            tint = kestrel.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { allDirPaths.forEach { expandedState[it] = false } },
                        modifier = Modifier.testTag("file_tree_collapse_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UnfoldLess,
                            contentDescription = "Collapse all directories",
                            tint = kestrel.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Active file breadcrumb bar
            if (selectedFile != null) {
                val segments = remember(selectedFile.path) { selectedFile.path.split('/') }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(kestrel.surfaceDeep)
                        .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(8.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    segments.forEachIndexed { idx, segment ->
                        val isLast = idx == segments.lastIndex
                        Text(
                            text = segment,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isLast) MaterialTheme.colorScheme.primary else kestrel.textMuted
                        )
                        if (!isLast) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = kestrel.textDim,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            // Live search filter input
            if (showSearchBar && files.size > 3) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Filter files or folders (e.g. model.fga, proto, infra)...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("file_tree_search_input")
                )
            }

            // Recursive tree view container
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(kestrel.surfaceDeep)
                    .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(10.dp))
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (rootNodes.isEmpty()) {
                    Text(
                        text = if (searchQuery.isNotBlank()) {
                            "No files match \"$searchQuery\"."
                        } else {
                            "No files in workspace yet."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = kestrel.textMuted,
                        modifier = Modifier.padding(14.dp)
                    )
                } else {
                    rootNodes.forEach { node ->
                        FileTreeNodeRow(
                            node = node,
                            selectedFileKey = selectedFileKey,
                            expandedState = expandedState,
                            forceExpandAll = searchQuery.isNotBlank(),
                            gitModifiedPaths = gitModifiedPaths,
                            gitUntrackedPaths = gitUntrackedPaths,
                            onSelectFile = onSelectFile
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FileTreeNodeRow(
    node: FileTreeNode,
    selectedFileKey: String?,
    expandedState: MutableMap<String, Boolean>,
    forceExpandAll: Boolean,
    gitModifiedPaths: Set<String>,
    gitUntrackedPaths: Set<String>,
    onSelectFile: (CachedFileEntity) -> Unit
) {
    val kestrel = LocalKestrelColors.current
    val indentDp = (node.depth * 14).dp

    when (node) {
        is FileTreeNode.Directory -> {
            val isExpanded = forceExpandAll || (expandedState[node.fullPath] ?: false)
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clickable { expandedState[node.fullPath] = !isExpanded }
                        .padding(start = 8.dp + indentDp, end = 10.dp, top = 6.dp, bottom = 6.dp)
                        .testTag("tree_dir_${node.fullPath}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (node.depth > 0) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(20.dp)
                                .background(kestrel.borderSubtle)
                        )
                    }
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = if (isExpanded) "Collapse ${node.name}" else "Expand ${node.name}",
                        tint = kestrel.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = kestrel.amber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = node.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${node.totalFileCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = kestrel.textDim,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                AnimatedVisibility(visible = isExpanded) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        node.children.forEach { child ->
                            FileTreeNodeRow(
                                node = child,
                                selectedFileKey = selectedFileKey,
                                expandedState = expandedState,
                                forceExpandAll = forceExpandAll,
                                gitModifiedPaths = gitModifiedPaths,
                                gitUntrackedPaths = gitUntrackedPaths,
                                onSelectFile = onSelectFile
                            )
                        }
                    }
                }
            }
        }

        is FileTreeNode.FileLeaf -> {
            val isSelected = node.file.fileKey == selectedFileKey
            val (fileIcon, fileAccent) = fileStyleForExtension(node.name, kestrel)
            val isCached = node.file.content.isNotBlank()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 46.dp)
                    .padding(horizontal = 4.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        else Color.Transparent
                    )
                    .border(
                        width = if (isSelected) 1.dp else 0.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else Color.Transparent,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable { onSelectFile(node.file) }
                    .padding(start = 10.dp + indentDp, end = 10.dp, top = 7.dp, bottom = 7.dp)
                    .testTag("tree_file_${node.fullPath}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (node.depth > 0) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(20.dp)
                            .background(kestrel.borderSubtle)
                    )
                }
                Icon(
                    imageVector = fileIcon,
                    contentDescription = null,
                    tint = fileAccent,
                    modifier = Modifier.size(17.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = node.name,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${node.file.language.uppercase()} • ${formatByteSize(node.file.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = kestrel.textDim,
                        maxLines = 1
                    )
                }
                val isGitModified = node.fullPath in gitModifiedPaths
                val isGitUntracked = node.fullPath in gitUntrackedPaths
                if (isGitModified || isGitUntracked) {
                    Text(
                        text = if (isGitModified) "M" else "U",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isGitModified) kestrel.amber else kestrel.emerald,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isGitModified) kestrel.amberContainer else kestrel.emeraldContainer)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isCached) kestrel.emerald else kestrel.textDim)
                )
            }
        }
    }
}

private fun fileStyleForExtension(
    fileName: String,
    kestrel: com.example.ui.theme.KestrelExtendedColors
): Pair<ImageVector, Color> {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "fga" -> Icons.Rounded.Security to kestrel.emerald
        "proto" -> Icons.Rounded.DataObject to kestrel.cyan
        "sql" -> Icons.Rounded.Storage to kestrel.amber
        "yml", "yaml", "conf", "toml", "json", "env" -> Icons.Rounded.Settings to kestrel.amber
        "kt", "kts", "go", "ts", "tsx", "rs", "py", "java", "swift" -> Icons.Rounded.Code to kestrel.cyan
        else -> Icons.Rounded.Description to kestrel.textMuted
    }
}
