package com.perol.pixez.shared.ui.components

import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.testutil.InMemorySettings
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 长按卡片操作菜单「保存」二次确认：判定逻辑、仓储读写与两皮肤接线守护。
 *
 * 语义：开关打开时先弹确认框，只有显式点「确定」才继续保存；
 * 取消、点击外部与返回键一律中止；开关关闭时行为与既有直接保存完全一致。
 */
class LongPressSaveConfirmTest {

    @Test
    fun `gate requires confirmation only when the setting is on`() {
        assertEquals(
            LongPressSaveGate.RequireConfirm,
            resolveLongPressSaveGate(true),
            "开关打开必须先弹确认框",
        )
        assertEquals(
            LongPressSaveGate.SaveNow,
            resolveLongPressSaveGate(false),
            "开关关闭必须保持既有直接保存行为",
        )
    }

    @Test
    fun `longPressSaveConfirm defaults to off and round trips through the repository`() {
        val repository = SettingsRepository(InMemorySettings())
        assertFalse(repository.longPressSaveConfirm, "默认值必须为关闭，避免改变既有长按保存行为")

        repository.longPressSaveConfirm = true
        assertTrue(repository.longPressSaveConfirm, "写入 true 后应读回 true")

        repository.longPressSaveConfirm = false
        assertFalse(repository.longPressSaveConfirm, "写回 false 后应读回 false")
    }

    @Test
    fun `MIUIX long press menu gates save behind a confirm dialog`() {
        val cardSource = locateSharedSourceFile("ui/components/IllustCard.kt").readText()

        assertTrue(
            cardSource.contains("resolveLongPressSaveGate(settings.longPressSaveConfirm)"),
            "MIUIX 卡片菜单的保存动作应按 longPressSaveConfirm 判定是否需要确认",
        )
        assertTrue(
            cardSource.contains("ConfirmDialog("),
            "需要确认时应弹出 ConfirmDialog",
        )
        assertTrue(
            cardSource.contains("summary = illust.title"),
            "确认框正文应为作品标题",
        )
        assertTrue(
            cardSource.contains("onDismiss = { showSaveConfirm = false }"),
            "取消/点击外部/返回键只能关闭确认框，不得继续保存",
        )
        assertTrue(
            Regex("IllustActionMenu\\([\\s\\S]*?show\\s*=\\s*showActionMenu").containsMatchIn(cardSource),
            "MIUIX GlassBottomSheet 必须持续组合并通过 show 驱动退出动画",
        )
        assertTrue(
            Regex("ConfirmDialog\\([\\s\\S]*?show\\s*=\\s*showSaveConfirm").containsMatchIn(cardSource),
            "MIUIX GlassDialog 必须持续组合并通过 show 驱动退出动画",
        )
        assertFalse(cardSource.contains("if (showActionMenu)"), "MIUIX GlassBottomSheet 不得因关闭而提前离开组合")
        assertFalse(cardSource.contains("if (showSaveConfirm)"), "MIUIX GlassDialog 不得因关闭而提前离开组合")
    }

    @Test
    fun `COUI long press menu gates save behind a confirm dialog`() {
        val couiCardSource = locateSharedSourceFile("ui/coui/component/CouiIllustCard.kt").readText()

        assertTrue(
            couiCardSource.contains("resolveLongPressSaveGate(settings.longPressSaveConfirm)"),
            "COUI 卡片菜单的保存动作应按 longPressSaveConfirm 判定是否需要确认",
        )
        assertTrue(
            couiCardSource.contains("message = illust.title"),
            "确认框正文应为作品标题",
        )
        assertTrue(
            couiCardSource.contains("onDismissRequest = { showSaveConfirm = false }"),
            "取消/点击外部/返回键只能关闭确认框，不得继续保存",
        )
    }

    @Test
    fun `both interaction setting screens expose the longPressSaveConfirm switch`() {
        val miuixSource = locateSharedSourceFile("ui/screens/InteractionSettingScreen.kt").readText()
        val couiSource = locateSharedSourceFile("ui/coui/page/CouiInteractionSettingScreen.kt").readText()

        listOf(miuixSource to "MIUIX", couiSource to "COUI").forEach { (source, skin) ->
            assertTrue(
                source.contains("title = strings.longPressSaveConfirm"),
                "$skin 交互设置页应提供 longPressSaveConfirm 开关标题",
            )
            assertTrue(
                source.contains("strings.longPressSaveConfirmSummaryOn"),
                "$skin 交互设置页应在开启时显示 SummaryOn",
            )
            assertTrue(
                source.contains("strings.longPressSaveConfirmSummaryOff"),
                "$skin 交互设置页应在关闭时显示 SummaryOff",
            )
            assertTrue(
                source.contains("settingsRepository.longPressSaveConfirm = checked"),
                "$skin 交互设置页应把开关写回 SettingsRepository",
            )
        }
    }

    private fun locateSharedSourceFile(relativePath: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val suffix = "src/main/kotlin/com/perol/pixez/shared/$relativePath"
        while (dir != null) {
            val direct = File(dir, suffix)
            if (direct.isFile) return direct
            val nested = File(dir, "shared/$suffix")
            if (nested.isFile) return nested
            val rootNested = File(dir, "compose-miuix/shared/$suffix")
            if (rootNested.isFile) return rootNested
            dir = dir.parentFile
        }
        error("Unable to locate $relativePath from ${System.getProperty("user.dir")}")
    }
}
