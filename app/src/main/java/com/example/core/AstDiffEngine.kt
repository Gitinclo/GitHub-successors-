package com.example.core

enum class DiffLineKind {
    HEADER,
    ADDED,
    REMOVED,
    CONTEXT
}

data class DiffLine(
    val lineNumber: Int,
    val kind: DiffLineKind,
    val content: String,
    val noiseOnly: Boolean,
    val symbolTag: String? = null
)

enum class AstNodeKind(val badge: String) {
    FILE("FILE"),
    TYPE_DECL("TYPE"),
    FUNCTION("FUNC"),
    PROPERTY("PROP"),
    FGA_TYPE("FGA TYPE"),
    FGA_RELATION("RELATION"),
    FGA_CONDITION("COND"),
    CONFIG_BLOCK("BLOCK"),
    STATEMENT("STMT")
}

enum class AstChangeType(val label: String) {
    ADDED("ADDED"),
    MODIFIED("MODIFIED"),
    REMOVED("REMOVED"),
    UNCHANGED("CONTEXT")
}

data class AstNodeDiff(
    val id: String,
    val name: String,
    val kind: AstNodeKind,
    val changeType: AstChangeType,
    val lineStart: Int,
    val beforeLines: List<String> = emptyList(),
    val afterLines: List<String> = emptyList(),
    val addedCount: Int = 0,
    val removedCount: Int = 0,
    val children: List<AstNodeDiff> = emptyList()
)

data class AstFileDiff(
    val filePath: String,
    val addedNodes: Int,
    val modifiedNodes: Int,
    val removedNodes: Int,
    val nodes: List<AstNodeDiff>
)

data class AstDiffAnalysis(
    val rawLines: List<DiffLine>,
    val structuralLines: List<DiffLine>,
    val touchedSymbols: List<String>,
    val rawAddedCount: Int,
    val rawRemovedCount: Int,
    val noiseFilteredCount: Int,
    val signalRatioPercent: Int,
    val fileTrees: List<AstFileDiff> = emptyList()
)

object AstDiffEngine {
    private val symbolRegex = Regex(
        """^\s*(?:public|private|internal|protected|export|async|suspend|override|pub|static|final|open|sealed|data|abstract)*\s*(fun|fn|def|function|class|struct|interface|enum|object|type|trait|impl|service|rpc|message)\s+([A-Za-z_][A-Za-z0-9_]*)"""
    )

    private val fgaRelationRegex = Regex(
        """^\s*define\s+([A-Za-z_][A-Za-z0-9_]*)\s*:"""
    )

    private val fgaConditionRegex = Regex(
        """^\s*condition\s+([A-Za-z_][A-Za-z0-9_]*)\s*\("""
    )

    private val propertyRegex = Regex(
        """^\s*(?:public|private|internal|protected|override|const|let|var|val|readonly)*\s*(val|var|const|let)\s+([A-Za-z_][A-Za-z0-9_]*)"""
    )

    private val yamlServiceRegex = Regex(
        """^(\s{0,4})([a-zA-Z0-9_-]+):\s*(?:#.*)?$"""
    )

    private val gitFileHeaderRegex = Regex("""^diff --git a/(.+?) b/(.+)$""")

    fun buildUnifiedPatch(filePath: String, before: String, after: String): String {
        val oldLines = if (before.isEmpty()) emptyList() else before.lines()
        val newLines = if (after.isEmpty()) emptyList() else after.lines()
        val sb = StringBuilder()
        sb.appendLine("diff --git a/$filePath b/$filePath")
        sb.appendLine("--- a/$filePath")
        sb.appendLine("+++ b/$filePath")
        sb.appendLine("@@ -1,${oldLines.size} +1,${newLines.size} @@")

        val maxLen = maxOf(oldLines.size, newLines.size)
        for (i in 0 until maxLen) {
            val oldLine = oldLines.getOrNull(i)
            val newLine = newLines.getOrNull(i)
            when {
                oldLine == newLine && oldLine != null -> sb.appendLine(" $oldLine")
                oldLine != null && newLine != null -> {
                    sb.appendLine("-$oldLine")
                    sb.appendLine("+$newLine")
                }
                oldLine != null -> sb.appendLine("-$oldLine")
                newLine != null -> sb.appendLine("+$newLine")
            }
        }
        return sb.toString().trimEnd()
    }

