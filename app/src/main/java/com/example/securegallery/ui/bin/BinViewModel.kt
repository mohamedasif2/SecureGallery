package com.example.securegallery.ui.bin

import android.content.IntentSender
import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.securegallery.data.repository.BinRepository
import com.example.securegallery.data.repository.GalleryRepository
import com.example.securegallery.domain.model.BinItem
import com.example.securegallery.domain.model.SystemTrashItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BinUiState(
    val selectedIds: Set<String> = emptySet(),
    val selectedSystemIds: Set<Long> = emptySet(),
    val systemTrashItems: List<SystemTrashItem> = emptyList(),
    val isWorking: Boolean = false,
    val statusMessage: String? = null,
    val pendingIntentSender: IntentSender? = null,
    val pendingIsRestore: Boolean = false
)

@HiltViewModel
class BinViewModel @Inject constructor(
    private val binRepository: BinRepository,
    private val galleryRepository: GalleryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BinUiState())
    val uiState: StateFlow<BinUiState> = _uiState.asStateFlow()

    val isUsingSystemTrash: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    val binItems: StateFlow<List<BinItem>> = binRepository.observeAllBinItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            binRepository.purgeExpired()
            if (isUsingSystemTrash) {
                val trashed = binRepository.loadSystemTrashItems()
                _uiState.update { it.copy(systemTrashItems = trashed) }
            }
        }
    }

    fun toggleSelection(binId: String) {
        _uiState.update { state ->
            val updated = state.selectedIds.toMutableSet()
            if (!updated.add(binId)) updated.remove(binId)
            state.copy(selectedIds = updated)
        }
    }

    fun toggleSystemSelection(id: Long) {
        _uiState.update { state ->
            val updated = state.selectedSystemIds.toMutableSet()
            if (!updated.add(id)) updated.remove(id)
            state.copy(selectedSystemIds = updated)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedIds = emptySet(), selectedSystemIds = emptySet()) }
    }

    fun restoreSelected() {
        if (isUsingSystemTrash) {
            val selected = _uiState.value.systemTrashItems.filter { it.id in _uiState.value.selectedSystemIds }
            if (selected.isEmpty()) return
            val sender = binRepository.createSystemRestoreRequest(selected.map { Uri.parse(it.uri) })
            if (sender != null) {
                _uiState.update { it.copy(pendingIntentSender = sender, pendingIsRestore = true) }
            }
            return
        }

        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty() || _uiState.value.isWorking) return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, statusMessage = null) }
            try {
                val items = binRepository.getByIds(ids)
                val restored = binRepository.restoreFromBin(items)
                _uiState.update {
                    it.copy(
                        selectedIds = emptySet(),
                        isWorking = false,
                        statusMessage = "Restored $restored item(s)."
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isWorking = false,
                        statusMessage = "Restore failed: ${t.localizedMessage ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun deleteSelectedPermanently() {
        if (isUsingSystemTrash) {
            val selected = _uiState.value.systemTrashItems.filter { it.id in _uiState.value.selectedSystemIds }
            if (selected.isEmpty()) return
            val sender = binRepository.createSystemPermanentDeleteRequest(selected.map { Uri.parse(it.uri) })
            if (sender != null) {
                _uiState.update { it.copy(pendingIntentSender = sender, pendingIsRestore = false) }
            }
            return
        }

        val ids = _uiState.value.selectedIds.toList()
        if (ids.isEmpty() || _uiState.value.isWorking) return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, statusMessage = null) }
            val items = binRepository.getByIds(ids)
            binRepository.deletePermanently(items)
            _uiState.update {
                it.copy(
                    selectedIds = emptySet(),
                    isWorking = false,
                    statusMessage = "Deleted ${items.size} item(s) permanently."
                )
            }
        }
    }

    fun emptyBin() {
        if (isUsingSystemTrash) {
            val all = _uiState.value.systemTrashItems
            if (all.isEmpty()) return
            val sender = binRepository.createSystemPermanentDeleteRequest(all.map { Uri.parse(it.uri) })
            if (sender != null) {
                _uiState.update { it.copy(pendingIntentSender = sender, pendingIsRestore = false) }
            }
            return
        }

        if (_uiState.value.isWorking) return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, statusMessage = null) }
            binRepository.emptyBin()
            _uiState.update {
                it.copy(
                    selectedIds = emptySet(),
                    isWorking = false,
                    statusMessage = "Bin emptied."
                )
            }
        }
    }

    fun onSystemActionResult(accepted: Boolean) {
        val wasRestore = _uiState.value.pendingIsRestore
        _uiState.update { it.copy(pendingIntentSender = null, selectedSystemIds = emptySet()) }
        if (accepted) {
            galleryRepository.triggerSync(replace = true)
            _uiState.update {
                it.copy(statusMessage = if (wasRestore) "Restored to gallery." else "Deleted permanently.")
            }
        }
        refresh()
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
