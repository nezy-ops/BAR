package com.nezyops.bar.ui.theme

/**
 * Stage 3 global theme engine — pure, Android-free theme model.
 *
 * A BARVisualTheme is a COMPLETE design system, never just a background colour:
 * it carries colours, effects, shape, spacing, depth/shadow behaviour and
 * animation behaviour. The Android renderer in BARUiKit interprets these fields
 * differently per design system (neu* vs glass vs liquid vs apple), so switching
 * the active theme changes surfaces, shadows, borders, translucency, shapes,
 * buttons, cards, navigation and previews globally.
 *
 * Encoding is a flat key=value line format (no JSON library, no dependency) so
 * themes persist locally in DataStore and export/import as plain local text.
 */

enum class BARDesignSystem(val label: String) {
    NEUMORPHISM("Neumorphism"),
    GLASSMORPHISM("Glassmorphism"),
    LIQUID_GLASS("Liquid Glass"),
    APPLE_MODERN("Apple Modern")
}

enum class BARPerformanceMode(val label: String) {
    PERFORMANCE("Performance"),
    BALANCED("Balanced"),
    HIGH_QUALITY("High Quality")
}

data class BARVisualTheme(
    val id: String,
    val name: String,
    val system: BARDesignSystem,
    val isPreset: Boolean = false,
    val basePresetId: String? = null,
    // Colours (ARGB ints)
    val background: Int = 0xFF0B0D10.toInt(),
    val secondaryBackground: Int = 0xFF12161B.toInt(),
    val surface: Int = 0xFF191E25.toInt(),
    val elevatedSurface: Int = 0xFF222A33.toInt(),
    val accent: Int = 0xFF55C8FF.toInt(),
    val accentSecondary: Int = 0xFFA4E5FF.toInt(),
    val primaryText: Int = 0xFFF5F7FA.toInt(),
    val secondaryText: Int = 0xFF929CA8.toInt(),
    val divider: Int = 0xFF29313A.toInt(),
    val borderColor: Int = 0xFF29313A.toInt(),
    val glowColor: Int = 0xFF55C8FF.toInt(),
    val iconColor: Int = 0xFFF5F7FA.toInt(),
    // Effects (0f..1f unless noted)
    val transparency: Float = 0f,
    val blurIntensity: Float = 0f,
    val shadowIntensity: Float = 0.5f,
    val borderThicknessDp: Float = 1f,
    val borderBrightness: Float = 0.5f,
    val glowIntensity: Float = 0f,
    val reflectionIntensity: Float = 0f,
    val gradientAmount: Float = 0f,
    val highlightIntensity: Float = 0f,
    val depthDp: Float = 4f,
    // Neumorphism extras
    val lightDirectionDegrees: Float = 45f,
    val surfaceBrightness: Float = 0.5f,
    val raisedFactor: Float = 0.5f,
    // Shape / spacing
    val cornerRadiusDp: Float = 20f,
    val componentScale: Float = 1f,
    val spacingDp: Float = 12f,
    val paddingDp: Float = 16f,
    // Animation
    val animationSpeed: Float = 1f,
    val animationIntensity: Float = 0.7f,
    val animationDurationMs: Int = 300,
    val transitionStyle: String = "Smooth"
) {
    fun withName(newName: String) = copy(name = newName.trim().ifBlank { name })
    fun systemLabel(): String = system.label
}

object BARThemePresets {

    private fun c(hex: Long): Int = hex.toInt()

    val defaultBarDark: BARVisualTheme = BARVisualTheme(
        id = "apple_bar_dark", name = "BAR Dark (Default)", system = BARDesignSystem.APPLE_MODERN,
        isPreset = true, background = c(0xFF0B0D10), secondaryBackground = c(0xFF12161B),
        surface = c(0xFF191E25), elevatedSurface = c(0xFF222A33), accent = c(0xFF55C8FF),
        accentSecondary = c(0xFFA4E5FF), primaryText = c(0xFFF5F7FA), secondaryText = c(0xFF929CA8),
        divider = c(0xFF29313A), borderColor = c(0xFF29313A), glowColor = c(0xFF55C8FF),
        iconColor = c(0xFFF5F7FA), shadowIntensity = 0.35f, depthDp = 3f,
        cornerRadiusDp = 20f, transitionStyle = "Smooth"
    )