    fun analyzePatch(rawPatch: String): AstDiffAnalysis {
        if (rawPatch.isBlank()) {
            return AstDiffAnalysis(
                rawLines = emptyList(),
                structuralLines = emptyList(),
                touchedSymbols = emptyList(),
                rawAddedCount = 0,
                rawRemovedCount = 0,
                noiseFilteredCount = 0,
                signalRatioPercent = 100,
                fileTrees = emptyList()
            )
        }

        val lines = rawPatch.lines()
        val rawLines = mutableListOf<DiffLine>()
        val addedNormalized = mutableMapOf<String, Int>()
        val removedNormalized = mutableMapOf<String, Int>()

        // Pass 1: collect whitespace-normalized added/removed lines to detect formatting-only moves
        lines.forEach { raw ->
            when {
                raw.startsWith("+++") || raw.startsWith("---") || raw.startsWith("@@") || raw.startsWith("diff ") -> Unit
                raw.startsWith("+") -> {
                    val norm = normalizeCode(raw.drop(1))
                    if (norm.isNotEmpty()) addedNormalized[norm] = (addedNormalized[norm] ?: 0) + 1
                }
                raw.startsWith("-") -> {
                    val norm = normalizeCode(raw.drop(1))
                    if (norm.isNotEmpty()) removedNormalized[norm] = (removedNormalized[norm] ?: 0) + 1
                }
            }
        }

        val formatOnlySet = addedNormalized.keys.intersect(removedNormalized.keys)
        val touchedSymbols = linkedSetOf<String>()
        var rawAdded = 0
        var rawRemoved = 0
        var noiseFiltered = 0

        lines.forEachIndexed { idx, raw ->
            val kind = when {
                raw.startsWith("diff ") || raw.startsWith("@@") || raw.startsWith("+++") || raw.startsWith("---") -> DiffLineKind.HEADER
                raw.startsWith("+") -> DiffLineKind.ADDED
                raw.startsWith("-") -> DiffLineKind.REMOVED
                else -> DiffLineKind.CONTEXT
            }

            if (kind == DiffLineKind.ADDED) rawAdded++
            if (kind == DiffLineKind.REMOVED) rawRemoved++

            val body = if (kind == DiffLineKind.ADDED || kind == DiffLineKind.REMOVED) raw.drop(1) else raw
            val trimmed = body.trim()
            val normalized = normalizeCode(body)

            val isCommentOrBlank = trimmed.isEmpty() ||
                trimmed.startsWith("//") ||
                trimmed.startsWith("/*") ||
                trimmed.startsWith("*") ||
                trimmed.startsWith("*/") ||
                trimmed.startsWith("# ")

            val isFormattingOnly = (kind == DiffLineKind.ADDED || kind == DiffLineKind.REMOVED) &&
                (isCommentOrBlank || normalized in formatOnlySet)

            val detected = detectAstSignature(body)
            val symbolTag = detected?.let { "${it.first.badge.lowercase()} ${it.second}" }
            if (symbolTag != null && (kind == DiffLineKind.ADDED || kind == DiffLineKind.REMOVED)) {
                touchedSymbols.add(symbolTag)
            }

            if (isFormattingOnly) {
                noiseFiltered++
            }

            rawLines.add(
                DiffLine(
                    lineNumber = idx + 1,
                    kind = kind,
                    content = raw,
                    noiseOnly = isFormattingOnly,
                    symbolTag = symbolTag
                )
            )
        }

        val structuralLines = rawLines.filterNot { it.noiseOnly }
        val totalDelta = (rawAdded + rawRemoved).coerceAtLeast(1)
        val structuralDelta = (totalDelta - noiseFiltered).coerceAtLeast(0)
        val signalRatio = ((structuralDelta.toFloat() / totalDelta.toFloat()) * 100f).toInt().coerceIn(0, 100)
        val fileTrees = buildAstFileTrees(structuralLines)

        return AstDiffAnalysis(
            rawLines = rawLines,
            structuralLines = structuralLines,
            touchedSymbols = touchedSymbols.toList(),
            rawAddedCount = rawAdded,
            rawRemovedCount = rawRemoved,
            noiseFilteredCount = noiseFiltered,
            signalRatioPercent = signalRatio,
            fileTrees = fileTrees
        )
    }

