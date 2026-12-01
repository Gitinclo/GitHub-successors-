package com.example.ui.components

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Commit
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.cloud.RepositoryDoc
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.LocalKestrelColors
import com.example.viewmodel.GitSyncUiState

/**
 * Interactive JGit Remote Synchronization Card showing working tree status,
 * current branch, HEAD commit SHA, modified/untracked counts, and one-tap
 * Clone / Init / Pull / Commit & Push / Branch Switch controls.
 */
@Composable
fun GitRemoteSyncCard(
    activeRepo: RepositoryDoc,
    gitSyncState: GitSyncUiState,
    onInitLocalGit: () -> Unit,
    onOpenCloneDialog: () -> Unit,
    onPullRemote: () -> Unit,
    onOpenCommitPushDialog: () -> Unit,
    onOpenBranchDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kestrel = LocalKestrelColors.current
    val status = gitSyncState.status
    val isGitReady = status?.isGitInitialized == true && status.repoId == activeRepo.id
    var showRecentCommits by remember { mutableStateOf(false) }

    ObsidianCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("git_remote_sync_card"),
        borderColor = if (isGitReady) {
            if ((status?.dirtyCount ?: 0) > 0) kestrel.amber.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
        } else {
            kestrel.borderSubtle
        }
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = if (isGitReady) MaterialTheme.colorScheme.primary else kestrel.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "JGIT REMOTE SYNC LAYER",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (isGitReady && status != null) {
                                status.remoteUrl.ifBlank { "Local .git initialized (no origin set)" }
                            } else {
                                "Initialize .git or clone remote HTTPS repo to enable pull/push"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = kestrel.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (isGitReady && status != null && status.recentCommits.isNotEmpty()) {
                    IconButton(
                        onClick = { showRecentCommits = !showRecentCommits },
                        modifier = Modifier.testTag("toggle_git_log_button")
                    ) {
                        Icon(
                            imageVector = if (showRecentCommits) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "Toggle recent commits",
                            tint = kestrel.textMuted
                        )
                    }
                }
            }

            if (isGitReady && status != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TelemetryPill(
                        text = "branch:${status.currentBranch}",
                        accentColor = kestrel.cyan,
                        containerColor = kestrel.cyanContainer,
                        icon = Icons.Rounded.AccountTree
                    )
                    if (status.headShortSha.isNotBlank()) {
                        TelemetryPill(
                            text = "HEAD ${status.headShortSha}",
                            accentColor = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    }
                    TelemetryPill(
                        text = if (status.dirtyCount == 0) "CLEAN TREE" else "${status.dirtyCount} pending",
                        accentColor = if (status.dirtyCount == 0) kestrel.emerald else kestrel.amber,
                        containerColor = if (status.dirtyCount == 0) kestrel.emeraldContainer else kestrel.amberContainer
                    )
                }
            }

            if (gitSyncState.isBusy) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = gitSyncState.progressText ?: "Running ${gitSyncState.activeOperation ?: "Git"}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (!gitSyncState.lastError.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(kestrel.crimsonContainer)
                        .border(1.dp, kestrel.crimson.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = gitSyncState.lastError,
                        style = MaterialTheme.typography.labelSmall,
                        color = kestrel.crimson
                    )
                }
            } else if (!gitSyncState.lastResultMessage.isNullOrBlank()) {
                Text(
                    text = gitSyncState.lastResultMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = kestrel.emerald
                )
            }

            // Action strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isGitReady) {
                    Button(
                        onClick = onInitLocalGit,
                        enabled = !gitSyncState.isBusy,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("git_init_local_button")
                    ) {
                        Icon(Icons.Rounded.Commit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Init Local .git")
                    }
                    OutlinedButton(
                        onClick = onOpenCloneDialog,
                        enabled = !gitSyncState.isBusy,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("git_clone_remote_button")
                    ) {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clone Remote")
                    }
                } else {
                    OutlinedButton(
                        onClick = onPullRemote,
                        enabled = !gitSyncState.isBusy,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("git_pull_button")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Pull")
                    }
                    Button(
                        onClick = onOpenCommitPushDialog,
                        enabled = !gitSyncState.isBusy,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("git_commit_push_button")
                    ) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if ((status?.dirtyCount ?: 0) > 0) "Commit & Push (${status?.dirtyCount})" else "Push")
                    }
                    OutlinedButton(
                        onClick = onOpenBranchDialog,
                        enabled = !gitSyncState.isBusy,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("git_branch_button")
                    ) {
                        Icon(Icons.Rounded.AccountTree, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Branch")
                    }
                }
            }

            // Recent local JGit commits log
            AnimatedVisibility(visible = showRecentCommits && isGitReady && !status?.recentCommits.isNullOrEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(kestrel.surfaceDeep)
                        .border(1.dp, kestrel.borderSubtle, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.History, contentDescription = null, tint = kestrel.cyan, modifier = Modifier.size(15.dp))
                        Text("RECENT LOCAL GIT LOG", style = MaterialTheme.typography.labelSmall, color = kestrel.cyan)
                    }
                    status?.recentCommits.orEmpty().forEach { commit ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = commit.shortSha,
                                style = CodeTextStyle,
                                fontWeight = FontWeight.Bold,
                                color = kestrel.amber
                            )
                            Text(
                                text = commit.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CloneGitRemoteDialog(
    onDismiss: () -> Unit,
    onClone: (remoteUrl: String, branch: String, username: String, token: String) -> Unit
) {
    val kestrel = LocalKestrelColors.current
    var remoteUrl by remember { mutableStateOf("https://github.com/octocat/Hello-World.git") }
    var branch by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var showAuth by remember { mutableStateOf(false) }

    val quickRemotes = listOf(
        "https://github.com/octocat/Hello-World.git",
        "https://github.com/octocat/Spoon-Knife.git"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Clone Remote Git Repository (JGit)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Clones a real Git repository over HTTPS into local storage and mounts its working tree into Kestrel's File Explorer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = kestrel.textMuted
                )
                OutlinedTextField(
                    value = remoteUrl,
                    onValueChange = { remoteUrl = it },
                    label = { Text("HTTPS Git Remote URL") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("jgit_clone_url_input")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickRemotes.forEach { preset ->
                        FilterChip(
                            selected = remoteUrl == preset,
                            onClick = { remoteUrl = preset },
                            label = { Text(preset.substringAfterLast("github.com/").removeSuffix(".git")) }
                        )
                    }
                }
                OutlinedTextField(
                    value = branch,
                    onValueChange = { branch = it },
                    label = { Text("Branch (optional, defaults to remote HEAD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = showAuth,
                        onCheckedChange = { showAuth = it },
                        modifier = Modifier.testTag("jgit_clone_auth_checkbox")
                    )
                    Text(
                        text = "Private repo credentials (session memory only)",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                AnimatedVisibility(visible = showAuth) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Git Username") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it },
                            label = { Text("Personal Access Token (PAT)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onClone(remoteUrl.trim(), branch.trim(), username.trim(), token.trim()) },
                enabled = remoteUrl.trim().startsWith("http"),
                modifier = Modifier.testTag("confirm_jgit_clone_button")
            ) {
                Text("Clone Now")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun GitCommitPushDialog(
    currentBranch: String,
    existingRemoteUrl: String,
    dirtyCount: Int,
    onDismiss: () -> Unit,
    onExecute: (commitMessage: String, remoteUrlOverride: String, username: String, token: String, pushToRemote: Boolean) -> Unit
) {
    val kestrel = LocalKestrelColors.current
    var commitMessage by remember { mutableStateOf("Update workspace files from Kestrel") }
    var remoteUrl by remember { mutableStateOf(existingRemoteUrl) }
    var pushToRemote by remember { mutableStateOf(existingRemoteUrl.startsWith("http")) }
    var username by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Git Commit & Push ($currentBranch)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (dirtyCount > 0) {
                        "$dirtyCount local file change(s) ready to stage and commit."
                    } else {
                        "Working tree is clean. You can still push existing local commits to origin."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = kestrel.textMuted
                )
                OutlinedTextField(
                    value = commitMessage,
                    onValueChange = { commitMessage = it },
                    label = { Text("Commit Message") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("jgit_commit_message_input")
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = pushToRemote,
                        onCheckedChange = { pushToRemote = it },
                        modifier = Modifier.testTag("jgit_push_after_commit_checkbox")
                    )
                    Text("Push commits to remote 'origin'", style = MaterialTheme.typography.bodySmall)
                }
                AnimatedVisibility(visible = pushToRemote) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = remoteUrl,
                            onValueChange = { remoteUrl = it },
                            label = { Text("Origin HTTPS URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Git Username (for HTTPS push)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it },
                            label = { Text("Personal Access Token (PAT)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("jgit_push_pat_input")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onExecute(
                        commitMessage.trim(),
                        remoteUrl.trim(),
                        username.trim(),
                        token.trim(),
                        pushToRemote
                    )
                },
                enabled = commitMessage.isNotBlank() && (!pushToRemote || remoteUrl.trim().startsWith("http")),
                modifier = Modifier.testTag("confirm_jgit_commit_push_button")
            ) {
                Text(if (pushToRemote) "Commit & Push" else "Commit Local")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun GitBranchDialog(
    currentBranch: String,
    localBranches: List<String>,
    onDismiss: () -> Unit,
    onCheckout: (branchName: String, createNew: Boolean) -> Unit
) {
    var newBranchName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Local Git Branches") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Switch between local branches or create a new branch from HEAD ($currentBranch).",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalKestrelColors.current.textMuted
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    localBranches.forEach { b ->
                        FilterChip(
                            selected = b == currentBranch,
                            onClick = {
                                if (b != currentBranch) onCheckout(b, false)
                            },
                            label = { Text(b) }
                        )
                    }
                }
                OutlinedTextField(
                    value = newBranchName,
                    onValueChange = { newBranchName = it },
                    label = { Text("Create & Checkout New Branch") },
                    placeholder = { Text("feat/ast-refactor") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("jgit_new_branch_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCheckout(newBranchName.trim(), true) },
                enabled = newBranchName.isNotBlank(),
                modifier = Modifier.testTag("confirm_jgit_create_branch_button")
            ) {
                Text("Create & Switch")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
