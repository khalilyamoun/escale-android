package com.kyamoun.escale.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kyamoun.escale.data.FlameImporter
import com.kyamoun.escale.domain.FlamePreview
import com.kyamoun.escale.domain.Service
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

    fun fetch(importer: FlameImporter, url: String) = load { importer.preview(url.trim()) }

    /** Any dashboard source: an address fetch or a picked file. */
    fun load(read: suspend () -> FlamePreview) {
        clearSource()
        loading = true
        request = viewModelScope.launch {
            try {
                val data = read()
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
