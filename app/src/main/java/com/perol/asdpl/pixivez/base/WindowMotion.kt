package com.perol.asdpl.pixivez.base

import android.animation.ValueAnimator
import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.transition.Fade
import android.util.TypedValue
import android.view.View
import android.view.animation.Interpolator
import com.google.android.material.motion.MotionUtils
import com.google.android.material.transition.platform.MaterialArcMotion
import com.google.android.material.transition.platform.MaterialContainerTransform
import com.google.android.material.transition.platform.MaterialContainerTransformSharedElementCallback
import com.perol.asdpl.pixivez.R
import kotlin.math.exp
import kotlin.math.sqrt
import com.google.android.material.R as MaterialR

internal const val SHARED_ELEMENT_CONTAINER = "shared_element_container"

/** The only motion switch: the system "remove animations" / animator duration scale. */
internal fun Context.systemAnimationsEnabled(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        ValueAnimator.areAnimatorsEnabled()
    } else {
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }

/** Shared-element launch options, or null when system animations are off. */
internal fun Activity.sharedElementOptions(
    view: View,
    name: String = SHARED_ELEMENT_CONTAINER,
): Bundle? =
    if (systemAnimationsEnabled()) {
        ActivityOptions.makeSceneTransitionAnimation(this, view, name).toBundle()
    } else {
        null
    }

internal fun Activity.configureWindowMotion(sharedElementTargetId: Int = android.R.id.content) {
    if (!systemAnimationsEnabled()) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
        window.setWindowAnimations(R.style.Animation_PixEz_NoActivityMotion)
        disableSharedElementMotion()
        return
    }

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
    } else {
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

    window.enterTransition = null
    window.exitTransition = null
    window.sharedElementEnterTransition?.apply {
        this.duration = duration
        this.interpolator = interpolator
    }

    setEnterSharedElementCallback(MaterialContainerTransformSharedElementCallback())
    setExitSharedElementCallback(MaterialContainerTransformSharedElementCallback())
    if (sharedElementTargetId == android.R.id.content) {
        findViewById<View>(android.R.id.content).transitionName = SHARED_ELEMENT_CONTAINER
    } else {
        window.sharedElementEnterTransition =
            MaterialContainerTransform(this, true).apply {
                addTarget(sharedElementTargetId)
                this.duration = duration
                this.interpolator = interpolator
                pathMotion = MaterialArcMotion()
            }
    }
    if (sharedElementTargetId != android.R.id.content) {
        // Only the target morphs back; fade the rest of the page instead of leaving it on screen until the morph ends.
        window.returnTransition =
            Fade().apply {
                this.duration =
                    MotionUtils.resolveThemeDuration(this@configureWindowMotion, MaterialR.attr.motionDurationShort3, 150).toLong()
                excludeTarget(android.R.id.statusBarBackground, true)
                excludeTarget(android.R.id.navigationBarBackground, true)
            }
    }
    window.sharedElementReturnTransition =
        MaterialContainerTransform(this, false).apply {
            // Limit the transform to the activity's container, excluding nested shared elements.
            addTarget(sharedElementTargetId)
            this.duration = duration
            this.interpolator = interpolator
            pathMotion = MaterialArcMotion()
        }
}

private fun Activity.disableSharedElementMotion() {
    window.enterTransition = null
    window.exitTransition = null
    window.sharedElementEnterTransition = null
    window.sharedElementExitTransition = null
    window.sharedElementReturnTransition = null
}

// The M3E effects spring is critically damped. Platform transitions need a bounded interpolator.
internal fun springProgress(settlingRate: Double): (Float) -> Float {
    fun response(time: Double) = 1 - (1 + time) * exp(-time)

    val end = response(settlingRate)
    return { fraction -> (response(fraction * settlingRate) / end).toFloat() }
}
