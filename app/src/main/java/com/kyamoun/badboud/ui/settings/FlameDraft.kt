package com.kyamoun.badboud.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kyamoun.badboud.data.FlameImporter
import com.kyamoun.badboud.domain.FlamePreview
import com.kyamoun.badboud.domain.Service
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A large import preview stays in memory through rotation and the app lock. */
class FlameDraft : ViewModel() {
    private var session by mutableStateOf<String?>(null)
    private var request: Job? = null
    var preview by mutableStateOf<FlamePreview?>(null)
        private set
    var selected by mutableStateOf<Set<String>>(emptySet())
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf(false)
        private set

    fun isOpen(id: String) = session == id

    fun open(id: String) {
        if (session != id) {
            clearSource()
            session = id
        }
    }

    fun clearSource() {
        request?.cancel()
        preview = null
        selected = emptySet()
        loading = false
        error = false
    }

    fun fetch(importer: FlameImporter, url: String) {
        clearSource()
        loading = true
        request = viewModelScope.launch {
            try {
                val data = importer.preview(url.trim())
                preview = data
                selected = data.services.map(Service::id).toSet()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = true
            }
            loading = false
        }
    }
}
