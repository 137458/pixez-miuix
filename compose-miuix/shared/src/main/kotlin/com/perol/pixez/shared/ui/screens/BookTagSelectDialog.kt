package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.perol.pixez.shared.ui.components.GlassDialogDualButtons
import com.perol.pixez.shared.ui.components.LocalBackdrop
import com.perol.pixez.shared.ui.i18n.LocalStrings
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.preference.CheckboxPreference

/** 弹窗内标签列表的最大高度（dp）：标签较多时在弹窗内滚动，不撑破弹窗。 */
private const val BOOK_TAG_SELECT_LIST_MAX_HEIGHT_DP = 320

/**
 * 收藏标签多选弹窗（MIUIX）：点击收藏且收藏标签列表非空时展示。
 *
 * 取消、点击外部与返回键一律走 [onDismiss]（不发收藏请求）；
 * 确认时按 [tags] 原顺序回传选中项，供详情页拼接到收藏请求的 tags。
 *
 * @param tags 候选收藏标签，顺序即 bookTagList 原顺序。
 * @param onConfirm 确认回调，入参为按原顺序排列的选中标签。
 * @param onDismiss 取消 / 点击外部 / 返回键回调。
 */
@Composable
internal fun MiuixBookTagSelectDialog(
    tags: List<String>,
    show: Boolean,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    var selected by remember(tags) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(show) {
        if (show) selected = emptySet()
    }

    GlassDialog(
        show = show,
        onDismissRequest = onDismiss,
        backdrop = LocalBackdrop.current,
        title = strings.settingBookTags,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = BOOK_TAG_SELECT_LIST_MAX_HEIGHT_DP.dp),
        ) {
            items(
                count = tags.size,
                key = { tags[it] },
            ) { index ->
                val tag = tags[index]
                CheckboxPreference(
                    title = tag,
                    checked = tag in selected,
                    onCheckedChange = { checked ->
                        selected = if (checked) selected + tag else selected - tag
                    },
                    insideMargin = PaddingValues(vertical = 4.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        GlassDialogDualButtons(
            secondaryText = strings.cancel,
            onSecondaryClick = onDismiss,
            primaryText = strings.confirm,
            onPrimaryClick = { onConfirm(tags.filter { it in selected }) },
        )
    }
}
