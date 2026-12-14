package com.nezyops.bar.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.nezyops.bar.ui.frontend.BARFrontendPrefs
import com.nezyops.bar.ui.preview.BARPreviewEngine
import com.nezyops.bar.ui.theme.BARDesignSystem
import com.nezyops.bar.ui.theme.BARPerformanceMode
import com.nezyops.bar.ui.theme.BARVisualTheme
import kotlin.math.abs

/**
 * Stage 3 design-system renderer + shared controls.
 *
 * [applyTheme] walks a view tree and restyles every view tagged with a role
 * ("card", "elevated", "primary", "button", "nav", "recessed", "chip",
 * "rootbg", "subtext", "maintext", "accenttext"). Each of the four design
 * systems gets a genuinely different drawable treatment:
 * - NEUMORPHISM: near-flat monochromatic surfaces, raised = elevation + light
 *   edge, recessed = darker inset surface with a dark edge, soft large radius.
 * - GLASSMORPHISM: translucent surface colour, bright thin border, elevation,
 *   optional accent gradient wash.
 * - LIQUID_GLASS: more translucent, diagonal reflective gradient, bright
 *   highlighted border, deeper elevation (depth/thickness), fluid radius.
 * - APPLE_MODERN: flat solid surfaces, 0-1dp elevation, chosen radius, strong
 *   accent for primary actions only (flat, no glow).
 * Performance mode caps shadow/gradient/depth so low-end rendering stays cheap.
 */
object BARUiKit {

    fun dp(ctx: Context, v: Float): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()
    fun hex(argb: Int): String = "#%06X".format(argb and 0xFFFFFF)
    fun parseHex(text: String): Int? {
        val t = text.trim().removePrefix("#")
        return try {
            when (t.length) {
                6 -> Color.parseColor("#$t")
                8 -> Color.parseColor("#$t")
                else -> null
            }
        } catch (_: Throwable) { null }
    }

    fun luminance(argb: Int): Double {
        val r = ((argb shr 16) and 0xFF) / 255.0; val g = ((argb shr 8) and 0xFF) / 255.0; val b = (argb and 0xFF) / 255.0
        return 0.299 * r + 0.587 * g + 0.114 * b
    }

    data class Effective(
        val shadow: Float, val blur: Float, val gradient: Float, val depth: Float,
        val transparency: Float, val glow: Float, val highlight: Float
    )

    fun effective(theme: BARVisualTheme, perf: BARPerformanceMode, prefs: BARFrontendPrefs): Effective {
        var shadow = theme.shadowIntensity; var blur = theme.blurIntensity
        var gradient = theme.gradientAmount; var depth = theme.depthDp
        var glow = theme.glowIntensity; var highlight = theme.highlightIntensity
        when (perf) {
            BARPerformanceMode.PERFORMANCE -> { shadow *= 0.25f; blur = 0f; gradient = 0f; depth *= 0.4f; glow *= 0.3f; highlight *= 0.3f }
            BARPerformanceMode.BALANCED -> { shadow *= 0.7f; blur *= 0.6f; depth *= 0.7f }
            BARPerformanceMode.HIGH_QUALITY -> Unit
        }
        if (prefs.reduceBlur) blur = 0f
        if (prefs.batterySavingMode) { blur = 0f; gradient = 0f }
        return Effective(shadow, blur, gradient, depth, theme.transparency, glow, highlight)
    }

    fun blend(c1: Int, c2: Int, f: Float): Int {
        val ff = f.coerceIn(0f, 1f)
        fun ch(a: Int, b: Int) = (a + (b - a) * ff).toInt().coerceIn(0, 255)
        val a = ch((c1 ushr 24) and 0xFF, (c2 ushr 24) and 0xFF)
        val r = ch((c1 shr 16) and 0xFF, (c2 shr 16) and 0xFF)
        val g = ch((c1 shr 8) and 0xFF, (c2 shr 8) and 0xFF)
        val b = ch(c1 and 0xFF, c2 and 0xFF)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun shape(fill: Int, radiusPx: Float, strokeColor: Int? = null, strokePx: Int = 0,
                      gradientColors: IntArray? = null, diagonal: Boolean = false): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = radiusPx
        if (gradientColors != null) {
            d.colors = gradientColors
            d.orientation = if (diagonal) GradientDrawable.Orientation.TL_BR else GradientDrawable.Orientation.TOP_BOTTOM
        } else {
            d.setColor(fill)
        }
        if (strokeColor != null && strokePx > 0) d.setStroke(strokePx, strokeColor)
        return d
    }

