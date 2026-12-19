/**
 * 搜索页顶部栏区（由 SearchScreen 拆分而来）。
 *
 * 包含折叠式顶部标题栏、搜索输入框、搜索类型切换与快捷筛选标签行三类子组件；
 * 自身不持有任何状态，状态与业务回调仍由 SearchScreen 持有并通过参数下发。
 */

package com.perol.pixez.shared.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.ui.AppConstants
import com.perol.pixez.shared.ui.components.LiquidFilterChip
import com.perol.pixez.shared.ui.i18n.LocalStrings
import com.perol.pixez.shared.ui.mirrorInRtl
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.IconButtonDefaults
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SearchBar
import top.yukonga.miuix.kmp.basic.SearchClearButton
import com.perol.pixez.shared.ui.components.MiuixGlassTabRow
import com.perol.pixez.shared.ui.navigation.animation.transitionTopBarOccluder
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Photos
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 折叠式顶部标题栏：搜索态下提供返回按钮，折叠时提供搜索入口按钮。
 */
@Composable
internal fun SearchTopAppBar(
    title: String,
    scrollBehavior: ScrollBehavior,
    backdrop: Backdrop?,
    isSearching: Boolean,
    isSearchCollapsed: Boolean,
    onBack: () -> Unit,
    onExpand: () -> Unit,
    bottomContent: @Composable () -> Unit,
) {
    val strings = LocalStrings.current
    GlassTopAppBar(
        title = title,
        scrollBehavior = scrollBehavior,
        modifier = Modifier.transitionTopBarOccluder(),
        backdrop = backdrop,
        progressiveBlur = backdrop != null,
        bottomContent = bottomContent,
        navigationIcon = {
            if (isSearching) {
                GlassIconButton(
                    onClick = onBack,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                        contentDescription = strings.back,
                        modifier = Modifier.mirrorInRtl(),
                    )
                }
            }
        },
        actions = {
            if (isSearchCollapsed) {
                GlassIconButton(
                    onClick = onExpand,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                        contentDescription = strings.tabSearch,
                    )
                }
            }
        },
    )
}

/**
 * 搜索输入框：随折叠状态展开 / 收起。
 */
@Composable
internal fun SearchInputBar(
    isSearchCollapsed: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSauceNao: () -> Unit,
) {
    val strings = LocalStrings.current
    AnimatedVisibility(
        visible = !isSearchCollapsed,
        enter = expandVertically(
            animationSpec = spring(
                dampingRatio = 0.8f,
                stiffness = 500f,
            ),
        ) + fadeIn(),
        exit = shrinkVertically(
            animationSpec = spring(
                dampingRatio = 0.8f,
                stiffness = 500f,
            ),
        ) + fadeOut(),
    ) {
        SearchBar(
            inputField = {
                InputField(
                    query = query,
                    onQueryChange = onQueryChange,
                    onSearch = { onSearch() },
                    expanded = false,
                    onExpandedChange = { },
                    label = strings.searchPlaceholder,
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (query.isNotEmpty()) {
                                SearchClearButton(
                                    onClick = { onQueryChange("") },
                                    modifier = Modifier.size(IconButtonDefaults.MinWidth, IconButtonDefaults.MinHeight),
                                    contentDescription = strings.actionClear,
                                )
                            }
                            IconButton(
                                onClick = onSauceNao,
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Photos),
                                    contentDescription = strings.menuSauceNao,
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }
                    },
                )
            },
            expanded = false,
            onExpandedChange = { },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            // SearchBar 展开状态下的内容区域，M4 暂空。
        }
    }
}

/**
 * 搜索结果筛选条：搜索类型切换（作品 / 画师）与作品搜索下的快捷筛选标签行。
 */
@Composable
internal fun SearchResultFilterBar(
    isSearchCollapsed: Boolean,
    searchTypes: List<String>,
    searchTypeIndex: Int,
    onSearchTypeSelected: (Int) -> Unit,
    sort: String,
    onSortClick: () -> Unit,
    searchAiType: Int,
    onAiTypeClick: () -> Unit,
    bookmarkThreshold: Int,
    onClearBookmarkThreshold: () -> Unit,
    hasActiveFilters: Boolean,
    onOpenFilter: () -> Unit,
    backdrop: Backdrop?,
) {
    val strings = LocalStrings.current
    AnimatedVisibility(
        visible = !isSearchCollapsed,
        enter = expandVertically(
            animationSpec = spring(
                dampingRatio = 0.8f,
                stiffness = 500f,
            ),
        ) + fadeIn(),
        exit = shrinkVertically(
            animationSpec = spring(
                dampingRatio = 0.8f,
                stiffness = 500f,
            ),
        ) + fadeOut(),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = AppConstants.Layout.TABLET_CONTENT_MAX_WIDTH_DP.dp)
                    .fillMaxWidth(),
            ) {
                // 搜索类型切换：作品 / 画师
                MiuixGlassTabRow(
                    tabs = searchTypes,
                    selectedTabIndex = searchTypeIndex,
                    onTabSelected = onSearchTypeSelected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    backdrop = backdrop,
                )

                if (searchTypeIndex == 0) {
                    val sortLabel = when (sort) {
                        "date_asc" -> strings.searchSortOldest
                        "popular_desc" -> strings.searchSortPopular
                        else -> strings.searchSortLatest
                    }

                    val filterListState = rememberLazyListState()
                    LazyRow(
                        state = filterListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(filterListState) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        if (event.type == PointerEventType.Scroll) {
                                            val delta = event.changes.firstOrNull()?.scrollDelta
                                            if (delta != null && delta.y != 0f && delta.x == 0f) {
                                                filterListState.dispatchRawDelta(delta.y * 64f)
                                            }
                                        }
                                    }
                                }
                            },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        item(key = "sort") {
                            LiquidFilterChip(
                                text = strings.searchSortLabel.format(sortLabel),
                                selected = sort != "date_desc",
                                backdrop = backdrop,
                                textStyle = MiuixTheme.textStyles.footnote1,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                onClick = onSortClick,
                            )
                        }

                        item(key = "ai") {
                            LiquidFilterChip(
                                text = if (searchAiType == 0) strings.searchAiInclude else strings.searchAiExclude,
                                selected = searchAiType != 0,
                                backdrop = backdrop,
                                textStyle = MiuixTheme.textStyles.footnote1,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                onClick = onAiTypeClick,
                            )
                        }

                        if (bookmarkThreshold > 0) {
                            item(key = "bookmark") {
                                LiquidFilterChip(
                                    text = "${bookmarkThreshold}+ ✕",
                                    selected = true,
                                    backdrop = backdrop,
                                    textStyle = MiuixTheme.textStyles.footnote1,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                    onClick = onClearBookmarkThreshold,
                                )
                            }
                        }

                        item(key = "filter") {
                            LiquidFilterChip(
                                text = if (hasActiveFilters) strings.searchFilterHasSelected else strings.searchFilter,
                                selected = hasActiveFilters,
                                backdrop = backdrop,
                                textStyle = MiuixTheme.textStyles.footnote1,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                onClick = onOpenFilter,
                            )
                        }
                    }
                }
            }
        }
    }
}
