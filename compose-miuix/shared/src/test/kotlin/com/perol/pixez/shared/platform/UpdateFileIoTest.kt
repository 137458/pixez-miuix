package com.perol.pixez.shared.platform

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdateFileIoTest {

    @Test
    fun `atomically replaces an existing update file`() {
        val directory = Files.createTempDirectory("pixez-update-io-test").toFile()
        val target = directory.resolve("app.apk")
        val temporary = directory.resolve(".app.apk.1.part")
        target.writeBytes(byteArrayOf(1, 2, 3))
        temporary.writeBytes(byteArrayOf(4, 5, 6, 7))

        try {
            moveUpdateFileAtomically(temporary, target)

            assertTrue(target.isFile)
            assertContentEquals(byteArrayOf(4, 5, 6, 7), target.readBytes())
            assertFalse(temporary.exists())
        } finally {
            directory.deleteRecursively()
        }
    }
}
