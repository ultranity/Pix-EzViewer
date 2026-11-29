package com.perol.asdpl.pixivez.ui.common

import android.R
import android.os.Looper
import android.widget.Toast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowToast
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = android.app.Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@LooperMode(LooperMode.Mode.PAUSED)
class ToastyTest {
    @Test
    fun workerThreadPostsToMainAndPreservesLongDuration() {
        val context = RuntimeEnvironment.getApplication()

        thread {
            Toasty.show("Saved", Toast.LENGTH_LONG, context)
        }.join()

        assertNull(ShadowToast.getLatestToast())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Saved", ShadowToast.getTextOfLatestToast())
        assertEquals(Toast.LENGTH_LONG, ShadowToast.getLatestToast().duration)
    }

    @Test
    fun resourceToastUsesShortDurationByDefault() {
        val context = RuntimeEnvironment.getApplication()

        Toasty.show(R.string.ok, context = context)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(context.getString(R.string.ok), ShadowToast.getTextOfLatestToast())
        assertEquals(Toast.LENGTH_SHORT, ShadowToast.getLatestToast().duration)
    }
}
