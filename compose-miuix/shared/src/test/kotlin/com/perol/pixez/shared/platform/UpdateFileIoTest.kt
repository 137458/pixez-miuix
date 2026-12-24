package com.perol.pixez.shared.platform

import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.CopyOption
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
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

    @Test
    fun `falls back to replace existing when filesystem rejects atomic move`() {
        val directory = Files.createTempDirectory("pixez-update-io-fallback").toFile()
        val target = directory.resolve("app.apk")
        val temporary = directory.resolve(".app.apk.2.part")
        target.writeBytes(byteArrayOf(1))
        temporary.writeBytes(byteArrayOf(9, 8))
        val attempts = mutableListOf<List<CopyOption>>()

        try {
            moveUpdateFileWithFallback(
                source = temporary.toPath(),
                target = target.toPath(),
                move = { src, dst, options ->
                    attempts += options.toList()
                    if (ATOMIC_MOVE in options) {
                        throw AtomicMoveNotSupportedException(src.toString(), dst.toString(), "unsupported")
                    }
                    @Suppress("UNUSED_VARIABLE")
                    val moved = Files.move(src, dst, *options)
                },
            )

            assertEquals<List<List<CopyOption>>>(
                listOf(listOf(ATOMIC_MOVE, REPLACE_EXISTING), listOf(REPLACE_EXISTING)),
                attempts,
            )
            assertContentEquals(byteArrayOf(9, 8), target.readBytes())
            assertFalse(temporary.exists())
        } finally {
            directory.deleteRecursively()
        }
    }
}
