package com.nezyops.bar.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.integration.model.BARSettingsModel
import com.nezyops.bar.ui.frontend.BARFrontendPrefs
import com.nezyops.bar.ui.preview.BARIslandPreviewContent
import com.nezyops.bar.ui.preview.BARPreviewEngine
import com.nezyops.bar.ui.theme.BARPerformanceMode
import com.nezyops.bar.ui.theme.BARVisualTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Island pill + custom status-bar preview renderers shared by Home/Island/Status Bar screens. */
object BARPreviewViews {

    fun islandPill(
        ctx: Context, content: BARIslandPreviewContent, prefs: BARFrontendPrefs,
        settings: BARSettingsModel, theme: BARVisualTheme, perf: BARPerformanceMode
    ): LinearLayout {
        val eff = BARUiKit.effective(theme, perf, prefs)
        val cornerDp = if (content.expanded) prefs.expandedCornerRadiusDp else settings.islandCornerRadiusDp
        val widthDp = if (content.expanded) prefs.expandedWidthDp else prefs.capsuleWidthDp
        val heightDp = if (content.expanded) prefs.expandedHeightDp else prefs.capsuleHeightDp
        val bgRaw = BARPreviewEngine.applyBrightness(prefs.islandBackgroundArgb, prefs.islandBrightness)
        val alpha = ((1f - prefs.islandTransparency.coerceIn(0f, 0.95f)) *
            (when (perf) { BARPerformanceMode.PERFORMANCE -> 1f; else -> 1f })).coerceIn(0.05f, 1f)
        val bg = BARPreviewEngine.withAlpha(bgRaw, alpha)
        val glowAlpha = (prefs.islandGlowIntensity * eff.shadow.coerceAtLeast(0.15f)).coerceIn(0f, 1f)
        val drawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = BARUiKit.dp(ctx, cornerDp).toFloat()
            setColor(bg)
            val bw = BARUiKit.dp(ctx, prefs.islandBorderThicknessDp)
            if (bw > 0) setStroke(bw, BARPreviewEngine.withAlpha(prefs.islandBorderArgb, 0.9f))
            if (content.charging && prefs.animCharging) {
                // charging glow: accent-coloured outer stroke blended in
                if (bw == 0) setStroke(BARUiKit.dp(ctx, 1f), BARPreviewEngine.withAlpha(theme.accent, 0.7f))
            }
        }
        val pill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = drawable
            elevation = BARUiKit.dp(ctx, (2f + prefs.islandShadowIntensity * 10f * (0.3f + eff.shadow))).toFloat()
            val padH = BARUiKit.dp(ctx, 14f); val padV = BARUiKit.dp(ctx, 8f)
            setPadding(padH, padV, padH, padV)
            layoutParams = LinearLayout.LayoutParams(
                BARUiKit.dp(ctx, widthDp.coerceAtMost(340f)), BARUiKit.dp(ctx, heightDp.coerceAtMost(190f))
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
            contentDescription = "${content.label}. ${content.heading}. ${content.detail}"
        }
        val icon = TextView(ctx).apply {
            text = content.iconText; textSize = 20f
            setTextColor(if (glowAlpha > 0.05f) BARPreviewEngine.withAlpha(prefs.islandIconArgb, 1f) else prefs.islandIconArgb)
            setPadding(0, 0, BARUiKit.dp(ctx, 10f), 0)
        }
        pill.addView(icon)
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        val txtColor = prefs.islandTextArgb
        texts.addView(TextView(ctx).apply {
            text = content.heading; textSize = 15f; setTextColor(txtColor); setTypeface(typeface, Typeface.BOLD)
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        })
        texts.addView(TextView(ctx).apply {
            text = content.detail; textSize = 12.5f; setTextColor(BARPreviewEngine.withAlpha(txtColor, 0.82f))
            maxLines = if (content.expanded) 3 else 1; ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (content.expanded && content.secondaryHeading != null) {
            texts.addView(TextView(ctx).apply {
                text = "${content.secondaryHeading}: ${content.secondaryDetail ?: ""}"
                textSize = 12f; setTextColor(BARPreviewEngine.withAlpha(txtColor, 0.7f))
                setPadding(0, BARUiKit.dp(ctx, 6f), 0, 0)
            })
        }
        pill.addView(texts)
        val prog = content.progressPercent
        if (prog != null) {
            pill.addView(TextView(ctx).apply {
                text = "$prog%"; textSize = 12f; setTextColor(prefs.islandIconArgb)
                setPadding(BARUiKit.dp(ctx, 8f), 0, 0, 0)
            })
        }
        return pill
    }

    fun islandPreviewCard(
        ctx: Context, content: BARIslandPreviewContent, prefs: BARFrontendPrefs,
        settings: BARSettingsModel, theme: BARVisualTheme, perf: BARPerformanceMode
    ): LinearLayout {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val label = TextView(ctx).apply {
            text = content.label; textSize = 11f; setTextColor(theme.accent)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, BARUiKit.dp(ctx, 8f))
        }
        col.addView(label)
        val stage = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(BARUiKit.dp(ctx, 10f), BARUiKit.dp(ctx, 14f), BARUiKit.dp(ctx, 10f), BARUiKit.dp(ctx, 14f))
            // stage background is mostly transparent: the pill itself carries the design.
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        stage.addView(islandPill(ctx, content, prefs, settings, theme, perf))
        col.addView(stage)
        return col
    }