    private fun detectAstSignature(codeLine: String): Pair<AstNodeKind, String>? {
        val fgaCond = fgaConditionRegex.find(codeLine)
        if (fgaCond != null) return AstNodeKind.FGA_CONDITION to fgaCond.groupValues[1]

        val fgaRel = fgaRelationRegex.find(codeLine)
        if (fgaRel != null) return AstNodeKind.FGA_RELATION to fgaRel.groupValues[1]

        val sym = symbolRegex.find(codeLine)
        if (sym != null) {
            val kw = sym.groupValues[1]
            val name = sym.groupValues[2]
            val kind = when (kw) {
                "fun", "fn", "def", "function", "rpc" -> AstNodeKind.FUNCTION
                "type" -> if (codeLine.trim().startsWith("type ") && !codeLine.contains("=")) AstNodeKind.FGA_TYPE else AstNodeKind.TYPE_DECL
                "class", "struct", "interface", "enum", "object", "trait", "impl", "service", "message" -> AstNodeKind.TYPE_DECL
                else -> AstNodeKind.STATEMENT
            }
            return kind to name
        }

        val prop = propertyRegex.find(codeLine)
        if (prop != null) return AstNodeKind.PROPERTY to prop.groupValues[2]

        val yaml = yamlServiceRegex.find(codeLine)
        if (yaml != null && !codeLine.trim().startsWith("http")) {
            val key = yaml.groupValues[2]
            if (key.length >= 2 && key !in setOf("if", "else", "for", "try", "catch", "return")) {
                return AstNodeKind.CONFIG_BLOCK to key
            }
        }

        return null
    }

    private data class MutableAstBucket(
        val key: String,
        val name: String,
        val kind: AstNodeKind,
        val lineStart: Int,
        val beforeLines: MutableList<String> = mutableListOf(),
        val afterLines: MutableList<String> = mutableListOf(),
        val children: LinkedHashMap<String, MutableAstBucket> = linkedMapOf()
    )

    private fun buildAstFileTrees(structuralLines: List<DiffLine>): List<AstFileDiff> {
        val files = linkedMapOf<String, LinkedHashMap<String, MutableAstBucket>>()
        var currentFile = "workspace/patch.diff"
        var activeContainerKey: String? = null
        var activeLeafKey: String? = null

        fun ensureFile(path: String): LinkedHashMap<String, MutableAstBucket> {
            return files.getOrPut(path) { linkedMapOf() }
        }

        structuralLines.forEach { line ->
            if (line.kind == DiffLineKind.HEADER) {
                val m = gitFileHeaderRegex.find(line.content)
                if (m != null) {
                    currentFile = m.groupValues[2].trim()
                    activeContainerKey = null
                    activeLeafKey = null
                    ensureFile(currentFile)
                } else if (line.content.startsWith("+++ b/")) {
                    currentFile = line.content.removePrefix("+++ b/").trim()
                    ensureFile(currentFile)
                }
                return@forEach
            }

            val body = when (line.kind) {
                DiffLineKind.ADDED, DiffLineKind.REMOVED -> line.content.drop(1)
                else -> line.content.removePrefix(" ")
            }
            val detected = detectAstSignature(body)
            val rootMap = ensureFile(currentFile)

            if (detected != null) {
                val (kind, name) = detected
                val isContainer = kind == AstNodeKind.TYPE_DECL || kind == AstNodeKind.FGA_TYPE || kind == AstNodeKind.CONFIG_BLOCK
                if (isContainer) {
                    val containerKey = "${kind.name}::$name"
                    val bucket = rootMap.getOrPut(containerKey) {
                        MutableAstBucket(
                            key = "$currentFile/$containerKey",
                            name = name,
                            kind = kind,
                            lineStart = line.lineNumber
                        )
                    }
                    recordLineIntoBucket(bucket, line.kind, body)
                    activeContainerKey = containerKey
                    activeLeafKey = null
                } else {
                    val leafKey = "${kind.name}::$name"
                    val parentContainer = activeContainerKey?.let { rootMap[it] }
                    val targetMap = parentContainer?.children ?: rootMap
                    val bucket = targetMap.getOrPut(leafKey) {
                        MutableAstBucket(
                            key = "$currentFile/${activeContainerKey ?: "root"}/$leafKey",
                            name = name,
                            kind = kind,
                            lineStart = line.lineNumber
                        )
                    }
                    recordLineIntoBucket(bucket, line.kind, body)
                    activeLeafKey = leafKey
                }
            } else if (line.kind == DiffLineKind.ADDED || line.kind == DiffLineKind.REMOVED) {
                // Attach changed statement lines to current leaf or container or top-level block
                val parentContainer = activeContainerKey?.let { rootMap[it] }
                val activeLeaf = activeLeafKey?.let { key ->
                    parentContainer?.children?.get(key) ?: rootMap[key]
                }
                val targetBucket = activeLeaf ?: parentContainer ?: rootMap.getOrPut("STATEMENT::module_body") {
                    MutableAstBucket(
                        key = "$currentFile/STATEMENT::module_body",
                        name = "Top-Level Statements",
                        kind = AstNodeKind.STATEMENT,
                        lineStart = line.lineNumber
                    )
                }
                recordLineIntoBucket(targetBucket, line.kind, body)
            }
        }

        return files.mapNotNull { (filePath, buckets) ->
            val nodes = buckets.values.mapNotNull { freezeBucket(it) }
            if (nodes.isEmpty()) return@mapNotNull null

            val flat = flattenNodes(nodes)
            AstFileDiff(
                filePath = filePath,
                addedNodes = flat.count { it.changeType == AstChangeType.ADDED },
                modifiedNodes = flat.count { it.changeType == AstChangeType.MODIFIED },
                removedNodes = flat.count { it.changeType == AstChangeType.REMOVED },
                nodes = nodes
            )
        }
    }

