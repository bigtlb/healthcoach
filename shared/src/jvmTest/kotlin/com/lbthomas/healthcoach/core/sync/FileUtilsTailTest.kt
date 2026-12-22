package com.lbthomas.healthcoach.core.sync

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FileUtilsTailTest {

    private fun tempFile(content: String): File =
        File.createTempFile("tail-test", ".log").apply {
            deleteOnExit()
            writeText(content)
        }

    @Test
    fun returnsWholeFileWhenSmallerThanLimit() {
        val file = tempFile("line one\nline two\n")
        assertEquals("line one\nline two\n", FileUtils.readUtf8Tail(file.absolutePath, 1024))
    }

    @Test
    fun dropsPartialFirstLineWhenTruncated() {
        val file = tempFile("first line\nsecond line\nthird line\n")
        // The last 20 bytes start partway through "second line"
        assertEquals("third line\n", FileUtils.readUtf8Tail(file.absolutePath, 20))
    }

    @Test
    fun returnsNullForMissingFile() {
        assertNull(FileUtils.readUtf8Tail("/nonexistent/healthcoach-test.log", 1024))
    }
}
