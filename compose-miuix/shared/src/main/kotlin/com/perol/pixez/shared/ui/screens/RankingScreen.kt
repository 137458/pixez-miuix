package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.ui.components.BlurredBar
import com.perol.pixez.shared.ui.navigation.animation.ProvideTransitionViewportScope
import com.perol.pixez.shared.ui.components.EmptyPlaceholder
import com.perol.pixez.shared.ui.components.ErrorPlaceholder
import com.perol.pixez.shared.ui.components.GlassDialogDualButtons
import com.perol.pixez.shared.ui.components.IllustStaggeredGrid
import com.perol.pixez.shared.ui.components.LiquidFilterBar
import com.perol.pixez.shared.ui.components.LoadingPlaceholder
import com.perol.pixez.shared.ui.components.LocalBackdrop
import com.perol.pixez.shared.ui.components.LocalBottomBarContentPadding
import com.perol.pixez.shared.ui.components.blurBackdropSource
import com.perol.pixez.shared.ui.components.rememberBlurBackdrop
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.state.RankingDateSelection
import com.perol.pixez.shared.ui.state.RankingFeedRestoreCache
import com.perol.pixez.shared.ui.state.RankingMode
import com.perol.pixez.shared.ui.state.rememberRankingFeedState
import java.time.LocalDate
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Recent
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 排行榜页：支持日/周/月等模式切换，展示真实排行榜数据。
 */
