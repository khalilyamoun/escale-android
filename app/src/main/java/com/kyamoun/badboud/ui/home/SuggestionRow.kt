package com.kyamoun.badboud.ui.home

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.kyamoun.badboud.ui.components.SectionHeading
import com.kyamoun.badboud.ui.components.FormDialog
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.data.ProbeSeries
import com.kyamoun.badboud.data.currentRoute
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.launcher.openDrawerApp
import com.kyamoun.badboud.ui.launcher.LauncherAppTile
import com.kyamoun.badboud.ui.quality.QualityIndicator
import com.kyamoun.badboud.ui.theme.LocalTheme
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Keep the ranking outside the scrolling item so recycling a row cannot resample its context. */
@Composable
internal fun homeSuggestions(services: AppServices, config: Config, history: Map<String,ProbeSeries>,
                             checks: Map<String, HealthResult>,
                             unreachable: Boolean, onOpen: (Service)->Unit, onDetails: (Service)->Unit, onBlock: (String)->Unit,
                             onAppFailure: ()->Unit): @Composable ()->Unit {
    val options = LocalTheme.current.theme.suggestions
    if (options.position == SuggestionPosition.Off) return {}
    val apps by services.launcherApps.apps.collectAsStateWithLifecycle()
    val appsById = remember(apps) { apps.associateBy(DrawerApp::id) }
    val servicesById = remember(config.services) { config.services.associateBy(Service::id) }
    val latestConfig by rememberUpdatedState(config)
    val latestHistory by rememberUpdatedState(history)
    val serverDown by rememberUpdatedState(unreachable)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val cleared by services.usage.clearRevision.collectAsStateWithLifecycle()
    // Only changes to eligibility, history consent or explicit layout settings invalidate a ranking between resumes.
    val eligibleApps = remember(appsById) { appsById.keys }
    val eligibleServices = remember(config.services) { config.services.map { it.id to it.needsVpn }.toSet() }
    val excluded = config.blockedSuggestions + if (options.position == SuggestionPosition.AboveDock)
        config.dockKeys() else emptyList()
    var ranked by remember(cleared) { mutableStateOf(emptyList<Suggestible>()) }
    LaunchedEffect(lifecycle,options,eligibleApps,eligibleServices,excluded,cleared,config.privacy.includeExternal) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val current = latestConfig
                val probes = latestHistory
                val down = serverDown
                val inventory = apps
                ranked = withContext(Dispatchers.IO) {
                    val events = services.usage.snapshot(current.activeSetupId,current.privacy.includeExternal,inventory)
                    val now = ZonedDateTime.now()
                    val candidates = current.services.map { service ->
                        val series = probes[service.id]?.takeIf { it.url == service.url }
                        val lost = service.probeEnabled && current.connectionQuality.enabled && series != null &&
                            series.samples.lastOrNull()?.error != null
                        Suggestible(service.id,ItemKind.Service,service.needsVpn,lost)
                    } + inventory.map { Suggestible(it.id,ItemKind.App) }
                    rankSuggestions(candidates,events,RankingContext(now.toInstant().toEpochMilli(),now.hour,
                        now.dayOfWeek.value,currentRoute(services.context),down),excluded,options.count)
                }
                delay(15*60_000L)
            }
        }
    }
    var menu by remember { mutableStateOf<Suggestible?>(null) }
    val visible = ranked.filter { it.key !in excluded && when(it.kind) {
        ItemKind.Service -> it.id in servicesById
        ItemKind.App -> it.id in appsById
    } }
    menu?.let { item ->
        val label = if (item.kind == ItemKind.App) appsById[item.id]?.label else servicesById[item.id]?.name
        FormDialog(onDismissRequest={ menu=null },title={ Text(label.orEmpty()) },
            confirmButton={ TextAction(onClick={ menu=null; onBlock(item.key) }) { Text(stringResource(R.string.usage_block)) } },
            dismissButton={ TextAction(onClick={ menu=null }) { Text(stringResource(R.string.cancel)) } })
    }
    return {
        if (visible.isNotEmpty()) Column(Modifier.padding(top = 16.dp, bottom = 8.dp)) {
            if (options.showTitle) SectionHeading(stringResource(R.string.usage_suggestions), Modifier.padding(bottom = 8.dp))
            LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                items(visible,key={ it.key }) { item ->
                    val tile = Modifier.combinedClickable(onClick={
                        if (item.kind==ItemKind.Service) servicesById[item.id]?.let(onOpen)
                        else appsById[item.id]?.let { if (!openDrawerApp(services,it)) onAppFailure() }
                    }, onLongClick={
                        if (item.kind == ItemKind.Service) servicesById[item.id]?.let(onDetails)
                        else menu = item
                    })
                    if (item.kind==ItemKind.App) appsById[item.id]?.let { LauncherAppTile(services,it,tile) }
                    else servicesById[item.id]?.let { service ->
                        SmallServiceTile(services, service, config.appearance.iconStyle, tile) {
                            QualityIndicator(service, config.connectionQuality, history[service.id], checks[service.checkId])
                        }
                    }
                }
            }
        }
    }
}
