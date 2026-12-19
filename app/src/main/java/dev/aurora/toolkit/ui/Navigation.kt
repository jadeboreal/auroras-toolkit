package dev.aurora.toolkit.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aurora.toolkit.data.NavLayout
import dev.aurora.toolkit.data.NavStyle
import dev.aurora.toolkit.data.ThemeName

@Composable
internal fun HorizontalNavigation(current: Page, style: NavStyle, layout: NavLayout, compactConfig: String?, modifier: Modifier = Modifier, onSelect: (Page) -> Unit) {
    val palette = LocalPalette.current
    val navShape = shape()
    val holo = LocalThemeName.current == ThemeName.HOLO
    val compact = layout == NavLayout.COMPACT
    val compactItems = remember(compactConfig) { CompactNavigation.read(compactConfig) }
    val compactPages = compactItems.pinned
    val tabs: List<Page?> = if (compact) {
        compactPages + if (compactItems.more.isNotEmpty()) listOf(null) else emptyList()
    } else Page.entries.filter { it.inTabs }
    var toolsOpen by rememberSaveable { mutableStateOf(false) }
    val labelStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val scrollState = rememberScrollState()
    val motion = LocalInterfaceMotion.current
    val labels = tabs.map { page ->
        when {
            page == null -> "more"
            else -> page.title.lowercase(java.util.Locale.ROOT)
        }
    }
    val widths = labels.mapIndexed { index, label ->
        if (style == NavStyle.ICONS || tabs[index] == Page.HOME) 46.dp else with(density) { measurer.measure(AnnotatedString(label), style = labelStyle, maxLines = 1).size.width.toDp() } + 24.dp
    }

    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp).then(modifier),
        contentAlignment = Alignment.Center
    ) {
        val naturalWidth = widths.fold(4.dp) { total, width -> total + width }
        val overflow = layout == NavLayout.CLASSIC && naturalWidth > maxWidth
        val fontScale = if (overflow) 1f else (maxWidth / naturalWidth).coerceIn(0.62f, 1f)
        val viewport = Modifier.fillMaxWidth().clip(navShape)
            .border(1.dp, Base.border, navShape)
        Box(viewport) {
            FrostedBackdrop(Modifier.matchParentSize(), tint = 0.52f)
            Row(
                Modifier.fillMaxWidth().then(if (overflow) Modifier.horizontalScroll(scrollState) else Modifier)
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { index, page ->
                    val selected = if (page != null) page == current else current !in compactPages
                    val selectionColor by animateColorAsState(
                        if (selected) palette.button else Color.Transparent,
                        if (motion) tween(180) else snap(), label = "tab selection"
                    )
                    Box(
                        (if (overflow) Modifier.width(widths[index]) else Modifier.weight(widths[index].value))
                            .heightIn(min = 48.dp)
                            .clip(shape(0.7f))
                            .background(selectionColor)
                            .selectable(selected = selected, role = Role.Tab) {
                                if (page == null) toolsOpen = true else onSelect(page)
                            }
                            .semantics { contentDescription = (page?.title ?: "More").lowercase(java.util.Locale.ROOT) },
                        contentAlignment = Alignment.Center
                    ) {
                        val tint = if (holo && selected) palette.link else Color.White
                        if (style == NavStyle.ICONS || page == Page.HOME) {
                            TabIcon(page, tint, 22.dp * fontScale.coerceAtLeast(0.72f))
                        } else Text(
                            labels[index],
                            style = labelStyle.copy(fontSize = labelStyle.fontSize * fontScale),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = tint
                        )
                        if (holo && selected) {
                            HorizontalDivider(Modifier.align(Alignment.BottomCenter), color = palette.link, thickness = 2.dp)
                        }
                        if (page == null) {
                            DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false }) {
                                compactItems.more.forEach { tool ->
                                    DropdownMenuItem(text = { Text(tool.title) },
                                        leadingIcon = { TabIcon(tool, MaterialTheme.colorScheme.onSurface, 19.dp) }, onClick = {
                                        toolsOpen = false
                                        onSelect(tool)
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SidebarNavigation(current: Page, style: NavStyle, onSelect: (Page) -> Unit) {
    val pages = remember { Page.entries.filter { it.inTabs } }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = pages.indexOf(current).coerceAtLeast(0))
    val palette = LocalPalette.current
    val motion = LocalInterfaceMotion.current

    LaunchedEffect(current) {
        val index = pages.indexOf(current)
        if (index >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            list.scrollToItem(index)
        }
    }
    BoxWithConstraints {
        val width = when {
            style == NavStyle.ICONS -> 60.dp
            maxWidth >= 600.dp -> 148.dp
            else -> 96.dp
        }
        val navShape = shape()
        Box(
            Modifier.width(width).fillMaxHeight().padding(start = 4.dp, top = 8.dp, bottom = 8.dp)
                .clip(navShape).border(1.dp, Base.border, navShape)
        ) {
            FrostedBackdrop(Modifier.matchParentSize(), tint = 0.52f)
            LazyColumn(
                modifier = Modifier.fillMaxHeight().fillMaxWidth().padding(3.dp).fadeScrollEdges(
                    fromStart = {
                        if (list.firstVisibleItemIndex > 0) Float.MAX_VALUE else list.firstVisibleItemScrollOffset.toFloat()
                    },
                    fromEnd = { if (list.canScrollForward) Float.MAX_VALUE else 0f }
                ),
                state = list,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                items(pages, key = { it.name }) { page ->
                    val selected = page == current
                    val color by animateColorAsState(
                        if (selected) palette.button else Color.Transparent,
                        if (motion) tween(180) else snap(),
                        label = "sidebar selection"
                    )
                    val tint = if (selected && LocalThemeName.current == ThemeName.HOLO) palette.link else Color.White
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape(0.7f))
                            .background(color)
                            .selectable(selected = selected, role = Role.Tab) { onSelect(page) }
                            .semantics { contentDescription = page.title }
                            .padding(horizontal = 2.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        TabIcon(page, tint, 22.dp)
                        if (style == NavStyle.LABELS) {
                            Text(
                                page.title,
                                color = tint,
                                style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
