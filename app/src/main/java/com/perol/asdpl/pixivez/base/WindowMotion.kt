package com.perol.asdpl.pixivez.base

import android.animation.ValueAnimator
import android.app.Activity
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.animation.Interpolator
import com.google.android.material.motion.MotionUtils
import com.google.android.material.transition.platform.MaterialArcMotion
import com.google.android.material.transition.platform.MaterialContainerTransform
import com.google.android.material.transition.platform.MaterialContainerTransformSharedElementCallback
import com.google.android.material.transition.platform.MaterialFadeThrough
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
        } else {
            window.setWindowAnimations(R.style.Animation_PixEz_NoActivityMotion)
        }
        window.enterTransition = null
        window.exitTransition = null
        window.sharedElementEnterTransition = null
        window.sharedElementExitTransition = null
        return
    }

    val effects =
        MotionUtils.resolveThemeSpringForce(
            this,
            MaterialR.attr.motionSpringDefaultEffects,
            MaterialR.style.Motion_Material3_Spring_Expressive_Default_Effects,
        )
    val duration =
        MotionUtils
            .resolveThemeDuration(
                this,
                MaterialR.attr.motionDurationMedium1,
                resources.getInteger(MaterialR.integer.m3_sys_motion_duration_medium1),
            ).toLong()
    val progress = springProgress(sqrt(effects.stiffness.toDouble()) * duration / 1000)
    val interpolator = Interpolator { progress(it) }

    window.enterTransition =
        MaterialFadeThrough().apply {
            this.duration = duration
            this.interpolator = interpolator
        }
    window.sharedElementEnterTransition?.apply {
        this.duration = duration
        this.interpolator = interpolator
    }
    window.sharedElementExitTransition?.apply {
        this.duration = duration
        this.interpolator = interpolator
    }

    setEnterSharedElementCallback(MaterialContainerTransformSharedElementCallback())
    setExitSharedElementCallback(MaterialContainerTransformSharedElementCallback())
    findViewById<View>(android.R.id.content).transitionName = "shared_element_container"
    window.sharedElementReturnTransition =
        MaterialContainerTransform(this, false).apply {
            addTarget(android.R.id.content)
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
