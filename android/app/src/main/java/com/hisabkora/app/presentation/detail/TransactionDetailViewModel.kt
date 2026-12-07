package com.hisabkora.app.presentation.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.model.Transaction
import com.hisabkora.app.domain.repo.TransactionRepository
import com.hisabkora.app.sync.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class TransactionDetailViewModel @Inject constructor(
    private val repo: TransactionRepository,
    private val syncScheduler: SyncScheduler,
) : ViewModel() {

    private val _state = MutableStateFlow(TransactionDetailUiState())
    val state: StateFlow<TransactionDetailUiState> = _state.asStateFlow()

    private val _events = MutableStateFlow<DetailEvent?>(null)
    val events: StateFlow<DetailEvent?> = _events.asStateFlow()

    fun load(transactionId: String) {
        if (_state.value.loadedId == transactionId) return
        val uuid = runCatching { UUID.fromString(transactionId) }.getOrNull() ?: return
        _state.update { it.copy(loadedId = transactionId, isLoading = true) }
        viewModelScope.launch {
            repo.observeById(uuid).collectLatest { tx ->
                _state.update { it.copy(transaction = tx, isLoading = false) }
            }
        }
    }

    fun requestDelete() = _state.update { it.copy(showDeleteConfirm = true) }

    fun dismissDelete() = _state.update { it.copy(showDeleteConfirm = false) }

    fun confirmDelete() {
        val tx = _state.value.transaction ?: return
        if (_state.value.isDeleting) return
        _state.update { it.copy(isDeleting = true, showDeleteConfirm = false) }
        viewModelScope.launch {
            val result = repo.delete(tx.id)
            if (result.isSuccess) {
                tx.receiptPath?.let { path ->
                    withContext(Dispatchers.IO) { runCatching { File(path).delete() } }
                }
                syncScheduler.enqueueNow()
                _events.value = DetailEvent.Deleted
            } else {
                _state.update { it.copy(isDeleting = false) }
            }
        }
    }

    fun consumeEvent() {
        _events.value = null
    }
}

data class TransactionDetailUiState(
    val loadedId: String? = null,
    val isLoading: Boolean = true,
    val transaction: Transaction? = null,
    val showDeleteConfirm: Boolean = false,
    val isDeleting: Boolean = false,
)

sealed interface DetailEvent {
    data object Deleted : DetailEvent
}
