package com.perol.asdpl.pixivez.feature.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.color.MaterialColors
import com.perol.asdpl.pixivez.ui.common.dp
import com.google.android.material.R as MaterialR

@SuppressLint("ViewConstructor")
internal class ThemeColorSwatches private constructor(
    context: Context,
    private val swatches: List<Swatch>,
    selected: String,
    private val onSelect: (String) -> Unit,
) : LinearLayout(context) {
    internal data class Swatch(
        val key: String,
        val label: String,
        val color: Int,
        val endColor: Int? = null,
    )

    private val buttons = mutableMapOf<String, TextView>()
    private var selectedKey = selected

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val touchTarget =
            resources.getDimensionPixelSize(MaterialR.dimen.mtrl_min_touch_target_size)
        swatches.forEach { swatch ->
            val button =
                TextView(context).apply {
                    gravity = Gravity.CENTER
                    isClickable = true
                    isFocusable = true
                    contentDescription = swatch.label
                    setOnClickListener {
                        select(swatch.key)
                        onSelect(swatch.key)
                    }
                    layoutParams = LayoutParams(touchTarget, touchTarget)
                }
            addView(button)
            buttons[swatch.key] = button
            updateButton(swatch, button, swatch.key == selected)
        }
    }

    fun select(key: String) {
        if (selectedKey == key) return
        val oldKey = selectedKey
        selectedKey = key
        for (swatch in swatches) {
            if (swatch.key == oldKey || swatch.key == key) {
                updateButton(swatch, buttons.getValue(swatch.key), swatch.key == key)
            }
        }
    }

    fun setSwatchesEnabled(enabled: Boolean) {
        buttons.values.forEach {
            it.isEnabled = enabled
            it.alpha = if (enabled) 1f else 0.38f
        }
    }

    private fun updateButton(
        swatch: Swatch,
        button: TextView,
        selected: Boolean,
    ) {
        val background =
            GradientDrawable().apply {
                if (swatch.endColor == null) {
                    setColor(swatch.color)
                } else {
                    orientation = GradientDrawable.Orientation.BL_TR
                    colors = intArrayOf(swatch.color, swatch.endColor)
                }
                cornerRadius = if (selected) 12.dp.toFloat() else 20.dp.toFloat()
                if (selected) {
                    setStroke(2.dp, MaterialColors.getColor(this@ThemeColorSwatches, MaterialR.attr.colorOnSurface))
                }
            }
        val inset = 4.dp
        val swatchBackground = InsetDrawable(background, inset, inset, inset, inset)
        val rippleColor =
            MaterialColors.getColor(
                this,
                androidx.appcompat.R.attr.colorControlHighlight,
            )
        button.background =
            RippleDrawable(
                ColorStateList.valueOf(rippleColor),
                swatchBackground,
                null,
            )
        button.text = if (selected) "✓" else ""
        val onSurface = MaterialColors.getColor(this, MaterialR.attr.colorOnSurface)
        val inverseOnSurface = MaterialColors.getColor(this, MaterialR.attr.colorOnSurfaceInverse)
        val backgroundIsLight = MaterialColors.isColorLight(swatch.endColor ?: swatch.color)
        button.setTextColor(if (MaterialColors.isColorLight(onSurface) != backgroundIsLight) onSurface else inverseOnSurface)
        button.isSelected = selected
    }

    companion object {
        fun create(
            context: Context,
            swatches: List<Swatch>,
            selected: String,
            onSelect: (String) -> Unit,
        ) = ThemeColorSwatches(context, swatches, selected, onSelect)
    }
}
