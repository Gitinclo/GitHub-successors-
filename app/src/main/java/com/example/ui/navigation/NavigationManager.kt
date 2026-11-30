package com.example.ui.navigation

import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController

/**
 * Canonical Jetpack Navigation Compose route definitions for the Kestrel AI Code Forge.
 */
object KestrelRoutes {
    const val STACKS = "stacks"
    const val REPOS = "repos"

    const val CODE_EDITOR_BASE = "code_editor"
    const val ARG_FILE_KEY = "fileKey"
    const val CODE_EDITOR = "$CODE_EDITOR_BASE?$ARG_FILE_KEY={$ARG_FILE_KEY}"

    const val DIFF_VIEWER_BASE = "diff_viewer"
    const val ARG_DIFF_ID = "diffId"
    const val DIFF_VIEWER = "$DIFF_VIEWER_BASE?$ARG_DIFF_ID={$ARG_DIFF_ID}"

    const val PREVIEW_CONSOLE_BASE = "preview_console"
    const val PREVIEW_CONSOLE = "$PREVIEW_CONSOLE_BASE?$ARG_DIFF_ID={$ARG_DIFF_ID}"

    const val AGENTS = "agents"
    const val VAULT = "vault"

    fun codeEditorRoute(fileKey: String? = null): String {
        val clean = fileKey?.takeIf { it.isNotBlank() } ?: return CODE_EDITOR_BASE
        return "$CODE_EDITOR_BASE?$ARG_FILE_KEY=${Uri.encode(clean)}"
    }

    fun diffViewerRoute(diffId: String? = null): String {
        val clean = diffId?.takeIf { it.isNotBlank() } ?: return DIFF_VIEWER_BASE
        return "$DIFF_VIEWER_BASE?$ARG_DIFF_ID=${Uri.encode(clean)}"
    }

    fun previewConsoleRoute(diffId: String? = null): String {
        val clean = diffId?.takeIf { it.isNotBlank() } ?: return PREVIEW_CONSOLE_BASE
        return "$PREVIEW_CONSOLE_BASE?$ARG_DIFF_ID=${Uri.encode(clean)}"
    }

    fun decodeArg(raw: String?): String? =
        raw?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.decode(it) }.getOrDefault(it) }
}

enum class TopLevelDestination(
    val route: String,
    val baseRoute: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    STACKS(
        route = KestrelRoutes.STACKS,
        baseRoute = KestrelRoutes.STACKS,
        label = "Stacks",
        selectedIcon = Icons.Rounded.Layers,
        unselectedIcon = Icons.Outlined.Layers
    ),
    REPOS(
        route = KestrelRoutes.REPOS,
        baseRoute = KestrelRoutes.REPOS,
        label = "Repos",
        selectedIcon = Icons.Rounded.FolderOpen,
        unselectedIcon = Icons.Outlined.FolderOpen
    ),
    CODE_EDITOR(
        route = KestrelRoutes.CODE_EDITOR_BASE,
        baseRoute = KestrelRoutes.CODE_EDITOR_BASE,
        label = "Editor",
        selectedIcon = Icons.Rounded.Code,
        unselectedIcon = Icons.Outlined.Code
    ),
    AGENTS(
        route = KestrelRoutes.AGENTS,
        baseRoute = KestrelRoutes.AGENTS,
        label = "Agents",
        selectedIcon = Icons.Rounded.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome
    ),
    VAULT(
        route = KestrelRoutes.VAULT,
        baseRoute = KestrelRoutes.VAULT,
        label = "Vault",
        selectedIcon = Icons.Rounded.ViewInAr,
        unselectedIcon = Icons.Outlined.ViewInAr
    )
}

/**
 * Centralized NavigationManager wrapping Jetpack Navigation Compose [NavHostController].
 * Manages top-level workspace tabs alongside dedicated deep-link screens for the
 * Code Editor, AST Diff Viewer, and Ephemeral Preview & Audit Console.
 */
@Stable
class NavigationManager(
    val navController: NavHostController
) {
    fun navigateToTopLevel(destination: TopLevelDestination) {
        val targetRoute = when (destination) {
            TopLevelDestination.CODE_EDITOR -> KestrelRoutes.codeEditorRoute(null)
            else -> destination.route
        }
        navController.navigate(targetRoute) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openCodeEditor(fileKey: String? = null) {
        navController.navigate(KestrelRoutes.codeEditorRoute(fileKey)) {
            launchSingleTop = true
        }
    }

    fun openDiffViewer(diffId: String? = null) {
        navController.navigate(KestrelRoutes.diffViewerRoute(diffId)) {
            launchSingleTop = true
        }
    }

    fun openPreviewConsole(diffId: String? = null) {
        navController.navigate(KestrelRoutes.previewConsoleRoute(diffId)) {
            launchSingleTop = true
        }
    }

    fun openRepos() {
        navigateToTopLevel(TopLevelDestination.REPOS)
    }

    fun openStacks() {
        navigateToTopLevel(TopLevelDestination.STACKS)
    }

    fun navigateBack(): Boolean {
        return navController.popBackStack()
    }

    fun baseRouteOf(route: String?): String {
        if (route.isNullOrBlank()) return KestrelRoutes.STACKS
        return route.substringBefore("?")
    }

    fun activeTopLevelFor(route: String?): TopLevelDestination? {
        val base = baseRouteOf(route)
        return TopLevelDestination.entries.firstOrNull { it.baseRoute == base }
    }

    fun isDedicatedConsoleOrDiffRoute(route: String?): Boolean {
        val base = baseRouteOf(route)
        return base == KestrelRoutes.DIFF_VIEWER_BASE || base == KestrelRoutes.PREVIEW_CONSOLE_BASE
    }

    fun titleForRoute(route: String?): String = when (baseRouteOf(route)) {
        KestrelRoutes.DIFF_VIEWER_BASE -> "Diff Viewer"
        KestrelRoutes.PREVIEW_CONSOLE_BASE -> "Preview Console"
        KestrelRoutes.CODE_EDITOR_BASE -> "Code Editor"
        else -> "Kestrel"
    }
}

@Composable
fun rememberNavigationManager(
    navController: NavHostController = rememberNavController()
): NavigationManager {
    return remember(navController) { NavigationManager(navController) }
}