    private fun neuBase(id: String, name: String, bg: Long, surf: Long, acc: Long, txt: Long, sub: Long, bright: Float) =
        BARVisualTheme(
            id = id, name = name, system = BARDesignSystem.NEUMORPHISM, isPreset = true,
            background = c(bg), secondaryBackground = c(surf), surface = c(surf),
            elevatedSurface = c(surf), accent = c(acc), accentSecondary = c(acc),
            primaryText = c(txt), secondaryText = c(sub), divider = c(surf), borderColor = c(surf),
            glowColor = c(acc), iconColor = c(acc), shadowIntensity = 0.55f, borderThicknessDp = 0f,
            depthDp = 8f, lightDirectionDegrees = 45f, surfaceBrightness = bright,
            raisedFactor = 0.6f, cornerRadiusDp = 24f, spacingDp = 14f, paddingDp = 18f,
            animationSpeed = 0.9f, transitionStyle = "Soft"
        )

    private fun glassBase(id: String, name: String, bg: Long, surf: Long, acc: Long, acc2: Long, txt: Long, sub: Long) =
        BARVisualTheme(
            id = id, name = name, system = BARDesignSystem.GLASSMORPHISM, isPreset = true,
            background = c(bg), secondaryBackground = c(bg), surface = c(surf),
            elevatedSurface = c(surf), accent = c(acc), accentSecondary = c(acc2),
            primaryText = c(txt), secondaryText = c(sub), divider = c(acc),
            borderColor = c(acc), glowColor = c(acc2), iconColor = c(txt),
            transparency = 0.55f, blurIntensity = 0.7f, shadowIntensity = 0.4f,
            borderThicknessDp = 1f, borderBrightness = 0.8f, glowIntensity = 0.45f,
            reflectionIntensity = 0.4f, gradientAmount = 0.6f, depthDp = 10f,
            cornerRadiusDp = 24f, spacingDp = 14f, paddingDp = 16f, transitionStyle = "Smooth"
        )

    private fun liquidBase(id: String, name: String, bg: Long, surf: Long, acc: Long, acc2: Long, txt: Long, sub: Long) =
        BARVisualTheme(
            id = id, name = name, system = BARDesignSystem.LIQUID_GLASS, isPreset = true,
            background = c(bg), secondaryBackground = c(bg), surface = c(surf),
            elevatedSurface = c(surf), accent = c(acc), accentSecondary = c(acc2),
            primaryText = c(txt), secondaryText = c(sub), divider = c(acc2),
            borderColor = c(acc2), glowColor = c(acc), iconColor = c(txt),
            transparency = 0.65f, blurIntensity = 0.5f, shadowIntensity = 0.5f,
            borderThicknessDp = 1f, borderBrightness = 0.9f, glowIntensity = 0.6f,
            reflectionIntensity = 0.85f, gradientAmount = 0.5f, highlightIntensity = 0.9f,
            depthDp = 14f, cornerRadiusDp = 28f, spacingDp = 14f, paddingDp = 16f,
            animationSpeed = 1.15f, animationIntensity = 0.9f, transitionStyle = "Fluid"
        )

    private fun appleBase(id: String, name: String, bg: Long, surf: Long, acc: Long, txt: Long, sub: Long, elev: Long) =
        BARVisualTheme(
            id = id, name = name, system = BARDesignSystem.APPLE_MODERN, isPreset = true,
            background = c(bg), secondaryBackground = c(surf), surface = c(surf),
            elevatedSurface = c(elev), accent = c(acc), accentSecondary = c(acc),
            primaryText = c(txt), secondaryText = c(sub), divider = c(surf), borderColor = c(surf),
            glowColor = c(acc), iconColor = c(acc), shadowIntensity = 0.12f, borderThicknessDp = 0f,
            depthDp = 1f, cornerRadiusDp = 22f, spacingDp = 16f, paddingDp = 18f,
            transitionStyle = "Clean"
        )

