package com.example.core

/**
 * Classification of a foldable structural region inside a source or documentation file.
 */
enum class FoldKind(val shortLabel: String) {
    CLASS("class"),
    FUNCTION("fn"),
    BLOCK("block"),
    SECTION("sec")
}

/**
 * A 0-based inclusive line range [startLine..endLine] that can be collapsed in the Code Editor.
 */
data class FoldableRegion(
    val startLine: Int,
    val endLine: Int,
    val kind: FoldKind,
    val label: String,
    val depth: Int
) {
    val lineSpan: Int
        get() = (endLine - startLine + 1).coerceAtLeast(1)

    val hiddenLineCount: Int
        get() = (endLine - startLine).coerceAtLeast(0)
}

/**
 * A single visible line rendered in the Code Editor viewport after applying collapsed fold regions.
 */
data class VisibleEditorLine(
    val lineIndex: Int,
    val lineNumber: Int,
    val text: String,
    val foldRegion: FoldableRegion?,
    val isCollapsed: Boolean,
    val hiddenLinesBelow: Int
)

/**
 * Pure Kotlin structural code-folding parser supporting:
 * 1. Brace-delimited classes, functions, structs, services, messages, and control blocks
 *    (Kotlin, Go, TypeScript, Java, Rust, Protobuf, C-like, JSON).
 * 2. Indentation-delimited blocks (YAML, OpenFGA .fga, Python, Makefiles).
 * 3. Heading-delimited Markdown sections (#, ##, ###) for large specs & lore docs.
 */
object CodeFoldingEngine {

    private val classRegex = Regex(
        """^\s*(?:public|private|protected|internal|export|abstract|sealed|data|open|final|enum|annotation|value)?\s*(?:class|interface|object|struct|enum\s+class|enum|trait|type\s+\w+\s+(?:struct|interface)|type\s+\w+|service|message)\s+([A-Za-z_][A-Za-z0-9_]*)"""
    )
    private val functionRegex = Regex(
        """^\s*(?:public|private|protected|internal|suspend|inline|override|open|final|export|async|static|pub)?\s*(?:fun|func|function|def|rpc|composable)\s+(?:\([^)]*\)\s*)?([A-Za-z_][A-Za-z0-9_]*)"""
    )
    private val markdownHeadingRegex = Regex("""^(#{1,4})\s+(.+?)\s*$""")

    fun detectFoldableRegions(content: String, language: String = ""): List<FoldableRegion> {
        if (content.isBlank()) return emptyList()
        val lines = content.lines()
        if (lines.size < 3) return emptyList()

        val normalizedLang = language.lowercase().trim()
        if (normalizedLang == "md" || normalizedLang == "markdown") {
            return detectMarkdownSections(lines)
        }

        val braceRegions = detectBraceRegions(lines)
        val useIndentFallback = normalizedLang in setOf("yml", "yaml", "py", "fga", "mk", "makefile", "toml") ||
            braceRegions.isEmpty()

        return if (useIndentFallback && braceRegions.isEmpty()) {
            detectIndentRegions(lines)
        } else {
            braceRegions
        }
    }

