package com.perol.asdpl.pixivez.feature.illust

import android.os.Looper
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = android.app.Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class PictureAndZoomGestureTest {
    @Test
    fun pendingSingleTapIsCancelledWhenHolderIsRecycledAndRebound() {
        val context = RuntimeEnvironment.getApplication()
        val openedPages = mutableListOf<Int>()
        var boundPageIndex = 0
        var bindGeneration = 0
        var downGeneration = -1
        var downPageIndex = RecyclerView.NO_POSITION

        fun isCurrentGestureValid(): Boolean =
            downGeneration == bindGeneration &&
                downPageIndex != RecyclerView.NO_POSITION &&
                downPageIndex == boundPageIndex

        val detector =
            GestureDetector(
                context,
                object : GestureDetector.SimpleOnGestureListener() {
                    override fun onDown(e: MotionEvent): Boolean {
                        downGeneration = bindGeneration
                        downPageIndex = boundPageIndex
                        return downPageIndex != RecyclerView.NO_POSITION
                    }

                    override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                        if (!isCurrentGestureValid()) return false
                        openedPages += boundPageIndex
                        return true
                    }
                },
            )

        // Tap on page 0.
        val t0 = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 50f, 50f, 0)
        val up = MotionEvent.obtain(t0, t0 + 20L, MotionEvent.ACTION_UP, 50f, 50f, 0)
        detector.onTouchEvent(down)
        detector.onTouchEvent(up)
        down.recycle()
        up.recycle()

        // Fast scroll within 125ms: recycle (0 -> -1) and rebind to page 5 (-1 -> 5).
        shadowOf(Looper.getMainLooper()).idleFor(125L, TimeUnit.MILLISECONDS)
        boundPageIndex = RecyclerView.NO_POSITION
        bindGeneration++
        val cancel = MotionEvent.obtain(t0 + 125L, t0 + 125L, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        detector.onTouchEvent(cancel)
        cancel.recycle()

        boundPageIndex = 5
        bindGeneration++

        // Advance past double-tap timeout; stale tap from page 0 must NOT open page 5.
        shadowOf(Looper.getMainLooper()).idleFor(ViewConfiguration.getDoubleTapTimeout().toLong() + 100L, TimeUnit.MILLISECONDS)
        assertEquals(emptyList<Int>(), openedPages)

        // Fresh tap on page 5 succeeds and opens page 5.
        val t1 = SystemClock.uptimeMillis()
        val down2 = MotionEvent.obtain(t1, t1, MotionEvent.ACTION_DOWN, 50f, 50f, 0)
        val up2 = MotionEvent.obtain(t1, t1 + 20L, MotionEvent.ACTION_UP, 50f, 50f, 0)
        detector.onTouchEvent(down2)
        detector.onTouchEvent(up2)
        down2.recycle()
        up2.recycle()

        shadowOf(Looper.getMainLooper()).idleFor(ViewConfiguration.getDoubleTapTimeout().toLong() + 100L, TimeUnit.MILLISECONDS)
        assertEquals(listOf(5), openedPages)
    }
}
