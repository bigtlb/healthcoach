package com.lbthomas.healthcoach.core.logging

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LogRotationTest {

    private val dir: File = Files.createTempDirectory("log-rotation-test").toFile()
    private val log = File(dir, "healthcoach.log")
    private val backup = File(dir, "healthcoach.log.1")

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun leavesSmallLogAlone() {
        log.writeText("small")

        assertFalse(rotateLogIfTooLarge(log, maxBytes = 100))
        assertEquals("small", log.readText())
        assertFalse(backup.exists())
    }

    @Test
    fun movesLargeLogToBackup() {
        log.writeText("x".repeat(200))

        assertTrue(rotateLogIfTooLarge(log, maxBytes = 100))
        assertFalse(log.exists())
        assertEquals("x".repeat(200), backup.readText())
    }

    @Test
    fun replacesExistingBackup() {
        backup.writeText("oldest")
        log.writeText("y".repeat(200))

        assertTrue(rotateLogIfTooLarge(log, maxBytes = 100))
        assertFalse(log.exists())
        assertEquals("y".repeat(200), backup.readText())
    }

    @Test
    fun doesNothingWhenLogMissing() {
        assertFalse(rotateLogIfTooLarge(log, maxBytes = 100))
        assertFalse(backup.exists())
    }
}
