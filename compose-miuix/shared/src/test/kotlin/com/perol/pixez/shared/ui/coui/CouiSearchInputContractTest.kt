package com.perol.pixez.shared.ui.coui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CouiSearchInputContractTest {

    @Test
    fun `search viewport uses focus retained COUI keyboard insets`() {
        val scaffold = locateSharedSourceFile("ui/coui/core/CouiScaffold.kt").readText()
            .substringAfter("internal fun CouiSearchScaffold(")
            .substringBefore("internal fun CouiSettingsScaffold(")

        assertTrue(
            scaffold.contains(".windowInsetsPadding(rememberCouiImeInsets())"),
            "The search viewport must use COUI IME insets so another window cannot raise its keyboard reservation",
        )
        assertTrue(
            scaffold.contains(".background(CouiTheme.colorScheme.background)"),
            "The search viewport must paint its background outside the keyboard reservation",
        )
        assertFalse(
            scaffold.contains(".imePadding()"),
            "The search viewport must not apply a second generic IME reservation",
        )
    }

    @Test
    fun `date keyboard advances to the end date then hides without applying the draft`() {
        val source = locateSharedSourceFile("ui/coui/page/CouiSearchDialogs.kt").readText()
        val sheet = source.substringAfter("internal fun CouiSearchFilterSheet(")
            .substringBefore("internal fun CouiSauceNaoSheet(")
        val startDate = sheet.substringAfter("value = draftState.startDate,")
            .substringBefore("\n                    )")
        val endDate = sheet.substringAfter("value = draftState.endDate,")
            .substringBefore("\n                    )")
        val dateField = source.substringAfter("private fun CouiDateField(")
            .substringBefore("private fun CouiSauceNaoResultRow(")
        val inputSource = locateSharedSourceFile("ui/coui/component/CouiTextInput.kt").readText()
        val stringInput = inputSource.substringAfter("internal fun CouiTextInput(")
            .substringBefore("internal fun CouiTextInput(")
        val inputFrame = inputSource.substringAfter("private fun CouiTextInputFrame(")
            .substringBefore("private fun couiTextInputTextStyle(")

        assertTrue(startDate.contains("imeAction = ImeAction.Next"), "The start date must offer IME Next")
        assertTrue(
            startDate.contains("onNext = { focusManager.moveFocus(FocusDirection.Next) }"),
            "IME Next must move focus through the actual input focus order",
        )
        assertTrue(endDate.contains("imeAction = ImeAction.Done"), "The end date must offer IME Done")
        assertTrue(
            !endDate.contains("focusRequester("),
            "The date wrapper modifier must not attach focus control to the outer input frame",
        )
        assertTrue(
            endDate.contains("onDone =") && endDate.contains("focusManager.clearFocus()") &&
                endDate.contains("keyboardController?.hide()"),
            "IME Done must clear input focus and hide the keyboard",
        )
        listOf(startDate, endDate).forEach { field ->
            assertFalse(field.contains("onApply("), "Keyboard actions must not apply the filter draft")
            assertFalse(field.contains("visible.value ="), "Keyboard actions must not close the filter sheet")
        }
        assertTrue(
            dateField.contains("keyboardType = KeyboardType.Ascii"),
            "Date input must retain an ASCII keyboard that can enter date separators",
        )
        assertTrue(
            dateField.contains("imeAction = imeAction") && dateField.contains("keyboardActions = keyboardActions"),
            "The date field must forward the host keyboard options and actions to COUI",
        )
        assertTrue(
            stringInput.contains("keyboardActions = keyboardActions") &&
                stringInput.substringAfter("BasicTextField(").substringBefore("\n        )").contains("keyboardActions = keyboardActions"),
            "The wrapper must attach keyboard actions to its inner text input rather than the frame",
        )
        assertTrue(
            inputFrame.contains("modifier = modifier") && inputFrame.contains("field()"),
            "The wrapper frame owns layout modifiers while the input remains its focusable child",
        )
    }

    private fun locateSharedSourceFile(relativePath: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val suffix = "src/main/kotlin/com/perol/pixez/shared/$relativePath"
        while (dir != null) {
            val candidates = listOf(
                File(dir, suffix),
                File(dir, "shared/$suffix"),
                File(dir, "compose-miuix/shared/$suffix"),
            )
            candidates.firstOrNull(File::isFile)?.let { return it }
            dir = dir.parentFile
        }
        error("Unable to locate $relativePath from ${System.getProperty("user.dir")}")
    }
}
