package com.example.data.ai

import com.example.core.AstDiffEngine
import com.example.core.SymbolIndexer
import com.example.data.cloud.AgentPersona
import com.example.data.cloud.AssetEntryDoc
import com.example.data.cloud.RepositoryDoc
import com.example.data.cloud.StackedDiffDoc
import com.example.data.local.AgentMemoryEntity
import com.example.data.local.KestrelLocalDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

enum class McpToolCategory(val label: String) {
    CODE_INTEL("Code Intel"),
    STORAGE_CDC("CDC Storage"),
    STACKS("Stacks"),
    MEMORY("Memory")
}

data class McpToolDescriptor(
    val uri: String,
    val name: String,
    val category: McpToolCategory,
    val description: String,
    val inputSchema: String,
    val enabled: Boolean = true
)

data class McpWorkspaceContextInput(
    val repo: RepositoryDoc?,
    val activeFilePath: String? = null,
    val activeFileContent: String? = null,
    val activeFileBaseline: String? = null,
    val diffs: List<StackedDiffDoc> = emptyList(),
    val assets: List<AssetEntryDoc> = emptyList()
)

data class AgentStepResult(
    val persona: AgentPersona,
    val output: String,
    val traces: List<McpToolTrace>
)

sealed interface McpCoordinationEvent {
    data class ToolExecuted(val trace: McpToolTrace, val allTraces: List<McpToolTrace>) : McpCoordinationEvent
    data class AgentStarted(val persona: AgentPersona, val stepIndex: Int, val totalSteps: Int) : McpCoordinationEvent
    data class TokenChunk(val persona: AgentPersona, val accumulatedText: String, val traces: List<McpToolTrace>) : McpCoordinationEvent
    data class Completed(
        val finalText: String,
        val traces: List<McpToolTrace>,
        val steps: List<AgentStepResult>,
        val recalledMemoriesCount: Int,
        val proposal: ProposedStackedDiff? = null
    ) : McpCoordinationEvent
}

/**
 * Multi-Agent Gemini MCP (Model Context Protocol) Workspace Manager.
 * Handles dynamic MCP tool discovery & probing, multi-agent persona coordination
 * (single or chained Architect -> AST Reviewer -> Security handoff), and persistent
 * Room-backed agent memory recall & storage.
 */
