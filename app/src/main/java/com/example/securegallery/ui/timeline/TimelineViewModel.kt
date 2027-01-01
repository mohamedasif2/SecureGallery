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
import java.time.LocalDate
import javax.inject.Inject

data class MemoryCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val items: List<MediaItem>
)

sealed interface TimelineRow {
    val stableKey: String
    val dateLabel: String
    val monthYearLabel: String

    data class MemoriesStrip(
        val cards: List<MemoryCard>
    ) : TimelineRow {
        override val stableKey: String = "memories_strip"
        override val dateLabel: String = "Memories"
        override val monthYearLabel: String = "Memories"
    }

    data class Header(
        override val stableKey: String,
        val title: String,
        val placeHint: String?,
        val dayItemIds: List<Long>,
        override val dateLabel: String,
        override val monthYearLabel: String
    ) : TimelineRow

    data class GridRow(
        override val stableKey: String,
        val items: List<MediaItem>,
        override val dateLabel: String,
        override val monthYearLabel: String
    ) : TimelineRow

    data class ListRow(
        override val stableKey: String,
        val item: MediaItem,
        override val dateLabel: String,
        override val monthYearLabel: String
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
    val gridColumns: StateFlow<Int> = appPreferences.gridColumns

    val customAlbums: StateFlow<List<CustomAlbum>> = galleryRepository.observeCustomAlbums()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val timelineRows: StateFlow<List<TimelineRow>> = combine(
        galleryRepository.observeAllMediaList(),
        appPreferences.isListView,
        appPreferences.gridColumns
    ) { items, listView, cols ->
        buildTimelineRows(items, listView, cols.coerceIn(2, 5))
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalCount: StateFlow<Int> = galleryRepository.observeTotalCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private fun buildTimelineRows(
        items: List<MediaItem>,
        listView: Boolean,
        columns: Int
    ): List<TimelineRow> {
        if (items.isEmpty()) return emptyList()
        val result = ArrayList<TimelineRow>(items.size / 3 + 32)

        // Build lightweight local Memories strip (zero network, never touches Locked folder)
        val memories = buildMemories(items)
        if (memories.isNotEmpty()) {
            result.add(TimelineRow.MemoriesStrip(memories))
        }

        // Group items by day keeping newest-first order
        val dayOrder = LinkedHashMap<String, MutableList<MediaItem>>()
        for (item in items) {
            val dayKey = DateFormatters.formatDateKey(item.effectiveDate).toString()
            dayOrder.getOrPut(dayKey) { ArrayList() }.add(item)
        }

        for ((dayKey, dayItems) in dayOrder) {
            val first = dayItems.first()
            val label = DateFormatters.formatSectionHeader(first.effectiveDate)
            val monthYear = DateFormatters.formatMonthYear(first.effectiveDate)
            val placeHint = dayItems.firstNotNullOfOrNull { item ->
                if (item.latitude != null && item.longitude != null) {
                    DateFormatters.formatGps(item.latitude, item.longitude)
                } else null
            }

            result.add(
                TimelineRow.Header(
                    stableKey = "h_$dayKey",
                    title = label,
                    placeHint = placeHint,
                    dayItemIds = dayItems.map { it.id },
                    dateLabel = label,
                    monthYearLabel = monthYear
                )
            )

            if (listView) {
                for (item in dayItems) {
                    result.add(
                        TimelineRow.ListRow(
                            stableKey = "l_${item.id}",
                            item = item,
                            dateLabel = label,
                            monthYearLabel = monthYear
                        )
                    )
                }
            } else {
                val chunks = dayItems.chunked(columns)
                for (chunk in chunks) {
                    result.add(
                        TimelineRow.GridRow(
                            stableKey = "g_${columns}_${chunk.first().id}_${chunk.size}",
                            items = chunk,
                            dateLabel = label,
                            monthYearLabel = monthYear
                        )
                    )
                }
            }
        }
        return result
    }

    private fun buildMemories(items: List<MediaItem>): List<MemoryCard> {
        val cards = mutableListOf<MemoryCard>()
        val today = LocalDate.now()

        val oneYearAgo = items.filter {
            val d = DateFormatters.formatDateKey(it.effectiveDate)
            d.month == today.month && kotlin.math.abs(d.dayOfMonth - today.dayOfMonth) <= 3 && d.year < today.year
        }.take(10)
        if (oneYearAgo.isNotEmpty()) {
            val yearsAgo = (today.year - DateFormatters.formatDateKey(oneYearAgo.first().effectiveDate).year).coerceAtLeast(1)
            cards.add(
                MemoryCard(
                    id = "on_this_day",
                    title = "$yearsAgo year${if (yearsAgo > 1) "s" else ""} ago",
                    subtitle = "On this day",
                    items = oneYearAgo
                )
            )
        }

        val favorites = items.filter { it.isFavorite }.take(12)
        if (favorites.size >= 2) {
            cards.add(
                MemoryCard(
                    id = "favorites_memory",
                    title = "Favourites",
                    subtitle = "${favorites.size} saved moments",
                    items = favorites
                )
            )
        }

        val recent = items.filter { !it.isVideo }.take(8)
        if (recent.size >= 3) {
            cards.add(
                MemoryCard(
                    id = "recent_highlights",
                    title = "Recent highlights",
                    subtitle = "Latest shots",
                    items = recent
                )
            )
        }
        return cards
    }

    fun setGridColumns(columns: Int) {
        appPreferences.setListView(false)
        appPreferences.setGridColumns(columns)
    }

    fun toggleListView() {
        appPreferences.setListView(!appPreferences.isListView.value)
    }

    fun toggleSelectDay(dayItemIds: List<Long>) {
        if (dayItemIds.isEmpty()) return
        _uiState.update { state ->
            val updated = state.selectedIds.toMutableSet()
            val allSelected = dayItemIds.all { it in updated }
            if (allSelected) updated.removeAll(dayItemIds.toSet())
            else updated.addAll(dayItemIds)
            state.copy(selectedIds = updated)
        }
    }

    fun favoriteSelected() {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            galleryRepository.setFavoriteBatch(ids, favorite = true)
            _uiState.update {
                it.copy(selectedIds = emptySet(), statusMessage = "Added ${ids.size} item(s) to Favourites.")
            }
        }
    }

    fun addSelectedToAlbum(albumId: String) {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            galleryRepository.addMediaToCustomAlbum(albumId, ids)
            _uiState.update {
                it.copy(selectedIds = emptySet(), statusMessage = "Added ${ids.size} item(s) to album.")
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

        viewModelScope.launch(Dispatchers.IO) {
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
                            statusMessage = "Moved ${result.stagedVaultIds.size} item(s) to Locked folder."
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
                    it.copy(isBusy = false, statusMessage = "Failed to lock items: ${t.localizedMessage ?: "Unknown error"}")
                }
            }
        }
    }

