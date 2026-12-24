/**
 * 搜索页筛选面板区（由 SearchScreen 拆分而来）。
 *
 * 包含搜索筛选底部抽屉及其内部可复用的分组子组件（标签选项卡、收藏数档位、
 * 比例选项卡、发布时间范围、底部操作按钮）。抽屉的草稿状态仍由抽屉自身持有，
 * 仅在用户点击「确定」时通过 onApply 提交给 SearchScreen 生效。
 */

package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import com.perol.pixez.shared.ui.components.LiquidFilterChip
import com.perol.pixez.shared.ui.components.LocalBackdrop
import com.perol.pixez.shared.ui.components.MiuixGlassTabRow
import com.perol.pixez.shared.ui.i18n.LocalStrings
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.glass.GlassBottomSheet

/**
 * 搜索筛选底部抽屉：匹配目标、AI 作品、收藏数门槛、动图过滤与时间范围。
 *
 * 采用本地草稿状态，仅在用户点击「确定」时统一提交生效，避免频繁触发网络请求。
 *
 * 弹层渲染在根 Scaffold 的弹层槽里：搜索页作为一级页面时悬浮导航栏绘制在页面 Scaffold 之上，
 * 页面级弹层必然被其遮挡，只有根弹层槽才能完整压在导航栏之上；材质采样页面场景 backdrop。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchFilterBottomSheet(
    show: Boolean,
    onDismissRequest: () -> Unit,
    filterState: SearchFilterState,
    onApply: (SearchFilterState) -> Unit,
) {
    val strings = LocalStrings.current
    val targetOptions: List<Pair<String, String>> = listOf(
        strings.searchTargetPartialTag to "partial_match_for_tags",
        strings.searchTargetExactTag to "exact_match_for_tags",
        strings.searchTargetTitleCaption to "title_and_caption",
    )
    val bookmarkOptions: List<Pair<String, Int>> = remember(strings) {
        com.perol.pixez.shared.ui.AppConstants.Search.BOOKMARK_THRESHOLDS.map { threshold ->
            if (threshold == 0) strings.searchUgoiraAll to 0
            else "${threshold}+" to threshold
        }
    }
    val ugoiraOptions: List<Pair<String, Int>> = listOf(
        strings.searchUgoiraAll to 0,
        strings.searchUgoiraOnly to 1,
        strings.searchUgoiraExclude to 2,
    )

    var draftState by remember(filterState) { mutableStateOf(filterState) }
    LaunchedEffect(show) {
        if (show) draftState = filterState
    }

    val selectedTargetIndex = targetOptions.indexOfFirst { it.second == draftState.searchTarget }.coerceAtLeast(0)
    val selectedUgoiraIndex = ugoiraOptions.indexOfFirst { it.second == draftState.ugoiraFilter }.coerceAtLeast(0)

    GlassBottomSheet(
        show = show,
        onDismissRequest = onDismissRequest,
        backdrop = LocalBackdrop.current,
        title = strings.searchFilter,
        renderInRootScaffold = true,
        progressiveBlur = true,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .navigationBarsPadding()
                .padding(
                    top = 8.dp,
                    bottom = 24.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SearchFilterTabGroup(
                title = strings.searchTargetPartialTag,
                tabs = targetOptions.map { it.first },
                selectedIndex = selectedTargetIndex,
                onTabSelected = { draftState = draftState.copy(searchTarget = targetOptions[it].second) },
                contentModifier = Modifier.padding(horizontal = 12.dp),
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallTitle(text = strings.interactionSettingHNotAllow)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SwitchPreference(
                        title = strings.interactionSettingHNotAllow,
                        summary = if (draftState.hIsNotAllow) strings.interactionSettingHNotAllowSummaryOn else strings.interactionSettingHNotAllowSummaryOff,
                        checked = draftState.hIsNotAllow,
                        onCheckedChange = { draftState = draftState.copy(hIsNotAllow = it) },
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallTitle(text = strings.filterAi)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    SwitchPreference(
                        title = strings.searchAiIncludeWorks,
                        checked = draftState.searchAiType == 0,
                        onCheckedChange = { draftState = draftState.copy(searchAiType = if (it) 0 else 1) },
                    )
                }
            }

            SearchFilterBookmarkChips(
                options = bookmarkOptions,
                selectedThreshold = draftState.bookmarkThreshold,
                onSelect = { draftState = draftState.copy(bookmarkThreshold = it) },
                contentModifier = Modifier.padding(horizontal = 12.dp),
            )

            SearchFilterTabGroup(
                title = strings.searchTypeIllust,
                tabs = ugoiraOptions.map { it.first },
                selectedIndex = selectedUgoiraIndex,
                onTabSelected = { draftState = draftState.copy(ugoiraFilter = ugoiraOptions[it].second) },
                contentModifier = Modifier.padding(horizontal = 12.dp),
            )

            SearchFilterRatioTabs(
                ratioFilter = draftState.ratioFilter,
                onRatioSelected = { draftState = draftState.copy(ratioFilter = it) },
                contentModifier = Modifier.padding(horizontal = 12.dp),
            )

            SearchFilterDateRange(
                startDate = draftState.startDate,
                endDate = draftState.endDate,
                onStartDateChange = { draftState = draftState.copy(startDate = it) },
                onEndDateChange = { draftState = draftState.copy(endDate = it) },
                contentModifier = Modifier.padding(horizontal = 12.dp),
            )

            SearchFilterActionButtons(
                onReset = { draftState = SearchFilterState() },
                onConfirm = {
                    onApply(
                        draftState.copy(
                            startDate = draftState.startDate.trim(),
                            endDate = draftState.endDate.trim(),
                        )
                    )
                    onDismissRequest()
                },
                contentModifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
}

/**
 * 「小标题 + 选项卡」筛选分组，用于匹配目标、动图过滤与比例等档位选择。
 */
