package com.nezyops.bar.data.repo

import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.core.permissions.BARPermissionKind
import com.nezyops.bar.core.permissions.PermissionManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafePayloadTest {

    @Test
    fun safeSummary_keepsAllowListOnly() {
        val summary = BARRepository.safePayloadSummary(
            mapOf(
                "package" to "com.example.chat",
                "title" to "Secret title that must not persist",
                "text" to "Secret body",
                "ssid" to "HomeWifiName",
                "level" to "55"
            )
        )
        assertTrue(summary.contains("package=com.example.chat"))
        assertTrue(summary.contains("level=55"))
        assertFalse(summary.contains("Secret"))
        assertFalse(summary.contains("HomeWifiName"))
        assertFalse(summary.contains("title="))
    }

    @Test
    fun safeSummary_singleLinesAndTruncatesValues() {
        val summary = BARRepository.safePayloadSummary(mapOf("package" to "a\nb\rc"))
        assertFalse(summary.contains("\n"))
        assertFalse(summary.contains("\r"))
        val long = BARRepository.safePayloadSummary(mapOf("package" to "x".repeat(200)))
        assertTrue(long.length <= 240)
    }

    @Test
    fun barLogSanitize_stripsNewlinesAndCapsLength() {
        assertEquals("a b c", BARLog.sanitize("a\nb\rc"))
        assertEquals("", BARLog.sanitize(null))
        assertEquals("", BARLog.sanitize("   "))
        assertTrue(BARLog.sanitize("x".repeat(300)).length <= 241)
    }

    @Test
    fun stage1_noPermissionIsRequired() {
        // Spec rule: only request permissions with a functional reason; Stage 1 needs none.
        assertTrue(PermissionManager.REQUIRED_KINDS.isEmpty())
        BARPermissionKind.values().forEach { kind ->
            assertFalse("Expected $kind to be optional in Stage 1", PermissionManager.isRequired(kind))
        }
    }
}
