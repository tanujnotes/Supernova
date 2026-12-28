package com.supernova.launcher.ui.settings

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.supernova.launcher.R
import com.supernova.launcher.data.Pref
import com.supernova.launcher.databinding.SheetStylePickerBinding
import com.supernova.launcher.ui.FadingTextView
import com.supernova.launcher.ui.LabelStyler
import com.supernova.launcher.ui.LauncherViewModel
import com.supernova.launcher.ui.PressScale
import com.supernova.launcher.ui.Steppers
import com.supernova.launcher.ui.dp
import com.supernova.launcher.ui.textSizeOf
import com.supernova.launcher.ui.theme.ColorSpec
import com.supernova.launcher.ui.theme.PaletteFactory
import com.supernova.launcher.ui.theme.PaletteRole
import com.supernova.launcher.ui.theme.PaletteSourceMode
import com.supernova.launcher.ui.theme.StyleConfig
import com.supernova.launcher.ui.theme.Styles
import com.supernova.launcher.ui.theme.SurfaceId
import com.supernova.launcher.ui.theme.SurfaceShapes
import com.supernova.launcher.ui.theme.ThemeEngine
import com.supernova.launcher.ui.theme.ToneRamp
import kotlin.math.roundToInt

// Per-surface style editor: Surface/Text/Accent color slots picked from the
// active tonal palette, fixed swatches or any color, plus opacity.
// The strip at the top re-resolves from a prefs copy to preview edits.
object StylePickerSheet {

    // The palette's rows. SECONDARY has none: only the themed icons and the
    // search bars tinted to match use it.
    private val ROLE_ROWS = listOf(
        PaletteRole.PRIMARY to R.string.style_role_primary,
        PaletteRole.NEUTRAL to R.string.style_role_neutral,
        PaletteRole.NEUTRAL_VARIANT to R.string.style_role_neutral_variant
    )

    // Mirrors the curated list in SettingsActivity's color picker, minus the
    // Default entry - clearing a slot is the Default chip's job here.
    private val FIXED = listOf(
        "#FFFFFFFF", "#FF000000", "#FFE53935", "#FFFB8C00", "#FFFDD835",
        "#FF43A047", "#FF00ACC1", "#FF1E88E5", "#FF8E24AA"
    )

    private enum class Slot { SURFACE, TEXT, ACCENT }

    // The home bar's opacity is on its own page, with its radius.
    private val OPACITY_SURFACES = setOf(
        SurfaceId.DRAWER, SurfaceId.DOCK, SurfaceId.FOLDER, SurfaceId.DRAWER_SEARCH_BAR, SurfaceId.HOME,
        SurfaceId.CARDS
    )

    private val BAR_SURFACES = setOf(SurfaceId.SEARCH_BAR, SurfaceId.DRAWER_SEARCH_BAR)

    private fun barGlassOn(surfaceId: SurfaceId, prefs: com.supernova.launcher.data.LauncherPrefs): Boolean {
        val bars = com.supernova.launcher.ui.SearchBarConfig.decode(prefs.searchBarConfig)
        val glass = when (surfaceId) {
            SurfaceId.SEARCH_BAR -> bars.desktop.glass
            SurfaceId.DRAWER_SEARCH_BAR -> bars.drawer.glass
            else -> return false
        }
        return com.supernova.launcher.data.IconGlass.fromName(glass) != com.supernova.launcher.data.IconGlass.OFF
    }

