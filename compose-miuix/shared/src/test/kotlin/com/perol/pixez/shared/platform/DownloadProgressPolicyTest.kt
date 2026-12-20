package com.perol.pixez.shared.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DownloadProgressPolicyTest {

    @Test
    fun `normalizes negative and over-limit progress`() {
        assertEquals(
            DownloadProgressSnapshot(current = 0, total = 100, percent = 0, indeterminate = false),
            normalizeDownloadProgress(current = -5, total = 100, indeterminate = false),
        )
        assertEquals(
            DownloadProgressSnapshot(current = 100, total = 100, percent = 100, indeterminate = false),
            normalizeDownloadProgress(current = Int.MAX_VALUE, total = 100, indeterminate = false),
        )
    }

    @Test
    fun `zero or negative total is indeterminate and has no progress`() {
        val snapshot = normalizeDownloadProgress(current = Int.MAX_VALUE, total = -1, indeterminate = false)
        assertEquals(0, snapshot.current)
        assertEquals(0, snapshot.total)
        assertEquals(0, snapshot.percent)
        assertTrue(snapshot.indeterminate)
    }

    @Test
    fun `explicit indeterminate survives a valid total`() {
        val snapshot = normalizeDownloadProgress(current = 25, total = 100, indeterminate = true)
        assertEquals(25, snapshot.current)
        assertEquals(100, snapshot.total)
        assertEquals(25, snapshot.percent)
        assertTrue(snapshot.indeterminate)
    }
}
