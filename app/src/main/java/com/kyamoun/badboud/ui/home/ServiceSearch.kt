package com.kyamoun.badboud.ui.home

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.quality.QualityIndicator

@Composable
internal fun ServiceSearch(services: AppServices, config: Config, onOpen: (Service)->Unit,
                           onDetails: (Service)->Unit, onDismiss: ()->Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val result = remember(config.services,config.groups,query) { searchServices(config.services,config.groups,query) }
    val focus=remember { FocusRequester() }
    val probes by services.probes.history.collectAsStateWithLifecycle()
    val checks by services.healthChecker.results.collectAsStateWithLifecycle()
    Dialog(onDismissRequest=onDismiss) {
        Surface(shape=MaterialTheme.shapes.medium) {
            Column(Modifier.fillMaxWidth().heightIn(max=480.dp).padding(16.dp)) {
                OutlinedTextField(query,{ query=it },Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent {
                    when(it.key) {
                        Key.Enter,Key.NumPadEnter -> { if(it.type==KeyEventType.KeyUp) result.firstOrNull()?.let(onOpen); true }
                        Key.Escape -> { if(it.type==KeyEventType.KeyUp) onDismiss(); true }
                        else -> false
                    }
                },label={ Text(stringResource(R.string.search_services)) },singleLine=true,
                    keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
                    keyboardActions=KeyboardActions(onSearch={ result.firstOrNull()?.let(onOpen) }))
                if (result.isEmpty()) Text(stringResource(R.string.no_matching_services),Modifier.padding(vertical=12.dp))
                LazyColumn {
                    items(result,key=Service::id) { item ->
                        val inventory = serviceInventory(services, item)
                        val unavailable = inventory?.status(item).unavailableLabel()
                        Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).combinedClickable(
                                onClick = { onOpen(item) }, onLongClick = { onDetails(item) }
                            ).alpha(if (unavailable == null) 1f else .65f).padding(vertical=8.dp),
                                verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                if (item.kind == ServiceKind.App) {
                                    ServiceIcon(services, item, config.appearance.iconStyle, app = inventory?.appFor(item))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(item.name,maxLines=1,overflow=TextOverflow.Ellipsis)
                                    Text(unavailable ?: item.url.ifBlank { item.appPackage.orEmpty() }, maxLines=1,
                                        overflow=TextOverflow.MiddleEllipsis,style=MaterialTheme.typography.bodySmall,
                                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                QualityIndicator(item, config.connectionQuality, probes[item.id], checks[item.checkId])
                            }
                            IconButton(onClick={ onDetails(item) }) { LineIcon(LineGlyph.Info,description=stringResource(R.string.service_details)) }
                        }
                    }
                }
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}
