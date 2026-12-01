package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.McpToolDescriptor
import com.example.data.ai.McpToolTrace
import com.example.data.cloud.AgentPersona
import com.example.data.local.AgentMemoryEntity
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.LocalKestrelColors
import com.example.viewmodel.EditorAiAssistState

/**
 * Embedded Multi-Agent Gemini MCP Workspace Manager panel for the Code Editor.
 * Provides live agent coordination (single or multi-agent pipeline), MCP tool discovery & live probing,
 * and persistent Room-backed agent memory management.
 */
@Composable
fun McpEditorWorkspacePanel(
    filePath: String,
    editorAiState: EditorAiAssistState,
    mcpTools: List<McpToolDescriptor>,
    lastToolProbe: McpToolTrace?,
    agentMemories: List<AgentMemoryEntity>,
    onRunCoordinate: (persona: AgentPersona, multiAgentPipeline: Boolean, instruction: String) -> Unit,
    onToggleTool: (String) -> Unit,
    onProbeTool: (String) -> Unit,
    onSaveMemory: (title: String, content: String, memoryType: String) -> Unit,
    onTogglePinMemory: (AgentMemoryEntity) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kestrel = LocalKestrelColors.current
    var activeTab by remember { mutableIntStateOf(0) } // 0=Coordinate, 1=MCP Tools, 2=Memory
    var selectedPersona by remember { mutableStateOf(AgentPersona.AST_REVIEWER) }
    var multiAgentPipeline by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf("") }
    var newMemTitle by remember { mutableStateOf("") }
    var newMemContent by remember { mutableStateOf("") }

    val enabledCount = remember(mcpTools) { mcpTools.count { it.enabled } }

    ObsidianCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("editor_mcp_workspace_panel"),
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = "MCP Workspace Manager",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    TelemetryPill(
                        text = "$enabledCount/${mcpTools.size} tools",
                        accentColor = kestrel.cyan,
                        containerColor = kestrel.cyanContainer
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close MCP panel", modifier = Modifier.size(18.dp))
                }
            }

            // Mode Tabs: Coordinate / Tools / Memory
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    label = { Text("Coordinate") },
                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("mcp_panel_tab_coordinate")
                )
                FilterChip(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    label = { Text("Tools (${mcpTools.size})") },
                    leadingIcon = { Icon(Icons.Rounded.Extension, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("mcp_panel_tab_tools")
                )
                FilterChip(
                    selected = activeTab == 2,
                    onClick = { activeTab = 2 },
                    label = { Text("Memory (${agentMemories.size})") },
                    leadingIcon = { Icon(Icons.Rounded.Memory, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("mcp_panel_tab_memory")
                )
            }

            when (activeTab) {
                0 -> {
                    // Persona chips + Multi-Agent Handoff switch
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AgentPersona.entries.forEach { persona ->
                            FilterChip(
                                selected = !multiAgentPipeline && selectedPersona == persona,
                                onClick = {
                                    multiAgentPipeline = false
                                    selectedPersona = persona
                                },
                                label = { Text(persona.label) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Checkbox(
                                checked = multiAgentPipeline,
                                onCheckedChange = { multiAgentPipeline = it },
                                modifier = Modifier.testTag("editor_mcp_pipeline_checkbox")
                            )
                            Text(
                                text = "Multi-Agent Handoff (Architect → Reviewer → Security)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "Plan refactor & verify AST impact",
                            "Audit security & Ref-CAS invariants",
                            "Map dependencies across workspace"
                        ).forEach { quick ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    prompt = quick
                                    onRunCoordinate(selectedPersona, multiAgentPipeline, quick)
                                },
                                label = { Text(quick) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = prompt,
                            onValueChange = { prompt = it },
                            placeholder = { Text("Coordinate agents on ${filePath.substringAfterLast('/')}...") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("editor_ai_prompt_input")
                        )
                        Button(
                            onClick = {
                                if (prompt.isNotBlank()) {
                                    onRunCoordinate(selectedPersona, multiAgentPipeline, prompt)
                                }
                            },
                            enabled = prompt.isNotBlank() && editorAiState !is EditorAiAssistState.Streaming,
                            modifier = Modifier.testTag("editor_ai_run_button")
                        ) {
                            Text("Run")
                        }
                    }

                    when (editorAiState) {
                        is EditorAiAssistState.Idle -> Unit
                        is EditorAiAssistState.Streaming -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 190.dp)
                                    .verticalScroll(rememberScrollState())
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(kestrel.surfaceDeep)
                                    .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(8.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = editorAiState.activeStepLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (editorAiState.traces.isNotEmpty()) {
                                    Text(
                                        text = "MCP: ${editorAiState.traces.joinToString(" • ") { it.toolName.removePrefix("mcp://") }}",
                                        style = CodeTextStyle,
                                        color = kestrel.cyan
                                    )
                                }
                                Text(
                                    text = editorAiState.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        is EditorAiAssistState.Completed -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 210.dp)
                                    .verticalScroll(rememberScrollState())
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(kestrel.surfaceDeep)
                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TelemetryPill(
                                        text = "${editorAiState.traces.size} MCP tools • ${editorAiState.recalledMemoriesCount} memories",
                                        accentColor = kestrel.emerald,
                                        containerColor = kestrel.emeraldContainer
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            onSaveMemory(
                                                "Pinned: ${filePath.substringAfterLast('/')}",
                                                editorAiState.text.take(400),
                                                "DECISION"
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("editor_pin_ai_memory_button")
                                    ) {
                                        Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Pin Memory")
                                    }
                                }
                                Text(
                                    text = editorAiState.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        is EditorAiAssistState.Error -> {
                            Text(
                                text = editorAiState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = kestrel.crimson
                            )
                        }
                    }
                }

                1 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (lastToolProbe != null) {
                            McpTraceCard(trace = lastToolProbe)
                        }
                        mcpTools.forEach { tool ->
                            McpToolDiscoveryRow(
                                tool = tool,
                                onToggle = { onToggleTool(tool.uri) },
                                onProbe = { onProbeTool(tool.uri) }
                            )
                        }
                    }
                }

                2 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 250.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newMemTitle,
                                onValueChange = { newMemTitle = it },
                                placeholder = { Text("Decision title...") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(0.45f)
                                    .testTag("memory_title_input")
                            )
                            OutlinedTextField(
                                value = newMemContent,
                                onValueChange = { newMemContent = it },
                                placeholder = { Text("Rule / context to persist...") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(0.55f)
                                    .testTag("memory_content_input")
                            )
                        }
                        Button(
                            onClick = {
                                if (newMemTitle.isNotBlank() && newMemContent.isNotBlank()) {
                                    onSaveMemory(newMemTitle.trim(), newMemContent.trim(), "ARCHITECTURE")
                                    newMemTitle = ""
                                    newMemContent = ""
                                }
                            },
                            enabled = newMemTitle.isNotBlank() && newMemContent.isNotBlank(),
                            modifier = Modifier.testTag("save_agent_memory_button")
                        ) {
                            Icon(Icons.Rounded.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Persistent Memory")
                        }

                        if (agentMemories.isEmpty()) {
                            Text(
                                text = "No memories persisted for this repository yet. Run any agent or save an architecture rule above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kestrel.textMuted
                            )
                        } else {
                            agentMemories.take(10).forEach { mem ->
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
}

@Composable
fun McpToolDiscoveryRow(
    tool: McpToolDescriptor,
    onToggle: () -> Unit,
    onProbe: () -> Unit
) {
    val kestrel = LocalKestrelColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(kestrel.surfaceDeep)
            .border(
                1.dp,
                if (tool.enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else kestrel.borderSubtle,
                RoundedCornerShape(8.dp)
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tool.uri,
                    style = CodeTextStyle,
                    fontWeight = FontWeight.SemiBold,
                    color = if (tool.enabled) MaterialTheme.colorScheme.primary else kestrel.textDim
                )
                Text(
                    text = tool.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = kestrel.textMuted
                )
            }
            Switch(
                checked = tool.enabled,
                onCheckedChange = { onToggle() },
                modifier = Modifier.testTag("toggle_mcp_tool_${tool.uri}")
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "schema: ${tool.inputSchema}",
                style = MaterialTheme.typography.labelSmall,
                color = kestrel.textDim
            )
            OutlinedButton(
                onClick = onProbe,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.testTag("probe_mcp_tool_${tool.uri}")
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(2.dp))
                Text("Probe")
            }
        }
    }
}

@Composable
fun AgentMemoryRowCard(
    memory: AgentMemoryEntity,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit
) {
    val kestrel = LocalKestrelColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(kestrel.surfaceDeep)
            .border(
                1.dp,
                if (memory.pinned) kestrel.amber.copy(alpha = 0.55f) else kestrel.borderSubtle,
                RoundedCornerShape(8.dp)
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                TelemetryPill(
                    text = memory.memoryType,
                    accentColor = if (memory.pinned) kestrel.amber else kestrel.cyan,
                    containerColor = if (memory.pinned) kestrel.amberContainer else kestrel.cyanContainer
                )
                Text(
                    text = memory.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row {
                IconButton(
                    onClick = onTogglePin,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (memory.pinned) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = if (memory.pinned) "Unpin memory" else "Pin memory",
                        tint = if (memory.pinned) kestrel.amber else kestrel.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete memory",
                        tint = kestrel.textDim,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Text(
            text = memory.content,
            style = MaterialTheme.typography.bodySmall,
            color = kestrel.textMuted,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        if (!memory.fileContext.isNullOrBlank()) {
            Text(
                text = "context: ${memory.fileContext}",
                style = MaterialTheme.typography.labelSmall,
                color = kestrel.textDim
            )
        }
    }
}
