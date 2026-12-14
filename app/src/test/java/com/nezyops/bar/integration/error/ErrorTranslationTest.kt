package com.nezyops.bar.integration.error

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM tests for Stage 2 error translation (spec section 9). No Android needed. */
class ErrorTranslationTest {

    @Test
    fun securityException_becomesPermissionRequired() {
        val failure = ErrorTranslator.fromThrowable(SecurityException("denied by policy xyz"), "test")
        assertEquals(BARFailureCode.PERMISSION_REQUIRED, failure.code)
    }

    @Test
    fun illegalArgument_becomesConfigurationError() {
        val failure = ErrorTranslator.fromThrowable(IllegalArgumentException("bad value"), "test")
        assertEquals(BARFailureCode.CONFIGURATION_ERROR, failure.code)
    }

    @Test
    fun sqliteMessage_becomesDatabaseErrorRetryable() {
        val failure = ErrorTranslator.fromThrowable(RuntimeException("SQLiteDatabase locked"), "test")
        assertEquals(BARFailureCode.DATABASE_ERROR, failure.code)
        assertTrue(failure.retryable)
    }

    @Test
    fun unknownThrowable_becomesUnknownRetryable_withSanitizedDetail() {
        val failure = ErrorTranslator.fromThrowable(
            RuntimeException("boom\nwith newline " + "x".repeat(500)), "some op"
        )
        assertEquals(BARFailureCode.UNKNOWN_ERROR, failure.code)
        assertTrue(failure.retryable)
        val detail = failure.technicalDetail!!
        assertFalse(detail.contains("\n"))
        assertTrue(detail.length <= 201)
    }

    @Test
    fun barFailureException_passesThroughUnchanged() {
        val expected = ErrorTranslator.shizukuNotRunning()
        val failure = ErrorTranslator.fromThrowable(BARFailureException(expected), "test")
        assertEquals(expected, failure)
        assertEquals(BARFailureCode.SHIZUKU_NOT_RUNNING, failure.code)
    }

    @Test
    fun sanitize_blankBecomesNull() {
        assertNull(ErrorTranslator.sanitizeTechnicalDetail("   "))
        assertNull(ErrorTranslator.sanitizeTechnicalDetail(null))
    }

    @Test
    fun runCatchingBAR_successAndFailure() = runBlocking {
        val ok = runCatchingBAR("op") { 41 + 1 }
        assertEquals(42, (ok as BARResult.Success).value)

        val bad = runCatchingBAR("op") { throw SecurityException("no") }
        assertTrue(bad.isFailure)
        assertEquals(BARFailureCode.PERMISSION_REQUIRED, bad.errorOrNull()!!.code)
    }

    @Test
    fun resultMap_preservesFailure() {
        val failure: BARResult<Int> = barFailure(BARFailureCode.MEDIA_ERROR, "no session")
        val mapped = failure.map { it * 2 }
        assertTrue(mapped.isFailure)
        assertEquals("no session", mapped.errorOrNull()!!.userMessage)
    }
}
