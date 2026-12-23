package com.perol.pixez.shared.ui.screens

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals

class StateBasedTextFieldIntegrationTest {

    @Test
    fun `宽度输入只保留四位 ASCII 数字`() {
        assertEquals("1234", normalizeAdapterWidthInput("1a2x345"))
        assertEquals("50", normalizeAdapterWidthInput("5０0"))
        assertEquals("", normalizeAdapterWidthInput("abc"))
    }

    @Test
    fun `评论表情插入到光标处并将光标移到插入文本之后`() {
        val state = TextFieldState(initialText = "ab")
        state.edit { selection = TextRange(1) }

        insertCommentTextAtSelection(state, "[emoji]")

        assertEquals("a[emoji]b", state.text.toString())
        assertEquals(TextRange(8), state.selection)
    }

    @Test
    fun `评论表情替换选区并把光标置于替换文本末尾`() {
        val state = TextFieldState(initialText = "abcd")
        state.edit { selection = TextRange(1, 3) }

        insertCommentTextAtSelection(state, "X")

        assertEquals("aXd", state.text.toString())
        assertEquals(TextRange(2), state.selection)
    }
}
