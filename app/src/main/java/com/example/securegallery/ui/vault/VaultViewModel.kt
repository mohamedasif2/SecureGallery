package com.example.securegallery.ui.vault

import android.content.Context
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.Coil
import com.example.securegallery.core.security.IntruderCameraCapture
import com.example.securegallery.core.security.PinCheckResult
import com.example.securegallery.core.security.VaultCryptoManager
import com.example.securegallery.core.security.VaultPinManager
import com.example.securegallery.data.repository.VaultRepository
import com.example.securegallery.domain.model.IntruderLog
import com.example.securegallery.domain.model.VaultAlbum
import com.example.securegallery.domain.model.VaultItem
import com.example.securegallery.domain.model.VaultTier
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VaultUiState(
    val isUnlocked: Boolean = false,
    val activeTier: VaultTier = VaultTier.REAL,
    val hasRealPin: Boolean = false,
    val hasDecoyPin: Boolean = false,
    val intruderSelfieEnabled: Boolean = true,
    val failedAttempts: Int = 0,
    val authError: String? = null,
    val selectedVaultIds: Set<String> = emptySet(),
    val isRestoring: Boolean = false,
    val statusMessage: String? = null
)

@HiltViewModel
class VaultViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val vaultRepository: VaultRepository,
    val vaultCryptoManager: VaultCryptoManager,
    private val vaultPinManager: VaultPinManager,
    private val intruderCameraCapture: IntruderCameraCapture
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        VaultUiState(
            hasRealPin = vaultPinManager.hasRealPin(),
            hasDecoyPin = vaultPinManager.hasDecoyPin(),
            intruderSelfieEnabled = vaultPinManager.isIntruderSelfieEnabled(),
            failedAttempts = vaultPinManager.getFailedAttempts()
        )
    )
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    private val activeTierFlow = MutableStateFlow(VaultTier.REAL)

    val vaultAlbums: StateFlow<List<VaultAlbum>> = vaultRepository.observeVaultAlbums()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val vaultItems: StateFlow<List<VaultItem>> = activeTierFlow
        .flatMapLatest { tier -> vaultRepository.observeVaultItemsByTier(tier) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val intruderLogs: StateFlow<List<IntruderLog>> = vaultRepository.observeIntruderLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun onBiometricSuccess() {
        vaultPinManager.resetFailedAttempts()
        activeTierFlow.value = VaultTier.REAL
        _uiState.update {
            it.copy(
                isUnlocked = true,
                activeTier = VaultTier.REAL,
                failedAttempts = 0,
                authError = null
            )
        }
    }

    fun onBiometricFailed(lifecycleOwner: LifecycleOwner) {
        val (attempts, shouldCapture) = vaultPinManager.recordFailedAttempt()
        if (shouldCapture) {
            intruderCameraCapture.captureSilent(
                lifecycleOwner = lifecycleOwner,
                attemptCount = attempts,
                authType = "BIOMETRIC"
            )
        }
        _uiState.update {
            it.copy(
                isUnlocked = false,
                failedAttempts = attempts,
                authError = "Authentication failed ($attempts attempt(s))."
            )
        }
    }

    fun onAuthError(message: String?) {
        _uiState.update { it.copy(isUnlocked = false, authError = message) }
    }

    fun submitPin(pin: String, lifecycleOwner: LifecycleOwner): Boolean {
        return when (val result = vaultPinManager.verifyPin(pin)) {
            PinCheckResult.UnlockedReal -> {
                activeTierFlow.value = VaultTier.REAL
                _uiState.update {
                    it.copy(
                        isUnlocked = true,
                        activeTier = VaultTier.REAL,
                        failedAttempts = 0,
                        authError = null
                    )
                }
                true
            }
            PinCheckResult.UnlockedDecoy -> {
                activeTierFlow.value = VaultTier.DECOY
                _uiState.update {
                    it.copy(
                        isUnlocked = true,
                        activeTier = VaultTier.DECOY,
                        failedAttempts = 0,
                        authError = null
                    )
                }
                true
            }
            is PinCheckResult.Invalid -> {
                if (result.triggerIntruderCapture) {
                    intruderCameraCapture.captureSilent(
                        lifecycleOwner = lifecycleOwner,
                        attemptCount = result.failedAttempts,
                        authType = "PIN"
                    )
                }
                _uiState.update {
                    it.copy(
                        isUnlocked = false,
                        failedAttempts = result.failedAttempts,
                        authError = "Incorrect PIN (${result.failedAttempts})"
                    )
                }
                false
            }
        }
    }

    fun setRealPin(pin: String) {
        runCatching {
            vaultPinManager.setRealPin(pin)
        }.onSuccess {
            _uiState.update {
                it.copy(
                    hasRealPin = true,
                    failedAttempts = 0,
                    statusMessage = "Vault PIN saved."
                )
            }
        }.onFailure { err ->
            _uiState.update { it.copy(statusMessage = err.message ?: "Invalid PIN.") }
        }
    }

    fun setDecoyPin(pin: String) {
        runCatching {
            vaultPinManager.setDecoyPin(pin)
        }.onSuccess {
            _uiState.update {
                it.copy(
                    hasDecoyPin = true,
                    statusMessage = "Decoy PIN saved."
                )
            }
        }.onFailure { err ->
            _uiState.update { it.copy(statusMessage = err.message ?: "Invalid decoy PIN.") }
        }
    }

    fun clearDecoyPin() {
        vaultPinManager.clearDecoyPin()
        _uiState.update { it.copy(hasDecoyPin = false, statusMessage = "Decoy PIN removed.") }
    }

    fun clearRealPin() {
        vaultPinManager.clearRealPin()
        _uiState.update {
            it.copy(
                hasRealPin = false,
                hasDecoyPin = false,
                statusMessage = "Vault PIN disabled. Biometric unlock active."
            )
        }
    }

    fun setIntruderSelfieEnabled(enabled: Boolean) {
        vaultPinManager.setIntruderSelfieEnabled(enabled)
        _uiState.update { it.copy(intruderSelfieEnabled = enabled) }
    }

    fun hasCameraPermission(): Boolean = intruderCameraCapture.hasCameraPermission()

    fun deleteIntruderLog(log: IntruderLog) {
        viewModelScope.launch {
            vaultRepository.deleteIntruderLog(log)
        }
    }

    fun clearAllIntruderLogs() {
        val current = intruderLogs.value
        if (current.isEmpty()) return
        viewModelScope.launch {
            vaultRepository.clearAllIntruderLogs(current)
            _uiState.update { it.copy(statusMessage = "Intruder logs cleared.") }
        }
    }

    fun lockVault() {
        // Evict all decrypted vault thumbnails from Coil's in-memory cache immediately.
        Coil.imageLoader(context).memoryCache?.let { cache ->
            cache.keys.filter { it.key.startsWith("vault:") }.forEach { key ->
                cache.remove(key)
            }
        }
        activeTierFlow.value = VaultTier.REAL
        _uiState.update {
            it.copy(
                isUnlocked = false,
                activeTier = VaultTier.REAL,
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

    fun deleteSelectedVaultItems() {
        val ids = _uiState.value.selectedVaultIds.toList()
        if (ids.isEmpty() || _uiState.value.isRestoring) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRestoring = true, statusMessage = null) }
            try {
                val items = vaultRepository.getVaultItemsByIds(ids)
                val deleted = vaultRepository.deleteVaultItems(items)
                _uiState.update {
                    it.copy(
                        selectedVaultIds = emptySet(),
                        isRestoring = false,
                        statusMessage = "Deleted $deleted item(s) permanently from Vault."
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        statusMessage = "Delete failed: ${t.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun deleteSingleVaultItem(item: VaultItem, onComplete: () -> Unit = {}) {
        if (_uiState.value.isRestoring) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRestoring = true, statusMessage = null) }
            try {
                vaultRepository.deleteVaultItems(listOf(item))
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        statusMessage = "Deleted permanently from Vault."
                    )
                }
                onComplete()
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        statusMessage = "Delete failed: ${t.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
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
