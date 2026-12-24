package com.perol.pixez.shared.ui.coui.page

import androidx.compose.foundation.layout.fillMaxWidth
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
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.Dialog
import com.perol.pixez.shared.ui.coui.component.couiDialogMaterialOrNull
import com.perol.pixez.shared.ui.coui.component.couiDialogPlacement
import com.perol.pixez.shared.ui.coui.component.couiPrimaryActionColors
import com.perol.pixez.shared.ui.coui.core.CouiCheckRow
import com.perol.pixez.shared.ui.i18n.LocalStrings

/** 弹窗内标签列表的最大高度（dp）：标签较多时在弹窗内滚动，不撑破弹窗。 */
private const val COUI_BOOK_TAG_SELECT_LIST_MAX_HEIGHT_DP = 320

/**
 * 收藏标签多选弹窗（COUI）：点击收藏且收藏标签列表非空时展示。
 *
 * 取消、点击外部与返回键一律走 [onDismiss]（不发收藏请求）；
 * 确认时按 [tags] 原顺序回传选中项，供详情页拼接到收藏请求的 tags。
 *
 * @param tags 候选收藏标签，顺序即 bookTagList 原顺序。
 * @param onConfirm 确认回调，入参为按原顺序排列的选中标签。
 * @param onDismiss 取消 / 点击外部 / 返回键回调。
 */
@Composable
internal fun CouiBookTagSelectDialog(
    tags: List<String>,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
    visible: Boolean = true,
) {
    val strings = LocalStrings.current
    var selected by remember(tags) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(visible, tags) {
        if (visible) selected = emptySet()
    }

    Dialog(
        onDismissRequest = onDismiss,
        visible = visible,
        material = couiDialogMaterialOrNull(),
        title = strings.settingBookTags,
        placement = couiDialogPlacement(),
        confirmAction = CouiDialogAction(
            text = strings.confirm,
            style = CouiDialogActionStyle.Primary,
            colors = couiPrimaryActionColors(),
            onClick = { onConfirm(tags.filter { it in selected }) },
        ),
        dismissAction = CouiDialogAction(
            text = strings.cancel,
            onClick = onDismiss,
        ),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = COUI_BOOK_TAG_SELECT_LIST_MAX_HEIGHT_DP.dp),
        ) {
            items(
                count = tags.size,
                key = { tags[it] },
            ) { index ->
                val tag = tags[index]
                CouiCheckRow(
                    title = tag,
                    checked = tag in selected,
                    onCheckedChange = { checked ->
                        selected = if (checked) selected + tag else selected - tag
                    },
                )
            }
        }
    }
}
