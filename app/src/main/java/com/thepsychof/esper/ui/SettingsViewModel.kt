package com.thepsychof.esper.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thepsychof.esper.data.DatabaseProvider
import com.thepsychof.esper.data.DiaryExportRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val database = DatabaseProvider.get(application)
    private val export = DiaryExportRepository(database)
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    fun exportDiary(uri: Uri) = viewModelScope.launch {
        try {
            val csv = export.csv()
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { output ->
                    output.write(csv.toByteArray(Charsets.UTF_8))
                } ?: error("Could not open the selected export location.")
            }
            _message.value = "Diary CSV exported. Review it and use Letterboxd's current import format if desired; Esper did not upload anything."
            _error.value = null
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _error.value = error.message ?: "Could not export the diary CSV."
        }
    }

    fun clearMessages() {
        _message.value = null
        _error.value = null
    }
}
