package com.perol.pixez.shared.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 自定义主题色 HEX 解析回归：只接受 6 位十六进制（可带 #）。
 *
 * 覆盖两类边界：带正负号的 6 字符串（Kotlin toInt(16) 会接受符号）与含非十六进制字符的串。
 */
class ThemeSettingHexColorTest {

    @Test
    fun `六位十六进制带与不带井号均解析为不透明 ARGB`() {
        assertEquals(0xFF2196F3.toInt(), parseHexColor("#2196F3"))
        assertEquals(0xFF2196F3.toInt(), parseHexColor("2196f3"))
        assertEquals(0xFF000000.toInt(), parseHexColor("000000"))
        assertEquals(0xFFFFFFFF.toInt(), parseHexColor("#FFFFFF"))
        assertEquals(0xFF0A0B0C.toInt(), parseHexColor(" 0a0B0c "))
    }

    @Test
    fun `带符号的六字符串必须拒绝`() {
        assertNull(parseHexColor("+12345"), "前导加号不是合法 HEX")
        assertNull(parseHexColor("-12345"), "前导减号不是合法 HEX")
        assertNull(parseHexColor("#+12345"))
    }

    @Test
    fun `非十六进制字符与长度不符必须拒绝`() {
        assertNull(parseHexColor("12345g"))
        assertNull(parseHexColor("#12345G"))
        assertNull(parseHexColor("12345"))
        assertNull(parseHexColor("1234567"))
        assertNull(parseHexColor("#1234567"))
        assertNull(parseHexColor(""))
        assertNull(parseHexColor("   "))
        assertNull(parseHexColor("##123456"))
    }
}
