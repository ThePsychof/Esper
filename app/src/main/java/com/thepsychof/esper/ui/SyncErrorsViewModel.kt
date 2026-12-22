package com.thepsychof.esper.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.ProviderCatalog
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class SyncErrorRow(val eventId: String, val provider: String, val message: String)

class SyncErrorsViewModel(application: Application) : AndroidViewModel(application) {
    private val database = DatabaseProvider.get(application)

    val rows: StateFlow<List<SyncErrorRow>> = database.syncRecordDao().observeFailedEvents()
        .map { records ->
            records.mapNotNull { record ->
                val info = ProviderCatalog.all.firstOrNull { record.operation.startsWith(it.operationPrefix) }
                    ?: return@mapNotNull null
                SyncErrorRow(
                    eventId = record.entityId,
                    provider = info.name,
                    message = record.lastError?.takeIf { it.isNotBlank() } ?: "Failed. Try again.",
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}