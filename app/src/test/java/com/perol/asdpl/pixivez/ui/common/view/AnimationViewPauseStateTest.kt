package com.perol.asdpl.pixivez.ui.common.view

import android.app.Application
import com.perol.asdpl.pixivez.data.model.FramesBean
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class AnimationViewPauseStateTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun userPauseSurvivesLifecyclePauseAndResume() {
        val context = RuntimeEnvironment.getApplication()
        val view = AnimationView(context)
        val zip = File(temp.root, "ugoira.zip").apply { writeBytes(byteArrayOf(0x50, 0x4B, 0x05, 0x06)) }
        val frames = listOf(FramesBean("000000.jpg", 100))

        view.play(zip, frames)
        assertTrue(view.isPlaying)
        assertFalse(view.isUserPaused)

        // User explicitly pauses playback.
        assertFalse(view.togglePlay())
        assertFalse(view.isPlaying)
        assertTrue(view.isUserPaused)

        // Lifecycle pause/resume or offscreen detach/re-attach must not resume a user-paused animation.
        view.pausePlay()
        view.startPlay()
        assertFalse(view.isPlaying)
        assertTrue(view.isUserPaused)

        // User explicitly resumes playback.
        assertTrue(view.togglePlay())
        assertTrue(view.isPlaying)
        assertFalse(view.isUserPaused)

        // When not user-paused, lifecycle pause followed by resume restores playback.
        view.pausePlay()
        assertFalse(view.isPlaying)
        view.startPlay()
        assertTrue(view.isPlaying)
    }
}
