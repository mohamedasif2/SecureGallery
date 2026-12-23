package com.example.securegallery.ui.albums

import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.example.securegallery.data.repository.BinRepository
import com.example.securegallery.data.repository.GalleryRepository
import com.example.securegallery.data.repository.VaultRepository
import com.example.securegallery.domain.model.AlbumSummary
import com.example.securegallery.domain.model.CustomAlbum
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

enum class AlbumPendingKind {
    LOCK_TO_VAULT,
    MOVE_TO_BIN
}

data class PendingAlbumLock(
    val kind: AlbumPendingKind,
    val stagedIds: List<String>,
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
    private val vaultRepository: VaultRepository,
    private val binRepository: BinRepository
) : ViewModel() {

    val albums: StateFlow<List<AlbumSummary>> = galleryRepository.observeAlbums()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val customAlbums: StateFlow<List<CustomAlbum>> = galleryRepository.observeCustomAlbums()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favorites: StateFlow<List<MediaItem>> = galleryRepository.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val videos: StateFlow<List<MediaItem>> = galleryRepository.observeVideos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val screenshots: StateFlow<List<MediaItem>> = galleryRepository.observeScreenshots()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val cameraMedia: StateFlow<List<MediaItem>> = galleryRepository.observeCameraMedia()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloads: StateFlow<List<MediaItem>> = galleryRepository.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val vaultItemCount: StateFlow<Int> = vaultRepository.observeVaultItemCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _detailUiState = MutableStateFlow(AlbumDetailUiState())
    val detailUiState: StateFlow<AlbumDetailUiState> = _detailUiState.asStateFlow()

    fun albumMedia(bucketId: String): Flow<PagingData<MediaItem>> =
        galleryRepository.pagedAlbumMedia(bucketId).cachedIn(viewModelScope)

    fun customAlbumMedia(albumId: String): Flow<List<MediaItem>> =
        galleryRepository.observeMediaInCustomAlbum(albumId)

    fun createCustomAlbum(name: String) {
        viewModelScope.launch {
            galleryRepository.createCustomAlbum(name)
            _detailUiState.update { it.copy(statusMessage = "Album created.") }
        }
    }

    fun renameCustomAlbum(albumId: String, newName: String) {
        viewModelScope.launch {
            galleryRepository.renameCustomAlbum(albumId, newName)
            _detailUiState.update { it.copy(statusMessage = "Album renamed.") }
        }
    }

    fun deleteCustomAlbum(albumId: String) {
        viewModelScope.launch {
            galleryRepository.deleteCustomAlbum(albumId)
            _detailUiState.update { it.copy(statusMessage = "Album deleted.") }
        }
    }

    fun addSelectedToCustomAlbum(albumId: String) {
        val ids = _detailUiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            galleryRepository.addMediaToCustomAlbum(albumId, ids)
            _detailUiState.update {
                it.copy(
                    selectedIds = emptySet(),
                    statusMessage = "Added ${ids.size} item(s) to album."
                )
            }
        }
    }

    fun removeSelectedFromCustomAlbum(albumId: String) {
        val ids = _detailUiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            galleryRepository.removeMediaFromCustomAlbum(albumId, ids)
            _detailUiState.update {
                it.copy(
                    selectedIds = emptySet(),
                    statusMessage = "Removed ${ids.size} item(s) from album."
                )
            }
        }
    }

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
                                kind = AlbumPendingKind.LOCK_TO_VAULT,
                                stagedIds = result.stagedVaultIds,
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

    fun moveSelectedToBin(hasMediaLocationPermission: Boolean) {
        val ids = _detailUiState.value.selectedIds.toList()
        if (ids.isEmpty() || _detailUiState.value.isLocking) return

        viewModelScope.launch {
            _detailUiState.update { it.copy(isLocking = true, statusMessage = null) }
            try {
                val items = galleryRepository.getMediaByIds(ids)
                val result = binRepository.stageMoveToBin(
                    items = items,
                    hasMediaLocationPermission = hasMediaLocationPermission
                )
                if (result.deletedImmediately) {
                    _detailUiState.update {
                        it.copy(
                            selectedIds = emptySet(),
                            isLocking = false,
                            statusMessage = "Moved ${result.stagedBinIds.size} item(s) to Bin."
                        )
                    }
                } else if (result.deleteIntentSender != null) {
                    _detailUiState.update {
                        it.copy(
                            isLocking = false,
                            pendingLock = PendingAlbumLock(
                                kind = AlbumPendingKind.MOVE_TO_BIN,
                                stagedIds = result.stagedBinIds,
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
                        statusMessage = "Delete failed: ${t.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun onDeleteRequestResult(accepted: Boolean) {
        val pending = _detailUiState.value.pendingLock ?: return
        _detailUiState.update { it.copy(pendingLock = null) }

        viewModelScope.launch {
            when (pending.kind) {
                AlbumPendingKind.LOCK_TO_VAULT -> {
                    if (accepted) {
                        vaultRepository.confirmLockCompleted(pending.stagedOriginalIds)
                        galleryRepository.triggerSync(replace = true)
                        _detailUiState.update {
                            it.copy(
                                selectedIds = emptySet(),
                                statusMessage = "Moved ${pending.stagedIds.size} item(s) to Vault."
                            )
                        }
                    } else {
                        vaultRepository.rollbackStagedLock(pending.stagedIds)
                        _detailUiState.update {
                            it.copy(statusMessage = "Lock cancelled. Originals kept in gallery.")
                        }
                    }
                }
                AlbumPendingKind.MOVE_TO_BIN -> {
                    if (accepted) {
                        binRepository.confirmMoveToBin(pending.stagedOriginalIds)
                        galleryRepository.triggerSync(replace = true)
                        _detailUiState.update {
                            it.copy(
                                selectedIds = emptySet(),
                                statusMessage = "Moved to Bin."
                            )
                        }
                    } else {
                        binRepository.rollbackStagedBin(pending.stagedIds)
                        _detailUiState.update {
                            it.copy(statusMessage = "Delete cancelled.")
                        }
                    }
                }
            }
        }
    }

    fun clearStatusMessage() {
        _detailUiState.update { it.copy(statusMessage = null) }
    }
}
