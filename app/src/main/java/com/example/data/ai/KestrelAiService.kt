package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.cloud.AgentPersona
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "KestrelAiService"

data class McpToolTrace(
    val toolName: String,
    val argumentsJson: String,
    val resultSummary: String,
    val latencyMs: Int
)

data class ProposedStackedDiff(
    val title: String,
    val summary: String,
    val layerTag: String,
    val branchName: String,
    val rawPatch: String
)

class KestrelAiService {
    // Lazy initialization prevents Firebase.ai evaluation before App Check configures in MainActivity.
    private val primaryModel by lazy {
        Firebase.ai.generativeModel(modelName = "gemini-3.8-flash")
    }

    private val fastClassifierModel by lazy {
        Firebase.ai.generativeModel(modelName = "gemini-3.5-flash-lite")
    }

    private val stackedDiffProposalSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short diff title e.g. D204: Add rate limiter middleware"),
            "summary" to Schema.string(description = "Concise engineering summary of the change"),
            "layerTag" to Schema.enumeration(
                values = listOf("DATA_MODEL", "API_LAYER", "UI_LAYER", "INFRA", "SECURITY"),
                description = "Architectural layer of this stacked diff"
            ),
            "branchName" to Schema.string(description = "Clean git branch name like kestrel/add-cache"),
            "rawPatch" to Schema.string(description = "Unified diff patch showing realistic code additions (+) and removals (-)")
        )
    )

    private val structuredDiffModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = stackedDiffProposalSchema
            }
        )
    }

    fun streamAgentResponse(
        persona: AgentPersona,
        userPrompt: String,
        workspaceContext: String
    ): Flow<String> = flow {
        val systemPreamble = when (persona) {
            AgentPersona.MCP_AGENT ->
                "You are Kestrel MCP Agent, an autonomous coding agent connected to a live repository MCP server. " +
                    "Use the provided MCP tool outputs, symbol index, and stack state to deliver concrete, actionable engineering answers."
            AgentPersona.AST_REVIEWER ->
                "You are Kestrel AST Code Reviewer. Analyze structural code diffs, ignore formatting noise, " +
                    "and pinpoint race conditions, type safety issues, edge cases, and crisp refactors."
            AgentPersona.ARCHITECT ->
                "You are Kestrel Principal Architect. Map module boundaries, evaluate trade-offs, and recommend clean stacked-diff decompositions (Data Model -> API -> UI)."
            AgentPersona.SECURITY_AUDITOR ->
                "You are Kestrel Security Auditor. Inspect authentication, zero-trust boundaries, input validation, binary lock safety, and sandbox isolation."
        }

        val fullPrompt = buildString {
            appendLine(systemPreamble)
            appendLine()
            appendLine("=== LIVE REPOSITORY & MCP CONTEXT ===")
            appendLine(workspaceContext.take(12000))
            appendLine()
            appendLine("=== DEVELOPER REQUEST ===")
            appendLine(userPrompt)
            appendLine()
            appendLine("Respond concisely with crisp engineering headings and concrete code or file references where relevant.")
        }

        val accumulated = StringBuilder()
        withTimeout(60_000L) {
            primaryModel.generateContentStream(fullPrompt).collect { chunk ->
                val piece = chunk.text.orEmpty()
                if (piece.isNotEmpty()) {
                    accumulated.append(piece)
                    emit(accumulated.toString())
                }
            }
        }
        if (accumulated.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }
    }

    suspend fun reviewStackedDiff(
        diffTitle: String,
        layerTag: String,
        touchedSymbols: List<String>,
        structuralPatch: String
    ): Result<String> {
        return try {
            val prompt = buildString {
                appendLine("Perform a concise, high-signal AST code review for this stacked diff.")
                appendLine("Title: $diffTitle | Layer: $layerTag")
                appendLine("Touched symbols: ${touchedSymbols.joinToString(", ").ifEmpty { "None detected" }}")
                appendLine("Structural diff (formatting noise removed):")
                appendLine(structuralPatch.take(8000))
                appendLine()
                appendLine("Output 3 compact bullet points: (1) Risk/Bug check, (2) Architectural fit, (3) Merge readiness verdict.")
            }
            val response = withTimeout(60_000L) {
                fastClassifierModel.generateContent(prompt)
            }
            val text = response.text?.trim()
            if (text.isNullOrBlank()) {
                Result.failure(IllegalStateException("Model returned an empty AST review."))
            } else {
                Result.success(text)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AST review timed out", e)
            Result.failure(IllegalStateException("AI review timed out after 60 seconds. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AST review failed", e)
            Result.failure(e)
        }
    }

    suspend fun generateStructuredStackedDiff(
        goalPrompt: String,
        repoName: String,
        contextSummary: String
    ): Result<ProposedStackedDiff> {
        return try {
            val prompt = buildString {
                appendLine("Generate a clean, small, reviewable stacked diff for repository $repoName.")
                appendLine("Context: ${contextSummary.take(4000)}")
                appendLine("Goal: $goalPrompt")
                appendLine("Make rawPatch a crisp unified diff (15-30 lines) starting with 'diff --git' and '@@' headers.")
            }
            val response = withTimeout(60_000L) {
                structuredDiffModel.generateContent(prompt)
            }
            val jsonText = response.text ?: throw IllegalStateException("Empty structured diff response.")
            val json = JSONObject(jsonText)
            Result.success(
                ProposedStackedDiff(
                    title = json.optString("title", "D201: AI-Proposed Change"),
                    summary = json.optString("summary", goalPrompt),
                    layerTag = json.optString("layerTag", "API_LAYER"),
                    branchName = json.optString("branchName", "kestrel/ai-proposal"),
                    rawPatch = json.optString("rawPatch", "+// Generated diff")
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Structured diff generation timed out", e)
            Result.failure(IllegalStateException("Diff proposal timed out after 60 seconds."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Structured diff generation failed", e)
            Result.failure(e)
        }
    }

    suspend fun inspectVisualAsset(
        fileName: String,
        totalBytes: Int,
        chunkCount: Int,
        dedupSavedBytes: Int,
        bitmap: Bitmap?
    ): Result<String> {
        return try {
            val promptText = buildString {
                appendLine("Inspect this repository binary/visual asset ingested into Kestrel's CDC Asset Vault.")
                appendLine("File: $fileName | Size: $totalBytes bytes | CDC Chunks: $chunkCount | Dedup saved: $dedupSavedBytes bytes.")
                appendLine("Provide a crisp 3-bullet engineering inspection: visual/asset summary, mobile/web optimization advice, and versioning/locking recommendation.")
            }
            val response = withTimeout(60_000L) {
                if (bitmap != null) {
                    primaryModel.generateContent(
                        content {
                            image(bitmap)
                            text(promptText)
                        }
                    )
                } else {
                    primaryModel.generateContent(promptText)
                }
            }
            val text = response.text?.trim()
            if (text.isNullOrBlank()) {
                Result.failure(IllegalStateException("Empty asset inspection output."))
            } else {
                Result.success(text)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Asset inspection timed out", e)
            Result.failure(IllegalStateException("AI asset inspection timed out after 60 seconds."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Asset inspection failed", e)
            Result.failure(e)
        }
    }

    suspend fun runPreviewSmokeAnalysis(
        diffTitle: String,
        branchName: String,
        patchSnippet: String
    ): Result<String> {
        return try {
            val prompt = buildString {
                appendLine("You are Kestrel's Firecracker Ephemeral Preview Verifier.")
                appendLine("Diff: $diffTitle (branch: $branchName)")
                appendLine("Patch:\n${patchSnippet.take(4000)}")
                appendLine("Provide a concise 3-item live preview verification checklist: API/contract check, UI/state behavior check, and rollback/migration safety.")
            }
            val response = withTimeout(60_000L) {
                fastClassifierModel.generateContent(prompt)
            }
            val text = response.text?.trim()
            if (text.isNullOrBlank()) {
                Result.failure(IllegalStateException("Empty preview verification output."))
            } else {
                Result.success(text)
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Preview verification timed out."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Preview verification failed", e)
            Result.failure(e)
        }
    }
}
