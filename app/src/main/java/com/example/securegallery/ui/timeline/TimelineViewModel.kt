package com.example.securegallery.ui.timeline

import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.securegallery.core.utils.AppPreferences
import com.example.securegallery.core.utils.DateFormatters
import com.example.securegallery.data.repository.BinRepository
import com.example.securegallery.data.repository.GalleryRepository
import com.example.securegallery.data.repository.VaultRepository
import com.example.securegallery.domain.model.CustomAlbum
import com.example.securegallery.domain.model.MediaItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Pre-chunked immutable rows for ultra-smooth 60/120fps LazyColumn scrolling.
 * Zero Paging null placeholders, zero dynamic span recalculation, and precomputed
 * date labels so scrolling & fast-bar scrubbing do zero date formatting on the UI thread.
 */
sealed interface TimelineRow {
    val stableKey: String
    val dateLabel: String

    data class Header(
        override val stableKey: String,
        val title: String,
        override val dateLabel: String
    ) : TimelineRow

    data class GridRow(
        override val stableKey: String,
        val items: List<MediaItem>,
        override val dateLabel: String
    ) : TimelineRow

    data class ListRow(
        override val stableKey: String,
        val item: MediaItem,
        override val dateLabel: String
    ) : TimelineRow
}

enum class PendingDeleteKind {
    LOCK_TO_VAULT,
    MOVE_TO_BIN
}

data class PendingDeleteConfirmation(
    val kind: PendingDeleteKind,
    val stagedIds: List<String>,
    val stagedOriginalIds: List<Long>,
    val intentSender: IntentSender
)