@Composable
internal fun SearchFilterTabGroup(
    title: String,
    tabs: List<String>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    contentModifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallTitle(text = title)
        // 抽屉内的标签行无法采样玻璃材质：抽屉表面由抽屉宿主绘制，页面采样源不覆盖它，
        // 本地录制层又无法把抽屉表面一并录进去，因此显式传 null 走轮廓标签行。
        MiuixGlassTabRow(
            tabs = tabs,
            selectedTabIndex = selectedIndex,
            onTabSelected = onTabSelected,
            modifier = contentModifier,
            backdrop = null,
        )
    }
}

/**
 * 收藏数门槛档位分组：以流式标签展示各预设阈值。
 */
@Composable
internal fun SearchFilterBookmarkChips(
    options: List<Pair<String, Int>>,
    selectedThreshold: Int,
    onSelect: (Int) -> Unit,
    contentModifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallTitle(text = strings.userBookmarkTab)
        FlowRow(
            modifier = Modifier.fillMaxWidth().then(contentModifier),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (label, value) ->
                LiquidFilterChip(
                    text = label,
                    selected = selectedThreshold == value,
                    textStyle = MiuixTheme.textStyles.footnote1,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    onClick = { onSelect(value) },
                )
            }
        }
    }
}

/**
 * 作品比例筛选分组：全部 / 横图 / 竖图 / 方图。
 */
@Composable
internal fun SearchFilterRatioTabs(
    ratioFilter: Int,
    onRatioSelected: (Int) -> Unit,
    contentModifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val ratioOptions: List<Pair<String, Int>> = listOf(
        strings.searchRatioAll to 0,
        strings.searchRatioHorizontal to 1,
        strings.searchRatioVertical to 2,
        strings.searchRatioSquare to 3,
    )
    val selectedRatioIndex = ratioOptions.indexOfFirst { it.second == ratioFilter }.coerceAtLeast(0)

    SearchFilterTabGroup(
        title = strings.searchRatioTitle,
        tabs = ratioOptions.map { it.first },
        selectedIndex = selectedRatioIndex,
        onTabSelected = { onRatioSelected(ratioOptions[it].second) },
        contentModifier = contentModifier,
    )
}

/**
 * 发布时间范围分组：起止日期文本输入。
 */
@Composable
internal fun SearchFilterDateRange(
    startDate: String,
    endDate: String,
    onStartDateChange: (String) -> Unit,
    onEndDateChange: (String) -> Unit,
    contentModifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val startDateState = rememberTextFieldState(initialText = startDate)
    val endDateState = rememberTextFieldState(initialText = endDate)
    val currentOnStartDateChange by rememberUpdatedState(onStartDateChange)
    val currentOnEndDateChange by rememberUpdatedState(onEndDateChange)

    LaunchedEffect(startDate) {
        if (startDateState.text.toString() != startDate) {
            startDateState.setTextAndPlaceCursorAtEnd(startDate)
        }
    }
    LaunchedEffect(endDate) {
        if (endDateState.text.toString() != endDate) {
            endDateState.setTextAndPlaceCursorAtEnd(endDate)
        }
    }
    LaunchedEffect(startDateState) {
        snapshotFlow { startDateState.text.toString() }
            .distinctUntilChanged()
            .collect { currentOnStartDateChange(it) }
    }
    LaunchedEffect(endDateState) {
        snapshotFlow { endDateState.text.toString() }
            .distinctUntilChanged()
            .collect { currentOnEndDateChange(it) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallTitle(text = strings.publishDate)
        Row(
            modifier = Modifier.fillMaxWidth().then(contentModifier),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                state = startDateState,
                label = strings.searchDateRangeStart,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Next,
                ),
                onKeyboardAction = { focusManager.moveFocus(FocusDirection.Next) },
                modifier = Modifier.weight(1f),
            )
            Text(
                text = strings.searchDateRangeTo,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            TextField(
                state = endDateState,
                label = strings.searchDateRangeEnd,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
                onKeyboardAction = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * 筛选抽屉底部操作按钮：重置全部 / 确定提交。
 */
@Composable
internal fun SearchFilterActionButtons(
    onReset: () -> Unit,
    onConfirm: () -> Unit,
    contentModifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(contentModifier)
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(
            onClick = onReset,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(),
        ) {
            Text(text = strings.searchResetAll)
        }
        Button(
            onClick = onConfirm,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) {
            Text(text = strings.confirm)
        }
    }
}
