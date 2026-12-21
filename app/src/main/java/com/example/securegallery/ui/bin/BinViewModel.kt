package com.example.securegallery.ui.bin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.securegallery.data.repository.BinRepository
import com.example.securegallery.domain.model.BinItem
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
    val isWorking: Boolean = false,
    val statusMessage: String? = null
)

@HiltViewModel
class BinViewModel @Inject constructor(
    private val binRepository: BinRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BinUiState())
    val uiState: StateFlow<BinUiState> = _uiState.asStateFlow()

    val binItems: StateFlow<List<BinItem>> = binRepository.observeAllBinItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            binRepository.purgeExpired()
        }
    }

    fun toggleSelection(binId: String) {
        _uiState.update { state ->
            val updated = state.selectedIds.toMutableSet()
            if (!updated.add(binId)) updated.remove(binId)
            state.copy(selectedIds = updated)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedIds = emptySet()) }
    }

    fun restoreSelected() {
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

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