data class TimelineUiState(
    val selectedIds: Set<Long> = emptySet(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val pendingDelete: PendingDeleteConfirmation? = null
)

@HiltViewModel
class TimelineViewModel @Inject constructor(
    private val galleryRepository: GalleryRepository,
    private val vaultRepository: VaultRepository,
    private val binRepository: BinRepository,
    private val appPreferences: AppPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(TimelineUiState())
    val uiState: StateFlow<TimelineUiState> = _uiState.asStateFlow()

    val isListView: StateFlow<Boolean> = appPreferences.isListView

    val customAlbums: StateFlow<List<CustomAlbum>> = galleryRepository.observeCustomAlbums()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val timelineRows: StateFlow<List<TimelineRow>> = combine(
        galleryRepository.observeAllMediaList(),
        appPreferences.isListView
    ) { items, listView ->
        buildTimelineRows(items, listView)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalCount: StateFlow<Int> = galleryRepository.observeTotalCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val pendingExifCount: StateFlow<Int> = galleryRepository.observePendingExifCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private fun buildTimelineRows(items: List<MediaItem>, listView: Boolean): List<TimelineRow> {
        if (items.isEmpty()) return emptyList()
        val result = ArrayList<TimelineRow>(items.size / 3 + 32)
        var currentDayKey = ""
        var currentLabel = ""
        val rowBuffer = ArrayList<MediaItem>(GRID_COLUMNS)

        fun flushGridRow() {
            if (rowBuffer.isEmpty()) return
            val firstId = rowBuffer[0].id
            result.add(
                TimelineRow.GridRow(
                    stableKey = "g_${firstId}_${rowBuffer.size}",
                    items = ArrayList(rowBuffer),
                    dateLabel = currentLabel
                )
            )
            rowBuffer.clear()
        }

        for (item in items) {
            val dayKey = DateFormatters.formatDateKey(item.effectiveDate).toString()
            if (dayKey != currentDayKey) {
                if (!listView) flushGridRow()
                currentDayKey = dayKey
                currentLabel = DateFormatters.formatSectionHeader(item.effectiveDate)
                result.add(
                    TimelineRow.Header(
                        stableKey = "h_$dayKey",
                        title = currentLabel,
                        dateLabel = currentLabel
                    )
                )
            }
            if (listView) {
                result.add(
                    TimelineRow.ListRow(
                        stableKey = "l_${item.id}",
                        item = item,
                        dateLabel = currentLabel
                    )
                )
            } else {
                rowBuffer.add(item)
                if (rowBuffer.size == GRID_COLUMNS) {
                    flushGridRow()
                }
            }
        }
        if (!listView) flushGridRow()
        return result
    }

    fun toggleListView() {
        appPreferences.setListView(!appPreferences.isListView.value)
    }

    fun favoriteSelected() {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            galleryRepository.setFavoriteBatch(ids, favorite = true)
            _uiState.update {
                it.copy(
                    selectedIds = emptySet(),
                    statusMessage = "Added ${ids.size} item(s) to Favorites."
                )
            }
        }
    }

    fun addSelectedToAlbum(albumId: String) {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            galleryRepository.addMediaToCustomAlbum(albumId, ids)
            _uiState.update {
                it.copy(
                    selectedIds = emptySet(),
                    statusMessage = "Added ${ids.size} item(s) to album."
                )
            }
        }
    }

    suspend fun getSelectedItems(): List<MediaItem> {
        val ids = _uiState.value.selectedIds.toList()
        return if (ids.isEmpty()) emptyList() else galleryRepository.getMediaByIds(ids)
    }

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
        if (ids.isEmpty() || _uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = null) }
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
                            isBusy = false,
                            statusMessage = "Locked ${result.stagedVaultIds.size} item(s) to Vault."
                        )
                    }
                } else if (result.deleteIntentSender != null) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            pendingDelete = PendingDeleteConfirmation(
                                kind = PendingDeleteKind.LOCK_TO_VAULT,
                                stagedIds = result.stagedVaultIds,
                                stagedOriginalIds = result.stagedOriginalIds,
                                intentSender = result.deleteIntentSender
                            )
                        )
                    }
                } else {
                    _uiState.update { it.copy(isBusy = false) }
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "Failed to lock items: ${t.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun moveSelectedToBin(hasMediaLocationPermission: Boolean) {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty() || _uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = null) }
            try {
                val items = galleryRepository.getMediaByIds(ids)
                val result = binRepository.stageMoveToBin(
                    items = items,
                    hasMediaLocationPermission = hasMediaLocationPermission
                )
                if (result.deletedImmediately) {
                    _uiState.update {
                        it.copy(
                            selectedIds = emptySet(),
                            isBusy = false,
                            statusMessage = "Moved ${result.stagedBinIds.size} item(s) to Bin (30 days)."
                        )
                    }
                } else if (result.deleteIntentSender != null) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            pendingDelete = PendingDeleteConfirmation(
                                kind = PendingDeleteKind.MOVE_TO_BIN,
                                stagedIds = result.stagedBinIds,
                                stagedOriginalIds = result.stagedOriginalIds,
                                intentSender = result.deleteIntentSender
                            )
                        )
                    }
                } else {
                    _uiState.update { it.copy(isBusy = false) }
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "Failed to move to Bin: ${t.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun onDeleteRequestResult(accepted: Boolean) {
        val pending = _uiState.value.pendingDelete ?: return
        _uiState.update { it.copy(pendingDelete = null) }

        viewModelScope.launch {
            when (pending.kind) {
                PendingDeleteKind.LOCK_TO_VAULT -> {
                    if (accepted) {
                        vaultRepository.confirmLockCompleted(pending.stagedOriginalIds)
                        _uiState.update {
                            it.copy(
                                selectedIds = emptySet(),
                                statusMessage = "Moved ${pending.stagedIds.size} item(s) to Vault."
                            )
                        }
                    } else {
                        vaultRepository.rollbackStagedLock(pending.stagedIds)
                        _uiState.update {
                            it.copy(statusMessage = "Lock cancelled. Originals kept in gallery.")
                        }
                    }
                }
                PendingDeleteKind.MOVE_TO_BIN -> {
                    if (accepted) {
                        binRepository.confirmMoveToBin(pending.stagedOriginalIds)
                        _uiState.update {
                            it.copy(
                                selectedIds = emptySet(),
                                statusMessage = "Moved ${pending.stagedIds.size} item(s) to Bin (30 days)."
                            )
                        }
                    } else {
                        binRepository.rollbackStagedBin(pending.stagedIds)
                        _uiState.update {
                            it.copy(statusMessage = "Delete cancelled. Originals kept in gallery.")
                        }
                    }
                }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    companion object {
        const val GRID_COLUMNS = 4
    }
}
