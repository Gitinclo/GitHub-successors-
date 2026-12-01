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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ai.McpToolDescriptor
import com.example.data.ai.McpToolTrace
import com.example.data.ai.ProposedStackedDiff
import com.example.data.cloud.AgentPersona
import com.example.data.cloud.AgentThreadDoc
import com.example.data.cloud.RepositoryDoc
import com.example.data.local.AgentMemoryEntity
import com.example.ui.components.AgentMemoryRowCard
import com.example.ui.components.McpToolDiscoveryRow
import com.example.ui.components.McpTraceCard
import com.example.ui.components.ObsidianCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.LocalKestrelColors
import com.example.viewmodel.AiStreamState
import com.example.viewmodel.CloudDataState

@Composable
fun AgentsMcpScreen(
    activeRepo: RepositoryDoc?,
    symbolCount: Int,
    cachedFileCount: Int,
    activePersona: AgentPersona,
    aiStreamState: AiStreamState,
    threadsState: CloudDataState<List<AgentThreadDoc>>,
    mcpTools: List<McpToolDescriptor>,
    lastMcpProbe: McpToolTrace?,
    agentMemories: List<AgentMemoryEntity>,
    onSelectPersona: (AgentPersona) -> Unit,
    onRunPrompt: (prompt: String, generateDiffProposal: Boolean, multiAgentPipeline: Boolean) -> Unit,
    onCommitProposal: (ProposedStackedDiff) -> Unit,
    onToggleMcpTool: (String) -> Unit,
    onProbeMcpTool: (String) -> Unit,
    onSaveMemory: (title: String, content: String, memoryType: String) -> Unit,
    onTogglePinMemory: (AgentMemoryEntity) -> Unit,
    onDeleteMemory: (Long) -> Unit
) {
    val kestrel = LocalKestrelColors.current
    var promptText by remember { mutableStateOf("") }
    var generateProposal by remember { mutableStateOf(false) }
    var multiAgentPipeline by remember { mutableStateOf(false) }
    var showMcpManifest by remember { mutableStateOf(false) }
    var showMemoryVault by remember { mutableStateOf(false) }
    var newMemoryTitle by remember { mutableStateOf("") }
    var newMemoryContent by remember { mutableStateOf("") }

    val quickPrompts = listOf(
        "Map the architecture boundaries and suggest a 3-layer diff stack",
        "Audit active stacked diffs for race conditions and security risks",
        "Summarize indexed symbols and key entrypoints via MCP tools"
    )

    val isRunning = aiStreamState is AiStreamState.ExecutingMcpTools || aiStreamState is AiStreamState.Streaming
    val threads = (threadsState as? CloudDataState.Success)?.data.orEmpty()
        .filter { activeRepo == null || it.repoId == activeRepo.id }
        .sortedByDescending { it.createdAt?.seconds ?: 0L }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "Multi-Agent AI & MCP",
                subtitle = "Live Gemini 3.x + per-repo Model Context Protocol"
            )
        }

        // Per-Repo MCP Tool Discovery & Live Probing Registry
        item {
            val enabledToolCount = remember(mcpTools) { mcpTools.count { it.enabled } }
            ObsidianCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Rounded.Hub,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "MCP TOOL REGISTRY • ${activeRepo?.fullName ?: "workspace"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "$enabledToolCount/${mcpTools.size} active tools • $symbolCount symbols • $cachedFileCount files",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kestrel.textMuted
                                )
                            }
                        }
                        IconButton(
                            onClick = { showMcpManifest = !showMcpManifest },
                            modifier = Modifier.testTag("toggle_mcp_manifest_button")
                        ) {
                            Icon(
                                imageVector = if (showMcpManifest) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = "Toggle MCP Tool Discovery",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    AnimatedVisibility(visible = showMcpManifest) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (lastMcpProbe != null) {
                                McpTraceCard(trace = lastMcpProbe)
                            }
                            mcpTools.forEach { tool ->
                                McpToolDiscoveryRow(
                                    tool = tool,
                                    onToggle = { onToggleMcpTool(tool.uri) },
                                    onProbe = { onProbeMcpTool(tool.uri) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Persistent Agent Memory Vault (Room-backed)
        item {
            ObsidianCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = kestrel.amber.copy(alpha = 0.4f)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = kestrel.amber,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "PERSISTENT AGENT MEMORY (ROOM)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = kestrel.amber
                                )
                                Text(
                                    text = "${agentMemories.size} persisted rule(s) • ${agentMemories.count { it.pinned }} pinned into prompts",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kestrel.textMuted
                                )
                            }
                        }
                        IconButton(
                            onClick = { showMemoryVault = !showMemoryVault },
                            modifier = Modifier.testTag("toggle_agent_memory_vault_button")
                        ) {
                            Icon(
                                imageVector = if (showMemoryVault) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = "Toggle Agent Memory Vault",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    AnimatedVisibility(visible = showMemoryVault) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = newMemoryTitle,
                                onValueChange = { newMemoryTitle = it },
                                label = { Text("Memory Title (e.g. RLS Tenant Invariant)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("agents_memory_title_input")
                            )
                            OutlinedTextField(
                                value = newMemoryContent,
                                onValueChange = { newMemoryContent = it },
                                label = { Text("Architecture Rule / Constraint to Persist") },
                                minLines = 2,
                                maxLines = 3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("agents_memory_content_input")
                            )
                            Button(
                                onClick = {
                                    if (newMemoryTitle.isNotBlank() && newMemoryContent.isNotBlank()) {
                                        onSaveMemory(newMemoryTitle.trim(), newMemoryContent.trim(), "ARCHITECTURE")
                                        newMemoryTitle = ""
                                        newMemoryContent = ""
                                    }
                                },
                                enabled = newMemoryTitle.isNotBlank() && newMemoryContent.isNotBlank(),
                                modifier = Modifier.testTag("agents_save_memory_button")
                            ) {
                                Icon(Icons.Rounded.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Persist Memory to Room")
                            }
                            if (agentMemories.isEmpty()) {
                                Text(
                                    text = "No agent memories recorded yet. Every multi-agent run also saves distilled findings automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kestrel.textMuted
                                )
                            } else {
                                agentMemories.take(8).forEach { mem ->
                                    AgentMemoryRowCard(
                                        memory = mem,
                                        onTogglePin = { onTogglePinMemory(mem) },
                                        onDelete = { onDeleteMemory(mem.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4 Specialized Gemini Personas
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AgentPersona.entries.forEach { persona ->
                        FilterChip(
                            selected = activePersona == persona,
                            onClick = { onSelectPersona(persona) },
                            label = { Text(persona.label) },
                            modifier = Modifier.testTag("persona_${persona.code}")
                        )
                    }
                }
                Text(
                    text = activePersona.tagline,
                    style = MaterialTheme.typography.bodySmall,
                    color = kestrel.textMuted
                )
            }
        }

        // Composer Card
        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        label = { Text("Ask ${activePersona.label} (grounded in live repo context)") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth().testTag("agent_prompt_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickPrompts.forEach { sample ->
                            FilterChip(
                                selected = false,
                                onClick = { promptText = sample },
                                label = { Text(sample.take(32) + "…") }
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Checkbox(
                            checked = multiAgentPipeline,
                            onCheckedChange = { multiAgentPipeline = it },
                            modifier = Modifier.testTag("multi_agent_pipeline_checkbox")
                        )
                        Text(
                            text = "Multi-Agent Handoff Pipeline (Architect → Reviewer → Security)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Checkbox(
                                checked = generateProposal,
                                onCheckedChange = { generateProposal = it },
                                modifier = Modifier.testTag("generate_diff_proposal_checkbox")
                            )
                            Text(
                                text = "Also draft structured Stacked Diff",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Button(
                            onClick = {
                                val text = promptText
                                promptText = ""
                                onRunPrompt(text, generateProposal, multiAgentPipeline)
                            },
                            enabled = promptText.isNotBlank() && !isRunning,
                            modifier = Modifier.testTag("send_agent_prompt_button")
                        ) {
                            if (isRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (multiAgentPipeline) "Coordinate" else "Run")
                        }
                    }
                }
            }
        }

        // Live Streaming / Completed Output + MCP Tool Traces
        when (aiStreamState) {
            is AiStreamState.Idle -> Unit
            is AiStreamState.ExecutingMcpTools -> {
                item {
                    ObsidianCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = MaterialTheme.colorScheme.primary
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                "Executing local MCP workspace tools & streaming Gemini...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            is AiStreamState.Streaming -> {
                item {
                    AgentOutputCard(
                        title = if (multiAgentPipeline) "Multi-Agent Pipeline • Streaming Live" else "${activePersona.label} • Streaming Live",
                        text = aiStreamState.text,
                        traces = aiStreamState.traces,
                        proposal = null,
                        onCommitProposal = onCommitProposal
                    )
                }
            }
            is AiStreamState.Completed -> {
                item {
                    AgentOutputCard(
                        title = if (multiAgentPipeline) "Multi-Agent Pipeline • Completed" else "${activePersona.label} • Completed",
                        text = aiStreamState.text,
                        traces = aiStreamState.traces,
                        proposal = aiStreamState.proposal,
                        onCommitProposal = onCommitProposal
                    )
                }
            }
            is AiStreamState.Error -> {
                item {
                    ObsidianCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = kestrel.crimson,
                        containerColor = kestrel.crimsonContainer
                    ) {
                        Text(
                            text = aiStreamState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = kestrel.crimson,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
        }

        // Persisted Agent Thread History
        if (threads.isNotEmpty()) {
            item {
                Text(
                    text = "Recent Cloud-Synced Agent Runs",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(threads.take(8), key = { it.id }) { thread ->
                val personaObj = AgentPersona.fromCode(thread.persona)
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TelemetryPill(
                                text = personaObj.label,
                                accentColor = MaterialTheme.colorScheme.primary,
                                containerColor = MaterialTheme.colorScheme.primaryContainer
                            )
                            Text(
                                text = "${thread.mcpToolsUsed.size} MCP tool(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = kestrel.amber
                            )
                        }
                        Text(
                            text = thread.prompt,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = thread.responseText.take(360) + if (thread.responseText.length > 360) "…" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = kestrel.textMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentOutputCard(
    title: String,
    text: String,
    traces: List<com.example.data.ai.McpToolTrace>,
    proposal: ProposedStackedDiff?,
    onCommitProposal: (ProposedStackedDiff) -> Unit
) {
    val kestrel = LocalKestrelColors.current
    ObsidianCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (traces.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    traces.forEach { trace -> McpTraceCard(trace) }
                }
            }

            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (proposal != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(kestrel.amberContainer.copy(alpha = 0.55f))
                        .border(1.dp, kestrel.amber.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "STRUCTURED STACKED DIFF PROPOSAL",
                            style = MaterialTheme.typography.labelMedium,
                            color = kestrel.amber
                        )
                        Text(
                            text = proposal.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${proposal.layerTag} • ${proposal.branchName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Button(
                            onClick = { onCommitProposal(proposal) },
                            modifier = Modifier.testTag("commit_ai_proposal_button")
                        ) {
                            Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Commit Proposal to Stacks")
                        }
                    }
                }
            }
        }
    }
}
