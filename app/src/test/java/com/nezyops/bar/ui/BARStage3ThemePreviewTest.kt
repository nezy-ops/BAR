package com.nezyops.bar.ui

import com.nezyops.bar.ui.frontend.BARFrontendPrefs
import com.nezyops.bar.ui.frontend.BARFrontendPrefsCodec
import com.nezyops.bar.ui.preview.BARIslandPreviewKind
import com.nezyops.bar.ui.preview.BARPreviewEngine
import com.nezyops.bar.ui.theme.BARDesignSystem
import com.nezyops.bar.ui.theme.BARThemeCodec
import com.nezyops.bar.ui.theme.BARThemePresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BARStage3ThemePreviewTest {

    @Test
    fun fourDesignSystemsEachHavePresets() {
        for (system in BARDesignSystem.entries) {
            assertTrue("$system needs presets", BARThemePresets.bySystem(system).isNotEmpty())
        }
    }

    @Test
    fun fourSystemsAreGenuinelyDifferentNotJustBackground() {
        val neu = BARThemePresets.defaultFor(BARDesignSystem.NEUMORPHISM)
        val glass = BARThemePresets.defaultFor(BARDesignSystem.GLASSMORPHISM)
        val liquid = BARThemePresets.defaultFor(BARDesignSystem.LIQUID_GLASS)
        val apple = BARThemePresets.defaultFor(BARDesignSystem.APPLE_MODERN)
        // Neumorphism: opaque monochromatic, no border; Glass: translucent + border + gradient; Liquid: more transparent + highlight; Apple: flat minimal.
        assertTrue(neu.transparency < 0.1f); assertTrue(glass.transparency > 0.4f)
        assertTrue(liquid.transparency > glass.transparency); assertTrue(liquid.highlightIntensity > 0.5f)
        assertTrue(apple.shadowIntensity < neu.shadowIntensity)
        assertTrue(glass.borderThicknessDp > 0f); assertTrue(liquid.depthDp > glass.depthDp)
        assertTrue(neu.cornerRadiusDp != liquid.cornerRadiusDp || neu.shadowIntensity != liquid.shadowIntensity)
        // Every system differs from Apple in at least effects beyond background colour.
        for (t in listOf(neu, glass, liquid)) {
            assertTrue(t.transparency != apple.transparency || t.shadowIntensity != apple.shadowIntensity || t.depthDp != apple.depthDp)
        }
    }

    @Test
    fun appleExactPresetsPresentWithExactColours() {
        val names = BARThemePresets.appleExactPresets.map { it.name }
        assertEquals(listOf("Snow", "Midnight", "Silver", "Electric Blue"), names)
        fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)
        val snow = BARThemePresets.byId("apple_snow")!!
        val midnight = BARThemePresets.byId("apple_midnight")!!
        val silver = BARThemePresets.byId("apple_silver")!!
        val blue = BARThemePresets.byId("apple_electric_blue")!!
        assertEquals("#F5F5F7", hex(snow.background))
        assertEquals("#1D1D1F", hex(midnight.background))
        assertTrue(listOf(silver.background, silver.surface, silver.elevatedSurface, silver.accent).any { hex(it) == "#AAAAAA" })
        assertEquals("#007AFF", hex(blue.accent))
    }

    @Test
    fun defaultBarDarkUsesSpecPalette() {
        val t = BARThemePresets.defaultBarDark
        fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)
        assertEquals("#0B0D10", hex(t.background)); assertEquals("#12161B", hex(t.secondaryBackground))
        assertEquals("#191E25", hex(t.surface)); assertEquals("#222A33", hex(t.elevatedSurface))
        assertEquals("#55C8FF", hex(t.accent)); assertEquals("#A4E5FF", hex(t.accentSecondary))
        assertEquals("#F5F7FA", hex(t.primaryText)); assertEquals("#929CA8", hex(t.secondaryText))
        assertEquals("#29313A", hex(t.divider))
    }

    @Test
    fun themeCodecRoundTripsEveryPreset() {
        for (preset in BARThemePresets.all) {
            val decoded = BARThemeCodec.decode(BARThemeCodec.encode(preset))
            assertNotNull(decoded)
            assertEquals(preset.id, decoded!!.id)
            assertEquals(preset.name, decoded.name)
            assertEquals(preset.system, decoded.system)
            assertEquals(preset.background, decoded.background)
            assertEquals(preset.accent, decoded.accent)
            assertEquals(preset.cornerRadiusDp, decoded.cornerRadiusDp, 0.001f)
            assertEquals(preset.transparency, decoded.transparency, 0.001f)
        }
    }

    @Test
    fun themeCodecListRoundTripsAndRejectsGarbage() {
        val list = BARThemeCodec.decodeList(BARThemeCodec.encodeList(BARThemePresets.all))
        assertEquals(BARThemePresets.all.size, list.size)
        assertEquals(null, BARThemeCodec.decode("not a theme at all"))
        assertEquals(null, BARThemeCodec.decode(""))
    }

    @Test
    fun frontendPrefsCodecRoundTrips() {
        val p = BARFrontendPrefs(capsuleWidthDp = 180f, sectionClock = "CENTRE", batteryIconStyle = "Bar only",
            lowBatteryThreshold = 15, elementOrder = "battery,clock,wifi")
        val d = BARFrontendPrefsCodec.decode(BARFrontendPrefsCodec.encode(p))
        assertEquals(180f, d.capsuleWidthDp, 0.001f)
        assertEquals("CENTRE", d.sectionClock)
        assertEquals("Bar only", d.batteryIconStyle)
        assertEquals(15, d.lowBatteryThreshold)
        assertEquals(listOf("battery", "clock", "wifi"), d.orderedElements())
        // garbage falls back to defaults, never crashes
        assertEquals(BARFrontendPrefs().capsuleWidthDp, BARFrontendPrefsCodec.decode("junk").capsuleWidthDp, 0.001f)
    }

    @Test
    fun previewEngineLabelsSimulatedAndRealHonestly() {
        for (kind in BARIslandPreviewKind.entries) {
            val c = BARPreviewEngine.simulated(kind, batteryPercent = 55, charging = true)
            assertTrue(c.simulated)
            assertTrue(c.label.contains("SIMULATED"))
        }
        // empty app model => no real content (UI must fall back to simulated idle, labelled)
        val empty = com.nezyops.bar.integration.model.BARApplicationModel()
        assertEquals(null, BARPreviewEngine.real(empty))
        val fallback = BARPreviewEngine.islandContent(empty, null, BARFrontendPrefs())
        assertTrue(fallback.simulated)
        // real charging from a model is LIVE, not simulated
        val chargingApp = empty.copy(battery = empty.battery.copy(levelPercent = 42, charging = true))
        val real = BARPreviewEngine.real(chargingApp)
        assertNotNull(real); assertFalse(real!!.simulated); assertTrue(real.label.contains("LIVE"))
        assertEquals(42, real.batteryPercent)
    }

    @Test
    fun brightnessAndAlphaHelpers() {
        val white = BARPreviewEngine.applyBrightness(0xFF808080.toInt(), 0.5f)
        assertEquals(0xFF808080.toInt(), white)
        val brighter = BARPreviewEngine.applyBrightness(0xFF808080.toInt(), 1f)
        assertTrue(((brighter shr 16) and 0xFF) > 0x80)
        val transparent = BARPreviewEngine.withAlpha(0xFF112233.toInt(), 0f)
        assertEquals(0x00112233, transparent)
    }

    @Test
    fun statusSectionsRespectAssignments() {
        val p = BARFrontendPrefs(sectionClock = "CENTRE", sectionBattery = "RIGHT")
        assertEquals(listOf("clock"), p.elementsIn("CENTRE"))
        assertTrue(p.elementsIn("RIGHT").contains("battery"))
    }
}
