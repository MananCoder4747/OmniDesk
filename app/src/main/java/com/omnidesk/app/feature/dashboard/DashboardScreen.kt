package com.omnidesk.app.feature.dashboard

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnidesk.app.R
import com.omnidesk.app.core.money.formatMoney
import com.omnidesk.app.navigation.Tool
import com.omnidesk.app.ui.components.BentoTile
import com.omnidesk.app.ui.theme.OmniDeskTheme

@Composable
fun DashboardRoute(
    onOpen: (Tool) -> Unit,
    onSettings: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    DashboardScreen(state, onOpen, onSettings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(state: DashboardUiState, onOpen: (Tool) -> Unit, onSettings: () -> Unit) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    // Play the entrance animation once, not every time the user comes back.
    var entered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                scrollBehavior = scrollBehavior,
                actions = {
                    IconButton(onClick = onSettings) { Icon(painterResource(R.drawable.ic_settings), "Settings") }
                },
            )
        },
    ) { inner ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 160.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = inner.calculateTopPadding() + 4.dp,
                bottom = inner.calculateBottomPadding() + 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.dashboard_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            itemsIndexed(
                items = Tool.entries,
                key = { _, tool -> tool.name },
                span = { _, tool ->
                    GridItemSpan(if (tool == Tool.KHATA || tool == Tool.OFFICE) maxLineSpan else 1)
                },
            ) { index, tool ->
                val visible = remember { MutableTransitionState(entered) }
                visible.targetState = true
                AnimatedVisibility(
                    visibleState = visible,
                    enter = fadeIn(tween(300, delayMillis = index * 60)) +
                        slideInVertically(tween(300, delayMillis = index * 60)) { it / 4 },
                ) {
                    ToolTile(tool, state, onClick = { onOpen(tool) })
                }
            }
        }
    }
}

@Composable
private fun ToolTile(tool: Tool, state: DashboardUiState, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (tool) {
        Tool.KHATA -> colors.primaryContainer to colors.onPrimaryContainer
        Tool.NOTES -> colors.tertiaryContainer to colors.onTertiaryContainer
        Tool.STUDIO -> colors.errorContainer to colors.onErrorContainer
        Tool.BROWSER -> colors.errorContainer to colors.onErrorContainer
        Tool.DOWNLOAD -> colors.surfaceContainerHigh to colors.onSurface
        Tool.CALENDAR -> colors.tertiaryContainer to colors.onTertiaryContainer
        Tool.READER -> colors.primaryContainer to colors.onPrimaryContainer
        Tool.COMPRESS -> colors.secondaryContainer to colors.onSecondaryContainer
        Tool.OFFICE -> colors.surfaceContainerHigh to colors.onSurface
    }
    BentoTile(
        title = stringResource(tool.title),
        subtitle = stringResource(tool.description),
        icon = tool.icon,
        container = container,
        content = content,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (tool == Tool.KHATA) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Balance(R.drawable.ic_receive, R.string.to_receive, state.toReceiveMinor, Modifier.weight(1f))
                Balance(R.drawable.ic_pay, R.string.to_pay, state.toPayMinor, Modifier.weight(1f))
            }
            if (state.overdueCount > 0 || state.openCount > 0) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (state.openCount > 0) Text("${state.openCount} open", style = MaterialTheme.typography.labelSmall)
                    if (state.overdueCount > 0) Text(
                        "${state.overdueCount} overdue",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun Balance(@DrawableRes icon: Int, label: Int, amountMinor: Long, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
            Text(
                formatMoney(amountMinor),
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DashboardPreview() {
    OmniDeskTheme {
        DashboardScreen(DashboardUiState(toReceiveMinor = 1_250_000, toPayMinor = 340_000), onOpen = {}, onSettings = {})
    }
}
