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

data class AstDiffAnalysis(
    val rawLines: List<DiffLine>,
    val structuralLines: List<DiffLine>,
    val touchedSymbols: List<String>,
    val rawAddedCount: Int,
    val rawRemovedCount: Int,
    val noiseFilteredCount: Int,
    val signalRatioPercent: Int
)

object AstDiffEngine {
    private val symbolRegex = Regex(
        """^\s*(?:public|private|internal|protected|export|async|suspend|override|pub|static|final|open|sealed|data|abstract)*\s*(fun|fn|def|function|class|struct|interface|enum|object|type|trait|impl)\s+([A-Za-z_][A-Za-z0-9_]*)"""
    )

    fun analyzePatch(rawPatch: String): AstDiffAnalysis {
        if (rawPatch.isBlank()) {
            return AstDiffAnalysis(
                rawLines = emptyList(),
                structuralLines = emptyList(),
                touchedSymbols = emptyList(),
                rawAddedCount = 0,
                rawRemovedCount = 0,
                noiseFilteredCount = 0,
                signalRatioPercent = 100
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

            val match = symbolRegex.find(body)
            val symbolTag = match?.let { "${it.groupValues[1]} ${it.groupValues[2]}" }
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

        return AstDiffAnalysis(
            rawLines = rawLines,
            structuralLines = structuralLines,
            touchedSymbols = touchedSymbols.toList(),
            rawAddedCount = rawAdded,
            rawRemovedCount = rawRemoved,
            noiseFilteredCount = noiseFiltered,
            signalRatioPercent = signalRatio
        )
    }

    private fun normalizeCode(code: String): String {
        return code
            .replace(Regex("""//.*$"""), "")
            .replace(Regex("""\s+"""), "")
            .trim()
    }
}