    fun show(context: Context, viewModel: LauncherViewModel, surfaceId: SurfaceId, onDismiss: () -> Unit = {}): Dialog {
        val binding = SheetStylePickerBinding.inflate(LayoutInflater.from(context))
        val dialog = com.supernova.launcher.ui.Sheets.open(context)
        dialog.setContentView(binding.root)

        val prefs = viewModel.state.value.prefs
        val fallbackSeed = ThemeEngine.accentColor(context, prefs)
        val palette = PaletteFactory.resolve(
            context, prefs.paletteSource, prefs.paletteSeed, fallbackSeed
        )
        val density = context.resources.displayMetrics.density

        var config = StyleConfig.decode(prefs.styleConfig)
        var style = config.styleFor(surfaceId)
        var slot = Slot.SURFACE

        // Home labels share the ARGB preference in Icons & labels (#473).
        // They never read the Home surface's text or contrast settings.
        val home = surfaceId == SurfaceId.HOME
        var labelColor = prefs.labelColor.takeIf { home && it.isNotEmpty() }?.let { LabelStyler.parseColor(it) }
        fun editingLabels() = home && slot == Slot.TEXT
        fun labelArgb() = labelColor ?: Color.WHITE
        fun saveLabel(color: Int?) {
            labelColor = color
            viewModel.set(Pref.labelColor, color?.let { String.format(java.util.Locale.ROOT, "#%08X", it) }.orEmpty())
        }

        binding.styleTitle.setText(EnumLabels.of(surfaceId))

        val stripDot = GradientDrawable().apply { shape = GradientDrawable.OVAL }
        binding.stripAccent.background = stripDot

        fun persist() {
            config = config.with(surfaceId, style)
            viewModel.set(Pref.styleConfig, config.encode())
        }

        // A slider drag saves once it settles, not on every step.
        val persistLater = Runnable { persist() }
        fun persistSoon() {
            binding.root.removeCallbacks(persistLater)
            binding.root.postDelayed(persistLater, CUSTOM_SAVE_DELAY_MS)
        }

        fun activeSpec(): ColorSpec = when (slot) {
            Slot.SURFACE -> style.surface
            Slot.TEXT -> style.text
            Slot.ACCENT -> style.accent
        }

        fun setActiveSpec(spec: ColorSpec) {
            style = when (slot) {
                Slot.SURFACE -> style.copy(surface = spec)
                Slot.TEXT -> style.copy(text = spec)
                Slot.ACCENT -> style.copy(accent = spec)
            }
        }

        // Styles memoizes on the config string, so resolving a candidate
        // copy is how the strip previews the edit end to end.
        // The Dock's and drawer's opacity is a pref, not the style: the
        // bar's position stands in for the write still on its way.
        fun resolvedNow(): com.supernova.launcher.ui.theme.ResolvedSurface {
            val base = if (SurfaceOpacity.handles(surfaceId)) {
                SurfaceOpacity.preview(prefs, surfaceId, binding.opacitySeek.progress)
            } else {
                prefs
            }
            return Styles.resolve(
                context, base.copy(styleConfig = config.with(surfaceId, style).encode())
            ).of(surfaceId)
        }

        fun renderStrip() {
            val resolved = resolvedNow()
            binding.stripSurface.background = SurfaceShapes.background(
                resolved.surface,
                resolved.cornerRadiiDp?.let { dpArr -> FloatArray(4) { dpArr[it] * density } },
                context.dp(14).toFloat()
            )
            binding.stripText.setTextColor(if (home) labelArgb() else resolved.text)
            stripDot.setColor(resolved.accent)
        }

        lateinit var renderSwatches: () -> Unit
        lateinit var custom: CustomColorRows

        // The any-color rows start from the slot's color as drawn.
        fun showCustom() {
            val resolved = resolvedNow()
            val color = when (slot) {
                Slot.SURFACE -> resolved.surface
                Slot.TEXT -> if (home) labelArgb() else resolved.text
                Slot.ACCENT -> resolved.accent
            }
            custom.show(color or OPAQUE)
        }

        fun labelAtOpacity(percent: Int): Int {
            val alpha = (percent * ALPHA_MAX / FULL_OPACITY.toFloat()).roundToInt()
            return ColorUtils.setAlphaComponent(labelArgb(), alpha)
        }

        fun renderHomeOpacity() {
            binding.opacitySeek.progress = if (editingLabels()) {
                (Color.alpha(labelArgb()) * FULL_OPACITY / ALPHA_MAX.toFloat()).roundToInt()
            } else {
                style.alpha?.let { (it * FULL_OPACITY).roundToInt() } ?: ColorSheet.percent(resolvedNow().surface)
            }
        }

        fun pickStyle(spec: ColorSpec, fromCustom: Boolean) {
            setActiveSpec(spec)
            if (fromCustom) {
                // The strip resolves the copy, so it can run ahead of the save.
                config = config.with(surfaceId, style)
                persistSoon()
            } else {
                binding.root.removeCallbacks(persistLater)
                persist()
            }
        }

        fun onPick(spec: ColorSpec, fromCustom: Boolean = false, alpha: Int? = null) {
            if (editingLabels()) {
                val rgb = Styles.colorFor(spec, palette)
                saveLabel(rgb?.let { ColorUtils.setAlphaComponent(it, alpha ?: Color.alpha(labelArgb())) })
            } else {
                pickStyle(spec, fromCustom)
            }
            renderStrip()
            renderSwatches()
            if (home) {
                renderHomeOpacity()
            } else if (surfaceId == SurfaceId.DRAWER_SEARCH_BAR && style.alpha == null) {
                binding.opacitySeek.progress = ColorSheet.percent(resolvedNow().surface)
            }
            if (!fromCustom) showCustom()
        }

        renderSwatches = {
            val spec = activeSpec()
            fillSwatches(context, binding, palette, { candidate ->
                if (editingLabels()) {
                    labelColor != null && Styles.colorFor(candidate, palette) == (labelArgb() or OPAQUE)
                } else if (candidate.fixed != null) {
                    candidate.fixed.equals(spec.fixed, ignoreCase = true)
                } else {
                    spec.fixed == null && spec.role == candidate.role &&
                        spec.tone != null && ToneRamp.indexOfTone(spec.tone) == ToneRamp.indexOfTone(candidate.tone!!)
                }
            }, { onPick(it) })
        }

        fun slotButtonId(target: Slot): Int = when (target) {
            Slot.SURFACE -> R.id.slotSurface
            Slot.TEXT -> R.id.slotText
            Slot.ACCENT -> R.id.slotAccent
        }

        fun renderSlotButtons() {
            val id = slotButtonId(slot)
            if (binding.slotGroup.checkedButtonId != id) binding.slotGroup.check(id)
        }

        // Minimum contrast: 0 to 60 tones in steps of 5, 0 being off.
        fun renderContrast() {
            binding.contrastRow.isVisible = slot == Slot.TEXT && !home
            val value = style.minContrast ?: 0
            binding.contrastValue.text = if (value == 0) {
                context.getString(R.string.mode_off)
            } else {
                context.getString(R.string.style_min_contrast_value, value)
            }
            binding.contrastSeek.progress = value / CONTRAST_STEP
        }
        binding.contrastSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                style = style.copy(minContrast = (progress * CONTRAST_STEP).takeIf { it > 0 })
                persist()
                renderContrast()
                renderStrip()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })

        // The bar's minus and plus: a tone at a time, held to run on, and
        // the write waits for the press to end.
        fun stepContrast(delta: Int): Boolean {
            val current = style.minContrast ?: 0
            val target = (current + delta).coerceIn(0, binding.contrastSeek.max * CONTRAST_STEP)
            if (target == current) return false
            style = style.copy(minContrast = target.takeIf { it > 0 })
            renderContrast()
            renderStrip()
            return true
        }
        nameSteppers(context, binding.contrastDown, binding.contrastUp, R.string.style_min_contrast)
        Steppers.hold(binding.contrastDown, { stepContrast(-CONTRAST_STEP) }, { persist() })
        Steppers.hold(binding.contrastUp, { stepContrast(CONTRAST_STEP) }, { persist() })

        // The shared label color has its own opacity. Other surfaces draw
        // Text and Accent solid (#611).
        var hasOpacity = surfaceId in OPACITY_SURFACES
        fun renderOpacity() {
            binding.opacityRow.isVisible = hasOpacity && (slot == Slot.SURFACE || editingLabels())
            if (home) renderHomeOpacity()
        }

        fun selectSlot(target: Slot) {
            slot = target
            renderSlotButtons()
            renderOpacity()
            renderSwatches()
            renderContrast()
            showCustom()
        }

        binding.slotGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val target = Slot.entries.first { slotButtonId(it) == checkedId }
            if (target != slot) selectSlot(target)
        }
        // Default puts back what the slot's page shows besides the colour:
        // the opacity on Surface (#298), the minimum contrast on Text (#349).
        binding.styleDefault.setOnClickListener {
            val surfaceSlot = slot == Slot.SURFACE
            if (slot == Slot.TEXT && !home) style = style.copy(minContrast = null)
            if (surfaceSlot) {
                style = style.copy(alpha = null)
                if (SurfaceOpacity.handles(surfaceId)) {
                    val percent = SurfaceOpacity.defaultPercent(surfaceId)
                    SurfaceOpacity.setPref(viewModel, surfaceId, percent)
                    binding.opacitySeek.progress = percent
                }
            }
            onPick(ColorSpec())
            renderContrast()
            if (surfaceSlot && binding.opacityRow.isVisible) {
                val shown = if (SurfaceOpacity.handles(surfaceId)) {
                    binding.opacitySeek.progress
                } else {
                    (resolvedNow().surface ushr ALPHA_SHIFT) * FULL_OPACITY / ALPHA_MAX
                }
                binding.opacitySeek.progress = shown
                binding.opacityValue.text = context.getString(R.string.opacity_percent, shown)
            }
        }

        fun applyOpacity(percent: Int) {
            if (editingLabels()) {
                saveLabel(labelAtOpacity(percent))
                renderStrip()
                return
            }
            if (SurfaceOpacity.handles(surfaceId)) {
                // Clear any older style alpha so the preference takes effect.
                SurfaceOpacity.setPref(viewModel, surfaceId, percent)
                style = style.copy(alpha = null)
            } else {
                style = style.copy(alpha = percent / 100f)
            }
            persist()
            renderStrip()
        }

        // A color from the sliders or the hex field goes in as a fixed one;
        // an AARRGGBB hex sets the surface's opacity as well.
        custom = CustomColorRows(context, binding.customRows) { rgb, alpha ->
            val spec = ColorSpec(fixed = String.format(java.util.Locale.ROOT, "#%08X", rgb or OPAQUE))
            onPick(spec, fromCustom = true, alpha = alpha)
            if (alpha != null && slot == Slot.SURFACE && binding.opacityRow.isVisible) {
                val percent = (alpha * 100 / 255).coerceAtLeast(binding.opacitySeek.min)
                binding.opacitySeek.progress = percent
                binding.opacityValue.text = context.getString(R.string.opacity_percent, percent)
                applyOpacity(percent)
            }
        }
        dialog.setOnDismissListener {
            if (binding.root.removeCallbacks(persistLater)) persist()
            custom.remember()
            onDismiss()
        }

        if (surfaceId in OPACITY_SURFACES) {
            // The resolved surface's alpha channel already folds style.alpha
            // over the legacy per-surface opacity default.
            val shared = SurfaceOpacity.handles(surfaceId)
            val initial = if (shared) {
                SurfaceOpacity.effective(prefs, surfaceId)
            } else {
                (Styles.resolve(context, prefs).of(surfaceId).surface ushr 24) * 100 / 255
            }
            binding.opacitySeek.min = 0
            binding.opacitySeek.progress = initial
            binding.opacityValue.text = context.getString(R.string.opacity_percent, initial)
            binding.opacitySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                private var dragging = false

                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    binding.opacityValue.text = context.getString(R.string.opacity_percent, progress)
                    if (editingLabels()) binding.stripText.setTextColor(labelAtOpacity(progress))
                    // Keyboard and accessibility actions have no touch release.
                    if (fromUser && !dragging) applyOpacity(progress)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    dragging = true
                }

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    dragging = false
                    applyOpacity(seekBar.progress)
                }
            })
            // A percent a tap, or held; the bar's own listener keeps the
            // label, and the write waits for the press to end.
            nameSteppers(context, binding.opacityDown, binding.opacityUp, R.string.style_opacity)
            val settleOpacity = { applyOpacity(binding.opacitySeek.progress) }
            val previewOpacity = { if (!editingLabels()) renderStrip() }
            Steppers.bar(binding.opacityDown, binding.opacitySeek, -1, settleOpacity, previewOpacity)
            Steppers.bar(binding.opacityUp, binding.opacitySeek, 1, settleOpacity, previewOpacity)
        }

        if (home) {
            binding.slotText.setText(R.string.label_color)
            LabelStyler.apply(binding.stripText, prefs, onWallpaper = true)
        }
        if (home || surfaceId == SurfaceId.DOCK) {
            listOf(binding.slotAccent, binding.stripAccent).forEach { it.visibility = android.view.View.GONE }
        }
        if (surfaceId in BAR_SURFACES) {
            if (barGlassOn(surfaceId, prefs)) {
                binding.styleGlassNote.visibility = android.view.View.VISIBLE
                hasOpacity = false
            }
        }
        renderSlotButtons()
        renderOpacity()
        renderSwatches()
        renderContrast()
        renderStrip()
        showCustom()
        dialog.show()
        return dialog
    }

    // A stepper pair read out as the bar it belongs to.
    internal fun nameSteppers(
        context: Context,
        down: android.view.View,
        up: android.view.View,
        @androidx.annotation.StringRes label: Int
    ) {
        val name = context.getString(label)
        down.contentDescription = context.getString(R.string.a11y_decrease, name)
        up.contentDescription = context.getString(R.string.a11y_increase, name)
    }

    // The palette's tone rows and the fixed colors, a check on the selected one.
    internal fun fillSwatches(
        context: Context,
        binding: SheetStylePickerBinding,
        palette: com.supernova.launcher.ui.theme.TonalPalette,
        isSelected: (ColorSpec) -> Boolean,
        onPick: (ColorSpec) -> Unit
    ) {
        binding.swatchRows.removeAllViews()
        val swatchParams = LinearLayout.LayoutParams(context.dp(SWATCH_DP), context.dp(SWATCH_DP)).apply {
            marginEnd = context.dp(8)
        }
        val labelParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(10) }

        fun addRow(labelRes: Int, fill: (LinearLayout) -> Unit) {
            binding.swatchRows.addView(rowLabel(context, labelRes), labelParams)
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, context.dp(6), 0, context.dp(2))
            }
            fill(row)
            val scroller = HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            }
            binding.swatchRows.addView(
                scroller,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        for ((role, labelRes) in ROLE_ROWS) {
            addRow(labelRes) { row ->
                ToneRamp.TONES.forEach { tone ->
                    val spec = ColorSpec(role = role, tone = tone)
                    row.addView(
                        swatch(
                            context, palette.tone(role, tone), isSelected(spec),
                            context.getString(R.string.a11y_swatch_tone, context.getString(labelRes), tone)
                        ) { onPick(spec) },
                        swatchParams
                    )
                }
            }
        }
        addRow(R.string.style_fixed_colors) { row ->
            FIXED.forEach { hex ->
                val spec = ColorSpec(fixed = hex)
                row.addView(
                    swatch(context, Color.parseColor(hex), isSelected(spec), hex) { onPick(spec) },
                    swatchParams
                )
            }
        }
    }

    private fun swatch(
        context: Context,
        color: Int,
        selected: Boolean,
        name: String,
        onClick: () -> Unit
    ): ImageView {
        val view = ImageView(context)
        // Its colour by name for a screen reader, and whether it's the pick.
        view.contentDescription = name
        view.isSelected = selected
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
        if (selected) {
            view.setImageResource(R.drawable.ic_check)
            // Check contrast follows the swatch, not the theme.
            val bright = Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114 > 160_000
            view.setColorFilter(if (bright) Color.BLACK else Color.WHITE)
            view.scaleType = ImageView.ScaleType.CENTER_INSIDE
            view.setPadding(context.dp(10), context.dp(10), context.dp(10), context.dp(10))
        }
        view.foreground = PressScale.ripple(PressScale.contrast(color), context.dp(SWATCH_DP) / 2f)
        PressScale.attach(view)
        view.setOnClickListener { onClick() }
        return view
    }

    private fun rowLabel(context: Context, textRes: Int): TextView = FadingTextView(context).apply {
        setText(textRes)
        setTextColor(context.getColor(R.color.textSecondary))
        textSizeOf(R.dimen.text_secondary)
    }

    private const val OPAQUE = 0xFF000000.toInt()
    private const val CUSTOM_SAVE_DELAY_MS = 300L
    private const val SWATCH_DP = 40
    private const val CONTRAST_STEP = 5
    private const val FULL_OPACITY = 100
    private const val ALPHA_SHIFT = 24
    private const val ALPHA_MAX = 255
}
