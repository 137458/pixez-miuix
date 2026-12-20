package com.perol.pixez.shared.platform

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FileLocatorTest {

    @Test
    fun `root and descendants map to primary document IDs`() {
        val storageRoot = Files.createTempDirectory("pixez-storage-root").toFile()
        val nestedFile = storageRoot.resolve("Pictures/PixEz/1.jpg")

        assertEquals("primary:", externalStorageDocumentId(storageRoot.path, storageRoot.path))
        assertEquals(
            "primary:Pictures/PixEz/1.jpg",
            externalStorageDocumentId(storageRoot.path, nestedFile.path),
        )
    }

    @Test
    fun `path with a shared string prefix outside root is rejected`() {
        val storageRoot = Files.createTempDirectory("pixez-storage-root").toFile()
        val sibling = File(storageRoot.parentFile, storageRoot.name + "-private/secret.jpg")

        assertNull(externalStorageDocumentId(storageRoot.path, sibling.path))
    }
}
