package com.example.securegallery.ui.timeline

import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.insertSeparators
import androidx.paging.map
import com.example.securegallery.core.utils.DateFormatters
import com.example.securegallery.data.repository.GalleryRepository
import com.example.securegallery.data.repository.VaultRepository
import com.example.securegallery.domain.model.MediaItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface TimelineGridItem {
    val stableKey: String

    data class Header(val title: String, val key: String) : TimelineGridItem {
        override val stableKey: String = "header_$key"
    }

    data class Media(val item: MediaItem) : TimelineGridItem {
        override val stableKey: String = "media_${item.id}"
    }
}

data class PendingDeleteConfirmation(
    val stagedVaultIds: List<String>,
    val stagedOriginalIds: List<Long>,
    val intentSender: IntentSender
)

data class TimelineUiState(
    val selectedIds: Set<Long> = emptySet(),
    val isLocking: Boolean = false,
    val statusMessage: String? = null,
    val pendingDelete: PendingDeleteConfirmation? = null
)

@HiltViewModel
class TimelineViewModel @Inject constructor(
    private val galleryRepository: GalleryRepository,
    private val vaultRepository: VaultRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(TimelineUiState())
    val uiState: StateFlow<TimelineUiState> = _uiState.asStateFlow()

    val timelinePagingFlow: Flow<PagingData<TimelineGridItem>> = galleryRepository
        .pagedAllMedia()
        .map { pagingData ->
            pagingData
                .map<MediaItem, TimelineGridItem> { TimelineGridItem.Media(it) }
                .insertSeparators { before, after ->
                    if (after !is TimelineGridItem.Media) return@insertSeparators null
                    val afterDate = DateFormatters.formatDateKey(after.item.effectiveDate)
                    if (before !is TimelineGridItem.Media) {
                        return@insertSeparators TimelineGridItem.Header(
                            title = DateFormatters.formatSectionHeader(after.item.effectiveDate),
                            key = afterDate.toString()
                        )
                    }
                    val beforeDate = DateFormatters.formatDateKey(before.item.effectiveDate)
                    if (beforeDate != afterDate) {
                        TimelineGridItem.Header(
                            title = DateFormatters.formatSectionHeader(after.item.effectiveDate),
                            key = afterDate.toString()
                        )
                    } else {
                        null
                    }
                }
        }
        .cachedIn(viewModelScope)

    val totalCount: StateFlow<Int> = galleryRepository.observeTotalCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val pendingExifCount: StateFlow<Int> = galleryRepository.observePendingExifCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun triggerSync(replace: Boolean = false) {
        galleryRepository.triggerSync(replace = replace)
    }

    fun onLocationPermissionGranted() {
        viewModelScope.launch {
            galleryRepository.rescanExifAndGps()
        }
    }

    fun toggleSelection(id: Long) {
        _uiState.update { state ->
            val updated = state.selectedIds.toMutableSet()
            if (!updated.add(id)) updated.remove(id)
            state.copy(selectedIds = updated)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedIds = emptySet()) }
    }

    fun lockSelectedItems(hasMediaLocationPermission: Boolean) {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty() || _uiState.value.isLocking) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLocking = true, statusMessage = null) }
            try {
                val items = galleryRepository.getMediaByIds(ids)
                val result = vaultRepository.stageLockItems(
                    items = items,
                    hasMediaLocationPermission = hasMediaLocationPermission
                )
                if (result.deletedImmediately) {
                    _uiState.update {
                        it.copy(
                            selectedIds = emptySet(),
                            isLocking = false,
                            statusMessage = "Locked ${result.stagedVaultIds.size} item(s) to Vault."
                        )
                    }
                } else if (result.deleteIntentSender != null) {
                    _uiState.update {
                        it.copy(
                            isLocking = false,
                            pendingDelete = PendingDeleteConfirmation(
                                stagedVaultIds = result.stagedVaultIds,
                                stagedOriginalIds = result.stagedOriginalIds,
                                intentSender = result.deleteIntentSender
                            )
                        )
                    }
                } else {
                    _uiState.update { it.copy(isLocking = false) }
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLocking = false,
                        statusMessage = "Failed to lock items: ${t.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun onDeleteRequestResult(accepted: Boolean) {
        val pending = _uiState.value.pendingDelete ?: return
        _uiState.update { it.copy(pendingDelete = null) }

        viewModelScope.launch {
            if (accepted) {
                vaultRepository.confirmLockCompleted(pending.stagedOriginalIds)
                _uiState.update {
                    it.copy(
                        selectedIds = emptySet(),
                        statusMessage = "Moved ${pending.stagedVaultIds.size} item(s) to encrypted Vault."
                    )
                }
            } else {
                vaultRepository.rollbackStagedLock(pending.stagedVaultIds)
                _uiState.update {
                    it.copy(statusMessage = "Lock cancelled. Originals kept in gallery.")
                }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}

