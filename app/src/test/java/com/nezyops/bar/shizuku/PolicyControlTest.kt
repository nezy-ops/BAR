package com.nezyops.bar.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyControlTest {

    @Test
    fun parseGetOutput_handlesUnsetAndValues() {
        assertNull(PolicyControl.parseGetOutput("null"))
        assertNull(PolicyControl.parseGetOutput(""))
        assertNull(PolicyControl.parseGetOutput(null))
        assertEquals(
            "immersive.status=*",
            PolicyControl.parseGetOutput("immersive.status=*\n")
        )
        assertEquals("immersive.status=*", PolicyControl.parseGetOutput("immersive.status=*\nextra"))
    }

    @Test
    fun hideCommand_isExactlyTheWhitelistedTemplate() {
        assertEquals(
            "settings put global policy_control immersive.status=*",
            PolicyControl.buildHideCommand()
        )
        assertTrue(PolicyControl.isAllowedCommand(PolicyControl.buildHideCommand()))
    }

    @Test
    fun restoreCommands_coverUnsetAndSavedValues() {
        assertEquals(
            "settings delete global policy_control",
            PolicyControl.buildRestoreCommand(null)
        )
        assertEquals(
            "settings put global policy_control immersive.full=*",
            PolicyControl.buildRestoreCommand("immersive.full=*")
        )
        assertNull(PolicyControl.buildRestoreCommand("immersive.navigation=*"))
        assertNull(PolicyControl.buildRestoreCommand("bad value with spaces"))
        assertNull(PolicyControl.buildRestoreCommand("x; rm -rf /"))
    }

    @Test
    fun whitelist_refusesNavigationChainingAndOtherKeys() {
        assertFalse(PolicyControl.isAllowedCommand("settings put global policy_control immersive.navigation=*"))
        assertFalse(PolicyControl.isAllowedCommand("settings put global policy_control immersive.status=*; settings delete global policy_control"))
        assertFalse(PolicyControl.isAllowedCommand("settings put global policy_control immersive.status=* && reboot"))
        assertFalse(PolicyControl.isAllowedCommand("settings put secure whatever 1"))
        assertFalse(PolicyControl.isAllowedCommand("rm -rf /"))
        assertTrue(PolicyControl.isAllowedCommand("settings get global policy_control"))
        assertTrue(PolicyControl.isAllowedCommand("settings delete global policy_control"))
        assertTrue(PolicyControl.isAllowedCommand("settings put global policy_control immersive.status=*"))
    }

    @Test
    fun safePolicyValue_rejectsNavigationAndShellMetacharacters() {
        assertTrue(PolicyControl.isSafePolicyValue("immersive.status=*"))
        assertFalse(PolicyControl.isSafePolicyValue(""))
        assertFalse(PolicyControl.isSafePolicyValue("a".repeat(201)))
        assertFalse(PolicyControl.isSafePolicyValue("immersive.navigation=*"))
        assertFalse(PolicyControl.isSafePolicyValue("a|b"))
        assertFalse(PolicyControl.isSafePolicyValue("a b"))
    }

    @Test
    fun containsStatusHide_onlyMatchesStatusImmersive() {
        assertTrue(PolicyControl.containsStatusHide("immersive.status=*"))
        assertTrue(PolicyControl.containsStatusHide("immersive.full=*,immersive.status=*"))
        assertFalse(PolicyControl.containsStatusHide("immersive.navigation=*"))
        assertFalse(PolicyControl.containsStatusHide(null))
    }

    @Test
    fun shellOutputParsing_readsExitCodeAndRemainder() {
        val ok = ShizukuShellExecutor.parseShellOutput("0\nhello")
        assertEquals(0, ok.exitCode)
        assertEquals("hello", ok.output)
        assertTrue(ok.success)

        val failed = ShizukuShellExecutor.parseShellOutput("-1\ntimeout")
        assertEquals(-1, failed.exitCode)
        assertEquals("timeout", failed.output)
        assertFalse(failed.success)

        val garbage = ShizukuShellExecutor.parseShellOutput("not-a-number")
        assertEquals(-1, garbage.exitCode)
    }
}