    val all: List<BARVisualTheme> = listOf(
        // Neumorphism (soft raised/recessed, light-direction shadows)
        neuBase("neu_soft_light", "Neumorphism Soft Light", 0xFFE6E9F0, 0xFFE6E9F0, 0xFF168CC5, 0xFF101820, 0xFF64717D, 0.92f),
        neuBase("neu_soft_dark", "Neumorphism Soft Dark", 0xFF2B3038, 0xFF2B3038, 0xFF55C8FF, 0xFFF5F7FA, 0xFF929CA8, 0.25f),
        neuBase("neu_clay", "Neumorphism Clay", 0xFFD8DEE9, 0xFFD8DEE9, 0xFF0E7C86, 0xFF14202B, 0xFF5B6B7B, 0.75f),
        // Glassmorphism (translucent, bordered, glowing, gradient-capable)
        glassBase("glass_frost", "Glass Frost", 0xFF2E3B52, 0xFF9FB6CC, 0xFF7ED6FF, 0xFFB7E4FF, 0xFFFFFFFF, 0xFFD3E2EF),
        glassBase("glass_sunset", "Glass Sunset", 0xFF4A2B4D, 0xFFF2A65A, 0xFFFFB26B, 0xFFFF7E9D, 0xFFFFFFFF, 0xFFF6D9DF),
        glassBase("glass_mint", "Glass Mint", 0xFF173B3A, 0xFF8FE3C0, 0xFF6EE7B7, 0xFFA7F3D0, 0xFFFFFFFF, 0xFFCFEDE4),
        // Liquid Glass (more transparent, reflective highlights, fluid)
        liquidBase("liquid_crystal", "Liquid Crystal", 0xFF0C1420, 0xFF8FD8FF, 0xFF55C8FF, 0xFFA4E5FF, 0xFFFFFFFF, 0xFFC9E6F5),
        liquidBase("liquid_prism", "Liquid Prism", 0xFF1B1035, 0xFFB79CFF, 0xFF9D7BFF, 0xFF7ED6FF, 0xFFFFFFFF, 0xFFDED4FF),
        liquidBase("liquid_aurora", "Liquid Aurora", 0xFF06231F, 0xFF7EF0C8, 0xFF2FE6A7, 0xFF55C8FF, 0xFFFFFFFF, 0xFFCFF7E8),
        // Apple Modern — exact requested presets (Snow/Midnight/Silver/Electric Blue)
        appleBase("apple_snow", "Snow", 0xFFF5F5F7, 0xFFFFFFFF, 0xFF007AFF, 0xFF1D1D1F, 0xFF64717D, 0xFFF5F5F7),
        appleBase("apple_midnight", "Midnight", 0xFF1D1D1F, 0xFF2C2C2E, 0xFF0A84FF, 0xFFF5F5F7, 0xFFAEAEB2, 0xFF3A3A3C),
        appleBase("apple_silver", "Silver", 0xFFEDEEF0, 0xFFFFFFFF, 0xFFAAAAAA, 0xFF1D1D1F, 0xFF6E6E73, 0xFFAAAAAA),
        appleBase("apple_electric_blue", "Electric Blue", 0xFFF5F5F7, 0xFFFFFFFF, 0xFF007AFF, 0xFF1D1D1F, 0xFF3A5A80, 0xFFEAF3FF),
        defaultBarDark
    )

    fun bySystem(system: BARDesignSystem): List<BARVisualTheme> = all.filter { it.system == system }
    fun byId(id: String?): BARVisualTheme? = all.firstOrNull { it.id == id }
    fun defaultFor(system: BARDesignSystem): BARVisualTheme =
        bySystem(system).firstOrNull() ?: defaultBarDark

    /** Exact Apple colour presets required by the Stage 3 spec. */
    val appleExactPresets: List<BARVisualTheme> =
        listOf("apple_snow", "apple_midnight", "apple_silver", "apple_electric_blue")
            .mapNotNull { byId(it) }
}

/**
 * Flat text encoding for one theme (local export/import + DataStore storage).
 * Pure and unit-tested. Unknown keys are ignored; missing keys use defaults
 * from the base preset when [base] is supplied.
 */
object BARThemeCodec {

    fun encode(theme: BARVisualTheme): String {
        val lines = mutableListOf<String>()
        fun put(k: String, v: Any?) { if (v != null) lines.add("$k=$v") }
        put("v", 1); put("id", theme.id); put("name", theme.name.replace("\n", " "))
        put("system", theme.system.name); put("preset", theme.isPreset)
        put("base", theme.basePresetId)
        put("background", theme.background); put("secondaryBackground", theme.secondaryBackground)
        put("surface", theme.surface); put("elevatedSurface", theme.elevatedSurface)
        put("accent", theme.accent); put("accentSecondary", theme.accentSecondary)
        put("primaryText", theme.primaryText); put("secondaryText", theme.secondaryText)
        put("divider", theme.divider); put("borderColor", theme.borderColor)
        put("glowColor", theme.glowColor); put("iconColor", theme.iconColor)
        put("transparency", theme.transparency); put("blurIntensity", theme.blurIntensity)
        put("shadowIntensity", theme.shadowIntensity); put("borderThicknessDp", theme.borderThicknessDp)
        put("borderBrightness", theme.borderBrightness); put("glowIntensity", theme.glowIntensity)
        put("reflectionIntensity", theme.reflectionIntensity); put("gradientAmount", theme.gradientAmount)
        put("highlightIntensity", theme.highlightIntensity); put("depthDp", theme.depthDp)
        put("lightDirectionDegrees", theme.lightDirectionDegrees); put("surfaceBrightness", theme.surfaceBrightness)
        put("raisedFactor", theme.raisedFactor); put("cornerRadiusDp", theme.cornerRadiusDp)
        put("componentScale", theme.componentScale); put("spacingDp", theme.spacingDp)
        put("paddingDp", theme.paddingDp); put("animationSpeed", theme.animationSpeed)
        put("animationIntensity", theme.animationIntensity); put("animationDurationMs", theme.animationDurationMs)
        put("transitionStyle", theme.transitionStyle)
        return lines.joinToString("\n")
    }

