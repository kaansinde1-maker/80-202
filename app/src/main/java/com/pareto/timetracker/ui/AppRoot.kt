package com.pareto.timetracker.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.pareto.timetracker.R
import com.pareto.timetracker.ui.archive.ArchiveScreen
import com.pareto.timetracker.ui.charts.ChartsScreen
import com.pareto.timetracker.ui.goals.GoalsScreen
import com.pareto.timetracker.ui.history.HistoryScreen
import com.pareto.timetracker.ui.home.HomeScreen

private const val TAB_HOME = 0
private const val TAB_CHARTS = 1
private const val TAB_GOALS = 2

private data class Tab(@StringRes val labelRes: Int, @DrawableRes val iconRes: Int)

private val tabs = listOf(
    Tab(R.string.nav_home, R.drawable.ic_home),
    Tab(R.string.nav_charts, R.drawable.ic_bar_chart),
    Tab(R.string.nav_goals, R.drawable.ic_flag),
)

/**
 * Sekmeler ilk seçildiklerinde bir kez oluşturulur ve canlı tutulur: sekme değişimi yeniden kompozisyon değil, sadece görünürlük
 * değişimidir (NavHost her geçişte hedef ekranı baştan oluşturuyordu). Arşiv ve Geçmiş, gezinme yığını yerine tam ekran
 * katman olarak açılır. Geri tuşu: arşivi kapatır, sonra Ana Sayfa'ya döner.
 */
@Composable
fun AppRoot() {
    var selectedTab by rememberSaveable { mutableStateOf(TAB_HOME) }
    // Bit maskesi: hangi sekmeler oluşturuldu (Ana Sayfa baştan açık).
    var createdTabs by rememberSaveable { mutableStateOf(1 shl TAB_HOME) }
    var showArchive by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }

    // Bir sekmenin içeriği ilk seçildiğinde, alt menü göstergesi çizildikten BİR KARE sonra oluşturulur:
    // dokunuş anında tepki görünür, ağır ilk kompozisyon bunun arkasından gelir. Sonraki geçişler anlıktır.
    LaunchedEffect(selectedTab) {
        withFrameNanos { }
        createdTabs = createdTabs or (1 shl selectedTab)
    }

    BackHandler(enabled = showArchive) { showArchive = false }
    BackHandler(enabled = showHistory) { showHistory = false }
    BackHandler(enabled = !showArchive && !showHistory && selectedTab != TAB_HOME) { selectedTab = TAB_HOME }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
            bottomBar = {
                NavigationBar {
                    tabs.forEachIndexed { index, tab ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(painterResource(tab.iconRes), contentDescription = null) },
                            label = { Text(stringResource(tab.labelRes)) },
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            ) {
                if (createdTabs and (1 shl TAB_HOME) != 0) {
                    KeepAlive(visible = selectedTab == TAB_HOME) {
                        HomeScreen(
                            onOpenArchive = { showArchive = true },
                            onOpenHistory = { showHistory = true },
                        )
                    }
                }
                if (createdTabs and (1 shl TAB_CHARTS) != 0) {
                    KeepAlive(visible = selectedTab == TAB_CHARTS) { ChartsScreen() }
                }
                if (createdTabs and (1 shl TAB_GOALS) != 0) {
                    KeepAlive(visible = selectedTab == TAB_GOALS) { GoalsScreen() }
                }
            }
        }

        if (showArchive) {
            Surface(modifier = Modifier.fillMaxSize()) {
                ArchiveScreen(onBack = { showArchive = false })
            }
        }
        if (showHistory) {
            Surface(modifier = Modifier.fillMaxSize()) {
                HistoryScreen(onBack = { showHistory = false })
            }
        }
    }
}

/**
 * İçeriği her zaman oluşturur ve ölçer ama sadece [visible] iken yerleştirir (çizilir, dokunuş alır).
 * Gizliyken erişilebilirlik ağacından da çıkarılır.
 */
@Composable
private fun KeepAlive(visible: Boolean, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    if (visible) placeable.place(0, 0)
                }
            }
            .then(if (visible) Modifier else Modifier.clearAndSetSemantics { }),
    ) {
        content()
    }
}