    private fun detectMarkdownSections(lines: List<String>): List<FoldableRegion> {
        data class HeadingEntry(val lineIndex: Int, val level: Int, val title: String)

        val headings = mutableListOf<HeadingEntry>()
        var inCodeFence = false

        lines.forEachIndexed { idx, raw ->
            val trimmed = raw.trim()
            if (trimmed.startsWith("```")) {
                inCodeFence = !inCodeFence
                return@forEachIndexed
            }
            if (!inCodeFence) {
                val match = markdownHeadingRegex.find(raw)
                if (match != null) {
                    val level = match.groupValues[1].length
                    val title = match.groupValues[2].trim().take(48)
                    headings.add(HeadingEntry(idx, level, title))
                }
            }
        }

        val regions = mutableListOf<FoldableRegion>()
        for (i in headings.indices) {
            val current = headings[i]
            var endLine = lines.lastIndex
            for (j in (i + 1) until headings.size) {
                if (headings[j].level <= current.level) {
                    endLine = (headings[j].lineIndex - 1).coerceAtLeast(current.lineIndex)
                    break
                }
            }
            // Trim trailing blank lines from folded span for cleaner display
            while (endLine > current.lineIndex && lines[endLine].isBlank()) {
                endLine--
            }
            if (endLine - current.lineIndex >= 1) {
                regions.add(
                    FoldableRegion(
                        startLine = current.lineIndex,
                        endLine = endLine,
                        kind = FoldKind.SECTION,
                        label = current.title,
                        depth = (current.level - 1).coerceAtLeast(0)
                    )
                )
            }
        }

        // Also detect fenced code blocks inside markdown
        var fenceStart: Int? = null
        var fenceLang = "code"
        lines.forEachIndexed { idx, raw ->
            val trimmed = raw.trim()
            if (trimmed.startsWith("```")) {
                if (fenceStart == null) {
                    fenceStart = idx
                    fenceLang = trimmed.removePrefix("```").trim().ifBlank { "code" }
                } else {
                    val start = fenceStart!!
                    if (idx - start >= 2) {
                        regions.add(
                            FoldableRegion(
                                startLine = start,
                                endLine = idx,
                                kind = FoldKind.BLOCK,
                                label = "```$fenceLang",
                                depth = 2
                            )
                        )
                    }
                    fenceStart = null
                }
            }
        }

        return regions.sortedBy { it.startLine }.distinctBy { it.startLine }
    }

    private fun detectBraceRegions(lines: List<String>): List<FoldableRegion> {
        data class OpenBrace(val lineIndex: Int, val depth: Int)

        val stack = ArrayDeque<OpenBrace>()
        val regions = mutableListOf<FoldableRegion>()
        var inBlockComment = false

        lines.forEachIndexed { lineIdx, rawLine ->
            var inSingleQuote = false
            var inDoubleQuote = false
            var escaped = false
            var i = 0

            while (i < rawLine.length) {
                val c = rawLine[i]
                val next = if (i + 1 < rawLine.length) rawLine[i + 1] else '\u0000'

                if (inBlockComment) {
                    if (c == '*' && next == '/') {
                        inBlockComment = false
                        i += 2
                        continue
                    }
                    i++
                    continue
                }

                if (escaped) {
                    escaped = false
                    i++
                    continue
                }

                if ((inSingleQuote || inDoubleQuote) && c == '\\') {
                    escaped = true
                    i++
                    continue
                }

                if (!inSingleQuote && !inDoubleQuote) {
                    if (c == '/' && next == '/') break
                    if (c == '/' && next == '*') {
                        inBlockComment = true
                        i += 2
                        continue
                    }
                }

                if (c == '"' && !inSingleQuote) {
                    inDoubleQuote = !inDoubleQuote
                } else if (c == '\'' && !inDoubleQuote) {
                    inSingleQuote = !inSingleQuote
                } else if (!inSingleQuote && !inDoubleQuote) {
                    if (c == '{') {
                        stack.addLast(OpenBrace(lineIdx, stack.size))
                    } else if (c == '}' && stack.isNotEmpty()) {
                        val open = stack.removeLast()
                        if (lineIdx - open.lineIndex >= 2) {
                            val headerLine = lines[open.lineIndex]
                            val (kind, label) = classifyHeaderLine(headerLine, lines, open.lineIndex)
                            regions.add(
                                FoldableRegion(
                                    startLine = open.lineIndex,
                                    endLine = lineIdx,
                                    kind = kind,
                                    label = label,
                                    depth = open.depth
                                )
                            )
                        }
                    }
                }
                i++
            }
        }

        // Keep widest region per startLine for deterministic gutter icons
        return regions
            .groupBy { it.startLine }
            .mapValues { (_, list) -> list.maxBy { it.endLine } }
            .values
            .sortedBy { it.startLine }
    }

