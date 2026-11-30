package com.kyamoun.badboud.ui.service

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
internal data class ShareRequest(
    val id: String, val draft: SharedDraft, val targetId: String?, val finishTaskOnCancel: Boolean,
)

@Serializable
internal data class ShareDestination(val setupId: String, val serviceId: String, val open: Boolean)

@Serializable
private data class ShareNavigation(
    val request: ShareRequest? = null,
    val destination: ShareDestination? = null,
    val homeRevision: Int = 0,
)

/** The incoming share belongs to the task, including while authentication or onboarding is visible. */
internal class ShareCapture(private val saved: SavedStateHandle) : ViewModel() {
    private var navigation by mutableStateOf(saved.get<String>("shareNavigation")?.let {
        ConfigCodec.json.decodeFromString(ShareNavigation.serializer(), it)
    } ?: ShareNavigation())

    val request get() = navigation.request
    val destination get() = navigation.destination
    val homeRevision get() = navigation.homeRevision
    var saving by mutableStateOf(false)
        private set
    var error by mutableStateOf<Int?>(null)
        private set

    private fun remember(next: ShareNavigation) {
        saved["shareNavigation"] = ConfigCodec.json.encodeToString(ShareNavigation.serializer(), next)
        navigation = next
    }

    fun receive(draft: SharedDraft, targetId: String?, newTask: Boolean) {
        val incoming = ShareRequest(UUID.randomUUID().toString(), draft, targetId,
            newTask || request?.finishTaskOnCancel == true)
        remember(navigation.copy(request = incoming, destination = null))
        saving = false
        error = null
    }

    fun dismiss() {
        remember(navigation.copy(request = null, destination = null))
        saving = false
        error = null
    }

    fun arrived(at: ShareDestination) {
        if (destination == at) remember(navigation.copy(destination = null))
    }

    fun save(app: AppServices, targetId: String, original: Service?, draft: Service, group: Group?, duplicateId: String?) {
        finishInHome(app, ShareDestination(targetId, draft.id, open = false)) { config ->
            config.saveSharedService(targetId, original, draft, group, duplicateId)
        }
    }

    fun open(app: AppServices, targetId: String, existing: Service) {
        finishInHome(app, ShareDestination(targetId, existing.id, open = true)) { config ->
            val target = config.setups.find { it.id == targetId }
            config.takeIf { target?.services?.any { it.id == existing.id && it.kind == existing.kind && it.url == existing.url } == true }
                ?.copy(activeSetupId = targetId)
        }
    }

    private fun finishInHome(app: AppServices, result: ShareDestination, change: (Config) -> Config?) {
        val id = request?.id ?: return
        if (saving) return
        saving = true
        error = null
        viewModelScope.launch {
            try {
                app.configStore.update { change(it) ?: throw ShareEditConflict() }
                if (request?.id == id) {
                    remember(ShareNavigation(destination = result, homeRevision = homeRevision + 1))
                    app.shareShortcuts.reportUsed(result.setupId)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (request?.id == id) error = when (failure) {
                    is SharedServiceDuplicate -> R.string.share_duplicate_changed
                    is ShareEditConflict -> R.string.service_edit_conflict
                    else -> R.string.save_failed
                }
            } finally {
                if (request?.id == id || request == null) saving = false
            }
        }
    }

    private class ShareEditConflict : IllegalStateException()
}
