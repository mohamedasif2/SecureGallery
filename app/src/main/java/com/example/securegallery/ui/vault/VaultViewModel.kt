package com.example.securegallery.ui.vault

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.Coil
import com.example.securegallery.core.security.VaultCryptoManager
import com.example.securegallery.data.repository.VaultRepository
import com.example.securegallery.domain.model.VaultAlbum
import com.example.securegallery.domain.model.VaultItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VaultUiState(
    val isUnlocked: Boolean = false,
    val authError: String? = null,
    val selectedVaultIds: Set<String> = emptySet(),
    val isRestoring: Boolean = false,
    val statusMessage: String? = null
)

@HiltViewModel
class VaultViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val vaultRepository: VaultRepository,
    val vaultCryptoManager: VaultCryptoManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(VaultUiState())
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    val vaultAlbums: StateFlow<List<VaultAlbum>> = vaultRepository.observeVaultAlbums()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allVaultItems: StateFlow<List<VaultItem>> = vaultRepository.observeAllVaultItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun onAuthSuccess() {
        _uiState.update { it.copy(isUnlocked = true, authError = null) }
    }

    fun onAuthError(message: String?) {
        _uiState.update { it.copy(isUnlocked = false, authError = message) }
    }

    fun lockVault() {
        // Evict all decrypted vault thumbnails from Coil's in-memory cache immediately.
        Coil.imageLoader(context).memoryCache?.let { cache ->
            cache.keys.filter { it.key.startsWith("vault:") }.forEach { key ->
                cache.remove(key)
            }
        }
        _uiState.update {
            it.copy(
                isUnlocked = false,
                selectedVaultIds = emptySet(),
                authError = null
            )
        }
    }

    fun toggleSelection(vaultId: String) {
        _uiState.update { state ->
            val updated = state.selectedVaultIds.toMutableSet()
            if (!updated.add(vaultId)) updated.remove(vaultId)
            state.copy(selectedVaultIds = updated)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedVaultIds = emptySet()) }
    }

    fun restoreSelectedItems() {
        val ids = _uiState.value.selectedVaultIds.toList()
        if (ids.isEmpty() || _uiState.value.isRestoring) return
        restoreByIds(ids)
    }

    fun restoreSingleItem(item: VaultItem, onComplete: () -> Unit = {}) {
        if (_uiState.value.isRestoring) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRestoring = true, statusMessage = null) }
            try {
                val restored = vaultRepository.unlockAndRestore(listOf(item))
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        statusMessage = "Restored $restored item(s) to gallery."
                    )
                }
                onComplete()
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        statusMessage = "Restore failed: ${t.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    private fun restoreByIds(ids: List<String>) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRestoring = true, statusMessage = null) }
            try {
                val items = vaultRepository.getVaultItemsByIds(ids)
                val restored = vaultRepository.unlockAndRestore(items)
                _uiState.update {
                    it.copy(
                        selectedVaultIds = emptySet(),
                        isRestoring = false,
                        statusMessage = "Restored $restored item(s) with original metadata."
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        statusMessage = "Restore failed: ${t.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    suspend fun getVaultItemById(vaultId: String): VaultItem? =
        vaultRepository.getVaultItemById(vaultId)

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}

