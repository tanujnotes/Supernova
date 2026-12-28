package com.supernova.launcher.ui.settings

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.SeekBar
import androidx.annotation.StringRes
import androidx.core.graphics.toColorInt
import com.supernova.launcher.R
import com.supernova.launcher.databinding.SheetStylePickerBinding
import com.supernova.launcher.ui.Sheets
import com.supernova.launcher.ui.Steppers
import com.supernova.launcher.ui.dp
import com.supernova.launcher.ui.theme.ColorSpec
import com.supernova.launcher.ui.theme.SurfaceShapes
import com.supernova.launcher.ui.theme.TonalPalette
import java.util.Locale

// A color setting as its sheet opens: the title, the stored value
// ("" = Default), Default's color, and how the opacity moves.
data class ColorPick(
    @StringRes val title: Int,
    val current: String,
    val defaultColor: Int,
    // The opacity moves in steps of this many percent: the slider snaps to
    // them and the minus and plus go one step.
    val opacityStep: Int = 1,
    // The opacity a color starts at when it's picked, until the slider moves.
    val pickOpacity: Int = 100,
    // The Default button's name: None where Default is no color at all.
    @StringRes val defaultLabel: Int = R.string.option_default,
    // An accent is opaque and recreates Settings. Apply only on Save.
    val isAccent: Boolean = false
)

// One color and its opacity for a setting stored as an ARGB string
// ("" = Default), with the style sheet's swatches and opacity slider.
// Changes go to onPick immediately, except for the accent which waits for Save.
class ColorSheet(
    private val context: Context,
    private val palette: TonalPalette,
    private val setting: ColorPick
) {
    private val binding = SheetStylePickerBinding.inflate(LayoutInflater.from(context))
    private val defaultColor = setting.defaultColor
    private val opacityStep = setting.opacityStep
    private val defaultOpacity = percent(defaultColor)

    // The picked color, opaque (null = Default), and the opacity in percent.
    private var rgb: Int? = null
    private var opacity = defaultOpacity

    // Picking a color shows it at pickOpacity (solid, as the fixed list did,
    // unless the setting says otherwise) until the slider moves.
    private var opacityMoved = false
    private var onPick: (String) -> Unit = {}
    private val custom = CustomColorRows(
        context, binding.customRows, allowAlpha = !setting.isAccent
    ) { picked, alpha ->
        rgb = picked
        when {
            alpha != null -> { opacity = percent(alpha shl ALPHA_SHIFT); opacityMoved = true }
            !opacityMoved -> opacity = setting.pickOpacity
        }
        onPick(value())
        render()
    }

    fun show(onPick: (String) -> Unit) {
        if (!setting.isAccent) this.onPick = onPick
        val stored = setting.current.takeIf { it.isNotEmpty() }?.let { runCatching { it.toColorInt() }.getOrNull() }
        if (stored != null) {
            rgb = stored or OPAQUE
            opacity = percent(stored)
            opacityMoved = opacity != setting.pickOpacity
        }
        binding.styleTitle.setText(setting.title)
        listOf(binding.slotGroup, binding.stripText, binding.stripAccent, binding.contrastRow)
            .forEach { it.visibility = View.GONE }
        val dialog = Sheets.open(context)
        if (setting.isAccent) {
            binding.opacityRow.visibility = View.GONE
            binding.styleDefault.setText(R.string.save)
            binding.styleDefault.setOnClickListener {
                dialog.dismiss()
                onPick(value())
            }
        } else {
            bindOpacity()
        }
        render()
        custom.show(rgb ?: defaultColor)
        dialog.setContentView(binding.root)
        dialog.setOnDismissListener { custom.remember() }
        dialog.show()
    }

    private fun bindOpacity() {
        binding.styleDefault.setText(setting.defaultLabel)
        // Default is the whole default, its opacity included (#298, #349).
        binding.styleDefault.setOnClickListener {
            opacity = defaultOpacity
            opacityMoved = false
            pick(ColorSpec())
        }
        binding.opacitySeek.max = FULL / opacityStep
        binding.opacitySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                opacity = progress * opacityStep
                opacityMoved = true
                binding.opacityValue.text = context.getString(R.string.opacity_percent, opacity)
                renderStrip()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = onPick(value())
        })
        StylePickerSheet.nameSteppers(context, binding.opacityDown, binding.opacityUp, R.string.style_opacity)
        val settle = { onPick(value()) }
        Steppers.hold(binding.opacityDown, { stepOpacity(-1) }, settle)
        Steppers.hold(binding.opacityUp, { stepOpacity(1) }, settle)
    }

    // The opacity bar's minus and plus: a percent a tap, more while held,
    // and the pick goes out when the press ends.
    private fun stepOpacity(delta: Int): Boolean {
        // From between two steps (a custom color's alpha), the next one.
        val below = opacity / opacityStep * opacityStep
        val target = when {
            delta > 0 -> below + opacityStep
            below < opacity -> below
            else -> below - opacityStep
        }.coerceIn(0, FULL)
        if (target == opacity) return false
        opacity = target
        opacityMoved = true
        binding.opacitySeek.progress = seekProgress()
        binding.opacityValue.text = context.getString(R.string.opacity_percent, target)
        renderStrip()
        return true
    }

    // Default at its own opacity is stored as "": a percent can't carry
    // every alpha back exactly.
    private val isDefault get() = rgb == null && opacity == defaultOpacity

    private fun color(): Int = if (isDefault) {
        defaultColor
    } else {
        ((rgb ?: defaultColor) and OPAQUE.inv()) or (Math.round(opacity * MAX_ALPHA / FULL.toFloat()) shl ALPHA_SHIFT)
    }

    private fun value(): String = if (isDefault) "" else String.format(Locale.ROOT, "#%08X", color())

    private fun specColor(spec: ColorSpec): Int? = when {
        spec.fixed != null -> spec.fixed.toColorInt() or OPAQUE
        spec.role != null && spec.tone != null -> palette.tone(spec.role, spec.tone) or OPAQUE
        else -> null
    }

    private fun pick(spec: ColorSpec) {
        rgb = specColor(spec)
        if (!opacityMoved) opacity = if (rgb == null) defaultOpacity else setting.pickOpacity
        onPick(value())
        render()
        custom.show(rgb ?: defaultColor)
    }

    private fun seekProgress() = Math.round(opacity / opacityStep.toFloat())

    private fun renderStrip() {
        binding.stripSurface.background = SurfaceShapes.background(color(), null, context.dp(STRIP_RADIUS_DP).toFloat())
    }

    private fun render() {
        renderStrip()
        binding.opacitySeek.progress = seekProgress()
        binding.opacityValue.text = context.getString(R.string.opacity_percent, opacity)
        StylePickerSheet.fillSwatches(context, binding, palette, { rgb != null && specColor(it) == rgb }, ::pick)
    }

    companion object {
        private const val OPAQUE = 0xFF000000.toInt()
        private const val FULL = 100
        private const val MAX_ALPHA = 255
        private const val ALPHA_SHIFT = 24
        private const val STRIP_RADIUS_DP = 14

        fun percent(color: Int): Int = (color ushr ALPHA_SHIFT) * FULL / MAX_ALPHA
    }
}