    fun decode(text: String): BARVisualTheme? {
        val map = HashMap<String, String>()
        for (raw in text.lineSequence()) {
            val idx = raw.indexOf('=')
            if (idx <= 0) continue
            map[raw.substring(0, idx).trim()] = raw.substring(idx + 1).trim()
        }
        if (map["v"] == null && map["id"] == null && map["system"] == null) return null
        val system = runCatching { BARDesignSystem.valueOf(map["system"] ?: "") }.getOrNull()
            ?: BARDesignSystem.APPLE_MODERN
        val base = BARThemePresets.byId(map["base"]) ?: BARThemePresets.defaultFor(system)
        fun int(k: String, d: Int) = map[k]?.toIntOrNull() ?: d
        fun flt(k: String, d: Float) = map[k]?.toFloatOrNull() ?: d
        fun bool(k: String, d: Boolean) = when (map[k]) { "true" -> true; "false" -> false; else -> d }
        return BARVisualTheme(
            id = map["id"]?.ifBlank { null } ?: "custom_${system.name.lowercase()}_${map.hashCode()}",
            name = map["name"]?.ifBlank { null } ?: "Custom theme",
            system = system,
            isPreset = bool("preset", false),
            basePresetId = map["base"],
            background = int("background", base.background),
            secondaryBackground = int("secondaryBackground", base.secondaryBackground),
            surface = int("surface", base.surface),
            elevatedSurface = int("elevatedSurface", base.elevatedSurface),
            accent = int("accent", base.accent),
            accentSecondary = int("accentSecondary", base.accentSecondary),
            primaryText = int("primaryText", base.primaryText),
            secondaryText = int("secondaryText", base.secondaryText),
            divider = int("divider", base.divider),
            borderColor = int("borderColor", base.borderColor),
            glowColor = int("glowColor", base.glowColor),
            iconColor = int("iconColor", base.iconColor),
            transparency = flt("transparency", base.transparency).coerceIn(0f, 1f),
            blurIntensity = flt("blurIntensity", base.blurIntensity).coerceIn(0f, 1f),
            shadowIntensity = flt("shadowIntensity", base.shadowIntensity).coerceIn(0f, 1f),
            borderThicknessDp = flt("borderThicknessDp", base.borderThicknessDp).coerceIn(0f, 6f),
            borderBrightness = flt("borderBrightness", base.borderBrightness).coerceIn(0f, 1f),
            glowIntensity = flt("glowIntensity", base.glowIntensity).coerceIn(0f, 1f),
            reflectionIntensity = flt("reflectionIntensity", base.reflectionIntensity).coerceIn(0f, 1f),
            gradientAmount = flt("gradientAmount", base.gradientAmount).coerceIn(0f, 1f),
            highlightIntensity = flt("highlightIntensity", base.highlightIntensity).coerceIn(0f, 1f),
            depthDp = flt("depthDp", base.depthDp).coerceIn(0f, 24f),
            lightDirectionDegrees = flt("lightDirectionDegrees", base.lightDirectionDegrees),
            surfaceBrightness = flt("surfaceBrightness", base.surfaceBrightness).coerceIn(0f, 1f),
            raisedFactor = flt("raisedFactor", base.raisedFactor).coerceIn(0f, 1f),
            cornerRadiusDp = flt("cornerRadiusDp", base.cornerRadiusDp).coerceIn(0f, 48f),
            componentScale = flt("componentScale", base.componentScale).coerceIn(0.7f, 1.4f),
            spacingDp = flt("spacingDp", base.spacingDp).coerceIn(4f, 32f),
            paddingDp = flt("paddingDp", base.paddingDp).coerceIn(8f, 32f),
            animationSpeed = flt("animationSpeed", base.animationSpeed).coerceIn(0.25f, 3f),
            animationIntensity = flt("animationIntensity", base.animationIntensity).coerceIn(0f, 1f),
            animationDurationMs = int("animationDurationMs", base.animationDurationMs).coerceIn(0, 2000),
            transitionStyle = map["transitionStyle"]?.ifBlank { null } ?: base.transitionStyle
        )
    }

    fun encodeList(themes: List<BARVisualTheme>): String =
        themes.joinToString("\n---THEME---\n") { encode(it) }

    fun decodeList(text: String?): List<BARVisualTheme> {
        if (text.isNullOrBlank()) return emptyList()
        return text.split("\n---THEME---\n").mapNotNull { decode(it) }
    }
}