    fun surfaceDrawable(ctx: Context, theme: BARVisualTheme, eff: Effective, role: String, accentOverride: Int? = null): android.graphics.drawable.Drawable {
        val accent = accentOverride ?: theme.accent
        val radius = dp(ctx, theme.cornerRadiusDp * theme.componentScale)
        val base = when (role) {
            "elevated" -> theme.elevatedSurface
            "rootbg" -> theme.background
            "recessed" -> theme.secondaryBackground
            else -> theme.surface
        }
        return when (theme.system) {
            BARDesignSystem.NEUMORPHISM -> {
                // raised/recessed via raisedFactor and role; light edge = surface lightened
                val lightEdge = blend(base, 0xFFFFFFFF.toInt(), 0.18f + theme.surfaceBrightness * 0.15f)
                val darkEdge = blend(base, 0xFF000000.toInt(), 0.22f)
                val fill = if (role == "recessed") blend(base, 0xFF000000.toInt(), 0.10f + (1f - theme.raisedFactor) * 0.12f) else base
                val stroke = if (role == "recessed") darkEdge else lightEdge
                shape(fill, radius.toFloat(), stroke, if (theme.borderThicknessDp > 0f) dp(ctx, 1f) else dp(ctx, 1f))
            }
            BARDesignSystem.GLASSMORPHISM -> {
                val alpha = (1f - eff.transparency * 0.85f).coerceIn(0.15f, 1f)
                val fill = BARPreviewEngine.withAlpha(base, alpha)
                val border = BARPreviewEngine.withAlpha(theme.borderColor, 0.35f + theme.borderBrightness * 0.6f)
                if (eff.gradient > 0.05f) {
                    val g1 = BARPreviewEngine.withAlpha(accent, eff.gradient * 0.55f)
                    val g2 = BARPreviewEngine.withAlpha(theme.accentSecondary, eff.gradient * 0.35f)
                    val blended = blend(fill, g1, 0.6f)
                    shape(blended, radius.toFloat(), border, dp(ctx, maxOf(theme.borderThicknessDp, 0.75f)), intArrayOf(blended, blend(fill, g2, 0.6f)))
                } else shape(fill, radius.toFloat(), border, dp(ctx, maxOf(theme.borderThicknessDp, 0.75f)))
            }
            BARDesignSystem.LIQUID_GLASS -> {
                val alpha = (1f - eff.transparency * 0.9f).coerceIn(0.12f, 1f)
                val fill = BARPreviewEngine.withAlpha(base, alpha)
                val border = BARPreviewEngine.withAlpha(theme.borderColor, 0.5f + theme.borderBrightness * 0.5f)
                val hi = blend(fill, 0xFFFFFFFF.toInt(), eff.highlight * 0.35f)
                val low = blend(fill, accent, 0.25f * eff.gradient.coerceAtLeast(0.2f))
                // Simulated liquid highlight: diagonal light-to-accent gradient (labelled as simulated in UI text).
                // Android has no physical refraction API used here; this is a gradient approximation only.
                hideUnusedWarning(hi)
                shape(fill, radius.toFloat(), border, dp(ctx, maxOf(theme.borderThicknessDp, 1f)),
                    intArrayOf(blend(fill, 0xFFFFFFFF.toInt(), eff.highlight * 0.28f), low), diagonal = true)
            }
            BARDesignSystem.APPLE_MODERN -> shape(base, radius.toFloat())
        }
    }

    @Suppress("UNUSED_PARAMETER") private fun hideUnusedWarning(@Suppress("UNUSED_PARAMETER") v: Int) {}

