package com.example.data.git

import android.content.Context
import android.util.Log
import com.example.data.local.CachedFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.errors.GitAPIException
import org.eclipse.jgit.lib.ProgressMonitor
import org.eclipse.jgit.transport.RemoteRefUpdate
import org.eclipse.jgit.transport.URIish
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import org.eclipse.jgit.util.FS
import java.io.File

private const val TAG = "GitRemoteSyncManager"

/**
 * Ephemeral in-memory HTTPS credentials for private remote Git operations.
 * Never persisted to disk or Firestore and never logged.
 */
data class GitCredentials(
    val username: String,
    val token: String
)

data class GitCommitSummary(
    val shortSha: String,
    val author: String,
    val message: String,
    val commitTimeSec: Int
)

data class GitRepoStatus(
    val repoId: String,
    val isGitInitialized: Boolean = false,
    val remoteUrl: String = "",
    val currentBranch: String = "main",
    val headShortSha: String = "",
    val headMessage: String = "",
    val modifiedPaths: Set<String> = emptySet(),
    val untrackedPaths: Set<String> = emptySet(),
    val stagedPaths: Set<String> = emptySet(),
    val deletedPaths: Set<String> = emptySet(),
    val localBranches: List<String> = emptyList(),
    val recentCommits: List<GitCommitSummary> = emptyList(),
    val workingDirPath: String = ""
) {
    val dirtyCount: Int
        get() = (modifiedPaths + untrackedPaths + stagedPaths + deletedPaths).size
}

data class GitWorkingTreeFile(
    val relativePath: String,
    val language: String,
    val sizeBytes: Int,
    val content: String
)

data class GitSyncOutcome(
    val success: Boolean,
    val operation: String,
    val summary: String,
    val status: GitRepoStatus? = null,
    val scannedFiles: List<GitWorkingTreeFile> = emptyList()
)

/**
 * Real JGit-backed Git remote synchronization engine for Android.
 * Manages per-repository local `.git` working directories inside app-private storage,
 * performs real HTTPS clone, pull, commit, push, and branch checkout operations,
 * and bridges local filesystem files directly with Kestrel's Room cache & FileTreeNavigator.
 */
class GitRemoteSyncManager(context: Context) {

    private val appContext = context.applicationContext
    private val reposRootDir = File(appContext.filesDir, "kestrel_git_repos").apply { mkdirs() }
    private val gitHomeDir = File(appContext.filesDir, "kestrel_git_home").apply { mkdirs() }

    init {
        configureAndroidGitEnvironment()
    }

    private fun configureAndroidGitEnvironment() {
        try {
            System.setProperty("user.home", gitHomeDir.absolutePath)
            FS.DETECTED.setUserHome(gitHomeDir)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to set custom JGit home directory: ${e.message}")
        }
    }

