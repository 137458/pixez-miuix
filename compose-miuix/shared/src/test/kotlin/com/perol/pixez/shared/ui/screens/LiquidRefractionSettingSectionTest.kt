package com.perol.pixez.shared.ui.screens

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 源码接线断言：「液态折射强度」设置区块（两皮肤）必须真正读写设置项，
 * 且档位必须真正进入悬浮底栏的折射 / Blur 兜底渲染参数，避免再次出现“界面可点可写但业务层不消费”。
 */
class LiquidRefractionSettingSectionTest {

    @Test
    fun `MIUIX section exposes the agreed signature and writes the setting`() {
        val source = locateSharedSourceFile("ui/screens/LiquidRefractionSettingSection.kt").readText()

        assertTrue(source.contains("fun LiquidRefractionSettingSection("), "应提供 LiquidRefractionSettingSection")
        assertTrue(source.contains("modifier: Modifier = Modifier"), "应提供 modifier 默认参数")
        assertTrue(
            source.contains("settingsRepository: SettingsRepository? = null"),
            "应提供可注入的 settingsRepository 默认参数",
        )
        assertTrue(source.contains("strings.liquidRefractionLevel"), "标题应复用既有 i18n key，不新增词条")
        assertTrue(source.contains("settings.liquidRefractionLevel"), "必须读写 SettingsRepository.liquidRefractionLevel")
        assertTrue(source.contains("SliderPreference("), "MIUIX 皮肤应使用既有滑杆控件")
        assertTrue(
            source.contains("LiquidRefractionLevel.MIN_LEVEL.toFloat()..LiquidRefractionLevel.MAX_LEVEL.toFloat()"),
            "滑杆区间应覆盖 0..4 共 5 档",
        )
        assertTrue(source.contains("changeVersion.collectAsState()"), "应订阅 changeVersion 保证档位变化即时生效")
        assertFalse(source.contains("androidx.compose.material3"), "MIUIX 皮肤不得引入 Material 3 控件")
    }

    @Test
    fun `COUI section exposes the agreed signature and writes the setting`() {
        val source = locateSharedSourceFile("ui/coui/page/CouiLiquidRefractionSettingSection.kt").readText()

        assertTrue(source.contains("fun CouiLiquidRefractionSettingSection("), "应提供 CouiLiquidRefractionSettingSection")
        assertTrue(source.contains("modifier: Modifier = Modifier"), "应提供 modifier 默认参数")
        assertTrue(
            source.contains("settingsRepository: SettingsRepository? = null"),
            "应提供可注入的 settingsRepository 默认参数",
        )
        assertTrue(source.contains("strings.liquidRefractionLevel"), "标题应复用既有 i18n key，不新增词条")
        assertTrue(source.contains("settings.liquidRefractionLevel"), "必须读写 SettingsRepository.liquidRefractionLevel")
        assertTrue(source.contains("com.itos.coui.slider.Slider"), "COUI 皮肤应使用 COUI 官方滑杆")
        assertTrue(source.contains("CouiSettingSection("), "COUI 皮肤应使用既有设置分组")
        assertTrue(
            source.contains("LiquidRefractionLevel.MIN_LEVEL.toFloat()..LiquidRefractionLevel.MAX_LEVEL.toFloat()"),
            "滑杆区间应覆盖 0..4 共 5 档",
        )
        assertTrue(source.contains("changeVersion.collectAsState()"), "应订阅 changeVersion 保证档位变化即时生效")
        assertFalse(source.contains("top.yukonga.miuix"), "COUI 目录内不得残留 MIUIX 引用")
        assertFalse(source.contains("androidx.compose.material3"), "COUI 皮肤不得引入 Material 3 控件")
    }

    @Test
    fun `floating bottom bar reads the level and forwards it to all three layers`() {
        val barSource = locateSharedSourceFile("ui/components/FloatingBottomBar.kt").readText()
        val layersSource = locateSharedSourceFile("ui/components/FloatingBottomBarLayers.kt").readText()

        assertTrue(
            barSource.contains("LiquidRefractionLevel.coerceLevel(settingsRepository.liquidRefractionLevel)"),
            "FloatingBottomBar 应从设置仓储读取并收敛档位",
        )
        assertTrue(barSource.contains("changeVersion.collectAsState()"), "档位变化应触发重组即时生效")
        assertEquals(
            3,
            countOccurrences(barSource, "refractionLevel = refractionLevel"),
            "底栏三层（底壳 / 激活层 / 指示器）都应收到档位",
        )

        assertTrue(
            countOccurrences(layersSource, "LiquidRefractionLevel.refractionRadiusDp(refractionLevel)") >= 2,
            "底壳与激活层的 lens 折射半径应按档位取值",
        )
        assertTrue(
            layersSource.contains("LiquidRefractionLevel.refractionScale(refractionLevel)"),
            "指示器滑块折射应按档位比例缩放",
        )
        assertTrue(
            layersSource.contains("LiquidRefractionLevel.scaledBlurDp("),
            "无 RuntimeShader 时的 Blur 兜底半径应按档位缩放",
        )
        assertFalse(
            layersSource.contains("refractionHeight = 24.dp.toPx()"),
            "折射参数不得再硬编码 24dp",
        )
        assertFalse(
            layersSource.contains("blur(25.dp.toPx(), 25.dp.toPx())"),
            "Blur 兜底半径不得再硬编码 25dp",
        )
    }

    @Test
    fun `liquid glass modifier accepts the level and keeps default behaviour`() {
        val source = locateSharedSourceFile("ui/components/LiquidGlass.kt").readText()

        assertTrue(
            source.contains("refractionLevel: Int = LiquidRefractionLevel.DEFAULT_LEVEL"),
            "liquidGlass 应接受档位参数且默认保持默认档，避免既有调用点行为突变",
        )
        assertTrue(
            source.contains("LiquidRefractionLevel.refractionScale(refractionLevel)"),
            "liquidGlass 的折射与模糊应按档位缩放",
        )
    }

    private fun countOccurrences(text: String, token: String): Int {
        var count = 0
        var index = text.indexOf(token)
        while (index >= 0) {
            count += 1
            index = text.indexOf(token, index + token.length)
        }
        return count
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