    fun elevationFor(theme: BARVisualTheme, eff: Effective, role: String): Float {
        val base = when (theme.system) {
            BARDesignSystem.NEUMORPHISM -> if (role == "recessed") 0f else eff.depth * (0.6f + theme.raisedFactor) * (0.3f + eff.shadow)
            BARDesignSystem.GLASSMORPHISM -> eff.depth * (0.4f + eff.shadow * 0.6f)
            BARDesignSystem.LIQUID_GLASS -> eff.depth * (0.5f + eff.shadow * 0.5f + eff.highlight * 0.2f)
            BARDesignSystem.APPLE_MODERN -> eff.depth * 0.5f
        }
        return if (role == "rootbg" || role == "nav") base * 0.6f else base
    }

    fun applyTheme(root: View, theme: BARVisualTheme, perf: BARPerformanceMode, prefs: BARFrontendPrefs, dynamicAccent: Int? = null) {
        val eff = effective(theme, perf, prefs)
        val accent = dynamicAccent ?: theme.accent
        fun walk(v: View) {
            (v as? TextView)?.let { tv ->
                when (v.tag as? String) {
                    "subtext" -> tv.setTextColor(theme.secondaryText)
                    "accenttext" -> tv.setTextColor(accent)
                    "islandtext" -> Unit // island pill colours are handled by its builder
                }
            }
            when (v.tag as? String) {
                "rootbg", "card", "elevated", "recessed", "chip", "nav", "primary", "button", "input" -> {
                    val role = v.tag as String
                    val drawableRole = when (role) { "primary" -> "elevated"; "nav" -> "elevated"; else -> role }
                    v.background = surfaceDrawable(v.context, theme.copy(accent = accent), eff, drawableRole, accent)
                    v.elevation = dp(v.context, elevationFor(theme, eff, drawableRole).toFloat()).toFloat()
                    if (v is Button) {
                        v.setTextColor(
                            when (role) {
                                "primary" -> if (luminance(accent) > 0.65) theme.primaryText else Color.WHITE
                                "navsel" -> accent
                                else -> if (role == "nav") theme.secondaryText else theme.primaryText
                            })
                        v.textSize = 14f * theme.componentScale.coerceIn(0.85f, 1.2f)
                        if (role == "nav") v.setBackgroundColor(Color.TRANSPARENT)
                    }
                    if (v is SeekBar) {
                        v.thumbTintList = ColorStateList.valueOf(accent)
                        v.progressTintList = ColorStateList.valueOf(accent)
                    }
                    if (v is Switch) {
                        v.thumbTintList = ColorStateList.valueOf(accent)
                        v.trackTintList = ColorStateList.valueOf(blend(theme.divider, accent, 0.45f))
                        v.setTextColor(theme.primaryText)
                    }
                    if (v is EditText) {
                        v.setTextColor(theme.primaryText); v.setHintTextColor(theme.secondaryText)
                        v.background = surfaceDrawable(v.context, theme.copy(accent = accent), eff, "recessed", accent)
                    }
                    if (v is Spinner) v.background = null
                }
                "navsel" -> {
                    v.background = surfaceDrawable(v.context, theme.copy(accent = accent), eff, "elevated", accent)
                    if (v is TextView) v.setTextColor(accent)
                }
                "nav" -> if (v is TextView) v.setTextColor(theme.secondaryText)
            }
            // sliders / switches inside tagged cards still need tints
            if (v is SeekBar) { v.thumbTintList = ColorStateList.valueOf(accent); v.progressTintList = ColorStateList.valueOf(accent) }
            if (v is Switch) { v.thumbTintList = ColorStateList.valueOf(accent); v.trackTintList = ColorStateList.valueOf(blend(theme.divider, accent, 0.45f)) }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
    }

    // ---- Builders ------------------------------------------------------------

    fun vLinear(ctx: Context, vertical: Boolean = true): LinearLayout =
        LinearLayout(ctx).apply { orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL }

    fun text(ctx: Context, s: String, size: Float = 14f, color: Int? = null, bold: Boolean = false, tag: String? = "maintext"): TextView =
        TextView(ctx).apply {
            text = s; textSize = size; this.tag = tag
            if (color != null) setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setLineSpacing(0f, 1.12f)
        }

    fun card(ctx: Context, theme: BARVisualTheme, spacingDp: Float): LinearLayout {
        val pad = dp(ctx, theme.paddingDp)
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            tag = "card"
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 0, 0, dp(ctx, spacingDp))
            }
        }
    }

    fun sectionTitle(ctx: Context, theme: BARVisualTheme, s: String): TextView =
        text(ctx, s, 17f, theme.primaryText, bold = true)

    fun hint(ctx: Context, theme: BARVisualTheme, s: String): TextView =
        text(ctx, s, 12.5f, theme.secondaryText, tag = "subtext")

    fun button(ctx: Context, s: String, primary: Boolean = false, onClick: () -> Unit): Button =
        Button(ctx).apply {
            text = s; isAllCaps = false
            tag = if (primary) "primary" else "button"
            minHeight = dp(ctx, 48f)
            setPadding(dp(ctx, 14f), dp(ctx, 10f), dp(ctx, 14f), dp(ctx, 10f))
            setOnClickListener { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); onClick() }
        }

    fun switchRow(ctx: Context, theme: BARVisualTheme, title: String, desc: String? = null, initial: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = vLinear(ctx, false).apply { gravity = Gravity.CENTER_VERTICAL }
        val texts = vLinear(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            addView(text(ctx, title, 14.5f, theme.primaryText))
            if (!desc.isNullOrBlank()) addView(hint(ctx, theme, desc))
        }
        val sw = Switch(ctx).apply {
            isChecked = initial; contentDescription = title
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
        }
        row.addView(texts); row.addView(sw)
        row.setPadding(0, dp(ctx, 6f), 0, dp(ctx, 6f))
        // expose switch for programmatic sync
        row.tag = "switchrow"
        sw.tag = "switch:$title"
        return row
    }

    fun findSwitch(container: View, title: String): Switch? {
        var found: Switch? = null
        fun walk(v: View) {
            if (found != null) return
            if (v is Switch && v.tag == "switch:$title") { found = v; return }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(container); return found
    }

    data class SliderHandle(val seek: SeekBar, val valueLabel: TextView) {
        fun setValueText(s: String) { valueLabel.text = s }
    }

    /**
     * Slider with numeric value. [onLive] fires while dragging (preview updates),
     * [onDone] fires on release (persistence). Values are Float in [min]..[max].
     */
    fun sliderRow(
        ctx: Context, theme: BARVisualTheme, title: String, desc: String? = null,
        min: Float, max: Float, initial: Float, format: (Float) -> String,
        onLive: (Float) -> Unit, onDone: (Float) -> Unit
    ): LinearLayout {
        val col = vLinear(ctx)
        val header = vLinear(ctx, false).apply { gravity = Gravity.CENTER_VERTICAL }
        val t = text(ctx, title, 14f, theme.primaryText).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        val valueLabel = text(ctx, format(initial), 13f, theme.accent, tag = "accenttext")
        header.addView(t); header.addView(valueLabel); col.addView(header)
        if (!desc.isNullOrBlank()) col.addView(hint(ctx, theme, desc))
        val seek = SeekBar(ctx).apply {
            this.max = 1000
            progress = (((initial - min) / (max - min).coerceAtLeast(0.0001f)) * 1000).toInt().coerceIn(0, 1000)
            contentDescription = title
        }
        var last = initial
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = min + (max - min) * (progress / 1000f)
                last = v; valueLabel.text = format(v)
                if (fromUser) onLive(v)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) { onDone(last) }
        })
        col.addView(seek)
        col.setPadding(0, dp(ctx, 4f), 0, dp(ctx, 4f))
        return col
    }

    fun spinnerRow(ctx: Context, theme: BARVisualTheme, title: String, options: List<String>, initial: String, onChosen: (String) -> Unit): LinearLayout {
        val row = vLinear(ctx, false).apply { gravity = Gravity.CENTER_VERTICAL }
        val t = text(ctx, title, 14f, theme.primaryText).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        row.addView(t)
        val spinner = Spinner(ctx).apply {
            adapter = android.widget.ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, options)
            setSelection(options.indexOf(initial).coerceAtLeast(0))
            contentDescription = title
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    val chosen = options[pos]
                    if (chosen != initial) onChosen(chosen)
                }
                override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
            }
        }
        spinner.layoutParams = LinearLayout.LayoutParams(dp(ctx, 170f), -2)
        row.addView(spinner)
        row.setPadding(0, dp(ctx, 6f), 0, dp(ctx, 6f))
        return row
    }

    fun colorSwatch(ctx: Context, argb: Int, sizeDp: Float = 34f): View {
        val v = View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp)).apply { setMargins(dp(ctx, 3f), dp(ctx, 3f), dp(ctx, 3f), dp(ctx, 3f)) }
            background = shape(argb, dp(ctx, 10f).toFloat(), Color.WHITE, dp(ctx, 1f))
            contentDescription = "Colour ${hex(argb)}"
        }
        return v
    }

    /** Colour picker: preset swatches + R/G/B sliders + hex field. Honest labelled preview. */
    fun pickColor(activity: Activity, title: String, initial: Int, onPicked: (Int) -> Unit) {
        val ctx = activity
        val root = vLinear(ctx).apply { setPadding(dp(ctx, 16f), dp(ctx, 12f), dp(ctx, 16f), dp(ctx, 12f)) }
        val presets = listOf(
            0xFF55C8FF.toInt(), 0xFF168CC5.toInt(), 0xFF007AFF.toInt(), 0xFF0B0D10.toInt(), 0xFFF5F7FA.toInt(),
            0xFF191E25.toInt(), 0xFF222A33.toInt(), 0xFFAAAAAA.toInt(), 0xFFFFB26B.toInt(), 0xFF6EE7B7.toInt(),
            0xFFFF7E9D.toInt(), 0xFF9D7BFF.toInt(), 0xFFFF5252.toInt(), 0xFFFFC107.toInt(), 0xFF4CAF50.toInt()
        )
        var current = initial
        val preview = View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(ctx, 44f))
            background = shape(current, dp(ctx, 12f).toFloat(), Color.WHITE, dp(ctx, 1f))
        }
        val hexLabel = text(ctx, hex(current), 13f)
        fun setCurrent(c: Int) {
            current = c
            preview.background = shape(c, dp(ctx, 12f).toFloat(), Color.WHITE, dp(ctx, 1f))
            hexLabel.text = hex(c)
        }
        root.addView(text(ctx, "Presets", 13f))
        val grid = vLinear(ctx, false)
        presets.forEachIndexed { idx, col ->
            if (idx > 0 && idx % 5 == 0) { root.addView(grid); /* new row handled below via fresh container */ }
            val sw = colorSwatch(ctx, col)
            sw.setOnClickListener { setCurrent(col) }
            grid.addView(sw)
            if (idx == presets.lastIndex) root.addView(grid)
        }
        // RGB sliders
        fun rgbRow(label: String, get: (Int) -> Int, make: (Int, Int, Int) -> Int): SeekBar {
            val r0 = get(current)
            val row = vLinear(ctx)
            val head = vLinear(ctx, false)
            head.addView(text(ctx, label, 13f).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            val lbl = text(ctx, r0.toString(), 13f)
            head.addView(lbl); row.addView(head)
            val seek = SeekBar(ctx).apply { max = 255; progress = r0 }
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    lbl.text = p.toString()
                    val r = ((current shr 16) and 0xFF); val g = ((current shr 8) and 0xFF); val b = current and 0xFF
                    val nv = when (label) { "Red" -> make(p, g, b); "Green" -> make(r, p, b); else -> make(r, g, p) }
                    setCurrent(nv)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
            row.addView(seek); root.addView(row)
            return seek
        }
        rgbRow("Red", { (it shr 16) and 0xFF }) { r, g, b -> Color.rgb(r, g, b) }
        rgbRow("Green", { (it shr 8) and 0xFF }) { r, g, b -> Color.rgb(r, g, b) }
        rgbRow("Blue", { it and 0xFF }) { r, g, b -> Color.rgb(r, g, b) }
        root.addView(preview); root.addView(hexLabel)
        val hexInput = EditText(ctx).apply { hint = "#RRGGBB"; setText(hex(current)) }
        root.addView(hexInput)
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(android.widget.ScrollView(ctx).apply { addView(root) })
            .setPositiveButton("Use colour") { _, _ ->
                val parsed = parseHex(hexInput.text.toString()) ?: current
                onPicked(parsed)
                Toast.makeText(activity, "Colour ${hex(parsed)} chosen", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
        hideUnusedWarning(abs(0))
    }

    fun colorRow(activity: Activity, theme: BARVisualTheme, title: String, initial: Int, onPicked: (Int) -> Unit): LinearLayout {
        val row = vLinear(ctx = activity, vertical = false).apply { gravity = Gravity.CENTER_VERTICAL }
        val t = text(activity, title, 14f, theme.primaryText).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        val hexLabel = text(activity, hex(initial), 12.5f, theme.secondaryText, tag = "subtext")
        val sw = colorSwatch(activity, initial, 38f)
        sw.tag = "swatch:$title"; hexLabel.tag = "hexlabel:$title"
        sw.setOnClickListener { pickColor(activity, title, initial) { c -> onPicked(c) } }
        row.addView(t); row.addView(hexLabel); row.addView(sw)
        row.setPadding(0, dp(activity, 6f), 0, dp(activity, 6f))
        return row
    }

    fun toast(ctx: Context, msg: String) { Toast.makeText(ctx, msg.take(220), Toast.LENGTH_LONG).show() }

    fun confirm(activity: Activity, title: String, message: String, confirmLabel: String, onConfirm: () -> Unit) {
        AlertDialog.Builder(activity).setTitle(title).setMessage(message)
            .setPositiveButton(confirmLabel) { _, _ -> onConfirm() }
            .setNegativeButton("Cancel", null).show()
    }

    fun messageDialog(activity: Activity, title: String, message: String) {
        AlertDialog.Builder(activity).setTitle(title).setMessage(message.take(6000))
            .setPositiveButton("OK", null).show()
    }

    fun textDialog(activity: Activity, title: String, initial: String, positiveLabel: String, onText: (String) -> Unit) {
        val input = EditText(activity).apply { setText(initial); setSelection(initial.length) }
        AlertDialog.Builder(activity).setTitle(title).setView(input)
            .setPositiveButton(positiveLabel) { _, _ -> onText(input.text.toString()) }
            .setNegativeButton("Cancel", null).show()
    }

    /** Read-only text with Copy (for export) — clipboard works fully offline/local. */
    fun exportDialog(activity: Activity, title: String, text: String) {
        val tv = TextView(activity).apply {
            this.text = text; setTextIsSelectable(true); setPadding(dp(activity, 16f), dp(activity, 12f), dp(activity, 16f), dp(activity, 12f))
            textSize = 12f; typeface = android.graphics.Typeface.MONOSPACE
        }
        AlertDialog.Builder(activity).setTitle(title)
            .setView(android.widget.ScrollView(activity).apply { addView(tv) })
            .setPositiveButton("Copy to clipboard") { _, _ ->
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("BAR export", text))
                toast(activity, "Copied. Paste it anywhere local to keep a backup.")
            }
            .setNegativeButton("Close", null).show()
    }

    fun syncSwitch(root: View, title: String, checked: Boolean) {
        findSwitch(root, title)?.let { sw ->
            val prev = sw.tag
            sw.setOnCheckedChangeListener(null)
            sw.isChecked = checked
            sw.tag = prev
            // listener re-attached by caller pattern: switch rows rebind via bind() which sets state quietly.
            // To avoid losing callbacks we do NOT use this helper for live rows; screens set checked with listener guard instead.
        }
    }

    fun systemDynamicAccent(ctx: Context): Int? {
        return try {
            if (Build.VERSION.SDK_INT >= 31) {
                val resId = ctx.resources.getIdentifier("system_accent1_200", "color", "android")
                if (resId != 0) ctx.getColor(resId) else null
            } else null
        } catch (_: Throwable) { null }
    }
}