@Composable
fun RankingScreen(
    onIllustClick: (Long) -> Unit,
    feedRestore: RankingFeedRestoreCache,
) {
    // 排行榜业务状态由皮肤无关的 RankingFeedState 提供，MIUIX/COUI 只替换 UI 壳。
    val feed = rememberRankingFeedState(feedRestore)
    val selectedMode = feed.selectedMode
    val dateInput = feed.dateInput
    val listState = feed.listState
    val gridState = feed.gridState
    val isManualRefreshing = feed.isManualRefreshing
    val triggerManualRefresh: () -> Unit = feed.refresh

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop()
    val colorScheme = MiuixTheme.colorScheme

    val strings = LocalStrings.current
    var showDateDialog by rememberSaveable { mutableStateOf(false) }
    // 日期滚轮草稿：每次打开弹窗按已选日期（缺省今天）重建，确认后才写回筛选状态。
    val today = remember { LocalDate.now() }
    var draftDate by remember(showDateDialog, dateInput) {
        mutableStateOf(
            RankingDateSelection.clampToRange(
                RankingDateSelection.parseOrNull(dateInput) ?: today,
                RankingDateSelection.earliestDate,
                today,
            ),
        )
    }

    ProvideTransitionViewportScope {
    CompositionLocalProvider(LocalBackdrop provides backdrop) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            BlurredBar(
                backdrop = backdrop,
                scrollBehavior = scrollBehavior,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TopAppBar(
                        title = strings.tabRanking,
                        scrollBehavior = scrollBehavior,
                        color = if (backdrop != null) androidx.compose.ui.graphics.Color.Transparent else colorScheme.surface,
                        actions = {
                            if (dateInput.isNotBlank()) {
                                TextButton(
                                    text = dateInput,
                                    onClick = { showDateDialog = true },
                                )
                            } else {
                                top.yukonga.miuix.kmp.basic.TooltipBox(text = strings.rankingDateLabel) {
                                    IconButton(
                                        onClick = { showDateDialog = true },
                                    ) {
                                        Icon(
                                            imageVector = MiuixIcons.Recent,
                                            contentDescription = strings.rankingDateLabel,
                                        )
                                    }
                                }
                            }
                            top.yukonga.miuix.kmp.basic.TooltipBox(text = strings.refresh) {
                                IconButton(
                                    onClick = triggerManualRefresh,
                                ) {
                                    Icon(
                                        imageVector = MiuixIcons.Refresh,
                                        contentDescription = strings.refresh,
                                    )
                                }
                            }
                        },
                    )
                    LiquidFilterBar(
                        items = RankingMode.entries,
                        selectedItem = selectedMode,
                        onItemSelected = feed.onModeSelected,
                        labelProvider = { it.label(strings) },
                        backdrop = backdrop,
                        isScrollable = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.surface)
                .blurBackdropSource(backdrop),
        ) {
            val currentIllusts = listState.filteredIllusts
            when {
                currentIllusts == null && listState.initialError == null -> LoadingPlaceholder(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                )
                currentIllusts == null && listState.initialError != null -> ErrorPlaceholder(
                    error = listState.initialError,
                    onRetry = { triggerManualRefresh() },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                )
                currentIllusts != null -> {
                    if (currentIllusts.isEmpty()) {
                        EmptyPlaceholder(
                            message = strings.rankingEmpty,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(paddingValues),
                        )
                    } else {
                        PullToRefresh(
                            isRefreshing = isManualRefreshing,
                            onRefresh = triggerManualRefresh,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = paddingValues.calculateTopPadding()),
                            topAppBarScrollBehavior = scrollBehavior,
                        ) {
                            IllustStaggeredGrid(
                                illusts = currentIllusts,
                                onIllustClick = onIllustClick,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                                contentPadding = PaddingValues(
                                    start = 8.dp,
                                    top = paddingValues.calculateTopPadding() + 8.dp,
                                    end = 8.dp,
                                    bottom = LocalBottomBarContentPadding.current,
                                ),
                                hasMore = listState.nextUrl != null,
                                isLoadingMore = listState.isLoadingMore,
                                loadMoreError = listState.loadMoreError,
                                onLoadMore = feed.loadMore,
                            )
                        }
                    }
                }
            }

            // 日期筛选弹窗：放在 LocalBackdrop 与 Scaffold 内层以便玻璃采样，由根 Scaffold 覆盖底栏。
            GlassDialog(
                show = showDateDialog,
                onDismissRequest = { showDateDialog = false },
                backdrop = LocalBackdrop.current,
                title = strings.rankingDateLabel,
            ) {
                RankingDateWheels(
                    date = draftDate,
                    latest = today,
                    onDateChange = { draftDate = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                )
                if (dateInput.isNotBlank()) {
                    TextButton(
                        text = strings.actionClear,
                        onClick = {
                            feed.onDateInputChange("")
                            showDateDialog = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                GlassDialogDualButtons(
                    secondaryText = strings.cancel,
                    onSecondaryClick = { showDateDialog = false },
                    primaryText = strings.confirm,
                    onPrimaryClick = {
                        feed.onDateInputChange(RankingDateSelection.format(draftDate))
                        showDateDialog = false
                    },
                )
            }
        }
    }
    }
    }
}


/**
 * 排行榜日期选择区：Miuix [NumberPicker] 三列年月日滚轮。
 *
 * 可选上限固定为 [latest]（今天）：今天所在年份只滚到当月、当月只滚到当天，
 * 往日按该月实际天数；换年/换月/换日经 [RankingDateSelection] 收敛，不会产生非法日期。
 */
@Composable
private fun RankingDateWheels(
    date: LocalDate,
    latest: LocalDate,
    onDateChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NumberPicker(
            value = date.year,
            onValueChange = {
                onDateChange(RankingDateSelection.clampToLatest(RankingDateSelection.withYear(date, it), latest))
            },
            modifier = Modifier.weight(1.4f),
            range = RankingDateSelection.selectableYears(latest),
        )
        NumberPicker(
            value = date.monthValue,
            onValueChange = {
                onDateChange(RankingDateSelection.clampToLatest(RankingDateSelection.withMonth(date, it), latest))
            },
            modifier = Modifier.weight(1f),
            range = RankingDateSelection.selectableMonths(date, latest),
        )
        NumberPicker(
            value = date.dayOfMonth,
            onValueChange = {
                onDateChange(RankingDateSelection.clampToLatest(RankingDateSelection.withDay(date, it), latest))
            },
            modifier = Modifier.weight(1f),
            range = RankingDateSelection.selectableDays(date, latest),
        )
    }
}