    fun clockText(prefs: BARFrontendPrefs, now: Calendar = Calendar.getInstance()): String {
        val pattern = StringBuilder()
        if (prefs.clock24Hour) pattern.append("HH:mm") else pattern.append("h:mm")
        if (prefs.clockShowSeconds) pattern.append(":ss")
        if (!prefs.clock24Hour) pattern.append(" a")
        var out = SimpleDateFormat(pattern.toString(), Locale.getDefault()).format(now.time)
        if (prefs.clockShowDate) {
            val df = try { SimpleDateFormat(prefs.dateFormatPattern.ifBlank { "EEE d MMM" }, Locale.getDefault()) }
                     catch (_: Throwable) { SimpleDateFormat("EEE d MMM", Locale.getDefault()) }
            out = "$out  ${df.format(now.time)}"
        }
        return out
    }

    fun typefaceFor(name: String): Typeface = when (name) {
        "Monospace" -> Typeface.MONOSPACE
        "Serif" -> Typeface.SERIF
        "Sans bold" -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        else -> Typeface.DEFAULT
    }

    data class StatusElement(val key: String, val display: String)

    fun batteryDisplay(app: BARApplicationModel, prefs: BARFrontendPrefs, settings: BARSettingsModel): String? {
        val level = app.battery.levelPercent
        val pct = if (settings.showBatteryPercentage) (level?.let { "$it%" } ?: "?%") else ""
        val bar = when (prefs.batteryIconStyle) {
            "Bar only" -> batteryBar(level)
            "Percentage only" -> ""
            else -> batteryBar(level)
        }
        val chargingMark = if (settings.showChargingState && app.battery.charging) "⚡" else ""
        val warn = if (prefs.lowBatteryWarning && level != null && level <= prefs.lowBatteryThreshold && !app.battery.charging) " !" else ""
        val text = listOf(bar, pct, chargingMark, warn).filter { it.isNotBlank() }.joinToString(" ").trim()
        return text.ifBlank { null }
    }

    fun batteryBar(level: Int?): String {
        if (level == null) return "▯?"
        val filled = (level.coerceIn(0, 100) / 25).coerceIn(0, 4)
        return "▰".repeat(filled) + "▱".repeat(4 - filled)
    }

