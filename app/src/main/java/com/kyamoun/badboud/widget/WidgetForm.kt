package com.kyamoun.badboud.widget

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.Config
import com.kyamoun.badboud.domain.WidgetBinding
import com.kyamoun.badboud.domain.WidgetKind
import com.kyamoun.badboud.ui.components.ChoiceField
import com.kyamoun.badboud.ui.components.DashboardBar
import com.kyamoun.badboud.ui.components.EmptyState
import com.kyamoun.badboud.ui.theme.TextAction

internal val WidgetKind.title: Int get() = when (this) {
    WidgetKind.Vpn -> R.string.widget_vpn_name
    WidgetKind.Services -> R.string.widget_services_name
    WidgetKind.Status -> R.string.widget_status_name
    WidgetKind.Service -> R.string.widget_service_name
    WidgetKind.Timers -> R.string.widget_timers_name
}

private enum class WidgetFilter(val label: Int) {
    All(R.string.widget_filter_all), Group(R.string.widget_filter_group), Selected(R.string.widget_filter_picked),
}

@Composable
internal fun WidgetForm(
    config: Config, kind: WidgetKind, saved: WidgetBinding?, busy: Boolean, error: Int?, saveLabel: Int,
    cancel: () -> Unit, onSave: (WidgetBinding) -> Unit,
) {
    var setupId by rememberSaveable { mutableStateOf(saved?.setupId ?: config.activeSetupId) }
    val setup = config.setups.find { it.id == setupId }
    val initial = saved?.takeIf { it.setupId == setupId }
    var filter by rememberSaveable(setupId) { mutableStateOf(when {
        initial?.groupId != null -> WidgetFilter.Group
        initial?.serviceIds?.isNotEmpty() == true -> WidgetFilter.Selected
        else -> WidgetFilter.All
    }) }
    var groupId by rememberSaveable(setupId) { mutableStateOf(initial?.groupId ?: setup?.groups?.singleOrNull()?.id) }
    var serviceId by rememberSaveable(setupId) { mutableStateOf(initial?.serviceId ?: setup?.services?.singleOrNull()?.id) }
    var selected by rememberSaveable(setupId) {
        mutableStateOf(ArrayList(initial?.serviceIds.orEmpty().filter { id -> setup?.services?.any { it.id == id } == true }))
    }
    LaunchedEffect(setupId, setup?.services) {
        val currentIds = setup?.services.orEmpty().mapTo(mutableSetOf()) { it.id }
        selected = ArrayList(selected.filter { it in currentIds })
    }
    val candidate = when (kind) {
        WidgetKind.Service -> WidgetBinding(kind, setupId, serviceId = serviceId)
        WidgetKind.Services -> when (filter) {
            WidgetFilter.All -> WidgetBinding(kind, setupId)
            WidgetFilter.Group -> groupId?.let { WidgetBinding(kind, setupId, groupId = it) }
            WidgetFilter.Selected -> selected.takeIf { it.isNotEmpty() }?.let { WidgetBinding(kind, setupId, serviceIds = it) }
        }
        else -> WidgetBinding(kind, setupId)
    }
    val valid = setup != null && candidate?.servicesIn(setup) != null
    val back = { if (!busy) cancel() }
    BackHandler(onBack = back)
    Scaffold(topBar = { DashboardBar(stringResource(kind.title), back, 0) {} }, bottomBar = {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
            TextAction(enabled = !busy, onClick = cancel) { Text(stringResource(R.string.cancel)) }
            Button(enabled = valid && !busy, onClick = { candidate?.let(onSave) }, shape = MaterialTheme.shapes.small) {
                Text(stringResource(saveLabel))
            }
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
                item {
                    ChoiceField(stringResource(R.string.setup_label), config.setups.map { it.id }, setupId, { id ->
                        config.setups.find { it.id == id }?.name ?: stringResource(R.string.widget_setup_choose)
                    }, { setupId = it })
                }
                if (setup != null && kind == WidgetKind.Service) item {
                    if (setup.services.isEmpty()) EmptyState(stringResource(R.string.no_services)) else
                        ChoiceField(stringResource(R.string.widget_service_label), setup.services.map { it.id }, serviceId.orEmpty(),
                            { id -> setup.services.find { it.id == id }?.name ?: stringResource(R.string.widget_service_choose) },
                            { serviceId = it })
                }
                if (setup != null && kind == WidgetKind.Services) {
                    item {
                        val choices = WidgetFilter.entries.filter { it != WidgetFilter.Group || setup.groups.isNotEmpty() }
                        ChoiceField(stringResource(R.string.services), choices, filter, { stringResource(it.label) }, { filter = it })
                    }
                    when (filter) {
                        WidgetFilter.All -> Unit
                        WidgetFilter.Group -> item {
                            ChoiceField(stringResource(R.string.group), setup.groups.map { it.id }, groupId.orEmpty(),
                                { id -> setup.groups.find { it.id == id }?.name ?: stringResource(R.string.widget_group_choose) },
                                { groupId = it })
                        }
                        WidgetFilter.Selected -> {
                            if (setup.services.isEmpty()) item { EmptyState(stringResource(R.string.no_services)) }
                            items(setup.services, key = { it.id }) { service ->
                                val checked = service.id in selected
                                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox) { pick ->
                                    selected = ArrayList(selected).apply { if (pick) add(service.id) else remove(service.id) }
                                }, verticalAlignment = Alignment.CenterVertically) {
                                    Text(service.name, Modifier.weight(1f))
                                    Checkbox(checked, onCheckedChange = null)
                                }
                            }
                        }
                    }
                }
                if (error != null) item { Text(stringResource(error), color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
