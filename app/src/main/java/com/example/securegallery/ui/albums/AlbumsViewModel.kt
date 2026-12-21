package com.example.securegallery.ui.albums

import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.example.securegallery.data.repository.GalleryRepository
import com.example.securegallery.data.repository.VaultRepository
import com.example.securegallery.domain.model.AlbumSummary
import com.example.securegallery.domain.model.MediaItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PendingAlbumLock(
    val stagedVaultIds: List<String>,
    val stagedOriginalIds: List<Long>,
    val intentSender: IntentSender
)

data class AlbumDetailUiState(
    val selectedIds: Set<Long> = emptySet(),
    val isLocking: Boolean = false,
    val statusMessage: String? = null,
    val pendingLock: PendingAlbumLock? = null
)

@HiltViewModel
class AlbumsViewModel @Inject constructor(
    private val galleryRepository: GalleryRepository,
    private val vaultRepository: VaultRepository
) : ViewModel() {

    val albums: StateFlow<List<AlbumSummary>> = galleryRepository.observeAlbums()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val vaultItemCount: StateFlow<Int> = vaultRepository.observeVaultItemCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _detailUiState = MutableStateFlow(AlbumDetailUiState())
    val detailUiState: StateFlow<AlbumDetailUiState> = _detailUiState.asStateFlow()

    fun albumMedia(bucketId: String): Flow<PagingData<MediaItem>> =
        galleryRepository.pagedAlbumMedia(bucketId).cachedIn(viewModelScope)

    fun toggleSelection(id: Long) {
        _detailUiState.update { state ->
            val updated = state.selectedIds.toMutableSet()
            if (!updated.add(id)) updated.remove(id)
            state.copy(selectedIds = updated)
        }
    }

    fun clearSelection() {
        _detailUiState.update { it.copy(selectedIds = emptySet()) }
    }

    fun lockSelectedItems(hasMediaLocationPermission: Boolean) {
        val ids = _detailUiState.value.selectedIds.toList()
        if (ids.isEmpty() || _detailUiState.value.isLocking) return

        viewModelScope.launch {
            _detailUiState.update { it.copy(isLocking = true, statusMessage = null) }
            try {
                val items = galleryRepository.getMediaByIds(ids)
                val result = vaultRepository.stageLockItems(
                    items = items,
                    hasMediaLocationPermission = hasMediaLocationPermission
                )
                if (result.deletedImmediately) {
                    _detailUiState.update {
                        it.copy(
                            selectedIds = emptySet(),
                            isLocking = false,
                            statusMessage = "Locked ${result.stagedVaultIds.size} item(s) to Vault."
                        )
                    }
                } else if (result.deleteIntentSender != null) {
                    _detailUiState.update {
                        it.copy(
                            isLocking = false,
                            pendingLock = PendingAlbumLock(
                                stagedVaultIds = result.stagedVaultIds,
                                stagedOriginalIds = result.stagedOriginalIds,
                                intentSender = result.deleteIntentSender
                            )
                        )
                    }
                } else {
                    _detailUiState.update { it.copy(isLocking = false) }
                }
            } catch (t: Throwable) {
                _detailUiState.update {
                    it.copy(
                        isLocking = false,
                        statusMessage = "Failed to lock items: ${t.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun onDeleteRequestResult(accepted: Boolean) {
        val pending = _detailUiState.value.pendingLock ?: return
        _detailUiState.update { it.copy(pendingLock = null) }

        viewModelScope.launch {
            if (accepted) {
                vaultRepository.confirmLockCompleted(pending.stagedOriginalIds)
                _detailUiState.update {
                    it.copy(
                        selectedIds = emptySet(),
                        statusMessage = "Moved ${pending.stagedVaultIds.size} item(s) to encrypted Vault."
                    )
                }
            } else {
                vaultRepository.rollbackStagedLock(pending.stagedVaultIds)
                _detailUiState.update {
                    it.copy(statusMessage = "Lock cancelled. Originals kept in gallery.")
                }
            }
        }
    }

    fun clearStatusMessage() {
        _detailUiState.update { it.copy(statusMessage = null) }
    }
}

