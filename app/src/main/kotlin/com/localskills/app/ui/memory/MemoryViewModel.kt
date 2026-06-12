package com.localskills.app.ui.memory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.localskills.app.data.db.entity.MemoryEntity
import com.localskills.app.data.repo.MemoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class MemoryViewModel @Inject constructor(
    private val memoryRepository: MemoryRepository,
) : ViewModel() {

    private val query = MutableStateFlow("")

    val state: StateFlow<MemoryUiState> = combine(
        memoryRepository.observeAll(),
        query,
    ) { memories, search ->
        val trimmed = search.trim()
        val filtered = if (trimmed.isBlank()) {
            memories
        } else {
            memories.filter { memory ->
                memory.title.orEmpty().contains(trimmed, ignoreCase = true) ||
                    memory.type.contains(trimmed, ignoreCase = true) ||
                    memory.body.contains(trimmed, ignoreCase = true) ||
                    memory.tags.any { it.contains(trimmed, ignoreCase = true) }
            }
        }
        MemoryUiState(
            memories = filtered,
            query = search,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MemoryUiState(),
    )

    fun updateQuery(value: String) {
        query.value = value
    }

    fun save(memory: MemoryEntity, title: String, type: String, body: String, tags: String) {
        viewModelScope.launch {
            memoryRepository.upsert(
                memory.copy(
                    title = title.trim().ifBlank { null },
                    type = type.trim().ifBlank { "note" },
                    body = body,
                    tags = tags.split(',')
                        .map { it.trim() }
                        .filter { it.isNotBlank() },
                ),
            )
        }
    }

    fun delete(memory: MemoryEntity) {
        viewModelScope.launch { memoryRepository.delete(memory.id) }
    }

    fun clearAll() {
        viewModelScope.launch { memoryRepository.clear() }
    }
}

data class MemoryUiState(
    val memories: List<MemoryEntity> = emptyList(),
    val query: String = "",
)