    private fun safeRepoDir(repoId: String): File {
        val sanitized = repoId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "default_repo" }
        val candidate = File(reposRootDir, sanitized).canonicalFile
        val rootCanonical = reposRootDir.canonicalFile
        require(candidate.path.startsWith(rootCanonical.path)) { "Invalid repository directory path" }
        return candidate
    }

    private fun safeFileInRepo(repoDir: File, relativePath: String): File {
        val cleanRel = relativePath.trim().trimStart('/').replace('\\', '/')
        require(cleanRel.isNotBlank() && !cleanRel.split('/').contains("..")) {
            "Unsafe relative path: $relativePath"
        }
        val target = File(repoDir, cleanRel).canonicalFile
        val rootCanonical = repoDir.canonicalFile
        require(target.path.startsWith(rootCanonical.path + File.separator) || target == rootCanonical) {
            "Path escapes repository working tree: $relativePath"
        }
        return target
    }

    private fun validateRemoteUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        require(trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
            "Remote URL must start with https:// or http://"
        }
        require(!trimmed.contains('\n') && !trimmed.contains('\r') && !trimmed.contains(' ')) {
            "Remote URL contains invalid whitespace characters"
        }
        return trimmed
    }

    private fun toCredentialsProvider(credentials: GitCredentials?): UsernamePasswordCredentialsProvider? {
        if (credentials == null || credentials.token.isBlank()) return null
        val user = credentials.username.trim().ifBlank { "git" }
        return UsernamePasswordCredentialsProvider(user, credentials.token)
    }

    private fun progressMonitor(onProgress: (String) -> Unit): ProgressMonitor =
        object : ProgressMonitor {
            private var currentTask = ""
            private var total = 0
            private var completed = 0

            override fun start(totalTasks: Int) {
                onProgress("Preparing Git transport…")
            }

            override fun beginTask(title: String?, totalWork: Int) {
                currentTask = title.orEmpty().ifBlank { "Syncing" }
                total = totalWork
                completed = 0
                onProgress("$currentTask…")
            }

            override fun update(completedWork: Int) {
                completed += completedWork
                if (total > 0) {
                    val pct = ((completed.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 100)
                    onProgress("$currentTask ($pct%)")
                }
            }

            override fun endTask() = Unit
            override fun isCancelled(): Boolean = false
        }

    fun isClonedLocally(repoId: String): Boolean {
        val dir = safeRepoDir(repoId)
        return File(dir, ".git").exists()
    }

    /**
     * Clones a remote Git repository over HTTPS into local storage and scans its working tree.
     */
    suspend fun cloneRemote(
        repoId: String,
        remoteUrl: String,
        branch: String = "",
        credentials: GitCredentials? = null,
        onProgress: (String) -> Unit = {}
    ): GitSyncOutcome = withContext(Dispatchers.IO) {
        try {
            val validUrl = validateRemoteUrl(remoteUrl)
            val targetDir = safeRepoDir(repoId)
            if (targetDir.exists()) {
                targetDir.deleteRecursively()
            }
            targetDir.mkdirs()

            onProgress("Cloning $validUrl…")
            val cloneCmd = Git.cloneRepository()
                .setURI(validUrl)
                .setDirectory(targetDir)
                .setTimeout(30)
                .setProgressMonitor(progressMonitor(onProgress))

            if (branch.isNotBlank()) {
                cloneCmd.setBranch(branch.trim())
            }
            toCredentialsProvider(credentials)?.let { cloneCmd.setCredentialsProvider(it) }

            cloneCmd.call().use { git ->
                onProgress("Scanning cloned working tree…")
                val status = readStatusInternal(repoId, targetDir, git)
                val files = scanWorkingTreeFiles(targetDir)
                GitSyncOutcome(
                    success = true,
                    operation = "CLONE",
                    summary = "Cloned ${status.currentBranch} @ ${status.headShortSha.ifBlank { "HEAD" }} (${files.size} files)",
                    status = status,
                    scannedFiles = files
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "JGit clone failed", e)
            GitSyncOutcome(
                success = false,
                operation = "CLONE",
                summary = friendlyGitError(e, "Clone failed")
            )
        }
    }

    /**
     * Initializes a real local `.git` repository for an existing Kestrel workspace,
     * materializes cached files onto disk, sets `origin` remote URL if supplied,
     * and creates an initial commit so pull/push/branching work immediately.
     */
    suspend fun initLocalRepoFromCache(
        repoId: String,
        remoteUrl: String,
        defaultBranch: String,
        existingFiles: List<CachedFileEntity>,
        authorName: String,
        authorEmail: String
    ): GitSyncOutcome = withContext(Dispatchers.IO) {
        try {
            val dir = safeRepoDir(repoId)
            dir.mkdirs()
            val git = if (File(dir, ".git").exists()) {
                Git.open(dir)
            } else {
                Git.init()
                    .setDirectory(dir)
                    .setInitialBranch(defaultBranch.ifBlank { "main" })
                    .call()
            }

            git.use { g ->
                // Materialize all non-blank cached files into the local working directory
                existingFiles.filter { it.content.isNotBlank() }.forEach { entity ->
                    val dest = safeFileInRepo(dir, entity.path)
                    dest.parentFile?.mkdirs()
                    dest.writeText(entity.content, Charsets.UTF_8)
                }

                // Configure origin remote if user provided a valid HTTPS URL
                val trimmedRemote = remoteUrl.trim()
                if (trimmedRemote.startsWith("https://") || trimmedRemote.startsWith("http://")) {
                    val existingRemote = g.repository.config.getString("remote", "origin", "url")
                    if (existingRemote.isNullOrBlank()) {
                        g.remoteAdd().setName("origin").setUri(URIish(trimmedRemote)).call()
                    } else {
                        g.remoteSetUrl().setRemoteName("origin").setRemoteUri(URIish(trimmedRemote)).call()
                    }
                }

                // Create initial commit if HEAD does not exist yet and there are files
                val hasHead = g.repository.resolve("HEAD") != null
                if (!hasHead && existingFiles.any { it.content.isNotBlank() }) {
                    g.add().addFilepattern(".").call()
                    g.commit()
                        .setMessage("Initial Kestrel workspace snapshot")
                        .setAuthor(authorName.ifBlank { "Kestrel Developer" }, authorEmail.ifBlank { "dev@kestrel.local" })
                        .setCommitter(authorName.ifBlank { "Kestrel Developer" }, authorEmail.ifBlank { "dev@kestrel.local" })
                        .call()
                }

                val status = readStatusInternal(repoId, dir, g)
                val files = scanWorkingTreeFiles(dir)
                GitSyncOutcome(
                    success = true,
                    operation = "INIT",
                    summary = "Local Git working tree ready on '${status.currentBranch}' (${files.size} files)",
                    status = status,
                    scannedFiles = files
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "JGit init failed", e)
            GitSyncOutcome(
                success = false,
                operation = "INIT",
                summary = friendlyGitError(e, "Git initialization failed")
            )
        }
    }

    /**
     * Writes an edited or newly created workspace file to the local Git working tree on disk
     * if this repository has been cloned or initialized with JGit.
     */
    suspend fun mirrorFileToWorkingTree(
        repoId: String,
        relativePath: String,
        content: String
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val dir = safeRepoDir(repoId)
            if (!File(dir, ".git").exists()) return@withContext false
            val target = safeFileInRepo(dir, relativePath)
            target.parentFile?.mkdirs()
            target.writeText(content, Charsets.UTF_8)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Mirroring $relativePath to Git working tree failed: ${e.message}")
            false
        }
    }

    /**
     * Mirrors a batch of scaffolded files into the local Git working tree if initialized.
     */
    suspend fun mirrorFilesToWorkingTree(
        repoId: String,
        files: List<CachedFileEntity>
    ): Int = withContext(Dispatchers.IO) {
        val dir = safeRepoDir(repoId)
        if (!File(dir, ".git").exists()) return@withContext 0
        var written = 0
        files.forEach { entity ->
            try {
                val target = safeFileInRepo(dir, entity.path)
                target.parentFile?.mkdirs()
                target.writeText(entity.content, Charsets.UTF_8)
                written++
            } catch (_: Exception) {
                // Skip invalid paths safely
            }
        }
        written
    }

    /**
     * Inspects local Git working tree status, branches, HEAD SHA, and recent commits.
     */
    suspend fun inspectStatus(repoId: String): GitRepoStatus = withContext(Dispatchers.IO) {
        val dir = safeRepoDir(repoId)
        if (!File(dir, ".git").exists()) {
            return@withContext GitRepoStatus(
                repoId = repoId,
                isGitInitialized = false,
                workingDirPath = dir.absolutePath
            )
        }
        try {
            Git.open(dir).use { git ->
                readStatusInternal(repoId, dir, git)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Status inspection failed for $repoId: ${e.message}")
            GitRepoStatus(repoId = repoId, isGitInitialized = false, workingDirPath = dir.absolutePath)
        }
    }

    /**
     * Pulls remote commits from `origin` into the local working tree and re-scans updated files.
     */
    suspend fun pullRemote(
        repoId: String,
        credentials: GitCredentials? = null,
        onProgress: (String) -> Unit = {}
    ): GitSyncOutcome = withContext(Dispatchers.IO) {
        val dir = safeRepoDir(repoId)
        if (!File(dir, ".git").exists()) {
            return@withContext GitSyncOutcome(
                success = false,
                operation = "PULL",
                summary = "Repository is not cloned or initialized locally with Git yet."
            )
        }
        try {
            Git.open(dir).use { git ->
                val remoteUrl = git.repository.config.getString("remote", "origin", "url")
                if (remoteUrl.isNullOrBlank()) {
                    return@withContext GitSyncOutcome(
                        success = false,
                        operation = "PULL",
                        summary = "No 'origin' remote URL configured for this repository."
                    )
                }
                onProgress("Pulling from origin…")
                val pullCmd = git.pull()
                    .setRemote("origin")
                    .setTimeout(30)
                    .setProgressMonitor(progressMonitor(onProgress))
                toCredentialsProvider(credentials)?.let { pullCmd.setCredentialsProvider(it) }

                val pullResult = pullCmd.call()
                val mergeStatus = pullResult.mergeResult?.mergeStatus?.name ?: "UP_TO_DATE"
                val status = readStatusInternal(repoId, dir, git)
                val files = scanWorkingTreeFiles(dir)
                GitSyncOutcome(
                    success = pullResult.isSuccessful,
                    operation = "PULL",
                    summary = if (pullResult.isSuccessful) {
                        "Pull complete ($mergeStatus) • HEAD ${status.headShortSha} (${files.size} files synced)"
                    } else {
                        "Pull finished with status: $mergeStatus"
                    },
                    status = status,
                    scannedFiles = files
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "JGit pull failed", e)
            GitSyncOutcome(
                success = false,
                operation = "PULL",
                summary = friendlyGitError(e, "Git pull failed")
            )
        }
    }

    /**
     * Stages local working-tree changes, creates a Git commit, and optionally pushes to `origin`.
     */
    suspend fun commitAndPush(
        repoId: String,
        commitMessage: String,
        authorName: String,
        authorEmail: String,
        remoteUrlOverride: String = "",
        credentials: GitCredentials? = null,
        pushAfterCommit: Boolean = true,
        onProgress: (String) -> Unit = {}
    ): GitSyncOutcome = withContext(Dispatchers.IO) {
        val dir = safeRepoDir(repoId)
        if (!File(dir, ".git").exists()) {
            return@withContext GitSyncOutcome(
                success = false,
                operation = if (pushAfterCommit) "PUSH" else "COMMIT",
                summary = "Initialize or clone this repository locally before committing."
            )
        }
        try {
            Git.open(dir).use { git ->
                val cleanOverride = remoteUrlOverride.trim()
                if (cleanOverride.isNotBlank()) {
                    val validUrl = validateRemoteUrl(cleanOverride)
                    val existing = git.repository.config.getString("remote", "origin", "url")
                    if (existing.isNullOrBlank()) {
                        git.remoteAdd().setName("origin").setUri(URIish(validUrl)).call()
                    } else {
                        git.remoteSetUrl().setRemoteName("origin").setRemoteUri(URIish(validUrl)).call()
                    }
                }

                onProgress("Staging local working tree changes…")
                val preStatus = git.status().call()
                var committedSha: String? = null

                if (!preStatus.isClean) {
                    git.add().addFilepattern(".").call()
                    git.add().setUpdate(true).addFilepattern(".").call()
                    val msg = commitMessage.trim().ifBlank { "Update files from Kestrel Forge" }
                    val revCommit = git.commit()
                        .setMessage(msg)
                        .setAuthor(authorName.ifBlank { "Kestrel Developer" }, authorEmail.ifBlank { "dev@kestrel.local" })
                        .setCommitter(authorName.ifBlank { "Kestrel Developer" }, authorEmail.ifBlank { "dev@kestrel.local" })
                        .call()
                    committedSha = revCommit.id.abbreviate(7).name()
                }

                if (!pushAfterCommit) {
                    val status = readStatusInternal(repoId, dir, git)
                    val msg = if (committedSha != null) {
                        "Committed $committedSha locally on '${status.currentBranch}'"
                    } else {
                        "Working tree clean — nothing new to commit"
                    }
                    return@withContext GitSyncOutcome(
                        success = true,
                        operation = "COMMIT",
                        summary = msg,
                        status = status
                    )
                }

                val configuredRemote = git.repository.config.getString("remote", "origin", "url")
                if (configuredRemote.isNullOrBlank()) {
                    val status = readStatusInternal(repoId, dir, git)
                    return@withContext GitSyncOutcome(
                        success = false,
                        operation = "PUSH",
                        summary = "Committed locally${committedSha?.let { " ($it)" }.orEmpty()}, but no 'origin' HTTPS URL is set to push.",
                        status = status
                    )
                }

                onProgress("Pushing '${git.repository.branch}' to origin…")
                val pushCmd = git.push()
                    .setRemote("origin")
                    .setTimeout(30)
                    .setProgressMonitor(progressMonitor(onProgress))
                toCredentialsProvider(credentials)?.let { pushCmd.setCredentialsProvider(it) }

                val results = pushCmd.call()
                val updates = results.flatMap { it.remoteUpdates }
                val rejected = updates.firstOrNull {
                    it.status != RemoteRefUpdate.Status.OK && it.status != RemoteRefUpdate.Status.UP_TO_DATE
                }
                val status = readStatusInternal(repoId, dir, git)

                if (rejected != null) {
                    GitSyncOutcome(
                        success = false,
                        operation = "PUSH",
                        summary = "Push rejected (${rejected.status.name}): ${rejected.message.orEmpty().ifBlank { "Pull latest changes or check write permissions." }}",
                        status = status
                    )
                } else {
                    val pushSummary = if (updates.all { it.status == RemoteRefUpdate.Status.UP_TO_DATE }) {
                        "Remote 'origin' is already up to date (${status.headShortSha})"
                    } else {
                        "Pushed ${committedSha ?: status.headShortSha} to origin/${status.currentBranch}"
                    }
                    GitSyncOutcome(
                        success = true,
                        operation = "PUSH",
                        summary = pushSummary,
                        status = status
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "JGit commit/push failed", e)
            GitSyncOutcome(
                success = false,
                operation = if (pushAfterCommit) "PUSH" else "COMMIT",
                summary = friendlyGitError(e, "Git push failed")
            )
        }
    }

    /**
     * Switches to an existing local Git branch or creates a new branch at HEAD,
     * then re-scans the working tree to refresh Kestrel's file navigator.
     */
    suspend fun checkoutBranch(
        repoId: String,
        branchName: String,
        createNew: Boolean
    ): GitSyncOutcome = withContext(Dispatchers.IO) {
        val cleanBranch = branchName.trim().replace(" ", "-")
        if (cleanBranch.isBlank()) {
            return@withContext GitSyncOutcome(false, "CHECKOUT", "Branch name cannot be empty")
        }
        val dir = safeRepoDir(repoId)
        if (!File(dir, ".git").exists()) {
            return@withContext GitSyncOutcome(false, "CHECKOUT", "Repository is not Git-initialized yet.")
        }
        try {
            Git.open(dir).use { git ->
                git.checkout()
                    .setName(cleanBranch)
                    .setCreateBranch(createNew)
                    .call()
                val status = readStatusInternal(repoId, dir, git)
                val files = scanWorkingTreeFiles(dir)
                GitSyncOutcome(
                    success = true,
                    operation = "CHECKOUT",
                    summary = "Switched to branch '${status.currentBranch}' (${files.size} files)",
                    status = status,
                    scannedFiles = files
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "JGit checkout failed", e)
            GitSyncOutcome(
                success = false,
                operation = "CHECKOUT",
                summary = friendlyGitError(e, "Branch checkout failed")
            )
        }
    }

    private fun readStatusInternal(repoId: String, dir: File, git: Git): GitRepoStatus {
        val status = git.status().call()
        val remoteUrl = git.repository.config.getString("remote", "origin", "url").orEmpty()
        val branch = git.repository.branch.orEmpty().ifBlank { "main" }
        val branches = runCatching {
            git.branchList().call().map { it.name.removePrefix("refs/heads/") }
        }.getOrDefault(listOf(branch))

        val commits = runCatching {
            if (git.repository.resolve("HEAD") != null) {
                git.log().setMaxCount(6).call().map { c ->
                    GitCommitSummary(
                        shortSha = c.id.abbreviate(7).name(),
                        author = c.authorIdent?.name.orEmpty().ifBlank { "Author" },
                        message = c.shortMessage.orEmpty(),
                        commitTimeSec = c.commitTime
                    )
                }
            } else emptyList()
        }.getOrDefault(emptyList())

        val head = commits.firstOrNull()
        return GitRepoStatus(
            repoId = repoId,
            isGitInitialized = true,
            remoteUrl = remoteUrl,
            currentBranch = branch,
            headShortSha = head?.shortSha.orEmpty(),
            headMessage = head?.message.orEmpty(),
            modifiedPaths = status.modified.toSet(),
            untrackedPaths = status.untracked.toSet(),
            stagedPaths = (status.added + status.changed).toSet(),
            deletedPaths = (status.removed + status.missing).toSet(),
            localBranches = branches,
            recentCommits = commits,
            workingDirPath = dir.absolutePath
        )
    }

    private fun scanWorkingTreeFiles(repoDir: File): List<GitWorkingTreeFile> {
        val results = mutableListOf<GitWorkingTreeFile>()
        val rootPath = repoDir.canonicalFile.path
        val maxFileBytes = 256 * 1024 // 256 KiB cap per text file for responsive editor loading
        val maxFiles = 260

        fun walk(current: File) {
            if (results.size >= maxFiles) return
            val children = current.listFiles()?.sortedBy { it.name.lowercase() } ?: return
            for (child in children) {
                if (results.size >= maxFiles) break
                if (child.name == ".git" || child.name == "node_modules" || child.name == "build" || child.name == ".gradle") {
                    continue
                }
                if (child.isDirectory) {
                    walk(child)
                } else if (child.isFile) {
                    val length = child.length().toInt()
                    val relPath = child.canonicalFile.path
                        .removePrefix(rootPath)
                        .trimStart(File.separatorChar)
                        .replace(File.separatorChar, '/')
                    if (relPath.isBlank()) continue

                    val ext = relPath.substringAfterLast('.', "txt").lowercase()
                    val content = if (length in 0..maxFileBytes && !isLikelyBinary(child)) {
                        runCatching { child.readText(Charsets.UTF_8) }.getOrDefault("")
                    } else {
                        "// Binary or large file (${length} bytes) tracked in local Git working tree: $relPath"
                    }
                    results.add(
                        GitWorkingTreeFile(
                            relativePath = relPath,
                            language = ext,
                            sizeBytes = length,
                            content = content
                        )
                    )
                }
            }
        }

        walk(repoDir)
        return results
    }

    private fun isLikelyBinary(file: File): Boolean {
        val binaryExts = setOf("png", "jpg", "jpeg", "gif", "webp", "ico", "pdf", "zip", "jar", "apk", "so", "class", "ttf", "otf", "woff", "woff2", "mp4", "mp3", "exe", "bin")
        val ext = file.extension.lowercase()
        if (ext in binaryExts) return true
        return runCatching {
            file.inputStream().use { input ->
                val sample = ByteArray(512)
                val read = input.read(sample)
                if (read <= 0) return@use false
                sample.take(read).any { it == 0.toByte() }
            }
        }.getOrDefault(false)
    }

    private fun friendlyGitError(e: Exception, fallback: String): String {
        val raw = e.localizedMessage.orEmpty()
        return when {
            raw.contains("not authorized", ignoreCase = true) ||
                raw.contains("Authentication is required", ignoreCase = true) ||
                raw.contains("401", ignoreCase = true) ||
                raw.contains("403", ignoreCase = true) ->
                "Authentication required: provide a GitHub/Git Personal Access Token with repository access."
            raw.contains("not found", ignoreCase = true) || raw.contains("404") ->
                "Remote repository or branch not found. Verify the HTTPS URL and branch name."
            e is GitAPIException && raw.isNotBlank() -> raw
            raw.isNotBlank() -> raw
            else -> fallback
        }
    }
}
