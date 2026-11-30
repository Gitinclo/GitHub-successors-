package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.kestrelDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "kestrel_workspace_prefs"
)

data class WorkspacePrefsState(
    val offlineDraftMode: Boolean = false,
    val selectedRepoId: String = "",
    val showPreviewModule: Boolean = true,
    val showVaultModule: Boolean = true,
    val showFederationBadges: Boolean = true
)

class WorkspacePreferences(private val context: Context) {
    private object Keys {
        val OFFLINE_DRAFT_MODE = booleanPreferencesKey("offline_draft_mode")
        val SELECTED_REPO_ID = stringPreferencesKey("selected_repo_id")
        val SHOW_PREVIEW_MODULE = booleanPreferencesKey("show_preview_module")
        val SHOW_VAULT_MODULE = booleanPreferencesKey("show_vault_module")
        val SHOW_FEDERATION_BADGES = booleanPreferencesKey("show_federation_badges")
    }

    val prefsFlow: Flow<WorkspacePrefsState> = context.kestrelDataStore.data.map { prefs ->
        WorkspacePrefsState(
            offlineDraftMode = prefs[Keys.OFFLINE_DRAFT_MODE] ?: false,
            selectedRepoId = prefs[Keys.SELECTED_REPO_ID] ?: "",
            showPreviewModule = prefs[Keys.SHOW_PREVIEW_MODULE] ?: true,
            showVaultModule = prefs[Keys.SHOW_VAULT_MODULE] ?: true,
            showFederationBadges = prefs[Keys.SHOW_FEDERATION_BADGES] ?: true
        )
    }

    suspend fun setOfflineDraftMode(enabled: Boolean) {
        context.kestrelDataStore.edit { it[Keys.OFFLINE_DRAFT_MODE] = enabled }
    }

    suspend fun setSelectedRepoId(repoId: String) {
        context.kestrelDataStore.edit { it[Keys.SELECTED_REPO_ID] = repoId }
    }

    suspend fun setModuleVisibility(
        showPreview: Boolean? = null,
        showVault: Boolean? = null,
        showFederation: Boolean? = null
    ) {
        context.kestrelDataStore.edit { prefs ->
            if (showPreview != null) prefs[Keys.SHOW_PREVIEW_MODULE] = showPreview
            if (showVault != null) prefs[Keys.SHOW_VAULT_MODULE] = showVault
            if (showFederation != null) prefs[Keys.SHOW_FEDERATION_BADGES] = showFederation
        }
    }
}
