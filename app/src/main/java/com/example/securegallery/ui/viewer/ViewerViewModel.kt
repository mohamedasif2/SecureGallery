package com.example.securegallery.ui.viewer

import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.securegallery.data.repository.BinRepository
import com.example.securegallery.data.repository.GalleryRepository
import com.example.securegallery.data.repository.VaultRepository
import com.example.securegallery.domain.model.MediaItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ViewerUiState(
    val isLocking: Boolean = false,
    val statusMessage: String? = null,
    val pendingDeleteIntent: IntentSender? = null,
    val pendingIsBin: Boolean = false,
    val stagedVaultIds: List<String> = emptyList(),
    val stagedOriginalIds: List<Long> = emptyList(),
    val itemLockedAndClosed: Boolean = false,
    val deletedItemId: Long? = null
)

@HiltViewModel
class ViewerViewModel @Inject constructor(
    private val galleryRepository: GalleryRepository,
    private val vaultRepository: VaultRepository,
    private val binRepository: BinRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ViewerUiState())
    val uiState: StateFlow<ViewerUiState> = _uiState.asStateFlow()

    /**
     * Direct immutable media list instead of PagingData prevents PagingSource invalidation
     * stalls/ANRs when deleting items inside HorizontalPager.
     */
    val allMedia: StateFlow<List<MediaItem>> = galleryRepository
        .observeAllMediaList()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun lockItem(item: MediaItem, hasMediaLocationPermission: Boolean) {
        if (_uiState.value.isLocking) return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isLocking = true, statusMessage = null) }
            try {
                val result = vaultRepository.stageLockItems(
                    items = listOf(item),
                    hasMediaLocationPermission = hasMediaLocationPermission
                )
                if (result.deletedImmediately) {
                    _uiState.update {
                        it.copy(
                            isLocking = false,
                            statusMessage = "Moved to encrypted Vault.",
                            deletedItemId = item.id
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLocking = false,
                            pendingDeleteIntent = result.deleteIntentSender,
                            pendingIsBin = false,
                            stagedVaultIds = result.stagedVaultIds,
                            stagedOriginalIds = result.stagedOriginalIds
                        )
                    }
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLocking = false,
                        statusMessage = "Lock failed: ${t.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun moveItemToBin(item: MediaItem, hasMediaLocationPermission: Boolean) {
        if (_uiState.value.isLocking) return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isLocking = true, statusMessage = null) }
            try {
                val result = binRepository.stageMoveToBin(
                    items = listOf(item),
                    hasMediaLocationPermission = hasMediaLocationPermission
                )
                if (result.deletedImmediately) {
                    _uiState.update {
                        it.copy(
                            isLocking = false,
                            statusMessage = "Moved to Bin (30 days).",
                            deletedItemId = item.id
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLocking = false,
                            pendingDeleteIntent = result.deleteIntentSender,
                            pendingIsBin = true,
                            stagedVaultIds = result.stagedBinIds,
                            stagedOriginalIds = result.stagedOriginalIds
                        )
                    }
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLocking = false,
                        statusMessage = "Delete failed: ${t.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun onDeleteRequestResult(accepted: Boolean) {
        val state = _uiState.value
        val stagedIds = state.stagedVaultIds
        val originalIds = state.stagedOriginalIds
        val isBin = state.pendingIsBin
        _uiState.update {
            it.copy(
                pendingDeleteIntent = null,
                pendingIsBin = false,
                stagedVaultIds = emptyList(),
                stagedOriginalIds = emptyList()
            )
        }

        // Fire the UI zoom-out animation IMMEDIATELY before doing any DB cleanup so there is zero ANR!
        if (accepted) {
            _uiState.update {
                it.copy(
                    statusMessage = if (isBin) "Moved to Bin (30 days)." else "Moved to encrypted Vault.",
                    deletedItemId = originalIds.firstOrNull()
                )
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            if (isBin) {
                if (accepted) {
                    runCatching { binRepository.confirmMoveToBin(originalIds) }
                } else {
                    runCatching { binRepository.rollbackStagedBin(stagedIds) }
                    _uiState.update {
                        it.copy(statusMessage = "Delete cancelled. Original kept in gallery.")
                    }
                }
            } else {
                if (accepted) {
                    runCatching { vaultRepository.confirmLockCompleted(originalIds) }
                } else {
                    runCatching { vaultRepository.rollbackStagedLock(stagedIds) }
                    _uiState.update {
                        it.copy(statusMessage = "Lock cancelled. Original kept in gallery.")
                    }
                }
            }
        }
    }

    fun toggleFavorite(item: MediaItem, onUpdated: (Boolean) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            galleryRepository.toggleFavorite(item.id, item.isFavorite)
            val newState = !item.isFavorite
            onUpdated(newState)
            _uiState.update {
                it.copy(statusMessage = if (newState) "Added to Favorites." else "Removed from Favorites.")
            }
        }
    }

    fun loadSingleMedia(mediaId: Long, onLoaded: (MediaItem?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            onLoaded(galleryRepository.getMediaById(mediaId))
        }
    }

    fun clearDeletedItemEvent() {
        _uiState.update { it.copy(deletedItemId = null) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
