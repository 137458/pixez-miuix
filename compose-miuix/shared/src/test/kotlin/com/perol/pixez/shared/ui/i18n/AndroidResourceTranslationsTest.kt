package com.perol.pixez.shared.ui.i18n

import com.perol.pixez.shared.platform.APP_LANGUAGE_CODES
import com.perol.pixez.shared.platform.languageTagForNum
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidResourceTranslationsTest {

    @Test
    fun `每种语言都提供应用及共享模块的全部 Android 文案`() {
        val required = strings("shared", "values").keys + strings("composeApp", "values").keys

        APP_LANGUAGE_CODES.indices.forEach { languageNum ->
            val tag = requireNotNull(languageTagForNum(languageNum))
            val translated = localizedStrings(tag)

            assertEquals(
                required,
                translated.keys.intersect(required),
                "$tag 缺少 Android 文案 ${(required - translated.keys).sorted()}",
            )
        }
    }

    private fun localizedStrings(tag: String): Map<String, String> {
        val sharedDirectory = when (tag) {
            "en" -> "values-en"
            "zh-CN" -> "values"
            "zh-TW" -> "values-zh-rTW"
            "id" -> "values-in"
            else -> "values-$tag"
        }
        val appDirectory = when (tag) {
            "en" -> "values"
            "zh-CN" -> "values-zh-rCN"
            "zh-TW" -> "values-zh-rTW"
            "id" -> "values-in"
            else -> "values-$tag"
        }
        return strings("shared", sharedDirectory) + strings("composeApp", appDirectory)
    }

    private fun strings(module: String, directory: String): Map<String, String> {
        val project = generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
            .first { File(it, "shared/src/main/res").isDirectory }
        val file = File(project, "$module/src/main/res/$directory/strings.xml")
        if (!file.isFile) return emptyMap()
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.getElementsByTagName("string")
        return (0 until nodes.length).associate { index ->
            val element = nodes.item(index) as org.w3c.dom.Element
            element.getAttribute("name") to element.textContent.orEmpty()
        }
    }
}