    private fun detectIndentRegions(lines: List<String>): List<FoldableRegion> {
        val regions = mutableListOf<FoldableRegion>()
        val indentOf: (String) -> Int = { line -> line.takeWhile { it == ' ' || it == '\t' }.sumOf { if (it == '\t') 4 else 1 } }

        for (i in lines.indices) {
            val trimmed = lines[i].trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("//")) continue
            val baseIndent = indentOf(lines[i])

            val looksLikeHeader = trimmed.endsWith(":") ||
                trimmed.startsWith("type ") ||
                trimmed.startsWith("relations") ||
                trimmed.startsWith("condition ") ||
                trimmed.startsWith("def ") ||
                trimmed.startsWith("class ") ||
                trimmed.startsWith("model")
            if (!looksLikeHeader) continue

            var lastChild = i
            for (j in (i + 1) until lines.size) {
                val candidate = lines[j]
                if (candidate.isBlank()) continue
                val candidateIndent = indentOf(candidate)
                if (candidateIndent > baseIndent) {
                    lastChild = j
                } else {
                    break
                }
            }

            if (lastChild - i >= 2) {
                val (kind, label) = classifyHeaderLine(lines[i], lines, i)
                regions.add(
                    FoldableRegion(
                        startLine = i,
                        endLine = lastChild,
                        kind = kind,
                        label = label,
                        depth = (baseIndent / 2).coerceAtLeast(0)
                    )
                )
            }
        }
        return regions.sortedBy { it.startLine }.distinctBy { it.startLine }
    }

    private fun classifyHeaderLine(header: String, allLines: List<String>, lineIdx: Int): Pair<FoldKind, String> {
        val trimmed = header.trim()
        val prevTrimmed = if (lineIdx > 0) allLines[lineIdx - 1].trim() else ""
        val combined = if (trimmed == "{" && prevTrimmed.isNotEmpty()) prevTrimmed else trimmed

        classRegex.find(combined)?.let { m ->
            return FoldKind.CLASS to m.groupValues[1]
        }
        functionRegex.find(combined)?.let { m ->
            return FoldKind.FUNCTION to m.groupValues[1]
        }
        if (combined.contains("class ") || combined.contains("interface ") || combined.contains("object ") || combined.startsWith("type ")) {
            val name = combined.substringAfter(" ").substringBefore("(").substringBefore("{").substringBefore(":").trim().take(36)
            return FoldKind.CLASS to name.ifBlank { "type" }
        }
        if (combined.contains("fun ") || combined.contains("func ") || combined.contains("function ") || combined.contains("def ")) {
            val name = combined.substringBefore("(").trim().substringAfterLast(" ").take(36)
            return FoldKind.FUNCTION to name.ifBlank { "function" }
        }
        val blockLabel = combined
            .removeSuffix("{")
            .removeSuffix(":")
            .trim()
            .take(36)
            .ifBlank { "block" }
        return FoldKind.BLOCK to blockLabel
    }

    fun computeVisibleLines(
        lines: List<String>,
        regions: List<FoldableRegion>,
        collapsedStartLines: Set<Int>
    ): List<VisibleEditorLine> {
        if (lines.isEmpty()) return emptyList()
        val regionByStart = regions.associateBy { it.startLine }
        val result = ArrayList<VisibleEditorLine>(lines.size)

        var idx = 0
        while (idx < lines.size) {
            val region = regionByStart[idx]
            val isCollapsed = region != null && idx in collapsedStartLines
            result.add(
                VisibleEditorLine(
                    lineIndex = idx,
                    lineNumber = idx + 1,
                    text = lines[idx],
                    foldRegion = region,
                    isCollapsed = isCollapsed,
                    hiddenLinesBelow = if (isCollapsed && region != null) region.hiddenLineCount else 0
                )
            )
            idx = if (isCollapsed && region != null) {
                (region.endLine + 1).coerceAtLeast(idx + 1)
            } else {
                idx + 1
            }
        }
        return result
    }

    fun applySingleLineEdit(fullText: String, lineIndex: Int, newLineContent: String): String {
        val mutable = fullText.lines().toMutableList()
        if (lineIndex !in mutable.indices) return fullText
        mutable[lineIndex] = newLineContent.replace("\n", "")
        return mutable.joinToString("\n")
    }
}
