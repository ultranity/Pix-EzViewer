package com.perol.asdpl.pixivez.base

import android.animation.ValueAnimator
import android.app.Activity
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.View
import android.view.animation.Interpolator
import com.google.android.material.motion.MotionUtils
import com.google.android.material.transition.platform.MaterialArcMotion
import com.google.android.material.transition.platform.MaterialContainerTransform
import com.google.android.material.transition.platform.MaterialContainerTransformSharedElementCallback
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import kotlin.math.exp
import kotlin.math.sqrt
import com.google.android.material.R as MaterialR

internal fun Activity.configureWindowMotion() {
    val systemAnimationsEnabled =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }
    if (!appSettings.animation || !systemAnimationsEnabled) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
        window.setWindowAnimations(R.style.Animation_PixEz_NoActivityMotion)
        window.enterTransition = null
        window.exitTransition = null
        window.sharedElementEnterTransition = null
        window.sharedElementExitTransition = null
        window.sharedElementReturnTransition = null
        return
    }

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        window.setWindowAnimations(R.style.Animation_PixEz_Activity)
    }

    val effects = MotionUtils.resolveThemeSpringForce(this, MaterialR.attr.motionSpringDefaultEffects, 0)
    val durationToken = TypedValue()
    check(theme.resolveAttribute(MaterialR.attr.motionDurationMedium1, durationToken, true)) {
        "App theme must define motionDurationMedium1"
    }
    val duration = durationToken.data.toLong()
    val progress = springProgress(sqrt(effects.stiffness.toDouble()) * duration / 1000)
    val interpolator = Interpolator { progress(it) }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_OPEN,
            R.anim.activity_open_enter,
            R.anim.activity_hold,
        )
        overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_CLOSE,
            R.anim.activity_hold,
            R.anim.activity_close_exit,
        )
    }

    window.enterTransition = null
    window.exitTransition = null
    window.sharedElementEnterTransition?.apply {
        this.duration = duration
        this.interpolator = interpolator
    }

    setEnterSharedElementCallback(MaterialContainerTransformSharedElementCallback())
    setExitSharedElementCallback(MaterialContainerTransformSharedElementCallback())
    findViewById<View>(android.R.id.content).transitionName = "shared_element_container"
    window.sharedElementReturnTransition =
        MaterialContainerTransform(this, false).apply {
            this.duration = duration
            this.interpolator = interpolator
            pathMotion = MaterialArcMotion()
        }
}

// The M3E effects spring is critically damped. Platform transitions need a bounded interpolator.
internal fun springProgress(settlingRate: Double): (Float) -> Float {
    fun response(time: Double) = 1 - (1 + time) * exp(-time)

    val end = response(settlingRate)
    return { fraction -> (response(fraction * settlingRate) / end).toFloat() }
}