    fun moveSelectedToBin(hasMediaLocationPermission: Boolean) {
        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty() || _uiState.value.isBusy) return

        viewModelScope.launch(Dispatchers.IO) {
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
                            statusMessage = "Moved ${result.stagedBinIds.size} item(s) to Trash."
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
                    it.copy(isBusy = false, statusMessage = "Failed to move to Trash: ${t.localizedMessage ?: "Unknown error"}")
                }
            }
        }
    }

    fun onDeleteRequestResult(accepted: Boolean) {
        val pending = _uiState.value.pendingDelete ?: return
        _uiState.update { it.copy(pendingDelete = null) }

        viewModelScope.launch(Dispatchers.IO) {
            when (pending.kind) {
                PendingDeleteKind.LOCK_TO_VAULT -> {
                    if (accepted) {
                        runCatching { vaultRepository.confirmLockCompleted(pending.stagedOriginalIds) }
                        _uiState.update {
                            it.copy(selectedIds = emptySet(), statusMessage = "Moved ${pending.stagedIds.size} item(s) to Locked folder.")
                        }
                    } else {
                        runCatching { vaultRepository.rollbackStagedLock(pending.stagedIds) }
                        _uiState.update { it.copy(statusMessage = "Cancelled. Originals kept in gallery.") }
                    }
                }
                PendingDeleteKind.MOVE_TO_BIN -> {
                    if (accepted) {
                        runCatching { binRepository.confirmMoveToBin(pending.stagedOriginalIds) }
                        _uiState.update {
                            it.copy(selectedIds = emptySet(), statusMessage = "Moved ${pending.stagedIds.size} item(s) to Trash.")
                        }
                    } else {
                        runCatching { binRepository.rollbackStagedBin(pending.stagedIds) }
                        _uiState.update { it.copy(statusMessage = "Delete cancelled. Originals kept in gallery.") }
                    }
                }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