class McpWorkspaceManager(
    private val localDao: KestrelLocalDao,
    private val aiService: KestrelAiService
) {
    private val _discoveredTools = MutableStateFlow(defaultToolCatalog())
    val discoveredTools: StateFlow<List<McpToolDescriptor>> = _discoveredTools.asStateFlow()

    private val _lastToolProbe = MutableStateFlow<McpToolTrace?>(null)
    val lastToolProbe: StateFlow<McpToolTrace?> = _lastToolProbe.asStateFlow()

    fun toggleToolEnabled(uri: String) {
        _discoveredTools.update { list ->
            list.map { tool -> if (tool.uri == uri) tool.copy(enabled = !tool.enabled) else tool }
        }
    }

    suspend fun probeTool(
        uri: String,
        queryHint: String,
        input: McpWorkspaceContextInput
    ): McpToolTrace {
        val trace = executeSingleTool(uri, queryHint, input).first
        _lastToolProbe.value = trace
        return trace
    }

    fun coordinateAgents(
        prompt: String,
        primaryPersona: AgentPersona,
        multiAgentPipeline: Boolean,
        generateDiffProposal: Boolean,
        input: McpWorkspaceContextInput
    ): Flow<McpCoordinationEvent> = flow {
        val enabledUris = _discoveredTools.value.filter { it.enabled }.map { it.uri }
        val traces = mutableListOf<McpToolTrace>()
        val contextBuilder = StringBuilder()

        contextBuilder.appendLine("Active Repository: ${input.repo?.fullName ?: "workspace"} (${input.repo?.language ?: "Multi"})")
        if (!input.activeFilePath.isNullOrBlank()) {
            contextBuilder.appendLine("Active Editor File: ${input.activeFilePath}")
        }

        // Phase 1: Execute all enabled discovered MCP tools against live Room, CDC, AST & Firestore state
        var recalledMemoriesCount = 0
        for (uri in enabledUris) {
            val (trace, detailBlock) = executeSingleTool(uri, prompt, input)
            traces.add(trace)
            if (uri == TOOL_RECALL_MEMORY && detailBlock.isNotBlank()) {
                recalledMemoriesCount = detailBlock.lines().count { it.trim().startsWith("-") }
            }
            if (detailBlock.isNotBlank()) {
                contextBuilder.appendLine(detailBlock)
            }
            emit(McpCoordinationEvent.ToolExecuted(trace, traces.toList()))
        }

        val personaChain = if (multiAgentPipeline) {
            listOf(AgentPersona.ARCHITECT, AgentPersona.AST_REVIEWER, AgentPersona.SECURITY_AUDITOR)
        } else {
            listOf(primaryPersona)
        }

        val stepResults = mutableListOf<AgentStepResult>()
        val combinedMarkdown = StringBuilder()
        var handoffAccumulator = ""

        personaChain.forEachIndexed { idx, persona ->
            emit(McpCoordinationEvent.AgentStarted(persona, idx + 1, personaChain.size))
            val stepPrompt = if (personaChain.size == 1) {
                prompt
            } else {
                buildString {
                    appendLine("Multi-Agent Coordination Step ${idx + 1}/${personaChain.size} — Role: ${persona.label}")
                    appendLine("Original Goal: $prompt")
                    if (handoffAccumulator.isNotBlank()) {
                        appendLine("Prior Agent Handoff:")
                        appendLine(handoffAccumulator.take(3500))
                    }
                    appendLine("Deliver a concise, non-redundant section (4-6 bullets max) strictly from your ${persona.label} perspective.")
                }
            }

            if (personaChain.size > 1) {
                if (combinedMarkdown.isNotEmpty()) combinedMarkdown.appendLine("\n")
                combinedMarkdown.appendLine("### [${idx + 1}/${personaChain.size}] ${persona.label}")
            }

            val prefixSoFar = combinedMarkdown.toString()
            var stepOutput = ""
            aiService.streamAgentResponse(
                persona = persona,
                userPrompt = stepPrompt,
                workspaceContext = contextBuilder.toString()
            ).collect { partial ->
                stepOutput = partial
                val display = if (personaChain.size > 1) "$prefixSoFar$partial" else partial
                emit(McpCoordinationEvent.TokenChunk(persona, display, traces.toList()))
            }

            if (personaChain.size > 1) {
                combinedMarkdown.appendLine(stepOutput)
                handoffAccumulator += "\n[${persona.label}]: ${stepOutput.take(1200)}\n"
            } else {
                combinedMarkdown.clear()
                combinedMarkdown.append(stepOutput)
            }
            stepResults.add(AgentStepResult(persona, stepOutput, traces.toList()))
        }

        val finalText = combinedMarkdown.toString().trim()

        var proposal: ProposedStackedDiff? = null
        if (generateDiffProposal) {
            proposal = aiService.generateStructuredStackedDiff(
                goalPrompt = prompt,
                repoName = input.repo?.fullName ?: "kestrel/workspace",
                contextSummary = "$contextBuilder\n\nAgent Plan:\n${finalText.take(2500)}"
            ).getOrNull()
        }

        // Persist concise distilled coordination insight to Room AgentMemory when repo is active
        val repoId = input.repo?.id.orEmpty()
        if (repoId.isNotBlank() && finalText.isNotBlank()) {
            val summaryTitle = if (multiAgentPipeline) {
                "Pipeline: ${prompt.take(54)}"
            } else {
                "${primaryPersona.label}: ${prompt.take(52)}"
            }
            localDao.insertAgentMemory(
                AgentMemoryEntity(
                    repoId = repoId,
                    personaCode = if (multiAgentPipeline) "PIPELINE" else primaryPersona.code,
                    memoryType = if (input.activeFilePath != null) "EDITOR_NOTE" else "TOOL_INSIGHT",
                    title = summaryTitle,
                    content = finalText.take(420),
                    fileContext = input.activeFilePath,
                    pinned = false
                )
            )
        }

        emit(
            McpCoordinationEvent.Completed(
                finalText = finalText,
                traces = traces.toList(),
                steps = stepResults,
                recalledMemoriesCount = recalledMemoriesCount,
                proposal = proposal
            )
        )
    }

    private suspend fun executeSingleTool(
        uri: String,
        queryHint: String,
        input: McpWorkspaceContextInput
    ): Pair<McpToolTrace, String> {
        val repoId = input.repo?.id.orEmpty()
        val start = System.currentTimeMillis()

        return when (uri) {
            TOOL_SEARCH_SYMBOLS -> {
                val keyword = queryHint.split(Regex("""\W+""")).firstOrNull { it.length >= 4 } ?: ""
                val symbols = if (repoId.isNotBlank()) {
                    localDao.searchSymbols(repoId, keyword).ifEmpty { localDao.searchSymbols(repoId, "") }
                } else emptyList()
                val summary = symbols.take(5).joinToString(", ") { "${it.symbolKind} ${it.symbolName}" }
                    .ifBlank { "No local symbols indexed yet" }
                val block = buildString {
                    if (symbols.isNotEmpty()) {
                        appendLine("MCP[search_symbols]:")
                        symbols.take(14).forEach { s ->
                            appendLine("  - [${s.symbolKind}] ${s.symbolName} @ ${s.filePath}:${s.lineNumber} :: ${s.signature}")
                        }
                    }
                }
                McpToolTrace(
                    toolName = uri,
                    argumentsJson = """{"repoId":"$repoId","query":"$keyword"}""",
                    resultSummary = summary,
                    latencyMs = (System.currentTimeMillis() - start).toInt().coerceAtLeast(2)
                ) to block
            }

            TOOL_READ_EDITOR_BUFFER -> {
                val path = input.activeFilePath
                val content = input.activeFileContent
                if (path.isNullOrBlank() || content == null) {
                    val files = if (repoId.isNotBlank()) localDao.getFilesForRepoOnce(repoId) else emptyList()
                    val summary = "${files.size} Room-cached file(s) available"
                    val block = if (files.isNotEmpty()) {
                        "MCP[read_editor_buffer] cached files: ${files.take(10).joinToString { it.path }}"
                    } else ""
                    McpToolTrace(
                        toolName = uri,
                        argumentsJson = """{"mode":"workspace_files"}""",
                        resultSummary = summary,
                        latencyMs = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                    ) to block
                } else {
                    val syms = SymbolIndexer.extractSymbols(content)
                    val summary = "$path (${content.lines().size} lines, ${syms.size} live AST symbols)"
                    val block = buildString {
                        appendLine("MCP[read_editor_buffer] path=$path:")
                        appendLine(content.take(5000))
                    }
                    McpToolTrace(
                        toolName = uri,
                        argumentsJson = """{"path":"$path"}""",
                        resultSummary = summary,
                        latencyMs = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                    ) to block
                }
            }

            TOOL_INSPECT_AST_DIFF -> {
                val path = input.activeFilePath
                val before = input.activeFileBaseline
                val after = input.activeFileContent
                if (!path.isNullOrBlank() && before != null && after != null && before != after) {
                    val patch = AstDiffEngine.buildUnifiedPatch(path, before, after)
                    val analysis = AstDiffEngine.analyzePatch(patch)
                    val summary = "${analysis.touchedSymbols.size} AST symbol(s) changed • ${analysis.signalRatioPercent}% signal"
                    val block = "MCP[inspect_ast_diff] unsaved editor delta on $path:\n${analysis.structuralLines.take(40).joinToString("\n") { it.content }}"
                    McpToolTrace(
                        toolName = uri,
                        argumentsJson = """{"path":"$path","mode":"live_buffer"}""",
                        resultSummary = summary,
                        latencyMs = (System.currentTimeMillis() - start).toInt().coerceAtLeast(2)
                    ) to block
                } else {
                    val topDiff = input.diffs.firstOrNull { repoId.isBlank() || it.repoId == repoId }
                    val summary = if (topDiff != null) {
                        val analysis = AstDiffEngine.analyzePatch(topDiff.rawPatch)
                        "${topDiff.title} (${analysis.touchedSymbols.size} symbols, ${analysis.signalRatioPercent}% signal)"
                    } else "No active AST diff delta"
                    val block = if (topDiff != null) "MCP[inspect_ast_diff] latest diff=${topDiff.title} (${topDiff.branchName})" else ""
                    McpToolTrace(
                        toolName = uri,
                        argumentsJson = """{"repoId":"$repoId"}""",
                        resultSummary = summary,
                        latencyMs = (System.currentTimeMillis() - start).toInt().coerceAtLeast(2)
                    ) to block
                }
            }

            TOOL_INSPECT_CDC_STORE -> {
                val versions = if (repoId.isNotBlank()) localDao.getCdcAssetVersionsOnce(repoId) else emptyList()
                val totalSaved = versions.sumOf { it.dedupSavedBytes }
                val summary = "${versions.size} local CDC version manifest(s) • $totalSaved B deduplicated"
                val block = if (versions.isNotEmpty()) {
                    buildString {
                        appendLine("MCP[inspect_cdc_store]:")
                        versions.take(6).forEach { v ->
                            appendLine("  - ${v.fileName} v${v.versionNumber} (${v.chunkCount} blocks, ${v.reusePercentVsPrior}% reuse, sha256:${v.rootSha256.take(12)})")
                        }
                    }
                } else ""
                McpToolTrace(
                    toolName = uri,
                    argumentsJson = """{"repoId":"$repoId"}""",
                    resultSummary = summary,
                    latencyMs = (System.currentTimeMillis() - start).toInt().coerceAtLeast(2)
                ) to block
            }

            TOOL_INSPECT_STACK -> {
                val repoDiffs = input.diffs.filter { repoId.isBlank() || it.repoId == repoId }
                val summary = "${repoDiffs.size} stacked diff(s) (${repoDiffs.count { it.status != "MERGED" }} active)"
                val block = if (repoDiffs.isNotEmpty()) {
                    buildString {
                        appendLine("MCP[inspect_stack]:")
                        repoDiffs.take(6).forEach { d ->
                            appendLine("  - ${d.title} [${d.layerTag}/${d.status}] +${d.additions}/-${d.deletions}")
                        }
                    }
                } else ""
                McpToolTrace(
                    toolName = uri,
                    argumentsJson = """{"repoId":"$repoId"}""",
                    resultSummary = summary,
                    latencyMs = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                ) to block
            }

            TOOL_CHECK_BINARY_LOCKS -> {
                val locked = input.assets.filter { it.locked && (repoId.isBlank() || it.repoId == repoId) }
                val summary = "${locked.size} locked binary/3D asset(s)"
                val block = if (locked.isNotEmpty()) {
                    "MCP[check_binary_locks]: " + locked.joinToString { "${it.fileName} (v${it.versionNumber}, held by ${it.lockedByName})" }
                } else ""
                McpToolTrace(
                    toolName = uri,
                    argumentsJson = """{"repoId":"$repoId"}""",
                    resultSummary = summary,
                    latencyMs = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                ) to block
            }

            TOOL_RECALL_MEMORY -> {
                val memories = if (repoId.isNotBlank()) localDao.getAgentMemoriesOnce(repoId) else emptyList()
                val pinnedCount = memories.count { it.pinned }
                val summary = "${memories.size} persistent memory item(s) ($pinnedCount pinned)"
                val block = if (memories.isNotEmpty()) {
                    buildString {
                        appendLine("MCP[recall_agent_memory]:")
                        memories.take(8).forEach { m ->
                            val pin = if (m.pinned) "[PINNED] " else ""
                            appendLine("  - $pin[${m.memoryType}] ${m.title}: ${m.content.take(180)}")
                        }
                    }
                } else ""
                McpToolTrace(
                    toolName = uri,
                    argumentsJson = """{"repoId":"$repoId","limit":8}""",
                    resultSummary = summary,
                    latencyMs = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                ) to block
            }

            else -> {
                McpToolTrace(
                    toolName = uri,
                    argumentsJson = "{}",
                    resultSummary = "Unknown MCP tool URI",
                    latencyMs = 1
                ) to ""
            }
        }
    }

    companion object {
        const val TOOL_SEARCH_SYMBOLS = "mcp://search_symbols"
        const val TOOL_READ_EDITOR_BUFFER = "mcp://read_editor_buffer"
        const val TOOL_INSPECT_AST_DIFF = "mcp://inspect_ast_diff"
        const val TOOL_INSPECT_CDC_STORE = "mcp://inspect_cdc_store"
        const val TOOL_INSPECT_STACK = "mcp://inspect_stack"
        const val TOOL_CHECK_BINARY_LOCKS = "mcp://check_binary_locks"
        const val TOOL_RECALL_MEMORY = "mcp://recall_agent_memory"

        fun defaultToolCatalog(): List<McpToolDescriptor> = listOf(
            McpToolDescriptor(
                uri = TOOL_READ_EDITOR_BUFFER,
                name = "Read Editor Buffer",
                category = McpToolCategory.CODE_INTEL,
                description = "Reads the active Code Editor file buffer and Room-cached workspace tree.",
                inputSchema = "{ path?: string }"
            ),
            McpToolDescriptor(
                uri = TOOL_SEARCH_SYMBOLS,
                name = "Search AST Symbols",
                category = McpToolCategory.CODE_INTEL,
                description = "Queries Room-indexed functions, classes, types, and OpenFGA relations.",
                inputSchema = "{ repoId: string, query: string }"
            ),
            McpToolDescriptor(
                uri = TOOL_INSPECT_AST_DIFF,
                name = "Inspect Live AST Diff",
                category = McpToolCategory.CODE_INTEL,
                description = "Computes structural AST deltas on unsaved editor edits or active stacked diffs.",
                inputSchema = "{ path?: string, repoId?: string }"
            ),
            McpToolDescriptor(
                uri = TOOL_RECALL_MEMORY,
                name = "Recall Agent Memory",
                category = McpToolCategory.MEMORY,
                description = "Retrieves pinned architectural decisions & prior agent insights from Room.",
                inputSchema = "{ repoId: string, limit?: number }"
            ),
            McpToolDescriptor(
                uri = TOOL_INSPECT_STACK,
                name = "Inspect Diff Stack",
                category = McpToolCategory.STACKS,
                description = "Reads active stacked diff chains, layers, and merge readiness.",
                inputSchema = "{ repoId: string }"
            ),
            McpToolDescriptor(
                uri = TOOL_INSPECT_CDC_STORE,
                name = "Inspect Local CDC Store",
                category = McpToolCategory.STORAGE_CDC,
                description = "Reads local Room CDC block manifests, deduplication ratios, and 3D versions.",
                inputSchema = "{ repoId: string }"
            ),
            McpToolDescriptor(
                uri = TOOL_CHECK_BINARY_LOCKS,
                name = "Check Binary Locks",
                category = McpToolCategory.STORAGE_CDC,
                description = "Checks exclusive write locks held on 3D meshes and large binaries.",
                inputSchema = "{ repoId: string }"
            )
        )
    }
}