    private fun recordLineIntoBucket(bucket: MutableAstBucket, kind: DiffLineKind, body: String) {
        when (kind) {
            DiffLineKind.ADDED -> bucket.afterLines.add(body)
            DiffLineKind.REMOVED -> bucket.beforeLines.add(body)
            DiffLineKind.CONTEXT -> {
                if (bucket.beforeLines.isEmpty() && bucket.afterLines.isEmpty()) {
                    // Keep header signature for context containers that host changed children
                    bucket.beforeLines.add(body)
                    bucket.afterLines.add(body)
                }
            }
            DiffLineKind.HEADER -> Unit
        }
    }

    private fun freezeBucket(bucket: MutableAstBucket): AstNodeDiff? {
        val frozenChildren = bucket.children.values.mapNotNull { freezeBucket(it) }
        val hasDirectAdd = bucket.afterLines.isNotEmpty() && bucket.beforeLines != bucket.afterLines
        val hasDirectRemove = bucket.beforeLines.isNotEmpty() && bucket.beforeLines != bucket.afterLines
        val hasChangedChild = frozenChildren.any { it.changeType != AstChangeType.UNCHANGED }

        if (!hasDirectAdd && !hasDirectRemove && !hasChangedChild) {
            return null
        }

        val changeType = when {
            hasDirectAdd && hasDirectRemove -> AstChangeType.MODIFIED
            hasDirectAdd && !hasDirectRemove && !hasChangedChild -> AstChangeType.ADDED
            hasDirectRemove && !hasDirectAdd && !hasChangedChild -> AstChangeType.REMOVED
            hasChangedChild -> AstChangeType.MODIFIED
            else -> AstChangeType.UNCHANGED
        }

        val addedCount = (if (hasDirectAdd) bucket.afterLines.size else 0) + frozenChildren.sumOf { it.addedCount }
        val removedCount = (if (hasDirectRemove) bucket.beforeLines.size else 0) + frozenChildren.sumOf { it.removedCount }

        return AstNodeDiff(
            id = bucket.key,
            name = bucket.name,
            kind = bucket.kind,
            changeType = changeType,
            lineStart = bucket.lineStart,
            beforeLines = bucket.beforeLines.toList(),
            afterLines = bucket.afterLines.toList(),
            addedCount = addedCount,
            removedCount = removedCount,
            children = frozenChildren
        )
    }

    private fun flattenNodes(nodes: List<AstNodeDiff>): List<AstNodeDiff> {
        val out = mutableListOf<AstNodeDiff>()
        nodes.forEach { node ->
            out.add(node)
            if (node.children.isNotEmpty()) out.addAll(flattenNodes(node.children))
        }
        return out
    }

    private fun normalizeCode(code: String): String {
        return code
            .replace(Regex("""//.*$"""), "")
            .replace(Regex("""\s+"""), "")
            .trim()
    }
}