    /**
     * Builds the status-bar preview from the user's section assignments + order.
     * Only real values are shown: device clock time and the facade battery level.
     * Other indicators are shown as elements when the user enables them, without
     * inventing a connected/signal state Android has not reported to BAR.
     */
    fun statusBarPreview(
        ctx: Context, app: BARApplicationModel, settings: BARSettingsModel,
        prefs: BARFrontendPrefs, theme: BARVisualTheme, cardBackground: android.graphics.drawable.Drawable? = null
    ): LinearLayout {
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            val gravity = when (prefs.statusVerticalAlignment) {
                "Top" -> Gravity.TOP; "Bottom" -> Gravity.BOTTOM; else -> Gravity.CENTER_VERTICAL
            }
            this.gravity = gravity
            val pad = BARUiKit.dp(ctx, prefs.statusBarPaddingDp)
            val padV = BARUiKit.dp(ctx, prefs.statusBarHeightDp / 2f)
            setPadding(pad, padV, pad, padV)
            val bg = BARPreviewEngine.withAlpha(prefs.statusBackgroundArgb, 1f - prefs.statusTransparency)
            val d = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = BARUiKit.dp(ctx, 14f).toFloat()
                setColor(bg)
                if (prefs.statusBorderEnabled) {
                    val bw = BARUiKit.dp(ctx, prefs.statusBorderThicknessDp)
                    if (bw > 0) setStroke(bw, theme.divider)
                }
            }
            background = cardBackground ?: d
            elevation = BARUiKit.dp(ctx, 2f + prefs.statusShadowIntensity * 6f).toFloat()
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        fun elementView(key: String): View? {
            val spacing = BARUiKit.dp(ctx, prefs.statusElementSpacingDp)
            val iconColor = prefs.statusIconArgb
            val textColor = prefs.statusTextArgb
            return when (key) {
                "clock" -> TextView(ctx).apply {
                    text = clockText(prefs); textSize = prefs.clockSizeSp
                    typeface = typefaceFor(prefs.clockFont); setTextColor(textColor)
                    setPadding(0, 0, spacing, 0)
                }
                "battery" -> batteryDisplay(app, prefs, settings)?.let { s ->
                    TextView(ctx).apply {
                        text = s; textSize = prefs.batteryTextSizeSp; setTextColor(iconColor)
                        val low = prefs.lowBatteryWarning && (app.battery.levelPercent ?: 100) <= prefs.lowBatteryThreshold && !app.battery.charging
                        if (low) setTextColor(Color.parseColor("#FF6B6B"))
                        setPadding(0, 0, spacing, 0)
                    }
                }
                "wifi" -> if (settings.showConnectivity) TextView(ctx).apply {
                    text = "Wi-Fi"; textSize = prefs.statusIconSizeSp; setTextColor(iconColor); setPadding(0, 0, spacing, 0)
                } else null
                "mobile" -> if (prefs.showMobileIndicator) TextView(ctx).apply {
                    text = "📶"; textSize = prefs.statusIconSizeSp; setTextColor(iconColor); setPadding(0, 0, spacing, 0)
                    contentDescription = "Mobile indicator (element shown per your setting; no signal value is faked)"
                } else null
                "bluetooth" -> if (settings.showBluetoothState) TextView(ctx).apply {
                    text = "ᛒ"; textSize = prefs.statusIconSizeSp; setTextColor(iconColor); setPadding(0, 0, spacing, 0)
                    contentDescription = "Bluetooth indicator element"
                } else null
                "airplane" -> TextView(ctx).apply {
                    text = "✈"; textSize = prefs.statusIconSizeSp; setTextColor(iconColor); setPadding(0, 0, spacing, 0)
                }
                "dnd" -> if (settings.showDndState) TextView(ctx).apply {
                    text = "◐"; textSize = prefs.statusIconSizeSp; setTextColor(iconColor); setPadding(0, 0, spacing, 0)
                } else null
                "location" -> if (settings.showLocationState) TextView(ctx).apply {
                    text = "◎"; textSize = prefs.statusIconSizeSp; setTextColor(iconColor); setPadding(0, 0, spacing, 0)
                } else null
                else -> null
            }
        }
        fun section(weight: Float, align: Int): LinearLayout {
            val s = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = align
                layoutParams = LinearLayout.LayoutParams(0, -2, weight)
            }
            return s
        }
        val left = section(1f, Gravity.START); val centre = section(1f, Gravity.CENTER_HORIZONTAL); val right = section(1f, Gravity.END)
        for (key in prefs.elementsIn("LEFT")) elementView(key)?.let { left.addView(it) }
        for (key in prefs.elementsIn("CENTRE")) elementView(key)?.let { centre.addView(it) }
        for (key in prefs.elementsIn("RIGHT")) elementView(key)?.let { right.addView(it) }
        bar.addView(left); bar.addView(centre); bar.addView(right)
        return bar
    }
}
