package de.wissensatlas.app.ui

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import de.wissensatlas.app.AppContainer
import de.wissensatlas.app.R
import de.wissensatlas.app.data.ContentState
import kotlinx.serialization.Serializable

@Serializable data object DiscoverRoute
@Serializable data object SearchRoute
@Serializable data object LibraryRoute
@Serializable data object SettingsRoute
@Serializable data class ArticleRoute(val id: String, val resume: Boolean = false)
@Serializable data class ComparisonRoute(val id: String)
@Serializable data class TimelineRoute(val id: String)
@Serializable data class CollectionRoute(val id: Long)

/** Knoten im Themenbaum. Alle Angaben schränken gemeinsam ein. */
@Serializable data class TopicsRoute(
    val subject: String? = null,
    val subtopic: String? = null,
    val type: String? = null,
    val land: String? = null,
    val fromYear: Int? = null,
    val toYear: Int? = null,
    /** „laender“, „zeiten“, „vergleiche“ oder „zeitleisten“. */
    val list: String? = null,
)

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer fehlt") }
val LocalContent = staticCompositionLocalOf { ContentState() }

@Composable
inline fun <reified T : ViewModel> appViewModel(
    key: String? = null,
    crossinline create: (AppContainer, SavedStateHandle) -> T,
): T {
    val container = LocalContainer.current
    return viewModel(key = key, factory = viewModelFactory { initializer { create(container, createSavedStateHandle()) } })
}

private enum class Tab(val label: String, val route: Any, @param:DrawableRes val icon: Int, @param:DrawableRes val selected: Int) {
    DISCOVER("Entdecken", DiscoverRoute, R.drawable.ic_explore, R.drawable.ic_explore_fill),
    TOPICS("Themen", TopicsRoute(), R.drawable.ic_topics, R.drawable.ic_topics_fill),
    SEARCH("Suche", SearchRoute, R.drawable.ic_search, R.drawable.ic_search),
    LIBRARY("Bibliothek", LibraryRoute, R.drawable.ic_library, R.drawable.ic_library_fill),
    ;

    companion object {
        fun of(destination: NavDestination?): Tab? = when {
            destination == null -> null
            destination.hasRoute<DiscoverRoute>() -> DISCOVER
            destination.hasRoute<TopicsRoute>() -> TOPICS
            destination.hasRoute<SearchRoute>() -> SEARCH
            destination.hasRoute<LibraryRoute>() || destination.hasRoute<CollectionRoute>() -> LIBRARY
            else -> null
        }
    }
}

@Composable
fun AppRoot(container: AppContainer) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    val content by container.content.state.collectAsStateWithLifecycle()
    val startError by container.startError.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    // Bis die Einstellungen gelesen sind, bleibt der Fensterhintergrund stehen, statt kurz im falschen Modus zu blitzen.
    val current = settings ?: return

    WissensatlasTheme(current) {
        SystemBars(dark = current.isDark())
        CompositionLocalProvider(LocalContainer provides container, LocalContent provides content) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                if (content.loaded) MainScaffold(navController) else StartScreen(startError)
            }
        }
    }
}

@Composable
private fun SystemBars(dark: Boolean) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    LaunchedEffect(dark) {
        val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        activity.enableEdgeToEdge(style, style)
    }
}

@Composable
private fun StartScreen(error: String?) {
    Box(Modifier.fillMaxSize().systemBarsPadding().padding(32.dp), contentAlignment = Alignment.Center) {
        if (error == null) {
            CircularProgressIndicator()
        } else {
            Text(
                "Der mitgelieferte Wissensbestand konnte nicht gelesen werden.\n\n$error",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Vier Beschriftungen passen auf 360 dp nur bis zu dieser Vergrößerung; TalkBack liest sie unverändert vor. */
@Composable
private fun TabLabel(label: String) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.25f))) {
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MainScaffold(navController: NavHostController) {
    val entry by navController.currentBackStackEntryAsState()
    val tab = Tab.of(entry?.destination)
    var focusSearch by rememberSaveable { mutableStateOf(false) }

    fun open(target: Tab) = navController.navigate(target.route) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (tab != null) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Tab.entries.forEach { item ->
                        val selected = item == tab
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                // Erneutes Tippen führt an den Anfang des Bereichs.
                                if (selected) navController.popBackStack(item.route, inclusive = false) else open(item)
                            },
                            icon = { Icon(painterResource(if (selected) item.selected else item.icon), contentDescription = null) },
                            label = { TabLabel(item.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        val nav = AppNav(
            article = { id, resume -> navController.navigate(ArticleRoute(id, resume)) },
            comparison = { navController.navigate(ComparisonRoute(it)) },
            timeline = { navController.navigate(TimelineRoute(it)) },
            topics = { navController.navigate(it) },
            collection = { navController.navigate(CollectionRoute(it)) },
            settings = { navController.navigate(SettingsRoute) },
            search = { focusSearch = true; open(Tab.SEARCH) },
            back = { navController.popBackStack() },
        )
        NavHost(
            navController = navController,
            startDestination = DiscoverRoute,
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
        ) {
            composable<DiscoverRoute> { DiscoverScreen(nav) }
            composable<TopicsRoute> { TopicsScreen(it.toRoute(), nav) }
            composable<SearchRoute> { SearchScreen(nav, focusSearch) { focusSearch = false } }
            composable<LibraryRoute> { LibraryScreen(nav) }
            composable<CollectionRoute> { CollectionScreen(it.toRoute<CollectionRoute>().id, nav) }
            composable<ArticleRoute> { it.toRoute<ArticleRoute>().let { r -> ArticleScreen(r.id, r.resume, nav) } }
            composable<ComparisonRoute> { ComparisonScreen(it.toRoute<ComparisonRoute>().id, nav) }
            composable<TimelineRoute> { TimelineScreen(it.toRoute<TimelineRoute>().id, nav) }
            composable<SettingsRoute> { SettingsScreen(nav) }
        }
    }
}

class AppNav(
    val article: (id: String, resume: Boolean) -> Unit,
    val comparison: (String) -> Unit,
    val timeline: (String) -> Unit,
    val topics: (TopicsRoute) -> Unit,
    val collection: (Long) -> Unit,
    val settings: () -> Unit,
    val search: () -> Unit,
    val back: () -> Unit,
)
