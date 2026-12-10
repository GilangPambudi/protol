package dev.pambudi.protol.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.pambudi.protol.data.AppStore
import dev.pambudi.protol.data.MainTab
import dev.pambudi.protol.data.NavStyle
import dev.pambudi.protol.engine.ProxyService
import dev.pambudi.protol.ui.screens.LogScreen
import dev.pambudi.protol.ui.screens.OnboardingScreen
import dev.pambudi.protol.ui.screens.SettingsScreen
import dev.pambudi.protol.ui.screens.StatusScreen
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun AppRoot() {
    val settings by AppStore.settings.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val snack = remember(host, scope) { Snack(host, scope) }
    CompositionLocalProvider(LocalSnack provides snack) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            AnimatedContent(
                targetState = settings.onboarded,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "root",
            ) { onboarded ->
                if (onboarded) MainScreen(host) else OnboardingScreen()
            }
            if (!settings.onboarded) {
                SnackbarHost(host, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
            }
        }
    }
}

private const val HIDE_SCROLL_THRESHOLD = 6f

@Composable
private fun MainScreen(host: SnackbarHostState) {
    val context = LocalContext.current
    val settings by AppStore.settings.collectAsStateWithLifecycle()
    val engine by AppStore.engine.collectAsStateWithLifecycle()
    val tabs = settings.tabOrder.ifEmpty { MainTab.entries.toList() }
    val pager = rememberPagerState(initialPage = 0) { tabs.size }
    val scope = rememberCoroutineScope()

    var navHidden by remember { mutableStateOf(false) }
    val autoHide by rememberUpdatedState(settings.autoHide)
    val hideOnScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (autoHide) {
                    if (available.y < -HIDE_SCROLL_THRESHOLD) navHidden = true
                    if (available.y > HIDE_SCROLL_THRESHOLD) navHidden = false
                }
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect { navHidden = false } }
    val hide by animateFloatAsState(if (settings.autoHide && navHidden) 1f else 0f, label = "nav_hide")
    var barHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val classic = settings.navStyle == NavStyle.CLASSIC

    val goTo: (MainTab) -> Unit = { tab ->
        val i = tabs.indexOf(tab)
        if (i >= 0) scope.launch { pager.animateScrollToPage(i) }
    }
    val power: () -> Unit = {
        if (engine.serviceOn) ProxyService.stop(context) else ProxyService.start(context)
    }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalNavBarSpace provides with(density) { barHeight.toDp() }) {
            HorizontalPager(
                state = pager,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(hideOnScroll)
                    .padding(bottom = if (classic) with(density) { (barHeight * (1f - hide)).toDp() } else 0.dp),
                key = { tabs[it] },
            ) { page ->
                when (tabs[page]) {
                    MainTab.STATUS -> StatusScreen(onOpenLog = { goTo(MainTab.LOG) })
                    MainTab.LOG -> LogScreen()
                    MainTab.SETTINGS -> SettingsScreen()
                }
            }
        }
        SnackbarHost(
            host,
            Modifier
                .align(Alignment.BottomCenter)
                .offset { IntOffset(0, -(barHeight * (1f - hide)).roundToInt()) }
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        MainNavBar(
            style = settings.navStyle,
            tabs = tabs,
            position = pager.currentPage + pager.currentPageOffsetFraction,
            running = engine.serviceOn,
            onSelect = { i -> scope.launch { pager.animateScrollToPage(i) } },
            onPower = power,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { barHeight = it.height }
                .offset { IntOffset(0, (barHeight * hide).roundToInt()) },
        )
    }
}
