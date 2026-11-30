package com.kyamoun.escale.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.kyamoun.escale.R
import com.kyamoun.escale.ui.components.FormDialog
import com.kyamoun.escale.ui.components.LineGlyph
import com.kyamoun.escale.ui.components.LineIcon
import com.kyamoun.escale.ui.theme.TextAction
import kotlinx.coroutines.launch

private data class Slide(val title: Int, val body: Int, val glyph: LineGlyph? = null)

private val slides = listOf(
    Slide(R.string.intro_directory, R.string.intro_directory_body),
    Slide(R.string.intro_vpn, R.string.intro_vpn_body, LineGlyph.Vpn),
    Slide(R.string.intro_privacy, R.string.intro_privacy_body, LineGlyph.App),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IntroSlides(onStart: () -> Unit) {
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    var privacyDetails by rememberSaveable { mutableStateOf(false) }
    BackHandler(pager.currentPage > 0 && !privacyDetails) {
        scope.launch { pager.scrollToPage(pager.currentPage - 1) }
    }

    val current = slides[pager.settledPage]
    val announcement = stringResource(R.string.intro_announcement,
        stringResource(current.title), stringResource(current.body))
    BoxWithConstraints(Modifier.fillMaxSize().semantics { paneTitle = announcement }) {
        val pageHeight = maxHeight
        HorizontalPager(pager, modifier = Modifier.fillMaxSize()) { page ->
            val slide = slides[page]
            val last = page == slides.lastIndex
            val title = stringResource(slide.title)
            val body = stringResource(slide.body)
            val position = stringResource(R.string.intro_page_position, page + 1, slides.size)
            // Scrolling includes the footer on short screens and at large text sizes.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = pageHeight).padding(24.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (slide.glyph == null) {
                            Icon(painterResource(R.drawable.ic_escale), null, Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.primary)
                        } else CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) {
                            LineIcon(slide.glyph, Modifier.size(48.dp))
                        }
                        Column(Modifier.semantics(mergeDescendants = true) {},
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                            Text(body, style = MaterialTheme.typography.bodyLarge)
                        }
                        if (last) TextAction(onClick = { privacyDetails = true }) {
                            Text(stringResource(R.string.intro_network_details))
                        }
                    }
                    Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(Modifier.semantics { contentDescription = position },
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            repeat(slides.size) { index ->
                                val ink = if (index == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                Spacer(Modifier.size(8.dp).background(ink, CircleShape))
                            }
                        }
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                            TextAction(onClick = onStart) { Text(stringResource(R.string.skip)) }
                            Button(onClick = {
                                if (last) onStart() else scope.launch { pager.animateScrollToPage(page + 1) }
                            }, shape = MaterialTheme.shapes.small) {
                                Text(stringResource(if (last) R.string.intro_start else R.string.next))
                            }
                        }
                    }
                }
            }
        }
    }

    if (privacyDetails) FormDialog(onDismissRequest = { privacyDetails = false },
        title = { Text(stringResource(R.string.intro_network_details)) },
        text = { Text(stringResource(R.string.intro_privacy_details)) },
        confirmButton = { TextAction(onClick = { privacyDetails = false }) { Text(stringResource(R.string.close)) } })
}
