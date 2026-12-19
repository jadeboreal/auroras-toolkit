package dev.aurora.toolkit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.aurora.toolkit.data.AppSettings
import dev.aurora.toolkit.data.NavPosition
import dev.aurora.toolkit.data.SidebarSide

private data class NavigationVisibility(
    val topMenu: Boolean,
    val top: Boolean,
    val left: Boolean,
    val right: Boolean,
    val bottom: Boolean,
    val bottomMenu: Boolean
)

internal val LocalNavigationResizing = compositionLocalOf { false }

@Composable
internal fun NavigationScaffold(
    current: Page,
    settings: AppSettings,
    onSelect: (Page) -> Unit,
    content: @Composable () -> Unit
) {
    var expanded by rememberSaveable(settings.autoHideNavigation, settings.navPosition, settings.sidebarSide) {
        mutableStateOf(false)
    }
    LaunchedEffect(current) { expanded = false }
    val duration = if (settings.animations) 240 else 0
    val navigationVisible = current.inTabs && (!settings.autoHideNavigation || expanded)
    val menuVisible = current.inTabs && settings.autoHideNavigation
    val sidebarAtLeft = settings.sidebarSide == SidebarSide.LEFT
    val topMenuAtLeft = settings.navPosition == NavPosition.SIDEBAR && sidebarAtLeft
    val transition = updateTransition(
        targetState = NavigationVisibility(
            topMenu = menuVisible && settings.navPosition != NavPosition.BOTTOM,
            top = navigationVisible && settings.navPosition == NavPosition.TOP,
            left = navigationVisible && settings.navPosition == NavPosition.SIDEBAR && sidebarAtLeft,
            right = navigationVisible && settings.navPosition == NavPosition.SIDEBAR && !sidebarAtLeft,
            bottom = navigationVisible && settings.navPosition == NavPosition.BOTTOM,
            bottomMenu = menuVisible && settings.navPosition == NavPosition.BOTTOM
        ),
        label = "navigation position"
    )
    val resizing = transition.isRunning || transition.currentState != transition.targetState
    fun select(page: Page) {
        expanded = false
        onSelect(page)
    }
    BackHandler(enabled = menuVisible && expanded) { expanded = false }

    Column(Modifier.fillMaxSize()) {
        transition.AnimatedVisibility(
            visible = { it.topMenu },
            enter = expandVertically(tween(duration), expandFrom = Alignment.Top) + fadeIn(tween(duration)),
            exit = shrinkVertically(tween(duration), shrinkTowards = Alignment.Top) + fadeOut(tween(duration))
        ) {
            NavigationMenuButton(expanded, topMenuAtLeft) { expanded = !expanded }
        }
        transition.AnimatedVisibility(
            visible = { it.top },
            enter = expandVertically(tween(duration), expandFrom = Alignment.Top) + fadeIn(tween(duration)),
            exit = shrinkVertically(tween(duration), shrinkTowards = Alignment.Top) + fadeOut(tween(duration))
        ) {
            HorizontalNavigation(current, settings.navStyle, settings.navLayout, settings.compactNavigation, onSelect = ::select)
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            transition.AnimatedVisibility(
                visible = { it.left },
                enter = expandHorizontally(tween(duration), expandFrom = Alignment.Start) + fadeIn(tween(duration)),
                exit = shrinkHorizontally(tween(duration), shrinkTowards = Alignment.Start) + fadeOut(tween(duration))
            ) {
                SidebarNavigation(current, settings.navStyle, settings.navLayout, settings.compactNavigation, onSelect = ::select)
            }
            Box(Modifier.weight(1f).fillMaxSize()) {
                CompositionLocalProvider(LocalNavigationResizing provides resizing) { content() }
            }
            transition.AnimatedVisibility(
                visible = { it.right },
                enter = expandHorizontally(tween(duration), expandFrom = Alignment.End) + fadeIn(tween(duration)),
                exit = shrinkHorizontally(tween(duration), shrinkTowards = Alignment.End) + fadeOut(tween(duration))
            ) {
                SidebarNavigation(current, settings.navStyle, settings.navLayout, settings.compactNavigation, onSelect = ::select)
            }
        }
        transition.AnimatedVisibility(
            visible = { it.bottom },
            enter = expandVertically(tween(duration), expandFrom = Alignment.Bottom) + fadeIn(tween(duration)),
            exit = shrinkVertically(tween(duration), shrinkTowards = Alignment.Bottom) + fadeOut(tween(duration))
        ) {
            HorizontalNavigation(current, settings.navStyle, settings.navLayout, settings.compactNavigation,
                modifier = Modifier.padding(bottom = 6.dp), onSelect = ::select)
        }
        transition.AnimatedVisibility(
            visible = { it.bottomMenu },
            enter = expandVertically(tween(duration), expandFrom = Alignment.Bottom) + fadeIn(tween(duration)),
            exit = shrinkVertically(tween(duration), shrinkTowards = Alignment.Bottom) + fadeOut(tween(duration))
        ) {
            NavigationMenuButton(expanded, atLeft = false) { expanded = !expanded }
        }
    }
}

@Composable
private fun NavigationMenuButton(expanded: Boolean, atLeft: Boolean, toggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = if (atLeft) Arrangement.Start else Arrangement.End
    ) {
        Box(Modifier.clip(shape())) {
            FrostedBackdrop(Modifier.matchParentSize(), tint = 0.52f)
            IconButton(
                onClick = toggle,
                modifier = Modifier.semantics {
                    contentDescription = if (expanded) "Hide navigation" else "Show navigation"
                }
            ) {
                Text(if (expanded) "×" else "☰", style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}
